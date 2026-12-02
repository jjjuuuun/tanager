package tanager.ui.chrome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.Spacing;

/** 확인 대화 상자(#302) — 화면 없이 내용 배치와 놓을 자리만 본다. "너무 치우쳤다" 는 의견: 버튼이 오른쪽 끝, 사이드바 가운데에 뜨던 문제. */
class ConfirmDialogTest {
    private static final String EXIT = "실행 중인 셸 2개를 모두 닫고 Tanager 를 끝낼까요?";
    private LookAndFeel previous;

    @BeforeEach
    void setUp() {
        onEdt(() -> {
            previous = UIManager.getLookAndFeel();
            UIManager.setLookAndFeel(new SoftDarkLaf());
            return null;
        });
    }

    @AfterEach
    void tearDown() {
        onEdt(() -> {
            UIManager.setLookAndFeel(previous);
            return null;
        });
    }

    @Test
    @DisplayName("대화 상자는 부모 창 가운데에 놓인다")
    void centeredOnOwner() {
        // given 1920×1080 화면의 (100, 50) 에 1200×800 앱 창
        Rectangle screen = new Rectangle(0, 0, 1920, 1080);
        Rectangle owner = new Rectangle(100, 50, 1200, 800);

        // when
        Point at = ConfirmDialog.centerOn(owner, new Dimension(400, 160), screen);

        // then 앱 창 가운데(700, 450) 가 대화 상자 가운데
        assertThat(at).isEqualTo(new Point(100 + (1200 - 400) / 2, 50 + (800 - 160) / 2));
    }

    @Test
    @DisplayName("부모 창이 화면 밖으로 걸쳐 있으면 대화 상자는 화면 안으로 들어온다")
    void keptOnScreen() {
        // given 왼쪽으로 반쯤 밀려난 창
        Rectangle screen = new Rectangle(0, 0, 1920, 1080);
        Rectangle owner = new Rectangle(-900, 0, 1000, 800);

        // when
        Point at = ConfirmDialog.centerOn(owner, new Dimension(400, 160), screen);

        // then
        assertThat(at.x).isZero();
        assertThat(at.y).isEqualTo((800 - 160) / 2);
    }

    @Test
    @DisplayName("창 안의 컴포넌트를 부모로 줘도 창이 없으면 비어 있다 — 사이드바 패널 자체를 기준으로 삼지 않는다")
    void ownerIsWindowNotComponent() {
        // when
        var owner = onEdt(() -> ConfirmDialog.windowOf(new JPanel()));

        // then
        assertThat(owner).isEmpty();
    }

    @Test
    @DisplayName("네 변 여백이 같고, 아이콘 + 문장 묶음과 버튼 묶음이 모두 가운데 정렬이다")
    void balancedLayout() {
        // when
        ConfirmDialog dialog = onEdt(() -> layOut(new ConfirmDialog(EXIT, ConfirmDialog.Kind.WARNING)));

        // then 여백
        Insets insets = dialog.content().getInsets();
        assertThat(insets.left).isEqualTo(insets.right).isEqualTo(insets.top).isEqualTo(insets.bottom);
        // 버튼 묶음 · 문장 묶음이 가운데
        assertThat(((FlowLayout) dialog.buttonRow().getLayout()).getAlignment()).isEqualTo(FlowLayout.CENTER);
        assertThat(((FlowLayout) dialog.messageRow().getLayout()).getAlignment())
                .isEqualTo(FlowLayout.CENTER);
        double middle = dialog.content().getWidth() / 2.0;
        assertThat(centerX(dialog.content(), dialog.okButton(), dialog.cancelButton()))
                .isCloseTo(middle, within(2.0));
        assertThat(centerX(dialog.content(), firstVisible(dialog.messageRow()), dialog.textLabel()))
                .isCloseTo(middle, within(2.0));
    }

    @Test
    @DisplayName("확인 · 취소 버튼은 폭이 같고 화면 언어의 글자(확인 · 취소)다")
    void sameSizeButtons() {
        // when
        ConfirmDialog dialog = onEdt(() -> layOut(new ConfirmDialog(EXIT, ConfirmDialog.Kind.WARNING)));

        // then
        assertThat(dialog.okButton().getWidth()).isEqualTo(dialog.cancelButton().getWidth());
        assertThat(dialog.okButton().getText()).isEqualTo("확인");
        assertThat(dialog.cancelButton().getText()).isEqualTo("취소");
    }

    @Test
    @DisplayName("고를 것이 셋이면 버튼 셋이 그 순서 · 같은 폭이고 첫 버튼이 기본이다(설정 창 닫기의 저장 · 버리기 · 취소, #310)")
    void threeChoices() {
        // when
        ConfirmDialog dialog =
                onEdt(() -> layOut(new ConfirmDialog(EXIT, ConfirmDialog.Kind.QUESTION, List.of("저장", "버리기", "취소"))));

        // then
        List<JButton> buttons = dialog.choiceButtons();
        assertThat(buttons).extracting(JButton::getText).containsExactly("저장", "버리기", "취소");
        assertThat(buttons)
                .extracting(JButton::getWidth)
                .containsOnly(buttons.getFirst().getWidth());
        assertThat(dialog.okButton()).isSameAs(buttons.getFirst());
        assertThat(dialog.cancelButton()).isSameAs(buttons.getLast());
    }

    @Test
    @DisplayName("알리는 상자는 줄마다 한 줄씩 보이고 버튼은 확인 하나다(정보 창, #319)")
    void informationLines() {
        // when
        ConfirmDialog dialog = onEdt(() -> layOut(ConfirmDialog.information(List.of("버전 1.1.1", "A & B"))));

        // then
        assertThat(dialog.textLabel().getText()).isEqualTo("<html>버전 1.1.1<br>A &amp; B</html>");
        assertThat(dialog.choiceButtons()).extracting(JButton::getText).containsExactly("확인");
        int pad = Spacing.DIALOG.px();
        assertThat(dialog.content().getInsets()).isEqualTo(new Insets(pad, pad, pad, pad));
    }

    @Test
    @DisplayName("긴 문장은 정해진 폭에서 줄을 바꿔 대화 상자가 옆으로 길어지지 않는다")
    void longSentenceWraps() {
        // given
        String longSentence = "실행 중인 셸 여러 개와 그 안의 작업을 모두 닫고 ".repeat(4) + "Tanager 를 끝낼까요?";

        // when
        ConfirmDialog dialog = onEdt(() -> layOut(new ConfirmDialog(longSentence, ConfirmDialog.Kind.WARNING)));

        // then
        assertThat(dialog.textLabel().getPreferredSize().width).isLessThanOrEqualTo(ConfirmDialog.TEXT_WIDTH + 8);
        assertThat(dialog.textLabel().getText()).startsWith("<html>");
    }

    @Test
    @DisplayName("긴 문장은 낱말 사이 공백에서만 줄을 바꾼다 — 한글 낱말 가운데서 끊지 않는다(keep-all, #306)")
    void longSentenceBreaksBetweenWords() {
        // given
        String longSentence = "실행 중인 셸 여러 개와 그 안의 작업을 모두 닫고 ".repeat(4) + "Tanager 를 끝낼까요?";

        // when
        String html = onEdt(() -> new ConfirmDialog(longSentence, ConfirmDialog.Kind.WARNING)
                .textLabel()
                .getText());

        // then 줄들을 공백으로 다시 이으면 원래 문장 — 줄이 낱말 사이에서만 나뉘었다
        String body = html.substring("<html>".length(), html.length() - "</html>".length());
        assertThat(body.split("<br>")).hasSizeGreaterThan(1);
        assertThat(String.join(" ", body.split("<br>"))).isEqualTo(longSentence.strip());
    }

    @Test
    @DisplayName("여백 · 간격은 공통 기준(Spacing)이다: 본문 네 변 · 버튼 줄 위 · 버튼 사이 · 아이콘 옆(#306)")
    void usesCommonSpacing() {
        // when
        ConfirmDialog dialog = onEdt(() -> layOut(new ConfirmDialog(EXIT, ConfirmDialog.Kind.WARNING)));

        // then
        int pad = Spacing.DIALOG.px();
        assertThat(dialog.content().getInsets()).isEqualTo(new Insets(pad, pad, pad, pad));
        assertThat(((BorderLayout) dialog.content().getLayout()).getVgap()).isEqualTo(Spacing.DIALOG_BUTTONS.px());
        assertThat(((FlowLayout) dialog.buttonRow().getLayout()).getHgap()).isEqualTo(Spacing.BUTTON_GAP.px());
        assertThat(dialog.okButton().getX() + dialog.okButton().getWidth() + Spacing.BUTTON_GAP.px())
                .isEqualTo(dialog.cancelButton().getX());
    }

    private static ConfirmDialog layOut(ConfirmDialog dialog) {
        JPanel content = dialog.content();
        content.setSize(content.getPreferredSize());
        layOutAll(content);
        return dialog;
    }

    private static void layOutAll(Component component) {
        if (component instanceof Container container) {
            container.doLayout();
            for (Component child : container.getComponents()) {
                layOutAll(child);
            }
        }
    }

    private static Component firstVisible(Container row) {
        for (Component child : row.getComponents()) {
            if (child.isVisible() && child.getWidth() > 0) {
                return child;
            }
        }
        throw new AssertionError("보이는 것이 없다");
    }

    // first 의 왼쪽 끝 ~ last 의 오른쪽 끝의 가운데(content 좌표)
    private static double centerX(JPanel content, Component first, Component last) {
        Rectangle left = SwingUtilities.convertRectangle(first.getParent(), first.getBounds(), content);
        Rectangle right = SwingUtilities.convertRectangle(last.getParent(), last.getBounds(), content);
        return (left.x + right.x + right.width) / 2.0;
    }

    private static <T> T onEdt(Callable<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(action.call());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        }
        return result.get();
    }
}
