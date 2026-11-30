package tanager.ui.brand;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 로고 원본 SVG 의 경로 · 변환 글자를 Java2D 로 옮기는 작은 해석기(#114). */
class SvgPathTest {
    @Test
    @DisplayName("M · L · Z 로 닫힌 사각형을 만든다")
    void parse_lines_closedRectangle() {
        // when
        Rectangle2D bounds = SvgPath.parse("M10 20 L30 20 L30 50 L10 50 Z").getBounds2D();

        // then
        assertThat(bounds).isEqualTo(new Rectangle2D.Double(10, 20, 20, 30));
    }

    @Test
    @DisplayName("C 는 3차 곡선이고 끝점이 다음 점이 된다")
    void parse_cubic_endsAtLastPoint() {
        // when
        Point2D end = SvgPath.parse("M0 0 C10 0 20 10 20 20 L20 30").getCurrentPoint();

        // then
        assertThat(end).isEqualTo(new Point2D.Double(20, 30));
    }

    @Test
    @DisplayName("쉼표 · 소수 · 음수를 읽는다")
    void parse_numbers_commasDecimalsNegatives() {
        // when
        Rectangle2D bounds = SvgPath.parse("M-1.5,2 L.5 -3.25").getBounds2D();

        // then
        assertThat(bounds.getMinX()).isEqualTo(-1.5);
        assertThat(bounds.getMaxX()).isEqualTo(0.5);
        assertThat(bounds.getMinY()).isEqualTo(-3.25);
        assertThat(bounds.getMaxY()).isEqualTo(2);
    }

    @Test
    @DisplayName("상대 좌표 명령 · 모르는 명령 · 모자란 숫자는 거절한다")
    void parse_unsupported_rejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> SvgPath.parse("m0 0 l10 10"));
        assertThatIllegalArgumentException().isThrownBy(() -> SvgPath.parse("M0 0 Q10 10 20 20"));
        assertThatIllegalArgumentException().isThrownBy(() -> SvgPath.parse("M0 0 L10"));
        assertThatIllegalArgumentException().isThrownBy(() -> SvgPath.parse("L10 10"));
    }

    @Test
    @DisplayName("변환은 SVG 처럼 오른쪽부터 점에 적용한다")
    void transform_appliesRightToLeft() {
        // given — 23 을 옮긴 뒤 0.72 배
        AffineTransform t = SvgPath.transform("scale(0.72) translate(23 23)");

        // when
        Point2D p = t.transform(new Point2D.Double(0, 0), null);

        // then
        assertThat(p.getX()).isCloseTo(16.56, within(1e-9));
        assertThat(p.getY()).isCloseTo(16.56, within(1e-9));
    }

    @Test
    @DisplayName("rotate(a cx cy) 는 중심점을 그대로 두고 시계 방향(화면 기준)으로 돈다")
    void transform_rotateAroundCenter() {
        // given
        AffineTransform t = SvgPath.transform("translate(12 12) rotate(90 60 60)");

        // when
        Point2D center = t.transform(new Point2D.Double(60, 60), null);
        Point2D right = t.transform(new Point2D.Double(70, 60), null);

        // then — 오른쪽 점은 아래로 간다(y 가 아래로 커지는 화면)
        assertThat(center.getX()).isCloseTo(72, within(1e-9));
        assertThat(center.getY()).isCloseTo(72, within(1e-9));
        assertThat(right.getX()).isCloseTo(72, within(1e-9));
        assertThat(right.getY()).isCloseTo(82, within(1e-9));
    }

    @Test
    @DisplayName("빈 변환은 항등이고 모르는 변환은 거절한다")
    void transform_emptyIdentity_unknownRejected() {
        assertThat(SvgPath.transform("")).isEqualTo(new AffineTransform());
        assertThatIllegalArgumentException().isThrownBy(() -> SvgPath.transform("skewX(10)"));
        assertThatIllegalArgumentException().isThrownBy(() -> SvgPath.transform("rotate(1 2)"));
    }
}
