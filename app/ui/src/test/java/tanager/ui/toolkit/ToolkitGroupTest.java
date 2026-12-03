package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tanager.domain.toolkit.ToolkitScope;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;

/** 도구함의 범위 그룹 두 개(#324, ADR-0006 개정 2026-12-02). */
class ToolkitGroupTest {

    @ParameterizedTest
    @CsvSource({"PROJECT,LOCAL", "LOCAL,LOCAL", "PARENT,LOCAL", "USER,GLOBAL", "MANAGED,GLOBAL"})
    @DisplayName("이 프로젝트 · 로컬 · 상위는 Local, 사용자 · 조직 배포는 Global 이다")
    void scopesMapToGroups(ToolkitScope scope, ToolkitGroup group) {
        // when / then
        assertThat(ToolkitGroup.of(scope)).isEqualTo(group);
    }

    @Test
    @DisplayName("Local 이 위, Global 이 아래다")
    void order() {
        // when / then
        assertThat(ToolkitGroup.values()).containsExactly(ToolkitGroup.LOCAL, ToolkitGroup.GLOBAL);
    }

    @Test
    @DisplayName("그룹 이름은 한국어 화면에서도 Local · Global 이고 뜻은 툴팁이 설명한다(사용자 결정 2026-12-02)")
    void sameNamesInBothLanguages() {
        for (Locale locale : new Locale[] {Locale.KOREAN, Locale.ENGLISH}) {
            // when
            Messages messages = Messages.of(locale);

            // then
            assertThat(messages.text(Msg.TOOLKIT_GROUP_LOCAL)).isEqualTo("Local");
            assertThat(messages.text(Msg.TOOLKIT_GROUP_GLOBAL)).isEqualTo("Global");
        }
        assertThat(Messages.of(Locale.KOREAN).text(Msg.TOOLKIT_GROUP_LOCAL_HINT))
                .contains("이 폴더");
        assertThat(Messages.of(Locale.KOREAN).text(Msg.TOOLKIT_GROUP_GLOBAL_HINT))
                .contains("모든 폴더");
    }
}
