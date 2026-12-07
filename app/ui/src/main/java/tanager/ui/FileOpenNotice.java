package tanager.ui;

import java.util.Optional;
import tanager.ui.i18n.Msg;
import tanager.ui.notice.Notice;

/**
 * 산출물 · Claude 데이터 줄을 OS 로 연 결과 → 알림(#391, 순수). 파일 대신 담긴 폴더를 연 것은 정보, 열지 못한 것은 주의다. 경로를 아니 문장에서
 * 찾지 않고 넘긴다 — 공백 든 경로도 통째로 복사된다.
 */
final class FileOpenNotice {
    /** OS 로 연 결과. */
    enum Outcome {
        /** 파일을 그대로 열었다. */
        OPENED,
        /** 실행될 수 있는 파일이라 담긴 폴더를 열었다. */
        FOLDER_INSTEAD,
        /** 열지 못했다(이 OS 의 경로로 바꾸지 못했거나 OS 가 거부했다). */
        FAILED
    }

    private FileOpenNotice() {}

    /** 알릴 것. 그대로 열었으면 비어 있다. */
    static Optional<Notice> of(Outcome outcome, String shown) {
        return switch (outcome) {
            case OPENED -> Optional.empty();
            case FOLDER_INSTEAD ->
                Optional.of(Notice.info(Msg.FILES_FOLDER_INSTEAD.text(shown)).at(shown));
            case FAILED ->
                Optional.of(Notice.warning(Msg.FILES_OPEN_FAILED.text(shown)).at(shown));
        };
    }
}
