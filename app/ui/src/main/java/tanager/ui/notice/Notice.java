package tanager.ui.notice;

import java.util.Objects;
import java.util.Optional;

/**
 * 알림 아이콘에 보낼 알림 하나(#391, 순수 값).
 *
 * @param path 문장 속 경로를 아는 쪽이 넘긴다(가운데 줄임 · 복사). 비면 문장에서 찾는다
 * @param repeat 같은 문장이 다시 올 때 다시 알릴지
 */
public record Notice(NoticeLevel level, String text, Optional<String> path, Repeat repeat) {
    /** 같은 문장이 다시 올 때. */
    public enum Repeat {
        /** 사용자 동작의 결과 — 같은 문장이어도 늘 새 알림이다(두 번째 실패도 보여야 한다). */
        ALERT,
        /**
         * 자동으로 반복되는 알림(창마다 설정을 다시 읽음 · 저장소 이벤트) — 안 읽은 같은 문장이 있으면 무시하고, 읽은 뒤 다시 오면 시각만 새로 해 읽은
         * 채 둔다.
         */
        QUIET
    }

    public Notice {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(repeat, "repeat");
    }

    /** 사용자가 살펴야 할 일 — 사용자 동작의 결과로 본다. */
    public static Notice warning(String text) {
        return new Notice(NoticeLevel.WARNING, text, Optional.empty(), Repeat.ALERT);
    }

    /** 알아 두면 좋은 일 — 사용자 동작의 결과로 본다. */
    public static Notice info(String text) {
        return new Notice(NoticeLevel.INFO, text, Optional.empty(), Repeat.ALERT);
    }

    /** 문장 속 경로를 직접 준다. */
    public Notice at(String where) {
        return new Notice(level, text, Optional.of(where), repeat);
    }

    /** 자동으로 반복되는 알림으로 바꾼다. */
    public Notice quiet() {
        return new Notice(level, text, path, Repeat.QUIET);
    }
}
