package tanager.ui.pane;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import tanager.application.port.in.StartNotice;
import tanager.application.port.out.Integration;
import tanager.ui.i18n.NoticeText;
import tanager.ui.notice.Notice;

/**
 * 창 시작 알림 → 알림 아이콘 알림(#391, 순수). 창마다 설정을 다시 읽어 같은 경고가 또 오므로 자동 반복({@link Notice#quiet()})이다. 경로를
 * 아는 알림(없는 폴더 · 쓸 수 없는 시작 폴더 · 셸 통합 스크립트 자리)은 경로를 넘긴다 — 문장에서 찾으면 공백 든 경로를 앞부분만 잡는다.
 */
final class StartNotices {
    private StartNotices() {}

    static List<Notice> of(List<StartNotice> notices) {
        List<Notice> out = new ArrayList<>();
        for (StartNotice notice : notices) {
            Notice shown = Notice.warning(NoticeText.DEFAULT.of(notice)).quiet();
            out.add(path(notice).map(shown::at).orElse(shown));
        }
        return List.copyOf(out);
    }

    private static Optional<String> path(StartNotice notice) {
        return switch (notice) {
            case StartNotice.MissingDirectory(var requested) -> Optional.of(requested.path());
            case StartNotice.StartDirInvalid(String raw) -> Optional.of(raw);
            case StartNotice.IntegrationUnavailable(Integration.Problem.InstallFailed(String path, var _, var _)) ->
                Optional.of(path);
            case StartNotice.IntegrationUnavailable _ -> Optional.empty();
            case StartNotice.ConfigUnreadable _ -> Optional.empty();
            case StartNotice.ConfigWarned _ -> Optional.empty();
            case StartNotice.DefaultNotSaved _ -> Optional.empty();
            case StartNotice.StartupCommandSkipped _ -> Optional.empty();
        };
    }
}
