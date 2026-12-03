package tanager.application.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 정보 창에 보일 OS 정보(#319). */
class OsInfoTest {

    @Test
    @DisplayName("of() 는 자바가 알려 준 이름을 쓰고 아키텍처를 사람이 아는 이름으로 바꾼다")
    void ofNormalizesArchitecture() {
        // when / then
        assertThat(OsInfo.of(new OperatingSystem("Windows 11", "10.0", "amd64")))
                .isEqualTo(new OsInfo("Windows 11", Optional.empty(), "x64"));
        assertThat(OsInfo.of(new OperatingSystem("Windows 11", "10.0", "aarch64"))
                        .arch())
                .isEqualTo("arm64");
        assertThat(OsInfo.of(new OperatingSystem("Linux", "6.6", "riscv64")).arch())
                .isEqualTo("riscv64");
    }

    @Test
    @DisplayName("이름 · 아키텍처가 비면 만들 수 없다")
    void rejectsBlank() {
        // when / then
        assertThatIllegalArgumentException().isThrownBy(() -> new OsInfo(" ", Optional.empty(), "x64"));
        assertThatIllegalArgumentException().isThrownBy(() -> new OsInfo("Windows 11", Optional.empty(), ""));
    }
}
