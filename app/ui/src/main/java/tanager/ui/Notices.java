package tanager.ui;

import java.util.Optional;
import tanager.application.port.in.AppEvent;
import tanager.application.port.out.WorkspaceLoadNotice;
import tanager.ui.i18n.NoticeText;

/** 앱 이벤트 중 레일 알림 아이콘(#391)에 쌓을 것의 문장. 쌓기 · 같은 문장 거르기는 {@code tanager.ui.notice.NoticeBoard} 가 한다. */
final class Notices {
    private static final System.Logger LOG = System.getLogger(Notices.class.getName());

    private Notices() {}

    /**
     * 알림으로 보일 이벤트의 문장. 저장소 알림(불러오기 복구 · 읽기 전용 · 저장 실패) · 설정 다시 읽기 알림 · 대화 가져오기 알림 · 세션이 뜬 뒤의 알림(시작
     * 명령 건너뜀)만 보인다. 사용자가 할 일도 결과의 차이도 없는 자동 처리(이전 형식 변환)는 로그에만 남긴다(#269).
     */
    static Optional<String> messageOf(AppEvent event) {
        return switch (event) {
            case AppEvent.StoreNotice(AppEvent.StoreProblem.WorkspaceLoaded(WorkspaceLoadNotice.Migrated migrated)) -> {
                LOG.log(System.Logger.Level.INFO, migrated.describe());
                yield Optional.empty();
            }
            case AppEvent.StoreNotice(var problem) -> Optional.of(NoticeText.DEFAULT.of(problem));
            case AppEvent.SettingsNotice(var problem) -> Optional.of(NoticeText.DEFAULT.of(problem));
            case AppEvent.ImportNotice(var problem) -> Optional.of(NoticeText.DEFAULT.of(problem));
            case AppEvent.SessionNotice(var _, var notice) -> Optional.of(NoticeText.DEFAULT.of(notice));
            case AppEvent.ConversationsChanged conversations -> Optional.empty();
            case AppEvent.RunningConversationsChanged running -> Optional.empty();
            case AppEvent.RunningTasksChanged tasks -> Optional.empty();
            case AppEvent.PaneConversationsChanged panes -> Optional.empty();
            case AppEvent.AwaitingInputChanged awaiting -> Optional.empty();
            case AppEvent.SettingsChanged changed -> Optional.empty();
            case AppEvent.HistoryChanged changed -> Optional.empty();
            case AppEvent.MissingPathsChanged missing -> Optional.empty();
            case AppEvent.SessionCwdChanged moved -> Optional.empty();
            case AppEvent.SessionsChanged sessions -> Optional.empty();
            case AppEvent.EnvironmentsChanged environments -> Optional.empty();
            case AppEvent.LayoutChanged layout -> Optional.empty();
            case AppEvent.LastPaneClosed closed -> Optional.empty();
            case AppEvent.WindowChanged window -> Optional.empty();
        };
    }
}
