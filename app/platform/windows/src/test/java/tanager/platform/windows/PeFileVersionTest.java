package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** 실행 파일의 버전 정보를 실행하지 않고 읽기(#328). */
class PeFileVersionTest {
    private static final int PE_AT = 0x80;
    private static final int OPTIONAL_HEADER = 0xf0;
    private static final int RESOURCES_AT = 0x400;

    @TempDir
    Path dir;

    // .text 다음에 .rsrc 가 있고, 고정 버전 정보가 리소스 중간에 있는 최소 PE
    private Path executable(int versionHigh, int versionLow) throws IOException {
        ByteBuffer file = ByteBuffer.allocate(RESOURCES_AT + 0x200).order(ByteOrder.LITTLE_ENDIAN);
        file.putShort(0, (short) 0x5a4d).putInt(0x3c, PE_AT);
        file.putInt(PE_AT, 0x00004550).putShort(PE_AT + 6, (short) 2).putShort(PE_AT + 20, (short) OPTIONAL_HEADER);
        int sections = PE_AT + 24 + OPTIONAL_HEADER;
        file.put(sections, ".text".getBytes(StandardCharsets.US_ASCII));
        file.put(sections + 40, ".rsrc".getBytes(StandardCharsets.US_ASCII));
        file.putInt(sections + 40 + 16, 0x200).putInt(sections + 40 + 20, RESOURCES_AT);
        int info = RESOURCES_AT + 0x68;
        file.putInt(info, 0xfeef04bd).putInt(info + 4, 0x00010000);
        file.putInt(info + 8, versionHigh).putInt(info + 12, versionLow);
        return Files.write(dir.resolve("tool.exe"), file.array());
    }

    @Test
    @DisplayName("고정 버전 정보의 네 자리를 읽는다")
    void readsFixedVersion() throws IOException {
        Path file = executable((2 << 16) | 47, (1 << 16) | 9818);

        assertThat(PeFileVersion.read(file.toString())).contains(new PeFileVersion(2, 47, 1, 9818));
    }

    @Test
    @DisplayName("버전을 적지 않은 파일(0.0.0.0)은 비어 있다")
    void zeroVersionIsAbsent() throws IOException {
        assertThat(PeFileVersion.read(executable(0, 0).toString())).isEmpty();
    }

    @Test
    @DisplayName("실행 파일이 아니거나 잘렸거나 없으면 비어 있고 던지지 않는다")
    void notAnExecutable() throws IOException {
        Path text = Files.writeString(dir.resolve("a.txt"), "hello");
        Path truncated = Files.write(
                dir.resolve("b.exe"), java.util.Arrays.copyOf(Files.readAllBytes(executable(1, 1)), PE_AT + 10));

        assertThat(PeFileVersion.read(text.toString())).isEmpty();
        assertThat(PeFileVersion.read(truncated.toString())).isEmpty();
        assertThat(PeFileVersion.read(dir.resolve("gone.exe").toString())).isEmpty();
        assertThat(PeFileVersion.read(dir.toString())).isEmpty();
        assertThat(PeFileVersion.read("a\u0000b")).isEmpty();
    }

    @Test
    @Tag("windows")
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("실제 cmd.exe · powershell.exe 의 버전은 Windows 10 계열(10.0)이다")
    void realExecutables() {
        for (String file : new String[] {
            "C:\\Windows\\System32\\cmd.exe", "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe"
        }) {
            assertThat(PeFileVersion.read(file)).as(file).hasValueSatisfying(version -> {
                assertThat(version.major()).isEqualTo(10);
                assertThat(version.build()).isGreaterThan(10_000);
            });
        }
    }
}
