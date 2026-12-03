package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/**
 * 기록 파일마다의 지난 {@link TranscriptFiles}(#330). 크기 · 수정 시각이 같으면 다시 읽지 않고, 뒤에 덧붙었으면 이어 읽는다. 경로와 한 일만 들고 있다 — 기록의
 * 다른 내용은 없다. 스레드 안전(같은 파일을 둘이 동시에 읽으면 두 번 읽을 뿐이다).
 */
final class TranscriptCache {
    /** 들고 있을 기록 수(LRU). 서브에이전트 기록이 대화마다 수백 개일 수 있다. */
    static final int MAX_ENTRIES = 4096;

    private record Entry(long size, FileTime modified, TranscriptFiles files) {}

    private final FileOpener opener;
    private final Map<Path, Entry> entries = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Path, Entry> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    TranscriptCache(FileOpener opener) {
        this.opener = Objects.requireNonNull(opener, "opener");
    }

    /** 그 기록의 지금 결과. 못 읽었거나 읽다가 취소됐으면 empty — 취소 전까지 읽은 것은 기억해 다음에 이어 읽는다. */
    Optional<TranscriptFiles> read(Path file, BooleanSupplier cancelled) {
        try {
            BasicFileAttributes now = Files.readAttributes(file, BasicFileAttributes.class);
            Optional<Entry> known = known(file);
            if (known.isPresent()
                    && known.get().size() == now.size()
                    && known.get().modified().equals(now.lastModifiedTime())) {
                return Optional.of(known.get().files());
            }
            // 줄었으면 다른 파일이다 — 처음부터
            TranscriptFiles from = known.filter(entry -> entry.size() <= now.size())
                    .map(Entry::files)
                    .orElse(TranscriptFiles.EMPTY);
            InputStream in = opener.open(file);
            TranscriptFiles read;
            try (in) {
                in.skipNBytes(from.offset());
                read = from.resume(in, cancelled);
            }
            boolean stopped = cancelled.getAsBoolean();
            // 취소됐으면 크기를 읽은 데까지로 적어 다음에 다시 열게 한다
            remember(file, new Entry(stopped ? read.offset() : now.size(), now.lastModifiedTime(), read));
            return stopped ? Optional.empty() : Optional.of(read);
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private synchronized Optional<Entry> known(Path file) {
        return Optional.ofNullable(entries.get(file));
    }

    private synchronized void remember(Path file, Entry entry) {
        entries.put(file, entry);
    }
}
