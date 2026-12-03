package tanager.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.LayoutManager;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import javax.swing.JComponent;
import javax.swing.JPanel;
import tanager.domain.workspace.PanelState;
import tanager.domain.workspace.WindowState;
import tanager.ui.chrome.SidebarView;
import tanager.ui.motion.Animator;
import tanager.ui.motion.Motion;

/**
 * 왼쪽 사이드바가 놓이는 자리(#152). 화면 하나를 보인다 — 작업 폴더 · 도구함(#287) · 산출물 · Claude 데이터(#330, ADR-0006 개정). 레일 버튼 · 단축키 · 보기
 * 메뉴는 {@link #press}: VS Code 활동 막대처럼 그 화면을 보이고, 이미 보이는 화면이면 접는다. 보이기 · 숨기기는 사이드바를 왼쪽으로 밀어 넣고 빼는
 * 전환이다.
 *
 * <p>자리 너비는 전환 중에 바꾸지 않는다 — 바꾸면 터미널 창들이 프레임마다 커지고 셸 크기도 프레임마다 바뀐다(경계선 드래그처럼 셸 크기는 한
 * 번만 바꾼다). 보일 때는 자리를 먼저 펴고 밀어 넣고, 숨길 때는 밀어 낸 뒤 자리를 접는다. 저장된 상태(#180)는 창을 띄우기 전에 전환 없이
 * 넣는다 — 띄운 뒤 접으면 셸 크기가 한 번 더 바뀐다. 모든 화면은 같은 폭(사이드바 폭)이고, 폭은 경계를 끌어 바꾼다({@link SidebarSplit},
 * #294). EDT 에서만 쓴다.
 */
final class SidebarSlot {
    /** 저장된 폭을 이 범위로 줄인다(손으로 고친 state.json). */
    static final int MIN_WIDTH = 160;

    static final int MAX_WIDTH = 640;

    private final JPanel slot = new JPanel(new SlideLayout());
    private final Map<SidebarView, JComponent> screens;
    private final Animator slide;
    private int width;
    private double shownFraction;
    private boolean shown;
    private SidebarView view;

    /** 저장된 표시 여부 · 폭과 화면으로(#180). 접혀 있으면 전환 없이 숨긴 채 시작한다. */
    SidebarSlot(Map<SidebarView, JComponent> screens, Supplier<Motion> motion, PanelState state, SidebarView view) {
        this.screens = new EnumMap<>(screens);
        if (!this.screens.keySet().containsAll(EnumSet.allOf(SidebarView.class))) {
            throw new IllegalArgumentException("빠진 화면이 있다: " + screens.keySet());
        }
        Objects.requireNonNull(state, "state");
        this.view = Objects.requireNonNull(view, "view");
        this.width = Math.clamp(state.width(), MIN_WIDTH, MAX_WIDTH);
        this.shown = state.visible();
        this.shownFraction = shown ? 1 : 0;
        this.slide = new Animator(motion, shownFraction, this::reveal);
        applyWidth();
        slot.setOpaque(false);
        for (JComponent screen : this.screens.values()) {
            slot.add(screen);
        }
        showView();
        slot.setVisible(shown);
    }

    /**
     * 저장된 창 상태에서(스키마는 그대로, #287): {@code sidebar.visible} = 작업 폴더를 보임, {@code toolkit.visible} = 도구함을 보임. 도구함만
     * 보였으면 도구함 화면, 예전 파일처럼 둘 다 보였으면 작업 폴더 화면이다. 그 밖의 화면은 {@code sidebar.view} 에 이름이 있다(#330 —
     * 모르는 이름이면 작업 폴더). 폭은 사이드바 폭이다.
     */
    static SidebarSlot restored(Map<SidebarView, JComponent> screens, Supplier<Motion> motion, WindowState saved) {
        Objects.requireNonNull(saved, "saved");
        boolean foldersShown = saved.sidebar().visible();
        boolean toolkitShown = saved.toolkit().visible();
        SidebarView view = toolkitShown && !foldersShown
                ? SidebarView.TOOLKIT
                : saved.sidebarView().flatMap(SidebarSlot::viewOf).orElse(SidebarView.FOLDERS);
        return new SidebarSlot(
                screens,
                motion,
                new PanelState(foldersShown || toolkitShown, saved.sidebar().width()),
                view);
    }

    /** {@code sidebar.view} 의 이름. 작업 폴더 · 도구함은 {@code visible} 두 개로 적으므로 없다. */
    static Optional<String> idOf(SidebarView view) {
        return switch (view) {
            case FOLDERS, TOOLKIT -> Optional.empty();
            case ARTIFACTS -> Optional.of("artifacts");
            case DATA -> Optional.of("data");
        };
    }

    private static Optional<SidebarView> viewOf(String id) {
        for (SidebarView view : SidebarView.values()) {
            if (idOf(view).equals(Optional.of(id))) {
                return Optional.of(view);
            }
        }
        return Optional.empty();
    }

    /** 메인 창에 놓을 컴포넌트. */
    JComponent component() {
        return slot;
    }

    /** 보이는 쪽으로 가고 있거나 보이는가. */
    boolean shown() {
        return shown;
    }

    /** 지금(또는 마지막으로) 고른 화면. 접혀 있어도 남는다. */
    SidebarView view() {
        return view;
    }

    /** 사이드바가 보이고 그 화면이 {@code target} 인가 — 레일 표시 · 보기 메뉴 ✓. */
    boolean showing(SidebarView target) {
        return shown && view == target;
    }

    /** 사이드바 폭(접혀 있어도 마지막 폭). 창이 좁으면 이보다 좁게 보일 수 있다({@link SidebarWidth#limit}). */
    int width() {
        return width;
    }

    /** 폭을 바꾼다({@value #MIN_WIDTH} ~ {@value #MAX_WIDTH} 로 줄임). 바뀌었으면 창을 한 번 다시 놓는다. */
    boolean resize(int next) {
        int clamped = Math.clamp(next, MIN_WIDTH, MAX_WIDTH);
        if (clamped == width) {
            return false;
        }
        width = clamped;
        applyWidth();
        revalidateWindow();
        return true;
    }

    /** 저장할 표시 여부 · 폭. */
    PanelState state() {
        return new PanelState(shown, width);
    }

    /** 레일 버튼 · 단축키 · 보기 메뉴: 보이는 화면이면 접고, 아니면 그 화면으로 바꿔 편다. */
    void press(SidebarView target) {
        if (showing(target)) {
            hide();
        } else {
            open(target);
        }
    }

    /** 그 화면을 보인다. 접혀 있으면 편다 — 이미 보이면 아무 일도 없다. */
    void open(SidebarView target) {
        Objects.requireNonNull(target, "target");
        if (view != target) {
            view = target;
            showView();
            slot.revalidate();
            slot.repaint();
        }
        if (!shown) {
            show();
        }
    }

    void show() {
        shown = true;
        if (!slot.isVisible()) {
            slot.setVisible(true);
            revalidateWindow();
        }
        slide.animateTo(1);
    }

    void hide() {
        shown = false;
        slide.animateTo(0, () -> {
            slot.setVisible(false);
            revalidateWindow();
        });
    }

    /** 사이드바가 보이는 비율(0..1)을 정하고 다시 놓는다. 자리 크기는 그대로다. */
    void reveal(double fraction) {
        shownFraction = fraction;
        slot.doLayout();
        slot.repaint();
    }

    private JComponent current() {
        return screens.get(view);
    }

    private void applyWidth() {
        for (JComponent screen : screens.values()) {
            screen.setPreferredSize(new Dimension(width, screen.getPreferredSize().height));
        }
    }

    private void showView() {
        screens.forEach((each, screen) -> screen.setVisible(each == view));
    }

    private void revalidateWindow() {
        Container parent = slot.getParent();
        if (parent != null) {
            parent.revalidate();
            parent.repaint();
        } else {
            slot.revalidate();
        }
    }

    /** 선호 크기는 보이는 화면 그대로, 화면은 보이는 비율만큼 오른쪽 끝을 드러낸다. */
    private final class SlideLayout implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component comp) {}

        @Override
        public void removeLayoutComponent(Component comp) {}

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            return current().getPreferredSize();
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return current().getMinimumSize();
        }

        @Override
        public void layoutContainer(Container parent) {
            int slotWidth = parent.getWidth();
            int hidden = slotWidth - (int) Math.round(slotWidth * shownFraction);
            for (JComponent screen : screens.values()) {
                screen.setBounds(-hidden, 0, slotWidth, parent.getHeight());
            }
        }
    }
}
