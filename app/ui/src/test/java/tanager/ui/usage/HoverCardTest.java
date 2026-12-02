package tanager.ui.usage;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Dimension;
import java.awt.Rectangle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 사용률 카드의 자리(#326). */
class HoverCardTest {
    private static final Dimension AREA = new Dimension(1200, 800);

    @Test
    @DisplayName("아이콘 오른쪽에 아래 끝을 맞춰 뜨고, 창이 좁거나 낮으면 창 안으로 들어온다")
    void besideIconInsideWindow() {
        // given
        Rectangle icon = new Rectangle(4, 700, 40, 40);
        Dimension card = new Dimension(400, 120);

        // when · then
        assertThat(HoverCard.bounds(icon, card, AREA)).isEqualTo(new Rectangle(48, 620, 400, 120));
        assertThat(HoverCard.bounds(icon, card, new Dimension(300, 800)).x).isZero();
        assertThat(HoverCard.bounds(new Rectangle(4, 20, 40, 40), card, AREA).y).isZero();
    }
}
