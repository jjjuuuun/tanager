package tanager.platform.windows;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;

/** {@link java.nio.file.Files} 로 본다. */
final class NioWindowsFiles implements WindowsFiles {
    private static final int ENTRY_BUFFER = 8 * 1024;
    // 리눅스가 새 프로세스에 넘기는 인자 + 환경의 기본 한도(스택 8MB 의 1/4)의 두 배
    private static final long MAX_ENTRY_BYTES = 4L * 1024 * 1024;

    // Files.isDirectory 는 '없음'과 '접근 불가'를 둘 다 false 로 돌려줘 모름을 구분할 수 없다
    @Override
    public Optional<Boolean> isDirectory(String windowsPath) {
        try {
            return Optional.of(Files.readAttributes(Path.of(windowsPath), BasicFileAttributes.class)
                    .isDirectory());
        } catch (NoSuchFileException e) {
            return Optional.of(false);
        } catch (IOException | InvalidPathException | SecurityException e) {
            return Optional.empty();
        }
    }

    @Override
    public boolean isFile(String windowsPath) {
        try {
            return Files.isRegularFile(Path.of(windowsPath));
        } catch (InvalidPathException | SecurityException e) {
            return false;
        }
    }

    @Override
    public Optional<String> readText(String windowsPath) {
        try {
            return Optional.of(new String(Files.readAllBytes(Path.of(windowsPath)), StandardCharsets.UTF_8));
        } catch (NoSuchFileException e) {
            return Optional.of("");
        } catch (IOException | InvalidPathException | SecurityException e) {
            return Optional.empty();
        }
    }

    // 다이렉트 버퍼: 힙 버퍼로 읽으면 JDK 가 지우지 않는 임시 다이렉트 버퍼를 거친다
    @Override
    public boolean hasWholeEntry(String windowsPath, String entry) {
        try (FileChannel in = FileChannel.open(Path.of(windowsPath), StandardOpenOption.READ)) {
            return EntryScan.hasWholeEntry(in, entry, ByteBuffer.allocateDirect(ENTRY_BUFFER), MAX_ENTRY_BYTES);
        } catch (IOException | InvalidPathException | SecurityException e) {
            return false;
        }
    }

    @Override
    public boolean hasEntry(String windowsPath, String prefix) {
        try (FileChannel in = FileChannel.open(Path.of(windowsPath), StandardOpenOption.READ)) {
            return EntryScan.hasEntry(in, prefix, ByteBuffer.allocateDirect(ENTRY_BUFFER), MAX_ENTRY_BYTES);
        } catch (IOException | InvalidPathException | SecurityException e) {
            return false;
        }
    }
}
