package tanager.ui.notice;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 짧은 확인 문구("복사됨")의 자리(#391): 알림 아이콘 옆, 카드가 떠 있으면 카드 옆. */
class ToastTest {
    private static final Dimension AREA = new Dimension(1200, 800);
    private static final Rectangle ICON = new Rectangle(4, 700, 40, 40);

    @Test
    @DisplayName("아이콘 오른쪽에 세로 가운데를 맞춘다")
    void rightOfIcon() {
        assertThat(Toast.bounds(ICON, Optional.empty(), new Dimension(60, 20), AREA))
                .isEqualTo(new Rectangle(48, 710, 60, 20));
    }

    @Test
    @DisplayName("카드가 떠 있으면 카드에 가리지 않게 카드 오른쪽에 둔다")
    void rightOfCard() {
        // given
        Rectangle card = new Rectangle(48, 500, 380, 240);

        // when · then
        assertThat(Toast.bounds(ICON, Optional.of(card), new Dimension(60, 20), AREA))
                .isEqualTo(new Rectangle(432, 710, 60, 20));
    }

    @Test
    @DisplayName("창 밖으로 나가지 않는다")
    void staysInside() {
        // given
        Rectangle card = new Rectangle(48, 500, 1150, 240);

        // when · then
        assertThat(Toast.bounds(ICON, Optional.of(card), new Dimension(60, 20), AREA))
                .isEqualTo(new Rectangle(1140, 710, 60, 20));
    }
}
