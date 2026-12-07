package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * 폴더 하나의 항목과 속성을 읽는다(#378). 기본 구현은 {@link Files#walkFileTree} 깊이 1 이다 — Windows 에서는 목록이 주는 속성을 그대로 쓰므로
 * {@code \\wsl.localhost} 위에서 항목마다 따로 왕복하지 않는다({@link Files#readAttributes} 는 목록 캐시를 쓰지 않는다). 테스트가 부른 횟수를
 * 세거나 속성을 지어내는 자리다.
 */
interface FolderEntries {
    /** 폴더 자체의 수정 시각 — 항목이 생기거나 지워지면 바뀐다. */
    FileTime modified(Path folder) throws IOException;

    /** 폴더 바로 아래 항목마다 {@code each}(경로, 목록이 준 속성)를 부른다. */
    void list(Path folder, BiConsumer<Path, BasicFileAttributes> each) throws IOException;

    /** 운영 구현. */
    FolderEntries SYSTEM = new FolderEntries() {
        @Override
        public FileTime modified(Path folder) throws IOException {
            return Files.getLastModifiedTime(folder);
        }

        @Override
        public void list(Path folder, BiConsumer<Path, BasicFileAttributes> each) throws IOException {
            Files.walkFileTree(folder, Set.of(), 1, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    each.accept(file, attributes);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    // 목록 뒤에 지워진 항목 — 그 항목만 건너뛴다
                    return FileVisitResult.CONTINUE;
                }
            });
        }
    };
}
