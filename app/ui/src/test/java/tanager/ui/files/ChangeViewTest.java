package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.FileChange;
import tanager.domain.toolkit.FileText.Format;
import tanager.domain.toolkit.LineDiff;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ChangeTint;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.ThemeColors;

/** 바뀐 내용 보기(#374): 이전 · 지금을 나란히, 바뀐 줄을 강조. 글자는 테스트 JVM 의 한국어다. */
class ChangeViewTest {
    private LookAndFeel previous;

    @BeforeEach
    void theme() throws UnsupportedLookAndFeelException {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
    }

    @AfterEach
    void restore() throws UnsupportedLookAndFeelException {
        UIManager.setLookAndFeel(previous);
    }

    private static FileChange between(String before, String after) {
        return FileChange.between(
                Optional.of(before.getBytes(StandardCharsets.UTF_8)),
                Optional.of(after.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("읽는 동안은 읽는 중이고, 비교하면 나란히 보기 줄과 +N −M · 비교 기준을 보인다")
    void comparedSideBySide() {
        // given
        ChangeView view = new ChangeView("/home/user/work/a.txt");
        assertThat(view.message()).isEqualTo(Msg.TOOLKIT_LOADING.text());

        // when
        view.show(between("a\nb\nc\n", "a\nB\nc\nd\n"));

        // then
        assertThat(view.message()).isEmpty();
        assertThat(view.rows())
                .extracting(LineDiff.Row::kind)
                .containsExactly(LineDiff.Kind.SAME, LineDiff.Kind.CHANGED, LineDiff.Kind.SAME, LineDiff.Kind.ADDED);
        assertThat(view.summary()).startsWith("+2 −1").contains("처음 고치기 전");
        assertThat(view.cell(1, 1)).isEqualTo("b");
        assertThat(view.cell(1, 3)).isEqualTo("B");
        assertThat(view.cell(3, 0)).isEmpty();
        assertThat(view.firstChange()).contains(1);
    }

    @Test
    @DisplayName("이진 파일은 내용 대신 이진 파일이라고만 보인다")
    void binary() {
        // given
        ChangeView view = new ChangeView("/home/user/work/a.bin");

        // when
        view.show(new FileChange.Binary());

        // then
        assertThat(view.message()).isEqualTo("이진 파일");
        assertThat(view.rows()).isEmpty();
    }

    @Test
    @DisplayName("스냅샷이 없으면 비교할 이전 내용이 없다고, 크면 너무 커서 비교하지 않는다고 보인다")
    void noSnapshotAndLarge() {
        // given
        ChangeView view = new ChangeView("/home/user/work/a.txt");

        // when / then
        view.show(new FileChange.NoSnapshot());
        assertThat(view.message()).isEqualTo("비교할 이전 내용 없음");

        view.show(new FileChange.TooLarge());
        assertThat(view.message()).startsWith("너무 커서");
    }

    @Test
    @DisplayName("새로 만든 파일 · 지금 없는 파일 · 줄바꿈만 바뀐 파일은 그렇다고 밝힌다")
    void notes() {
        // given
        ChangeView created = new ChangeView("a");
        ChangeView gone = new ChangeView("b");
        ChangeView endings = new ChangeView("c");

        // when
        created.show(FileChange.between(Optional.empty(), Optional.of("x\n".getBytes(StandardCharsets.UTF_8))));
        gone.show(FileChange.between(Optional.of("x\n".getBytes(StandardCharsets.UTF_8)), Optional.empty()));
        endings.show(between("a\r\nb\r\n", "a\nb\n"));

        // then
        assertThat(created.summary()).contains("새로 만든");
        assertThat(gone.summary()).contains("지금 없음");
        assertThat(endings.summary()).contains("CRLF → LF");
        assertThat(endings.message()).isEqualTo("바뀐 줄 없음");
    }

    @Test
    @DisplayName("줄 비교에 들지 않는 차이도 머리에 알린다 — 섞인 줄바꿈 · BOM · 마지막 줄바꿈. 새로 만든 파일에는 없다")
    void formatNotes() {
        // given
        ChangeView mixed = new ChangeView("a");
        ChangeView bom = new ChangeView("b");
        ChangeView newline = new ChangeView("c");
        ChangeView created = new ChangeView("d");

        // when
        mixed.show(between("a\r\nb\r\n", "a\r\nb\n"));
        bom.show(between("\uFEFFa\n", "a\n"));
        newline.show(between("a\nb\n", "a\nb"));
        created.show(FileChange.between(Optional.empty(), Optional.of("\uFEFFx".getBytes(StandardCharsets.UTF_8))));

        // then
        assertThat(mixed.summary()).contains("줄바꿈 CRLF → 섞임");
        assertThat(bom.summary()).contains("인코딩 UTF-8 (BOM) → UTF-8");
        assertThat(bom.message()).isEqualTo("바뀐 줄 없음");
        assertThat(newline.summary()).contains("마지막 줄바꿈 없어짐");
        assertThat(created.summary()).doesNotContain("인코딩").doesNotContain("마지막 줄바꿈");
    }

    @Test
    @DisplayName("파일 글자가 <html> 로 시작해도 글자 그대로 그린다 — 탭은 칸으로 펼친다")
    void plainText() {
        // given
        ChangeView view = new ChangeView("a.html");

        // when
        view.show(between("<html><b>x</b>\n", "<html><b>y</b>\n\tz\n"));

        // then
        assertThat(view.cell(0, 3)).isEqualTo("<html><b>y</b>");
        assertThat(view.rendersHtml()).isFalse();
        assertThat(view.cell(1, 3)).isEqualTo("    z");
    }

    @Test
    @DisplayName("줄 툴팁도 HTML 로 그리지 않는다 — <html> 로 시작하는 줄이 원격 이미지를 부르지 않게")
    void tooltipIsPlainText() {
        // given
        ChangeView view = new ChangeView("a.html");

        // when
        view.show(between("<html><img src=x>\n", "y\n"));

        // then
        assertThat(view.tooltipRendersHtml()).isFalse();
    }

    @Test
    @DisplayName("뺀 쪽은 왼쪽 칸이, 더한 쪽은 오른쪽 칸이 강조 바탕이고 같은 줄은 터미널 바탕이다")
    void highlightsChangedSides() {
        // given
        ChangeView view = new ChangeView("a.txt");

        // when
        view.show(between("a\nb\n", "a\nB\n"));

        // then
        Color term = ThemeColors.get(ColorToken.TERM);
        assertThat(view.background(0, 1)).isEqualTo(term);
        assertThat(view.background(0, 3)).isEqualTo(term);
        assertThat(view.background(1, 0)).isEqualTo(ChangeTint.REMOVED.line());
        assertThat(view.background(1, 1)).isEqualTo(ChangeTint.REMOVED.line());
        assertThat(view.background(1, 2)).isEqualTo(ChangeTint.ADDED.line());
        assertThat(view.background(1, 3)).isEqualTo(ChangeTint.ADDED.line());
        // 번호는 같은 줄에서 흐리게, 강조 바탕 위에서는 본문 글자색 — 흐린 글자는 강조 바탕 위 대비가 4.5 에 못 미친다
        assertThat(view.foreground(0, 0)).isEqualTo(ThemeColors.get(ColorToken.MUTED));
        assertThat(view.foreground(1, 0)).isEqualTo(ThemeColors.get(ColorToken.TEXT));
        assertThat(view.foreground(1, 2)).isEqualTo(ThemeColors.get(ColorToken.TEXT));
    }

    @Test
    @DisplayName("근사 비교면 수 앞에 ≈ 를 붙인다")
    void approximateSummary() {
        // given
        ChangeView view = new ChangeView("a.txt");
        LineDiff diff = new LineDiff(List.of(new LineDiff.Line.Removed(1, "a"), new LineDiff.Line.Added(1, "b")), true);

        // when
        view.show(new FileChange.Compared(diff, false, false, Format.EMPTY, Format.EMPTY));

        // then
        assertThat(view.summary()).startsWith("≈+1 −1 · ");
    }

    @Test
    @DisplayName("아주 긴 줄은 칸 · 툴팁에서 2,000자로 잘리고 … 가 붙는다")
    void longLinesAreClipped() {
        // given
        ChangeView view = new ChangeView("a.min.js");
        String longLine = "x".repeat(5000);

        // when
        view.show(between("a\n", longLine + "\n"));

        // then
        String expected = "x".repeat(ChangeView.MAX_CHARS) + "\u2026";
        assertThat(view.cell(0, 3)).isEqualTo(expected);
        assertThat(view.tooltip(0, 3)).isEqualTo(expected);
        assertThat(view.cell(0, 1)).isEqualTo("a");
    }
}
