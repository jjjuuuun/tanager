package tanager.ui.pane;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.StartNotice;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.Integration;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.ui.i18n.NoticeText;
import tanager.ui.notice.Notice;

/** 창 시작 알림 → 알림 아이콘 알림(#391): 창마다 설정을 다시 읽어 같은 경고가 또 오므로 자동 반복이고, 경로를 아는 알림은 경로를 넘긴다. */
class StartNoticesTest {
    @Test
    @DisplayName("없는 폴더 · 쓸 수 없는 시작 폴더 · 셸 통합 스크립트 자리는 경로를 구조화해 넘긴다 — 공백 든 경로도 통째로")
    void knownPathsAreStructured() {
        // given
        WorkspacePath missing = WorkspacePath.of(new ShellEnvironment.Windows(), "C:\\My Docs\\gone")
                .value()
                .orElseThrow();
        StartNotice gone = new StartNotice.MissingDirectory(missing);
        StartNotice invalid = new StartNotice.StartDirInvalid("D:\\Some Dir");
        StartNotice install = new StartNotice.IntegrationUnavailable(new Integration.Problem.InstallFailed(
                "C:\\Users\\me\\AppData\\Roaming\\Tanager\\x.ps1", Integration.FileProblem.ACCESS_DENIED, ""));

        // when
        List<Notice> notices = StartNotices.of(List.of(gone, invalid, install));

        // then
        assertThat(notices)
                .containsExactly(
                        Notice.warning(NoticeText.DEFAULT.of(gone))
                                .at("C:\\My Docs\\gone")
                                .quiet(),
                        Notice.warning(NoticeText.DEFAULT.of(invalid))
                                .at("D:\\Some Dir")
                                .quiet(),
                        Notice.warning(NoticeText.DEFAULT.of(install))
                                .at("C:\\Users\\me\\AppData\\Roaming\\Tanager\\x.ps1")
                                .quiet());
    }

    @Test
    @DisplayName("경로가 없는 시작 알림은 경로를 넘기지 않고 자동 반복 경고다")
    void othersAreQuietWarnings() {
        // given
        StartNotice unreadable = new StartNotice.ConfigUnreadable(new ConfigError.Corrupt("(1:2)"));

        // when · then
        assertThat(StartNotices.of(List.of(unreadable)))
                .containsExactly(
                        Notice.warning(NoticeText.DEFAULT.of(unreadable)).quiet());
    }
}
