package tanager.ui.tabs;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 탭 줄의 순수 판정(#181, 제목 표시줄 시안 A): 탭 폭 96~200 · 안 여백 왼쪽 12 · 닫기 칸 20 · 오른쪽 6 · 탭 간격 2, 넘치면 ‹ › (24) 와 + (28,
 * 6 띄움). 글자 폭은 한 글자 10px(굵게 11px)로 잰다.
 */
class TabStripTest {
    private static final TextMeasure TEN = (text, strong) -> text.codePointCount(0, text.length()) * (strong ? 11 : 10);

    private static TabStrip.Label plain(String text) {
        return new TabStrip.Label(text, false);
    }

    // 글자 n 개(폭 10n)인 이름
    private static TabStrip.Label chars(int n) {
        return plain("x".repeat(n));
    }

    private static List<TabStrip.Label> labels(int count, int chars) {
        List<TabStrip.Label> labels = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            labels.add(chars(chars));
        }
        return labels;
    }

    @ParameterizedTest(name = "[{index}] 글자 {0}개 → 폭 {1}")
    @CsvSource({
        "1, 96", // 12 + 10 + 20 + 6 = 48 → 최소 96
        "5, 96", // 88 → 96
        "6, 98", // 12 + 60 + 26
        "10, 138", "16, 198", "17, 200", // 208 → 최대 200
        "40, 200"
    })
    @DisplayName("탭 폭은 글자에 맞추되 96 ~ 200 이다(안 여백 12 · 닫기 칸 20 · 오른쪽 6 포함)")
    void widthFitsText(int count, int expected) {
        // when
        TabStrip.Row row = TabStrip.layout(List.of(chars(count)), 1000, TEN);

        // then
        assertThat(row.slots().getFirst().width()).isEqualTo(expected);
    }

    @Test
    @DisplayName("200 을 넘는 이름은 글자 칸(162)에 들어가게 끝을 … 로 자르고 잘렸다고 표시한다")
    void longNameIsEllipsized() {
        // given: 글자 칸 = 200 − 12 − 20 − 6 = 162 → '…' 포함 16글자
        String name = "abcdefghijklmnopqrstuvwxyz";

        // when
        TabStrip.Slot slot =
                TabStrip.layout(List.of(plain(name)), 1000, TEN).slots().getFirst();

        // then
        assertThat(slot.shown()).isEqualTo("abcdefghijklmno…");
        assertThat(slot.truncated()).isTrue();
        assertThat(slot.width()).isEqualTo(200);
    }

    @Test
    @DisplayName("들어가는 이름은 그대로이고 잘리지 않았다")
    void shortNameIsKept() {
        // when
        TabStrip.Slot slot =
                TabStrip.layout(List.of(plain("bash · api")), 1000, TEN).slots().getFirst();

        // then
        assertThat(slot.shown()).isEqualTo("bash · api");
        assertThat(slot.truncated()).isFalse();
    }

    @Test
    @DisplayName("굵은 이름(사용자 이름)은 굵은 글자 폭으로 잰다")
    void strongNameMeasuredBold() {
        // when: 10글자 × 11 = 110 → 12 + 110 + 26 = 148
        TabStrip.Slot slot = TabStrip.layout(List.of(new TabStrip.Label("xxxxxxxxxx", true)), 1000, TEN)
                .slots()
                .getFirst();

        // then
        assertThat(slot.width()).isEqualTo(148);
    }

    @Test
    @DisplayName("탭은 왼쪽부터 간격 2 로 놓이고, + 는 마지막 탭 6 오른쪽 · ▾ 는 + 바로 오른쪽이며 넘치지 않으면 ‹ › 가 없다")
    void placesTabsAndPlus() {
        // when
        TabStrip.Row row = TabStrip.layout(List.of(chars(10), chars(1), chars(16)), 1000, TEN);

        // then
        assertThat(row.slots()).extracting(TabStrip.Slot::x).containsExactly(0, 140, 238);
        assertThat(row.contentWidth()).isEqualTo(238 + 198);
        assertThat(row.overflow()).isFalse();
        assertThat(row.viewportX()).isZero();
        assertThat(row.plusX()).isEqualTo(436 + 6);
        assertThat(row.shellsX()).isEqualTo(436 + 6 + 28);
        assertThat(row.preferredWidth()).isEqualTo(436 + 6 + 28 + 20);
    }

    @Test
    @DisplayName("탭 12개 · 폭 596: 넘쳐서 ‹ › 가 생기고 탭 폭은 줄지 않으며 + ▾ 는 폭 안 오른쪽 끝에 남는다")
    void twelveTabsOverflow() {
        // when
        TabStrip.Row row = TabStrip.layout(labels(12, 10), 596, TEN);

        // then
        assertThat(row.overflow()).isTrue();
        assertThat(row.slots()).allSatisfy(slot -> assertThat(slot.width()).isEqualTo(138));
        assertThat(row.viewportX()).isEqualTo(24);
        assertThat(row.rightArrowX()).isEqualTo(row.viewportX() + row.viewportWidth());
        assertThat(row.plusX()).isEqualTo(row.rightArrowX() + 24 + 6);
        assertThat(row.shellsX()).isEqualTo(row.plusX() + 28);
        assertThat(row.shellsX() + 20).isEqualTo(596);
    }

    @Test
    @DisplayName("탭과 + ▾ 가 폭에 딱 맞으면 넘치지 않고 1px 모자라면 넘친다")
    void fitsExactly() {
        // given: 138 × 5 + 2 × 4 = 698, + 6 + 28 + 20 = 752
        List<TabStrip.Label> five = labels(5, 10);

        // then
        assertThat(TabStrip.layout(five, 752, TEN).overflow()).isFalse();
        assertThat(TabStrip.layout(five, 751, TEN).overflow()).isTrue();
    }

    @Test
    @DisplayName("hit: 보이는 영역의 점이 든 탭. 탭 사이 간격 · 영역 밖 · 스크롤한 만큼 옮긴 좌표를 본다")
    void hitFindsTab() {
        // given: 138 폭 · 간격 2 → 탭 1 은 140 ~ 277
        TabStrip.Row row = TabStrip.layout(labels(12, 10), 596, TEN);
        int left = row.viewportX();

        // then
        assertThat(row.hit(left + 10, 0)).contains(0);
        assertThat(row.hit(left + 139, 0)).isEmpty();
        assertThat(row.hit(left + 140, 0)).contains(1);
        assertThat(row.hit(left + 10, 140)).contains(1);
        assertThat(row.hit(left - 1, 0)).isEmpty();
        assertThat(row.hit(row.rightArrowX(), 0)).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] x={0} → 자리 {1}")
    @CsvSource({
        "0, 0", "68, 0", // 탭 0 가운데(69) 앞
        "69, 1", // 가운데부터는 뒤
        "208, 1", // 탭 1 가운데(140 + 69 = 209) 앞
        "209, 2", "347, 2", // 탭 2 가운데(280 + 69 = 349) 앞 … 349 부터 3
        "349, 3", "1000, 3"
    })
    @DisplayName("dropIndex: 탭 가운데보다 앞이면 그 탭 앞, 가운데부터는 뒤에 끼운다")
    void dropIndexUsesCenters(int x, int expected) {
        // given
        TabStrip.Row row = TabStrip.layout(labels(3, 10), 1000, TEN);

        // then
        assertThat(row.dropIndex(x, 0)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "[{index}] {0} 번을 자리 {1} 에 → {2}")
    @CsvSource({"2, 0, 0", "0, 3, 2", "0, 1, 0", "1, 1, 1", "1, 2, 1", "1, 0, 0", "0, 2, 1"})
    @DisplayName("끼울 자리 → move 의 toIndex: 자기 뒤 자리면 하나 당긴다")
    void moveTargetFromInsertion(int from, int insertAt, int expected) {
        assertThat(TabStrip.moveTarget(from, insertAt)).isEqualTo(expected);
    }

    @Test
    @DisplayName("reveal: 활성 탭이 보이게 스크롤 — 오른쪽에 잘렸으면 끝을, 왼쪽에 잘렸으면 시작을 맞춘다")
    void revealKeepsTabVisible() {
        // given: 보이는 폭 596 − 24 − 24 − 6 − 28 − 20(▾) = 494
        TabStrip.Row row = TabStrip.layout(labels(12, 10), 596, TEN);

        // then: 탭 8 은 1120 ~ 1258
        assertThat(row.viewportWidth()).isEqualTo(494);
        assertThat(row.reveal(8, 0)).isEqualTo(1258 - 494);
        assertThat(row.reveal(0, 700)).isZero();
        assertThat(row.reveal(5, 700)).isEqualTo(700);
    }

    @Test
    @DisplayName("step: ‹ › · 휠 한 번에 탭 하나 — 다음 탭 시작으로 맞추고 양 끝을 넘지 않는다")
    void stepMovesOneTab() {
        // given: 내용 폭 12 × 138 + 11 × 2 = 1678, 최대 스크롤 1678 − 494 = 1184
        TabStrip.Row row = TabStrip.layout(labels(12, 10), 596, TEN);

        // then
        assertThat(row.step(0, 1)).isEqualTo(140);
        assertThat(row.step(100, 1)).isEqualTo(140);
        assertThat(row.step(140, -1)).isZero();
        assertThat(row.step(150, -1)).isEqualTo(140);
        assertThat(row.step(0, -1)).isZero();
        assertThat(row.step(1184, 1)).isEqualTo(1184);
        assertThat(row.clamp(5000)).isEqualTo(1184);
        assertThat(row.clamp(-3)).isZero();
    }

    @Test
    @DisplayName("넘치지 않으면 스크롤은 늘 0 이다")
    void noScrollWithoutOverflow() {
        // given
        TabStrip.Row row = TabStrip.layout(labels(2, 10), 1000, TEN);

        // then
        assertThat(row.clamp(50)).isZero();
        assertThat(row.step(0, 1)).isZero();
        assertThat(row.reveal(1, 0)).isZero();
    }

    @Test
    @DisplayName("닫기 칸: 탭 오른쪽 6 안쪽의 20px. 칸 밖은 닫기가 아니다")
    void closeBox() {
        // given: 탭 0 은 0 ~ 138 → 닫기 칸 112 ~ 132
        TabStrip.Row row = TabStrip.layout(labels(2, 10), 1000, TEN);

        // then
        assertThat(row.onClose(0, 111, 0)).isFalse();
        assertThat(row.onClose(0, 112, 0)).isTrue();
        assertThat(row.onClose(0, 131, 0)).isTrue();
        assertThat(row.onClose(0, 132, 0)).isFalse();
        assertThat(row.onClose(1, 112, 0)).isFalse();
    }

    @Test
    @DisplayName("이름 칸 폭은 탭 폭과 같고 최소 112 다")
    void editorWidth() {
        // given
        TabStrip.Row row = TabStrip.layout(List.of(chars(1), chars(16)), 1000, TEN);

        // then
        assertThat(row.editorWidth(0)).isEqualTo(112);
        assertThat(row.editorWidth(1)).isEqualTo(198);
    }

    @Test
    @DisplayName("탭이 없으면 + 만 있다")
    void empty() {
        // when
        TabStrip.Row row = TabStrip.layout(List.of(), 300, TEN);

        // then
        assertThat(row.slots()).isEmpty();
        assertThat(row.overflow()).isFalse();
        assertThat(row.hit(10, 0)).isEqualTo(Optional.empty());
        assertThat(row.dropIndex(10, 0)).isZero();
    }
}
