package tanager.ui.usage;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.UsageLinkState;
import tanager.application.port.out.UsageSetup;
import tanager.domain.history.ShellEnvironment;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.SoftDarkLaf;

/** 연결 방법 창의 내용(#326) — 조각을 보이고 복사만 한다. */
class UsageSetupPanelTest {
    private static final UsageSetup WINDOWS = new UsageSetup(
            new ShellEnvironment.Windows(),
            UsageSetup.Shell.POWERSHELL,
            "C:/Users/user/.claude/settings.json",
            "{settings}",
            "C:/Users/user/.claude/s.ps1",
            "script",
            "line",
            UsageLinkState.CONNECTED);
    private static final UsageSetup UBUNTU = new UsageSetup(
            new ShellEnvironment.Wsl("Ubuntu"),
            UsageSetup.Shell.BASH,
            "/home/user/.claude/settings.json",
            "{bash}",
            "/home/user/.claude/s.sh",
            "bash script",
            "bash line",
            UsageLinkState.INLINE_COMMAND);

    private LookAndFeel previous;

    @BeforeEach
    void installTheme() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
    }

    @AfterEach
    void restoreTheme() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    @Test
    @DisplayName("환경 · 셸마다 조각 셋(이미 쓸 때의 한 줄이 먼저, 없을 때의 스크립트 · 설정)을 보이고, 복사 단추는 그 글자를 그대로 복사한다")
    void copiesSnippets() {
        // given
        List<String> copied = new ArrayList<>();
        UsageSetupPanel panel = new UsageSetupPanel(List.of(WINDOWS, UBUNTU), copied::add);

        // then
        assertThat(panel.choices()).containsExactly("Windows · PowerShell", "WSL · Ubuntu · bash");

        // when
        panel.copyButtons().forEach(button -> button.doClick());
        panel.choose(1);
        panel.copyButtons().forEach(button -> button.doClick());

        // then
        assertThat(copied).containsExactly("line", "script", "{settings}", "bash line", "bash script", "{bash}");
    }

    @Test
    @DisplayName("이미 상태줄을 쓸 때가 먼저이고 settings.json 을 고치지 않는다고 밝힌다. 없을 때는 쓰던 상태줄이 사라진다고 알린다(#366)")
    void haveComesFirst() {
        // given
        UsageSetupPanel panel = new UsageSetupPanel(List.of(WINDOWS, UBUNTU), text -> {});

        for (int choice = 0; choice < 2; choice++) {
            // when
            panel.choose(choice);
            String shown = panel.shownText();

            // then
            assertThat(shown)
                    .containsSubsequence(
                            "둘 중 하나만 하면 된다",
                            "이미 상태줄을 쓸 때",
                            "settings.json 은 고치지 않는다",
                            "상태줄이 없을 때",
                            "다른 설정은 그대로 둔다",
                            "쓰던 상태줄이 사라진다",
                            "다음 답을 하면 사용률이 보인다");
        }
    }

    @Test
    @DisplayName("설정 조각은 파일 전체 모양이다 — 영어도 다른 설정을 두라고 하고 첫째 방법을 가리킨다")
    void settingsKeepOthersInEnglish() {
        assertThat(Messages.of(Locale.ENGLISH).text(Msg.USAGE_SETUP_SETTINGS, "settings.json"))
                .contains("keep your other settings")
                .contains("use the first way above");
    }

    @Test
    @DisplayName("읽는 환경이 없으면 조각 대신 안내만 보인다")
    void nothingToConnect() {
        // when
        UsageSetupPanel panel = new UsageSetupPanel(List.of(), text -> {});

        // then
        assertThat(panel.choices()).isEmpty();
        assertThat(panel.copyButtons()).isEmpty();
    }

    @Test
    @DisplayName("환경마다 맨 위에 연결 상태를 보인다 — 연결됨 / 연결 안 됨(이유)(#390)")
    void showsLinkState() {
        // given
        UsageSetupPanel panel = new UsageSetupPanel(List.of(WINDOWS, UBUNTU), text -> {});

        // then
        assertThat(panel.shownText()).contains("연결됨 — Claude Code 가 답할 때마다 사용률을 남긴다");

        // when
        panel.choose(1);

        // then
        assertThat(panel.shownText()).contains("연결 안 됨 — statusLine 의 command 가 스크립트 파일 하나를 부르는 모양이 아니다");
    }

    @Test
    @DisplayName("모든 연결 상태에 영어 · 한국어 문장이 있다")
    void everyStateHasText() {
        for (Locale locale : List.of(Locale.ENGLISH, Locale.KOREAN)) {
            for (UsageLinkState state : UsageLinkState.values()) {
                assertThat(UsageSetupPanel.linkText(Messages.of(locale), state))
                        .as(locale + " " + state)
                        .isNotBlank();
            }
        }
    }
}
