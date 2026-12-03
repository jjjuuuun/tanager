package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import tanager.domain.toolkit.StoredItem;

/** 파일 · 폴더의 크기를 잰다(#330). 파일을 열지 않고 링크를 따라가지 않는다. 항목 수 상한에 닿으면 거기까지만 센다. */
final class FolderSize {
    /** 한 폴더에서 셀 최대 항목 수 — 작업 폴더(worktree)에는 빌드 산출물이 수만 개 있을 수 있다. 9P(WSL ↔ Windows)로는 항목마다 왕복이라 폴더 하나에 몇 초를 넘지 않게 정했다. */
    static final int MAX_ENTRIES = 20_000;

    private FolderSize() {}

    /** 없거나 볼 수 없으면 empty. */
    static Optional<StoredItem> of(Location location, int maxEntries, BooleanSupplier cancelled) {
        Walk walk = new Walk(maxEntries, cancelled);
        try {
            Files.walkFileTree(location.host(), walk);
        } catch (IOException e) {
            return Optional.empty();
        }
        return walk.seen == 0
                ? Optional.empty()
                : Optional.of(new StoredItem(
                        location.env(), walk.bytes, walk.files, walk.partial, Optional.ofNullable(walk.newest)));
    }

    static Optional<StoredItem> of(Location location, BooleanSupplier cancelled) {
        return of(location, MAX_ENTRIES, cancelled);
    }

    private static final class Walk extends SimpleFileVisitor<Path> {
        private final int max;
        private final BooleanSupplier cancelled;
        private int seen;
        private int files;
        private long bytes;
        private boolean partial;
        private Instant newest;

        Walk(int max, BooleanSupplier cancelled) {
            this.max = max;
            this.cancelled = cancelled;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            return count(attrs);
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
            FileVisitResult next = count(attrs);
            if (next == FileVisitResult.CONTINUE) {
                files++;
                bytes += attrs.size();
            }
            return next;
        }

        private FileVisitResult count(BasicFileAttributes attrs) {
            if (seen >= max || cancelled.getAsBoolean()) {
                partial = true;
                return FileVisitResult.TERMINATE;
            }
            seen++;
            Instant modified = attrs.lastModifiedTime().toInstant();
            if (newest == null || modified.isAfter(newest)) {
                newest = modified;
            }
            return FileVisitResult.CONTINUE;
        }

        // 볼 수 없는 파일 · 세는 동안 사라진 파일은 건너뛴다
        @Override
        public FileVisitResult visitFileFailed(Path file, IOException e) {
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path dir, IOException e) {
            return FileVisitResult.CONTINUE;
        }
    }
}
