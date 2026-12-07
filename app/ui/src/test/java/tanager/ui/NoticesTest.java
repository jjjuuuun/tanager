package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.WorkHistory;

class NoticesTest {
    @Test
    @DisplayName("저장소 알림 이벤트는 알림 문장이 된다")
    void storeNoticeBecomesMessage() {
        // given
        AppEvent notice = new AppEvent.StoreNotice(new AppEvent.StoreProblem.Loaded(
                new tanager.application.port.out.HistoryLoadNotice.RecoveredFromBackup(java.util.Optional.empty())));

        // when / then
        assertThat(Notices.messageOf(notice)).contains("작업 기록 파일이 손상돼 백업으로 되살렸다 — 지난번 실행의 기록은 빠졌을 수 있다");
    }

    @Test
    @DisplayName("저장소 알림이 아닌 이벤트는 알림이 되지 않는다")
    void otherEventsAreNotStatusMessages() {
        // given
        AppEvent changed = new AppEvent.HistoryChanged(WorkHistory.empty(HistoryPolicy.DEFAULT));

        // when / then
        assertThat(Notices.messageOf(changed)).isEmpty();
    }

    @Test
    @DisplayName("설정을 다시 읽지 못한 알림은 알림 문장이 되고, 설정이 바뀐 이벤트는 보이지 않는다")
    void settingsNoticeBecomesStatusMessage() {
        // given
        AppEvent kept = new AppEvent.SettingsNotice(new AppEvent.SettingsProblem.KeptPrevious(
                new tanager.application.port.out.ConfigError.Corrupt("(1:2)")));
        AppEvent changed = new AppEvent.SettingsChanged(tanager.application.port.out.AppConfig.defaults());

        // when / then
        assertThat(Notices.messageOf(kept)).contains("바뀐 설정 파일을 읽지 못해 이전 설정을 그대로 쓴다 — 설정 파일의 형식이 틀렸다: (1:2)");
        assertThat(Notices.messageOf(changed)).isEmpty();
    }

    @Test
    @DisplayName("창 상태가 바뀐 이벤트는 알림이 되지 않는다")
    void windowChangedIsNotStatusMessage() {
        // given
        AppEvent changed = new AppEvent.WindowChanged(tanager.domain.workspace.WindowState.DEFAULT);

        // when / then
        assertThat(Notices.messageOf(changed)).isEmpty();
    }

    @Test
    @DisplayName("대화 가져오기 알림은 알림 문장이 되고, 대화 목록이 바뀐 이벤트는 보이지 않는다(#215)")
    void importNoticeBecomesStatusMessage() {
        // given
        var origin = new tanager.domain.history.ImportOrigin(
                tanager.domain.history.VisitSource.CLAUDE_CODE, new tanager.domain.history.ShellEnvironment.Windows());
        AppEvent notice = new AppEvent.ImportNotice(new AppEvent.ImportProblem.UnknownFormat(origin));
        AppEvent changed = new AppEvent.ConversationsChanged(java.util.Map.of());

        // when / then
        assertThat(Notices.messageOf(notice))
                .hasValueSatisfying(text -> assertThat(text).contains("Claude Code"));
        assertThat(Notices.messageOf(changed)).isEmpty();
    }

    @Test
    @DisplayName("창의 시작 명령을 건너뛴 알림은 알림 문장이 된다(#216)")
    void sessionNoticeBecomesStatusMessage() {
        // given
        AppEvent notice = new AppEvent.SessionNotice(
                new tanager.domain.shared.PaneId("p2"),
                new tanager.application.port.in.StartNotice.StartupCommandSkipped(
                        new tanager.domain.session.ShellLine("claude --continue"),
                        tanager.application.port.in.StartNotice.StartupCommandSkipped.Reason.TIMED_OUT));

        // when / then
        assertThat(Notices.messageOf(notice))
                .hasValueSatisfying(text -> assertThat(text).contains("claude --continue"));
    }

    @Test
    @DisplayName("저장 파일을 이전 형식에서 바꿔 읽은 알림은 자동 처리라 알림이 되지 않는다(#269)")
    void migrationIsNotStatusMessage() {
        // given
        AppEvent migrated = new AppEvent.StoreNotice(new AppEvent.StoreProblem.WorkspaceLoaded(
                new tanager.application.port.out.WorkspaceLoadNotice.Migrated(1, 2)));

        // when / then
        assertThat(Notices.messageOf(migrated)).isEmpty();
    }

    @Test
    @DisplayName("결과가 달라지는 작업 공간 알림(창 일부를 빼고 복원)은 알림이 된다(#269)")
    void droppedPanesAreStatusMessage() {
        // given
        AppEvent dropped = new AppEvent.StoreNotice(new AppEvent.StoreProblem.WorkspaceLoaded(
                new tanager.application.port.out.WorkspaceLoadNotice.PanesDropped(2)));

        // when / then
        assertThat(Notices.messageOf(dropped)).isPresent();
    }
}
