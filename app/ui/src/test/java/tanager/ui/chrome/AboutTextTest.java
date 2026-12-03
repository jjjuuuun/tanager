package tanager.ui.chrome;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.platform.OsInfo;
import tanager.ui.i18n.Messages;

/** 정보 창의 글(#319): 버전과 OS 만. */
class AboutTextTest {
    private static final Messages KO = Messages.of(Locale.KOREAN);
    private static final OsInfo OS = new OsInfo("Windows 11 Pro", Optional.of("23H2"), "x64");

    @Test
    @DisplayName("버전 줄과 OS 줄만 보인다")
    void versionAndOs() {
        // when / then
        assertThat(AboutText.lines(KO, Optional.of("1.1.1"), OS))
                .containsExactly("버전 1.1.1", "Windows 11 Pro 23H2 · x64");
        assertThat(AboutText.lines(Messages.of(Locale.ENGLISH), Optional.of("1.1.1"), OS))
                .containsExactly("Version 1.1.1", "Windows 11 Pro 23H2 · x64");
    }

    @Test
    @DisplayName("버전을 모르는 실행(IDE · 테스트)은 OS 줄만 보인다 — 개발 빌드라는 말이 없다")
    void withoutVersion() {
        // when / then
        assertThat(AboutText.lines(KO, Optional.empty(), OS)).containsExactly("Windows 11 Pro 23H2 · x64");
    }

    @Test
    @DisplayName("OS 버전(23H2)을 모르면 이름과 아키텍처만 보인다")
    void withoutRelease() {
        // given
        OsInfo noRelease = new OsInfo("Windows 11", Optional.empty(), "arm64");

        // when / then
        assertThat(AboutText.lines(KO, Optional.empty(), noRelease)).containsExactly("Windows 11 · arm64");
    }
}
