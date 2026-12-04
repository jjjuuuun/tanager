package tanager.ui.notice;

import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.Optional;

/** 짧은 확인 문구("복사됨")의 자리(#391, 순수). 알림 아이콘 오른쪽, 카드가 떠 있으면 카드에 가리지 않게 카드 오른쪽. 세로는 아이콘 가운데. */
final class Toast {
    /** 아이콘(또는 카드)과 문구 사이. */
    private static final int GAP = 4;

    private Toast() {}

    static Rectangle bounds(Rectangle icon, Optional<Rectangle> card, Dimension size, Dimension area) {
        int left = card.map(c -> c.x + c.width).orElse(icon.x + icon.width) + GAP;
        int x = Math.max(0, Math.min(left, area.width - size.width));
        int y = Math.max(0, Math.min(icon.y + (icon.height - size.height) / 2, area.height - size.height));
        return new Rectangle(x, y, size.width, size.height);
    }
}
