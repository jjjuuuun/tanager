package tanager.ui.usage;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.UsageSetup;
import tanager.domain.history.ShellEnvironment;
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
            "line");
    private static final UsageSetup UBUNTU = new UsageSetup(
            new ShellEnvironment.Wsl("Ubuntu"),
            UsageSetup.Shell.BASH,
            "/home/user/.claude/settings.json",
            "{bash}",
            "/home/user/.claude/s.sh",
            "bash script",
            "bash line");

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
    @DisplayName("환경 · 셸마다 조각 셋(스크립트 · 설정 · 한 줄)을 보이고, 복사 단추는 그 글자를 그대로 복사한다")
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
        assertThat(copied).containsExactly("script", "{settings}", "line", "bash script", "{bash}", "bash line");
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
}
