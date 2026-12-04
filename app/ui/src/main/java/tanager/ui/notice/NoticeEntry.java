package tanager.ui.notice;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * 알림 하나(#391, 순수 값).
 *
 * @param id 목록 안에서 줄을 가리키는 번호(펼침 상태를 기억한다)
 * @param at 온 시각
 * @param path 문장 속 경로 — 카드에서 가운데를 줄이고 복사한다
 * @param unread 카드를 열어 보기 전인가
 */
record NoticeEntry(long id, Instant at, NoticeLevel level, String text, Optional<String> path, boolean unread) {
    NoticeEntry {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(path, "path");
    }

    NoticeEntry read() {
        return unread ? new NoticeEntry(id, at, level, text, path, false) : this;
    }
}
