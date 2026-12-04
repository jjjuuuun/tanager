package tanager.ui.notice;

import java.util.Objects;
import java.util.Optional;

/**
 * 레일 알림 아이콘의 모양(#391, 순수 값).
 *
 * @param alert 안 읽은 알림이 있다 — 주의 색(warn)으로 그린다. 아니면 흐린 기본 색
 * @param badge 안 읽은 수 배지. 없으면 empty
 */
record NoticeLook(Glyph glyph, boolean alert, Optional<String> badge) {
    /** 아이콘 모양. */
    enum Glyph {
        /** 평소 · 정보 알림. */
        BELL,
        /** 안 읽은 주의 단계 알림이 있다. */
        WARNING
    }

    NoticeLook {
        Objects.requireNonNull(glyph, "glyph");
        Objects.requireNonNull(badge, "badge");
    }
}
