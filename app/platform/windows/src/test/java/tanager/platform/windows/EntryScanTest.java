package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** NUL 로 나뉜 항목(/proc/&lt;pid&gt;/environ)에서 표시만 찾는다(#322). 비밀값이 든 합성 environ 으로 남는 것이 없는지 본다. */
class EntryScanTest {
    private static final String SECRET = "sk-secret-0123456789";
    private static final String MARKER = "TANAGER_RC=";
    private static final String ENVIRON = "API_KEY=" + SECRET + "\0TANAGER_RC=/mnt/c/x\0TOKEN=" + SECRET + "\0";

    private static boolean scan(String text, int bufferSize, long limit) throws IOException {
        return EntryScan.hasEntry(channel(text), MARKER, ByteBuffer.allocate(bufferSize), limit);
    }

    private static ReadableByteChannel channel(String text) {
        return Channels.newChannel(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("표시가 맨 앞이거나 NUL 바로 뒤에 있을 때만 있다 — 버퍼 경계에 걸쳐도 찾는다")
    void findsOnlyAtEntryStart() throws IOException {
        for (int size : List.of(1, 2, 3, 7, 4096)) {
            assertThat(scan("TANAGER_RC=x\0A=1\0", size, 1000))
                    .as("맨 앞, 버퍼 %d", size)
                    .isTrue();
            assertThat(scan(ENVIRON, size, 1000)).as("가운데, 버퍼 %d", size).isTrue();
            assertThat(scan("A=1\0TANAGER_RC=", size, 1000))
                    .as("끝의 빈 값, 버퍼 %d", size)
                    .isTrue();
            assertThat(scan("MY_TANAGER_RC=x\0B=TANAGER_RC=x\0TANAGER_R\0TANAGER_RCX=1\0", size, 1000))
                    .as("비슷한 것, 버퍼 %d", size)
                    .isFalse();
            assertThat(scan("", size, 1000)).isFalse();
        }
    }

    @Test
    @DisplayName("상한 안에서 찾지 못하면 없다 — 그 뒤는 읽지 않는다")
    void stopsAtLimit() throws IOException {
        // given
        String text = "A=" + "x".repeat(98) + "\0TANAGER_RC=x\0";
        ReadableByteChannel channel = channel(text);

        // when
        boolean found = EntryScan.hasEntry(channel, MARKER, ByteBuffer.allocate(64), 100);

        // then
        assertThat(found).isFalse();
        ByteBuffer rest = ByteBuffer.allocate(256);
        channel.read(rest);
        assertThat(rest.position()).isEqualTo(text.length() - 100);
        assertThat(scan(text, 64, text.length())).isTrue();
    }

    @Test
    @DisplayName("다 본 버퍼는 0 으로 지운다 — 찾았을 때 · 못 찾았을 때 · 읽다 실패했을 때")
    void wipesBuffer() throws IOException {
        // given
        ByteBuffer found = ByteBuffer.allocate(4096);
        ByteBuffer missing = ByteBuffer.allocate(4096);
        ByteBuffer failed = ByteBuffer.allocate(4096);

        // when
        EntryScan.hasEntry(channel(ENVIRON), MARKER, found, 4096);
        EntryScan.hasEntry(channel("API_KEY=" + SECRET), MARKER, missing, 4096);
        assertThatThrownBy(() -> EntryScan.hasEntry(new FailingChannel(), MARKER, failed, 4096))
                .isInstanceOf(IOException.class);

        // then
        assertThat(found.array()).containsOnly(0);
        assertThat(missing.array()).containsOnly(0);
        assertThat(failed.array()).containsOnly(0);
    }

    @Test
    @DisplayName("파일에서 찾아도 로그 · 예외에 내용이 섞이지 않고, 없는 파일 · 디렉터리 · 틀린 경로는 조용히 없다")
    void leaksNothing(@TempDir Path dir) throws IOException {
        // given
        Path environ = Files.writeString(dir.resolve("environ"), ENVIRON);
        Path other = Files.writeString(dir.resolve("other"), "API_KEY=" + SECRET + "\0");
        List<String> logged = new ArrayList<>();
        Handler handler = new Capture(logged);
        Logger root = Logger.getLogger("");
        Level level = root.getLevel();
        root.addHandler(handler);
        root.setLevel(Level.ALL);

        // when
        boolean has;
        boolean hasNot;
        List<Boolean> unreadable;
        try {
            NioWindowsFiles files = new NioWindowsFiles();
            has = files.hasEntry(environ.toString(), MARKER);
            hasNot = files.hasEntry(other.toString(), MARKER);
            unreadable = List.of(
                    files.hasEntry(dir.resolve("gone").toString(), MARKER),
                    files.hasEntry(dir.toString(), MARKER),
                    files.hasEntry("a\0b", MARKER));
        } finally {
            root.setLevel(level);
            root.removeHandler(handler);
        }

        // then
        assertThat(has).isTrue();
        assertThat(hasNot).isFalse();
        assertThat(unreadable).containsOnly(false);
        assertThat(logged).noneMatch(line -> line.contains(SECRET) || line.contains("API_KEY"));
    }

    /** 일부를 버퍼에 쓴 뒤 실패한다. */
    private static final class FailingChannel implements ReadableByteChannel {
        private boolean first = true;

        @Override
        public int read(ByteBuffer dst) throws IOException {
            if (!first) {
                throw new IOException("끊김");
            }
            first = false;
            byte[] bytes = ("API_KEY=" + SECRET).getBytes(StandardCharsets.UTF_8);
            dst.put(bytes);
            return bytes.length;
        }

        @Override
        public boolean isOpen() {
            return true;
        }

        @Override
        public void close() {}
    }

    private static final class Capture extends Handler {
        private final List<String> lines;

        Capture(List<String> lines) {
            this.lines = lines;
        }

        @Override
        public void publish(LogRecord record) {
            lines.add(record.getMessage() + " " + java.util.Arrays.toString(record.getParameters()) + " "
                    + record.getThrown());
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    }

    private static boolean whole(String text, String entry, int bufferSize) throws IOException {
        return EntryScan.hasWholeEntry(channel(text), entry, ByteBuffer.allocate(bufferSize), 1000);
    }

    @Test
    @DisplayName("정확한 항목: 값까지 같고 바로 NUL 이나 파일 끝이어야 한다 — p3 는 p30 에 맞지 않는다(#386)")
    void wholeEntryMatchesExactly() throws IOException {
        String pane = "TANAGER_PANE=10:p3";
        for (int size : List.of(1, 2, 3, 7, 4096)) {
            assertThat(whole("A=" + SECRET + "\0TANAGER_PANE=10:p3\0B=1\0", pane, size))
                    .as("가운데, 버퍼 %d", size)
                    .isTrue();
            assertThat(whole("A=1\0TANAGER_PANE=10:p3", pane, size))
                    .as("파일 끝, 버퍼 %d", size)
                    .isTrue();
            assertThat(whole("TANAGER_PANE=10:p30\0TANAGER_PANE=10:p\0X_TANAGER_PANE=10:p3\0", pane, size))
                    .as("비슷한 것, 버퍼 %d", size)
                    .isFalse();
            assertThat(whole("TANAGER_PANE=11:p3\0", pane, size))
                    .as("다른 앱, 버퍼 %d", size)
                    .isFalse();
        }
    }
}
