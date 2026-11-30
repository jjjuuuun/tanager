package tanager.ui.chrome;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ShellChoices;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;

/**
 * 탭 줄 끝 ▾ 의 셸 목록(#273, ADR-0006 개정 공통 규칙 "+ ▾ 셸 고르기"). 원본은 #270 의 {@link ShellChoices}. 탐지 순서 그대로, 기본 셸에 "기본" 배지, 클릭 = 새 탭 · Alt+클릭 =
 * 포커스 창 오른쪽에 분할.
 */
class ShellChooserTest {
    private static final ShellProfile UBUNTU =
            profile("wsl:Ubuntu", "Ubuntu", ShellKind.BASH, new ShellEnvironment.Wsl("Ubuntu"));
    private static final ShellProfile PWSH = profile(
            "windows:powershell", "Windows PowerShell", ShellKind.WINDOWS_POWERSHELL, new ShellEnvironment.Windows());
    private static final ShellProfile CMD =
            profile("windows:cmd", "명령 프롬프트", ShellKind.CMD, new ShellEnvironment.Windows());

    private static ShellProfile profile(String id, String name, ShellKind kind, ShellEnvironment env) {
        return new ShellProfile(
                new ProfileId(id), name, kind, env, new LaunchTemplate("x.exe", List.of()), IntegrationMode.NONE);
    }

    @Test
    @DisplayName("목록은 탐지 순서 그대로이고 기본 셸 한 줄에만 '기본' 배지가 붙는다")
    void rowsKeepOrderAndMarkDefault() {
        // when
        List<ShellChooser.Row> rows =
                ShellChooser.rows(new ShellChoices(List.of(UBUNTU, PWSH, CMD), Optional.of(PWSH.id())));

        // then
        assertThat(rows).extracting(ShellChooser.Row::shell).containsExactly(UBUNTU, PWSH, CMD);
        assertThat(rows).extracting(ShellChooser.Row::isDefault).containsExactly(false, true, false);
    }

    @Test
    @DisplayName("기억한 기본 셸이 목록에 없으면 배지가 없다")
    void unknownDefaultHasNoBadge() {
        // when
        List<ShellChooser.Row> rows = ShellChooser.rows(new ShellChoices(List.of(UBUNTU, CMD), Optional.of(PWSH.id())));

        // then
        assertThat(rows).noneMatch(ShellChooser.Row::isDefault);
    }

    @Test
    @DisplayName("클릭은 새 탭, Alt 를 누른 클릭은 오른쪽에 분할")
    void altClickSplits() {
        assertThat(ShellChooser.target(false)).isEqualTo(ShellChooser.Target.NEW_TAB);
        assertThat(ShellChooser.target(true)).isEqualTo(ShellChooser.Target.SPLIT_RIGHT);
    }

    @Test
    @DisplayName("맨 아래 안내는 'Alt+클릭 = 오른쪽에 분할' 이다")
    void hint() {
        assertThat(ShellChooser.hint()).isEqualTo("Alt+클릭 = 오른쪽에 분할");
    }
}
