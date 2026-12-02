package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 100MB 합성 기록을 읽는 시간과 메모리(#330). 값은 표준 출력으로 남긴다. */
@Tag("perf")
class TranscriptPerfTest {
    private static final long TARGET = 100L * 1024 * 1024;

    @TempDir
    Path dir;

    @Test
    @DisplayName("100MB 기록을 10초 안에 읽고, 스레드가 할당하는 메모리는 파일 크기보다 훨씬 작다. 같은 파일은 다시 열지 않고 덧붙은 만큼만 읽는다")
    void readsHundredMegabytes() throws IOException {
        // given 긴 도구 결과 줄 · 글 줄 사이에 파일 호출이 하나씩
        Path file = dir.resolve("00000000-0000-4000-8000-000000000001.jsonl");
        int calls = write(file);
        long[] opened = {0};
        TranscriptCache cache = new TranscriptCache(path -> {
            opened[0]++;
            return Files.newInputStream(path);
        });
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();

        // when
        long before = threads.getCurrentThreadAllocatedBytes();
        long started = System.nanoTime();
        Optional<TranscriptFiles> first = cache.read(file, () -> false);
        Duration cold = Duration.ofNanos(System.nanoTime() - started);
        long allocated = threads.getCurrentThreadAllocatedBytes() - before;
        started = System.nanoTime();
        cache.read(file, () -> false);
        Duration same = Duration.ofNanos(System.nanoTime() - started);
        Files.writeString(
                file,
                Transcripts.call("/w", "tail", "Write", "/w/tail.txt") + "\n"
                        + Transcripts.created("/w", "tail", "/w/tail.txt") + "\n",
                java.nio.file.StandardOpenOption.APPEND);
        started = System.nanoTime();
        Optional<TranscriptFiles> appended = cache.read(file, () -> false);
        Duration tail = Duration.ofNanos(System.nanoTime() - started);

        // then
        System.out.printf(
                "기록 %d MB · 호출 %d: 처음 %d ms (할당 %d MB) · 그대로 %d ms · 덧붙은 뒤 %d ms%n",
                Files.size(file) >> 20, calls, cold.toMillis(), allocated >> 20, same.toMillis(), tail.toMillis());
        assertThat(first.orElseThrow().files()).hasSize(calls);
        assertThat(appended.orElseThrow().files()).hasSize(calls + 1);
        assertThat(opened[0]).isEqualTo(2);
        assertThat(cold).isLessThan(Duration.ofSeconds(10));
        assertThat(tail).isLessThan(cold);
        assertThat(allocated).isLessThan(TARGET);
    }

    private static int write(Path file) throws IOException {
        byte[] noise = (Transcripts.done("/w", "other", "y".repeat(40_000), Optional.empty()) + "\n")
                .getBytes(StandardCharsets.UTF_8);
        int calls = 0;
        long written = 0;
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file))) {
            while (written < TARGET) {
                for (int i = 0; i < 10; i++) {
                    out.write(noise);
                }
                String path = "/w/" + calls + ".txt";
                byte[] pair = (Transcripts.call("/w", "t" + calls, "Write", path)
                                        .replace(Transcripts.SECRET, "z".repeat(8_000))
                                + "\n" + Transcripts.created("/w", "t" + calls, path) + "\n")
                        .getBytes(StandardCharsets.UTF_8);
                out.write(pair);
                written += 10L * noise.length + pair.length;
                calls++;
            }
        }
        return calls;
    }
}
