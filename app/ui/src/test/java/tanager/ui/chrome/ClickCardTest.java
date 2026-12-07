package tanager.ui.chrome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.ComponentEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JMenuBar;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JToolTip;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 사용률 카드의 여닫기와 자리(#326, #366). 창 없이 루트 페인에 얹어 이벤트를 보낸다. */
class ClickCardTest {
    private static final Dimension AREA = new Dimension(1200, 800);
    /** 예전 카드는 250ms 뒤 열리고 300ms 뒤 닫혔다. */
    private static final Duration HOVER = Duration.ofMillis(500);

    private final JRootPane root = new JRootPane();
    private final Icon icon = new Icon();
    private final Terminal terminal = new Terminal();
    private final JPanel card = new JPanel(null);
    private final JButton inCard = new JButton();
    private int rendered;
    private final ClickCard popup = new ClickCard(icon, card, () -> rendered++);

    ClickCardTest() {
        card.setPreferredSize(new Dimension(400, 120));
        card.add(inCard);
        root.getContentPane().setLayout(null);
        root.getContentPane().add(icon);
        root.getContentPane().add(terminal);
        icon.setBounds(4, 700, 40, 40);
        terminal.setBounds(48, 0, 1152, 800);
        resize(AREA);
    }

    @AfterEach
    void close() {
        popup.hide();
    }

    /** 화면에 있는 척하는 레일 아이콘. */
    private static final class Icon extends JButton {
        boolean showing = true;

        @Override
        public boolean isShowing() {
            return showing;
        }
    }

    /** 화면에 있는 척하며 받은 클릭 · 키를 적는 터미널. */
    private static final class Terminal extends JPanel {
        final List<Integer> clicks = new ArrayList<>();
        final List<Integer> keys = new ArrayList<>();

        Terminal() {
            setFocusable(true);
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (!e.isConsumed()) {
                        clicks.add(e.getButton());
                    }
                }
            });
            addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    if (!e.isConsumed()) {
                        keys.add(e.getKeyCode());
                    }
                }
            });
        }

        @Override
        public boolean isShowing() {
            return true;
        }

        @Override
        public boolean isDisplayable() {
            return true;
        }
    }

    private void resize(Dimension size) {
        root.setSize(size);
        root.getLayeredPane().setSize(size);
        root.getContentPane().setSize(size);
    }

    private static void mouse(Component target, int id, int button) {
        target.dispatchEvent(new MouseEvent(target, id, System.currentTimeMillis(), 0, 2, 2, 1, false, button));
    }

    private static void press(Component target) {
        mouse(target, MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1);
    }

    private static void click(Component target) {
        press(target);
        mouse(target, MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON1);
    }

    @Test
    @DisplayName("아이콘에 마우스를 올리고 기다려도 열리지 않고, 누르면 내용을 새로 쓰고 열린다")
    void opensOnClickOnly() {
        // when · then
        mouse(icon, MouseEvent.MOUSE_ENTERED, MouseEvent.NOBUTTON);
        await().during(HOVER).atMost(HOVER.multipliedBy(4)).until(() -> !popup.shown());

        // when · then
        click(icon);
        assertThat(popup.shown()).isTrue();
        assertThat(rendered).isEqualTo(1);
    }

    @Test
    @DisplayName("마우스가 아이콘과 카드를 벗어나도 열린 채다")
    void staysWhenMouseLeaves() {
        // given
        click(icon);

        // when
        mouse(icon, MouseEvent.MOUSE_EXITED, MouseEvent.NOBUTTON);
        mouse(card, MouseEvent.MOUSE_EXITED, MouseEvent.NOBUTTON);
        mouse(terminal, MouseEvent.MOUSE_ENTERED, MouseEvent.NOBUTTON);

        // then
        await().during(HOVER).atMost(HOVER.multipliedBy(4)).until(popup::shown);
    }

    @Test
    @DisplayName("카드 안(빈 곳 · 단추)을 누르면 열린 채다")
    void staysWhenPressedInside() {
        // given
        click(icon);

        // when
        click(card);
        click(inCard);

        // then
        assertThat(popup.shown()).isTrue();
    }

    @Test
    @DisplayName("카드 밖을 누르면 닫히고, 누른 곳도 그 클릭을 받는다 — 오른쪽 단추도 같다")
    void closesAndPassesOutsidePress() {
        for (int button : new int[] {MouseEvent.BUTTON1, MouseEvent.BUTTON3}) {
            // given
            click(icon);

            // when
            mouse(terminal, MouseEvent.MOUSE_PRESSED, button);

            // then
            assertThat(popup.shown()).isFalse();
        }
        assertThat(terminal.clicks).containsExactly(MouseEvent.BUTTON1, MouseEvent.BUTTON3);
    }

    @Test
    @DisplayName("다른 창(대화 상자)을 누르는 것도 카드 밖이다")
    void otherWindowIsOutside() {
        // given
        click(icon);
        JRootPane dialog = new JRootPane();
        JPanel content = new JPanel();
        dialog.getContentPane().add(content);

        // when
        press(content);

        // then
        assertThat(popup.shown()).isFalse();
    }

    @Test
    @DisplayName("카드 단추 · 아이콘의 툴팁(따로 뜬 창이어도)은 누르면 닫히지 않고, 다른 곳의 툴팁은 밖이다")
    void tooltipBelongsToItsComponent() {
        // given
        click(icon);

        // when · then
        press(tooltipWindow(inCard));
        assertThat(popup.shown()).isTrue();
        press(tooltipWindow(icon));
        assertThat(popup.shown()).isTrue();
        press(tooltipWindow(terminal));
        assertThat(popup.shown()).isFalse();
    }

    // 테마가 둥근 모서리를 위해 툴팁을 따로 된 창에 띄운다 — 이벤트는 그 창이 받는다
    private static JPanel tooltipWindow(JComponent of) {
        JToolTip tip = new JToolTip();
        tip.setComponent(of);
        JPanel border = new JPanel();
        border.add(tip);
        JPanel window = new JPanel();
        window.add(border);
        return window;
    }

    @Test
    @DisplayName("아이콘을 다시 누르면 닫힌다 — 누르는 순간 닫혔다가 떼면서 다시 열리지 않는다")
    void iconTogglesWithoutReopening() {
        // given
        click(icon);

        // when · then
        press(icon);
        assertThat(popup.shown()).isTrue();
        mouse(icon, MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON1);
        assertThat(popup.shown()).isFalse();
        assertThat(rendered).isEqualTo(1);

        // when · then 또 누르면 열린다
        click(icon);
        assertThat(popup.shown()).isTrue();
    }

    @Test
    @DisplayName("Esc 와 글자는 터미널이 그대로 받고 카드는 열린 채다")
    void keysStayWithTerminal() {
        // given
        click(icon);

        // when
        for (int key : new int[] {KeyEvent.VK_ESCAPE, KeyEvent.VK_A}) {
            terminal.dispatchEvent(new KeyEvent(
                    terminal, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, key, KeyEvent.CHAR_UNDEFINED));
        }

        // then
        assertThat(terminal.keys).containsExactly(KeyEvent.VK_ESCAPE, KeyEvent.VK_A);
        assertThat(popup.shown()).isTrue();
    }

    @Test
    @DisplayName("아이콘이 화면에서 사라지면 닫힌다")
    void closesWhenIconDisappears() throws Exception {
        // given
        click(icon);

        // when
        icon.showing = false;
        icon.dispatchEvent(new HierarchyEvent(
                icon, HierarchyEvent.HIERARCHY_CHANGED, icon, icon.getParent(), HierarchyEvent.SHOWING_CHANGED));
        flush();

        // then
        assertThat(popup.shown()).isFalse();
    }

    // AWT 는 창을 닫을 때 JLayeredPane 의 자식을 순서대로 돌며 알린다 — 그 안에서 카드를 빼면 뒤의 메뉴 막대 차례가 어긋난다
    @Test
    @DisplayName("카드를 연 채 창을 닫아도 예외가 없고, 카드가 닫히며 듣던 것을 모두 푼다")
    void windowDisposedWhileShown() throws Exception {
        // given
        List<Integer> before = listeners();
        JMenuBar menu = new JMenuBar();
        root.setJMenuBar(menu);
        List<Long> told = new ArrayList<>();
        menu.addHierarchyListener(e -> told.add(e.getChangeFlags()));
        JPanel window = new JPanel();
        window.add(root);
        told.clear();
        click(icon);

        // when
        icon.showing = false;
        window.remove(root);

        // then
        assertThat(told).hasSize(1);
        flush();
        assertThat(popup.shown()).isFalse();
        assertThat(listeners()).isEqualTo(before);
    }

    @Test
    @DisplayName("아이콘이 잠깐 사라졌다 바로 돌아오면(다시 배치) 열린 채다")
    void staysWhenIconReturns() throws Exception {
        // given
        click(icon);

        // when
        SwingUtilities.invokeAndWait(() -> {
            icon.showing = false;
            icon.dispatchEvent(new HierarchyEvent(
                    icon, HierarchyEvent.HIERARCHY_CHANGED, icon, icon.getParent(), HierarchyEvent.SHOWING_CHANGED));
            icon.showing = true;
        });
        flush();

        // then
        assertThat(popup.shown()).isTrue();
    }

    private static void flush() throws Exception {
        SwingUtilities.invokeAndWait(() -> {});
    }

    @Test
    @DisplayName("열려 있는 동안 아이콘 툴팁을 쉬어 카드를 가리지 않고, 닫으면 되돌린다")
    void iconTooltipRestsWhileShown() {
        // given
        icon.setToolTipText("이름");

        // when · then
        click(icon);
        assertThat(icon.getToolTipText()).isNull();
        press(terminal);
        assertThat(icon.getToolTipText()).isEqualTo("이름");
    }

    @Test
    @DisplayName("듣는 것은 카드가 떠 있을 때만 걸고 닫을 때 모두 푼다")
    void listensOnlyWhileShown() {
        // given
        List<Integer> before = listeners();

        // when · then
        click(icon);
        assertThat(listeners())
                .isEqualTo(before.stream().map(count -> count + 1).toList());
        press(terminal);
        assertThat(listeners()).isEqualTo(before);
        click(icon);
        popup.show();
        popup.hide();
        popup.hide();
        assertThat(listeners()).isEqualTo(before);
    }

    private List<Integer> listeners() {
        return List.of(
                Toolkit.getDefaultToolkit().getAWTEventListeners().length,
                icon.getHierarchyListeners().length,
                root.getLayeredPane().getComponentListeners().length);
    }

    @Test
    @DisplayName("열린 채 창 크기를 바꾸면 아이콘 옆으로 따라간다")
    void followsIconOnResize() {
        // given
        click(icon);
        assertThat(card.getBounds()).isEqualTo(new Rectangle(48, 620, 400, 120));

        // when
        resize(new Dimension(1200, 600));
        icon.setLocation(4, 500);
        root.getLayeredPane()
                .dispatchEvent(new ComponentEvent(root.getLayeredPane(), ComponentEvent.COMPONENT_RESIZED));

        // then
        assertThat(card.getBounds()).isEqualTo(new Rectangle(48, 420, 400, 120));
    }

    @Test
    @DisplayName("아이콘 오른쪽에 아래 끝을 맞춰 뜨고, 창이 좁거나 낮으면 창 안으로 들어온다")
    void besideIconInsideWindow() {
        // given
        Rectangle at = new Rectangle(4, 700, 40, 40);
        Dimension size = new Dimension(400, 120);

        // when · then
        assertThat(ClickCard.bounds(at, size, AREA)).isEqualTo(new Rectangle(48, 620, 400, 120));
        assertThat(ClickCard.bounds(at, size, new Dimension(300, 800)).x).isZero();
        assertThat(ClickCard.bounds(new Rectangle(4, 20, 40, 40), size, AREA).y).isZero();
    }
}
