package tanager.ui.tabs;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.swing.JComponent;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.TabId;
import tanager.ui.motion.Motion;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.SoftLightLaf;
import tanager.ui.theme.ThemeColors;
import tanager.ui.theme.Themed;

/**
 * 제목 표시줄 탭 막대(#181, FR-LAY-07 · 12, 시안 A)의 마우스 동작. 헤드리스에서 합성 마우스 이벤트를 막대에 직접 보낸다. 움직임은 꺼서(즉시) 스크롤이 바로
 * 끝난다. 놓인 자리는 막대의 {@code row()} 로 구해 글꼴과 상관없이 판정한다.
 */
class TabBarTest {
    private static final TabId T1 = new TabId("t1");
    private static final TabId T2 = new TabId("t2");
    private static final TabId T3 = new TabId("t3");
    private static final PaneId P3 = new PaneId("p3");
    private static final Motion INSTANT = new Motion(Duration.ZERO, false);

    private final List<String> calls = new ArrayList<>();
    private LookAndFeel previous;

    @BeforeEach
    void installTheme() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
    }

    @AfterEach
    void restoreTheme() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    private final TabBar.Actions actions = new TabBar.Actions() {
        @Override
        public void select(TabId tab) {
            calls.add("select " + tab.value());
        }

        @Override
        public void close(TabId tab) {
            calls.add("close " + tab.value());
        }

        @Override
        public void rename(TabId tab, Optional<String> name) {
            calls.add("rename " + tab.value() + " " + name);
        }

        @Override
        public void move(TabId tab, int toIndex) {
            calls.add("move " + tab.value() + " " + toIndex);
        }

        @Override
        public void create() {
            calls.add("create");
        }

        @Override
        public void movePane(PaneId pane, TabId tab) {
            calls.add("movePane " + pane.value() + " " + tab.value());
        }

        @Override
        public void movePaneToNewTab(PaneId pane) {
            calls.add("movePaneToNewTab " + pane.value());
        }

        @Override
        public void editingEnded() {
            calls.add("editingEnded");
        }

        @Override
        public void chooseShell(JComponent invoker) {
            calls.add("chooseShell " + (invoker instanceof javax.swing.JButton));
        }
    };

    private static TabBar.Entry auto(TabId id, String shell, String folder) {
        return new TabBar.Entry(id, new TabTitle.Auto(shell, Optional.of(folder)));
    }

    private static List<TabBar.Entry> three() {
        return List.of(
                auto(T1, "bash", "api"),
                new TabBar.Entry(T2, new TabTitle.Named("작업 서버", new TabTitle.Auto("pwsh", Optional.of("infra")))),
                auto(T3, "cmd", "work"));
    }

    private TabBar bar(List<TabBar.Entry> tabs, int active, int width) {
        TabBar bar = new TabBar(actions, () -> INSTANT);
        bar.component().setSize(width, TabBar.HEIGHT);
        bar.show(tabs, active);
        bar.component().doLayout();
        return bar;
    }

    // 탭 index 의 가운데(막대 좌표)
    private static int centerOf(TabBar bar, int index) {
        TabStrip.Slot slot = bar.row().slots().get(index);
        return bar.row().viewportX() + slot.x() + slot.width() / 2 - bar.offset();
    }

    private static void send(JComponent target, int id, int x, int button, int clicks) {
        int mask = switch (button) {
            case MouseEvent.BUTTON2 -> InputEvent.BUTTON2_DOWN_MASK;
            default -> InputEvent.BUTTON1_DOWN_MASK;
        };
        int modifiers = id == MouseEvent.MOUSE_RELEASED || id == MouseEvent.MOUSE_CLICKED ? 0 : mask;
        int sent = id == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : button;
        target.dispatchEvent(
                new MouseEvent(target, id, System.currentTimeMillis(), modifiers, x, 20, clicks, false, sent));
    }

    private static void click(JComponent target, int x, int button, int clicks) {
        send(target, MouseEvent.MOUSE_PRESSED, x, button, clicks);
        send(target, MouseEvent.MOUSE_RELEASED, x, button, clicks);
        send(target, MouseEvent.MOUSE_CLICKED, x, button, clicks);
    }

    @Test
    @DisplayName("다른 탭을 누르면 select(그 탭), 이미 활성인 탭을 누르면 아무 일도 없다")
    void clickSelects() {
        // given
        TabBar bar = bar(three(), 0, 1000);

        // when
        click(bar.component(), centerOf(bar, 1), MouseEvent.BUTTON1, 1);
        click(bar.component(), centerOf(bar, 0), MouseEvent.BUTTON1, 1);

        // then
        assertThat(calls).containsExactly("select t2");
    }

    @Test
    @DisplayName("가운데 클릭은 close(그 탭) — 활성이 아니어도 된다")
    void middleClickCloses() {
        // given
        TabBar bar = bar(three(), 0, 1000);

        // when
        click(bar.component(), centerOf(bar, 2), MouseEvent.BUTTON2, 1);

        // then
        assertThat(calls).containsExactly("close t3");
    }

    @Test
    @DisplayName("닫기 칸(×)을 누르고 그 안에서 떼면 close 이고 탭을 고르지 않는다")
    void closeBoxCloses() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        TabStrip.Slot slot = bar.row().slots().get(1);
        int x = bar.row().viewportX() + slot.x() + slot.width() - 6 - 10;

        // when
        click(bar.component(), x, MouseEvent.BUTTON1, 1);

        // then
        assertThat(calls).containsExactly("close t2");
    }

    @Test
    @DisplayName("+ 를 누르면 create")
    void plusCreates() {
        // given
        TabBar bar = bar(three(), 0, 1000);

        // when
        bar.plusButton().doClick();

        // then
        assertThat(calls).containsExactly("create");
    }

    @Test
    @DisplayName("더블클릭하면 그 탭 자리에 이름 칸이 지금 이름 전부 선택된 채 뜨고, 'api' Enter 면 rename(t, api) 후 편집이 끝난다")
    void doubleClickRenames() {
        // given
        TabBar bar = bar(three(), 0, 1000);

        // when
        click(bar.component(), centerOf(bar, 1), MouseEvent.BUTTON1, 1);
        click(bar.component(), centerOf(bar, 1), MouseEvent.BUTTON1, 2);
        JTextField editor = bar.editor().orElseThrow();
        String started = editor.getText();
        String selected = editor.getSelectedText();
        editor.setText("api");
        editor.postActionEvent();

        // then
        assertThat(started).isEqualTo("작업 서버");
        assertThat(selected).isEqualTo("작업 서버");
        assertThat(calls).containsExactly("select t2", "rename t2 Optional[api]", "editingEnded");
        assertThat(bar.editor()).isEmpty();
    }

    @Test
    @DisplayName("이름 칸에서 Esc 면 이름을 바꾸지 않고 닫는다")
    void escapeCancelsRename() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        click(bar.component(), centerOf(bar, 0), MouseEvent.BUTTON1, 2);
        JTextField editor = bar.editor().orElseThrow();
        editor.setText("api");

        // when
        // 헤드리스에서는 키 이벤트가 포커스 주인에게 돌려져 칸에 닿지 않는다 — 칸의 Esc 바인딩을 그대로 부른다
        Object binding = editor.getInputMap().get(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0));
        editor.getActionMap()
                .get(binding)
                .actionPerformed(new ActionEvent(editor, ActionEvent.ACTION_PERFORMED, "esc"));

        // then
        assertThat(calls).containsExactly("editingEnded");
        assertThat(bar.editor()).isEmpty();
    }

    @Test
    @DisplayName("이름을 비우고 Enter 면 자동 이름으로 돌아간다(rename(t, 비어 있음))")
    void blankRestoresAutoName() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        click(bar.component(), centerOf(bar, 0), MouseEvent.BUTTON1, 2);
        JTextField editor = bar.editor().orElseThrow();

        // when
        editor.setText("   ");
        editor.postActionEvent();

        // then
        assertThat(calls).containsExactly("rename t1 Optional.empty", "editingEnded");
    }

    @Test
    @DisplayName("이름 칸은 탭 이름 최대 길이(40 코드 포인트)까지만 받는다")
    void editorLimitsLength() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        click(bar.component(), centerOf(bar, 0), MouseEvent.BUTTON1, 2);
        JTextField editor = bar.editor().orElseThrow();

        // when
        editor.setText("x".repeat(50));

        // then
        assertThat(editor.getText()).hasSize(40);
    }

    @Test
    @DisplayName("t3 을 t1 앞으로 4px 넘게 끌면 끼울 자리 0 을 보이고, 놓으면 move(t3, 0)")
    void dragReorders() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        int from = centerOf(bar, 2);

        // when
        send(bar.component(), MouseEvent.MOUSE_PRESSED, from, MouseEvent.BUTTON1, 1);
        send(bar.component(), MouseEvent.MOUSE_DRAGGED, from - 3, MouseEvent.BUTTON1, 0);
        Optional<Integer> belowThreshold = bar.insertMarker();
        send(bar.component(), MouseEvent.MOUSE_DRAGGED, 5, MouseEvent.BUTTON1, 0);
        Optional<Integer> marker = bar.insertMarker();
        send(bar.component(), MouseEvent.MOUSE_RELEASED, 5, MouseEvent.BUTTON1, 1);

        // then
        assertThat(belowThreshold).isEmpty();
        assertThat(marker).contains(0);
        assertThat(calls).containsExactly("select t3", "move t3 0");
        assertThat(bar.insertMarker()).isEmpty();
    }

    @Test
    @DisplayName("끄는 중 Esc(cancelDrag)면 아무 일도 없다 — 끄는 중이 아니면 Esc 를 가로채지 않는다")
    void escapeCancelsReorder() {
        // given
        TabBar bar = bar(three(), 2, 1000);
        int from = centerOf(bar, 2);
        send(bar.component(), MouseEvent.MOUSE_PRESSED, from, MouseEvent.BUTTON1, 1);
        send(bar.component(), MouseEvent.MOUSE_DRAGGED, 5, MouseEvent.BUTTON1, 0);

        // when
        boolean cancelled = bar.cancelDrag();
        send(bar.component(), MouseEvent.MOUSE_RELEASED, 5, MouseEvent.BUTTON1, 1);

        // then
        assertThat(cancelled).isTrue();
        assertThat(calls).isEmpty();
        assertThat(bar.insertMarker()).isEmpty();
        assertThat(bar.cancelDrag()).isFalse();
    }

    @Test
    @DisplayName("제자리에 놓으면 순서를 바꾸지 않는다")
    void dropInPlaceDoesNothing() {
        // given
        TabBar bar = bar(three(), 1, 1000);
        int from = centerOf(bar, 1);

        // when
        send(bar.component(), MouseEvent.MOUSE_PRESSED, from, MouseEvent.BUTTON1, 1);
        send(bar.component(), MouseEvent.MOUSE_DRAGGED, from + 10, MouseEvent.BUTTON1, 0);
        send(bar.component(), MouseEvent.MOUSE_RELEASED, from + 10, MouseEvent.BUTTON1, 1);

        // then
        assertThat(calls).isEmpty();
    }

    @Test
    @DisplayName("창 머리줄을 다른 탭 위로 끌면 그 탭을 강조하고, 놓으면 movePane(창, 그 탭)")
    void paneDropOnTab() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        Point overT2 = new Point(centerOf(bar, 1), 20);

        // when
        boolean accepted = bar.hoverPane(overT2, T1, true);
        Optional<Integer> target = bar.paneTarget();
        boolean dropped = bar.dropPane(P3, overT2, T1, true);

        // then
        assertThat(accepted).isTrue();
        assertThat(target).contains(1);
        assertThat(dropped).isTrue();
        assertThat(calls).containsExactly("movePane p3 t2");
        assertThat(bar.paneTarget()).isEmpty();
    }

    @Test
    @DisplayName("창이 이미 든 탭 위나 탭 줄 밖에서는 받지 않는다")
    void paneDropIgnoresOwnTabAndOutside() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        Point overT1 = new Point(centerOf(bar, 0), 20);
        Point below = new Point(centerOf(bar, 1), 60);

        // when
        boolean ownTab = bar.hoverPane(overT1, T1, true);
        boolean outside = bar.hoverPane(below, T1, true);
        boolean dropped = bar.dropPane(P3, overT1, T1, true);

        // then
        assertThat(ownTab).isFalse();
        assertThat(outside).isFalse();
        assertThat(dropped).isFalse();
        assertThat(bar.paneTarget()).isEmpty();
        assertThat(calls).isEmpty();
    }

    @Test
    @DisplayName("창 머리줄을 + 위에 놓으면 새 탭으로 옮긴다")
    void paneDropOnPlus() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        Point overPlus = new Point(bar.row().plusX() + 14, 20);

        // when
        boolean accepted = bar.hoverPane(overPlus, T1, true);
        boolean dropped = bar.dropPane(P3, overPlus, T1, true);

        // then
        assertThat(accepted).isTrue();
        assertThat(dropped).isTrue();
        assertThat(calls).containsExactly("movePaneToNewTab p3");
    }

    @Test
    @DisplayName("▾ 와 그 오른쪽 여백 끝까지도 새 탭으로 받고, 새 탭이 생길 자리를 강조한다(#332)")
    void paneDropOnTrailingSpace() {
        for (int x : List.of(shellsCenter(), 700, 999)) {
            // given
            calls.clear();
            TabBar bar = bar(three(), 0, 1000);
            Point at = new Point(x, 20);

            // when
            boolean accepted = bar.hoverPane(at, T1, true);
            Optional<Rectangle> marker = bar.newTabMarker();
            boolean dropped = bar.dropPane(P3, at, T1, true);

            // then
            assertThat(accepted).as("x=%d", x).isTrue();
            assertThat(marker.orElseThrow().x).isEqualTo(bar.row().plusX());
            assertThat(marker.orElseThrow().width).isEqualTo(TabStrip.MIN_WIDTH);
            assertThat(dropped).isTrue();
            assertThat(calls).containsExactly("movePaneToNewTab p3");
            assertThat(bar.newTabMarker()).isEmpty();
        }
    }

    private int shellsCenter() {
        return bar(three(), 0, 1000).row().shellsX() + TabStrip.SHELLS / 2;
    }

    @Test
    @DisplayName("새 탭 자리는 선택 색으로 칠한다 — ▾ 오른쪽 여백까지 보인다(#332)")
    void newTabMarkerIsPainted() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        int x = bar.row().plusX() + TabStrip.MIN_WIDTH - 12;
        int before = paint(bar, 1000).getRGB(x, 20) & 0xFFFFFF;

        // when
        bar.hoverPane(new Point(800, 20), T1, true);
        int after = paint(bar, 1000).getRGB(x, 20) & 0xFFFFFF;

        // then
        assertThat(after).isEqualTo(rgb(ThemeColors.get(ColorToken.SELECT))).isNotEqualTo(before);
    }

    @Test
    @DisplayName("탭과 탭 사이 · 마지막 탭과 + 사이에 놓으면 받지 않는다 — 새 탭도 삽입선도 없다(#332)")
    void paneDropBetweenTabsIsIgnored() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        TabStrip.Row row = bar.row();
        int gap = row.slots().getFirst().end();
        int beforePlus = row.slots().getLast().end() + 1;

        for (int x : List.of(gap, beforePlus)) {
            // when
            boolean accepted = bar.hoverPane(new Point(x, 20), T1, true);
            boolean dropped = bar.dropPane(P3, new Point(x, 20), T1, true);

            // then
            assertThat(accepted).isFalse();
            assertThat(dropped).isFalse();
            assertThat(bar.insertMarker()).isEmpty();
        }
        assertThat(calls).isEmpty();
    }

    @Test
    @DisplayName("창이 하나뿐인 탭이면 + · 여백은 받지 않고 강조도 없다. 다른 탭으로는 그대로 옮긴다(#332)")
    void solePaneStaysButMovesToOtherTab() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        Point space = new Point(900, 20);
        Point overT2 = new Point(centerOf(bar, 1), 20);

        // when
        boolean accepted = bar.hoverPane(space, T1, false);
        boolean dropped = bar.dropPane(P3, space, T1, false);
        boolean toTab = bar.dropPane(P3, overT2, T1, false);

        // then
        assertThat(accepted).isFalse();
        assertThat(dropped).isFalse();
        assertThat(toTab).isTrue();
        assertThat(calls).containsExactly("movePane p3 t2");
    }

    @Test
    @DisplayName("탭이 넘쳐 여백이 없으면 + · ▾ 자리가 새 탭으로 받는다(#332)")
    void overflowKeepsPlusAsTarget() {
        // given
        List<TabBar.Entry> tabs = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            tabs.add(auto(new TabId("t" + i), "bash", "프로젝트-" + i));
        }
        TabBar bar = bar(tabs, 0, 596);

        // when
        boolean accepted = bar.hoverPane(new Point(595, 20), T1, true);

        // then
        assertThat(accepted).isTrue();
        assertThat(bar.newTabMarker().orElseThrow().getMaxX()).isEqualTo(596);
    }

    @Test
    @DisplayName("탭 12개 · 폭 596: ‹ › 가 보이고 + 는 폭 안에 남으며, 활성 탭(9번)이 보이게 스크롤한다")
    void overflowShowsArrowsAndRevealsActive() {
        // given
        List<TabBar.Entry> tabs = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            tabs.add(auto(new TabId("t" + i), "bash", "프로젝트-" + i));
        }

        // when
        TabBar bar = bar(tabs, 8, 596);
        TabStrip.Row row = bar.row();
        TabStrip.Slot active = row.slots().get(8);

        // then
        assertThat(row.overflow()).isTrue();
        assertThat(bar.leftArrow().isVisible()).isTrue();
        assertThat(bar.rightArrow().isVisible()).isTrue();
        assertThat(bar.plusButton().getX() + bar.plusButton().getWidth()).isLessThanOrEqualTo(596);
        assertThat(active.x() - bar.offset()).isGreaterThanOrEqualTo(0);
        assertThat(active.x() + active.width() - bar.offset()).isLessThanOrEqualTo(row.viewportWidth());
    }

    @Test
    @DisplayName("› 를 누르면 탭 하나만큼, 휠도 한 칸에 탭 하나만큼 움직인다")
    void arrowsAndWheelScrollOneTab() {
        // given
        List<TabBar.Entry> tabs = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            tabs.add(auto(new TabId("t" + i), "bash", "프로젝트-" + i));
        }
        TabBar bar = bar(tabs, 0, 596);
        int second = bar.row().slots().get(1).x();
        int third = bar.row().slots().get(2).x();

        // when
        bar.rightArrow().doClick();
        int afterArrow = bar.offset();
        bar.component()
                .dispatchEvent(new MouseWheelEvent(
                        bar.component(),
                        MouseEvent.MOUSE_WHEEL,
                        System.currentTimeMillis(),
                        0,
                        100,
                        20,
                        0,
                        false,
                        MouseWheelEvent.WHEEL_UNIT_SCROLL,
                        3,
                        1));
        int afterWheel = bar.offset();

        // then
        assertThat(afterArrow).isEqualTo(second);
        assertThat(afterWheel).isEqualTo(third);
        assertThat(calls).isEmpty();
    }

    @Test
    @DisplayName("넘치지 않으면 ‹ › 는 숨고 + 는 마지막 탭 바로 오른쪽에 있다")
    void noOverflowHidesArrows() {
        // when
        TabBar bar = bar(three(), 0, 1000);

        // then
        assertThat(bar.leftArrow().isVisible()).isFalse();
        assertThat(bar.rightArrow().isVisible()).isFalse();
        assertThat(bar.plusButton().getX()).isEqualTo(bar.row().plusX());
        assertThat(bar.component().getPreferredSize().width).isEqualTo(bar.row().preferredWidth());
    }

    @Test
    @DisplayName("툴팁: 사용자 이름 탭은 자동 이름을 보인다")
    void namedTabTooltip() {
        // given
        TabBar bar = bar(three(), 0, 1000);
        MouseEvent over = new MouseEvent(
                bar.component(), MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0, centerOf(bar, 1), 20, 0, false);

        // then
        assertThat(bar.component().getToolTipText(over)).isEqualTo("pwsh · infra");
    }

    @Test
    @DisplayName("▾ 를 누르면 그 버튼 아래에 셸 목록을 연다(chooseShell) — + 바로 오른쪽 20×28 이고 포커스를 받지 않는다(#273)")
    void chevronOpensShellChooser() {
        // given
        TabBar bar = bar(three(), 0, 1000);

        // when
        bar.shellsButton().doClick();

        // then
        assertThat(calls).containsExactly("chooseShell true");
        assertThat(bar.shellsButton().getX()).isEqualTo(bar.row().shellsX());
        assertThat(bar.shellsButton().getWidth()).isEqualTo(20);
        assertThat(bar.shellsButton().getHeight()).isEqualTo(28);
        assertThat(bar.shellsButton().isFocusable()).isFalse();
        assertThat(bar.shellsButton().getToolTipText()).isEqualTo("셸 고르기");
    }

    @Test
    @DisplayName("탭 줄은 높이 34 · 바탕 Tanager.tabRow.background 이고, 창을 끄는 제목 표시줄이 아니다(#273)")
    void tabRowLook() {
        // given
        TabBar bar = bar(three(), 0, 1000);

        // then
        assertThat(TabBar.HEIGHT).isEqualTo(34);
        assertThat(bar.component().getPreferredSize().height).isEqualTo(34);
        assertThat(bar.component().isOpaque()).isTrue();
        assertThat(bar.component().getBackground()).isEqualTo(UIManager.getColor("Tanager.tabRow.background"));
        assertThat(bar.component()
                        .getClientProperty(com.formdev.flatlaf.FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION))
                .isNull();
    }

    @Test
    @DisplayName("탭 줄은 탭이 없는 곳(+ · ▾ 뒤)도 바탕색으로 칠한다 — 불투명이라 Swing 이 뒤를 그리지 않아 다른 화면 조각이 비쳤다(#287)")
    void paintsOwnBackground() {
        // given — 다른 컴포넌트가 남긴 그림을 흉내 낸 버퍼
        TabBar bar = bar(three(), 0, 1000);
        BufferedImage image = new BufferedImage(1000, TabBar.HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.MAGENTA);
        g.fillRect(0, 0, 1000, TabBar.HEIGHT);

        // when
        bar.component().paint(g);
        g.dispose();

        // then — + 의 왼쪽 위 모서리 · ▾ 뒤 빈 곳
        int face = UIManager.getColor("Tanager.tabRow.background").getRGB() & 0xFFFFFF;
        Rectangle plus = bar.plusButton().getBounds();
        assertThat(image.getRGB(plus.x, plus.y) & 0xFFFFFF).isEqualTo(face);
        assertThat(image.getRGB(999, TabBar.HEIGHT / 2) & 0xFFFFFF).isEqualTo(face);
    }
    // 실행 중 테마 전환과 같은 순서(LiveTheme): LaF 바꾸기 → updateComponentTreeUI → 토큰 색 다시 칠하기
    private static void switchTo(LookAndFeel laf, JComponent root) throws Exception {
        UIManager.setLookAndFeel(laf);
        SwingUtilities.updateComponentTreeUI(root);
        Themed.recolor(root);
    }

    private static BufferedImage paint(TabBar bar, int width) {
        bar.component().doLayout();
        BufferedImage image = new BufferedImage(width, TabBar.HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        bar.component().paint(g);
        g.dispose();
        return image;
    }

    private static int rgb(Color color) {
        return color.getRGB() & 0xFFFFFF;
    }

    private static int differentPixels(BufferedImage a, BufferedImage b) {
        int count = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                count += (a.getRGB(x, y) & 0xFFFFFF) == (b.getRGB(x, y) & 0xFFFFFF) ? 0 : 1;
            }
        }
        return count;
    }

    @Test
    @DisplayName("다크 → 라이트 → 다크로 바꾸면 탭 줄 바탕 · 활성 탭 면 · 선택 표시가 그때 테마의 토큰 색이다(#296)")
    void followsThemeSwitch() throws Exception {
        // given — 다크에서 만든 탭 줄
        TabBar bar = bar(three(), 0, 1000);
        int empty = 999;
        int middle = TabBar.HEIGHT / 2;

        for (LookAndFeel laf : List.of(new SoftLightLaf(), new SoftDarkLaf(), new SoftLightLaf())) {
            // when
            switchTo(laf, bar.component());
            BufferedImage image = paint(bar, 1000);

            // then
            String theme = laf.getName();
            assertThat(bar.component().getBackground())
                    .as(theme)
                    .isEqualTo(UIManager.getColor("Tanager.tabRow.background"));
            assertThat(image.getRGB(empty, middle) & 0xFFFFFF)
                    .as(theme + " 빈 곳")
                    .isEqualTo(rgb(UIManager.getColor("Tanager.tabRow.background")));
            int activeX = centerOf(bar, 0);
            assertThat(image.getRGB(activeX, TabBar.HEIGHT - 2) & 0xFFFFFF)
                    .as(theme + " 활성 탭 면")
                    .isEqualTo(rgb(UIManager.getColor("Tanager.tab.active")));
            assertThat(image.getRGB(activeX, 4) & 0xFFFFFF)
                    .as(theme + " 선택 표시")
                    .isEqualTo(rgb(ThemeColors.get(ColorToken.ACCENT)));
        }
    }

    @Test
    @DisplayName("다크에서 만들어 라이트로 바꾼 탭 줄은 라이트에서 새로 만든 탭 줄과 똑같이 그린다 — 탭 · 글자색 · + · ▾ 모두(#296)")
    void switchedBarPaintsLikeFreshOne() throws Exception {
        // given
        TabBar switched = bar(three(), 0, 1000);

        // when
        switchTo(new SoftLightLaf(), switched.component());
        TabBar fresh = bar(three(), 0, 1000);

        // then
        assertThat(differentPixels(paint(switched, 1000), paint(fresh, 1000))).isZero();
    }
}
