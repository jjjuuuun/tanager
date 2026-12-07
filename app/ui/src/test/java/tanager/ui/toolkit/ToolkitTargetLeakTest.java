package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static tanager.ui.toolkit.Items.item;
import static tanager.ui.toolkit.Items.path;

import java.awt.Component;
import java.awt.Container;
import java.awt.KeyboardFocusManager;
import java.lang.ref.WeakReference;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.text.AbstractDocument;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitView;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Loading;
import tanager.ui.motion.Motion;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.toolkit.ToolkitController.ToolkitScreen;
import tanager.ui.toolkit.ToolkitTarget.Signal;

/**
 * 도구함 대상을 되풀이해 바꿔도 쌓이는 것이 없다(#223, NFR-01). 메인 창처럼 컨트롤러와 패널을 잇고 가짜 조회로 대상을 50번 바꾼다 — 빨리 오는 응답 · 진행
 * 표시를 넘긴 응답 · 다음 대상으로 바뀐 뒤 늦게 온 응답 · 실패를 섞는다. 끝나면 진행 중 조회 · 콜백 · 진행 표시 타이머가 남지 않고, 패널의 컴포넌트 ·
 * 리스너 수는 대상 하나 몫이며, 지난 대상의 도구함 · 줄 · 조회는 GC 로 수거된다. 화면 없이 돈다.
 */
class ToolkitTargetLeakTest {
    // 움직임을 켠다 — 도는 진행 표시(Swing 타이머)와 상세 펼침 전환까지 지나가게
    private static final Motion ON = new Motion(Duration.ofMillis(180), true);
    private static final InstantSource CLOCK = InstantSource.fixed(Instant.parse("2026-11-30T03:00:00Z"));
    private static final Duration PAST_PROGRESS = Duration.ofMillis(ToolkitController.PROGRESS_MILLIS + 50);
    private static final Duration COLLECT = Duration.ofSeconds(30);
    private static final int TARGETS = 50;

    private final FakeToolkitQuery query = new FakeToolkitQuery();
    private final ManualDelay delay = new ManualDelay();
    private final QueueExecutor ui = new QueueExecutor();
    private LookAndFeel previous;
    private ToolkitPanel panel;
    private ToolkitController controller;

    /** 대상을 바꾼 뒤 응답이 오는 방식. */
    private enum Answer {
        /** 진행 표시 전에 온다. */
        FAST,
        /** 진행 표시를 넘긴 뒤 온다(도는 표시가 돌았다 멈춘다). */
        SLOW,
        /** 다음 대상으로 바뀐 뒤에 온다 — 버려야 한다. */
        LATE,
        /** 실패한다. */
        FAILED
    }

    @BeforeEach
    void setUp() {
        onEdt(() -> {
            previous = UIManager.getLookAndFeel();
            UIManager.setLookAndFeel(new SoftDarkLaf());
            // 상세의 경로 복사 ✓ 표시(#312)도 같은 손 타이머로 — 대상이 바뀐 뒤에 끝나는 표시까지 지나가게
            panel = new ToolkitPanel(query, () -> ON, Set.of(), CLOCK, ZoneId.of("Asia/Seoul"), delay);
            panel.actions(new CopyOnly());
            controller = new ToolkitController(query, ui, delay, panel::show);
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
    @DisplayName("도구함 대상을 50번 바꿔도 조회 · 콜백 · 타이머 · 리스너 · 스레드가 쌓이지 않고 지난 대상의 도구함 · 줄은 수거된다")
    void switchingTargetsLeavesNothingBehind() {
        // given — 마지막 대상과 같은 방식(진행 표시를 넘기고 펼침)으로 한 번 지나 기준선을 잰다(Swing 타이머 스레드 등은 이때 생긴다)
        WorkspacePath last = path("/home/me/warm-up");
        switchTo(viewOf(last), Answer.SLOW, Optional.empty());
        Baseline baseline = onEdt(this::measure);
        int threads = Thread.getAllStackTraces().size();
        List<WeakReference<?>> gone = new ArrayList<>();

        // when
        Optional<ToolkitView> late = Optional.empty();
        for (int i = 0; i < TARGETS; i++) {
            last = path("/home/me/target-" + i);
            ToolkitView view = viewOf(last);
            gone.add(new WeakReference<>(view));
            late = switchTo(view, Answer.values()[i % Answer.values().length], late);
            gone.addAll(onEdt(this::shownParts));
        }
        assertThat(late).as("마지막 대상은 늦게 오지 않는다").isEmpty();

        // then — 남은 일. 마지막 대상에서 누른 경로 복사 ✓ 가 돌아오고, 조회마다 건 '아직 읽는 중' 일회용 타이머(#387)가 지날 때까지
        onEdt(() -> {
            delay.advance(ToolkitPanel.COPIED_FOR);
            delay.advance(Loading.SLOW_AFTER);
            return null;
        });
        assertThat(query.pendingCount()).as("진행 중 조회").isZero();
        assertThat(onEdt(ui::size)).as("EDT 에 돌아올 응답").isZero();
        assertThat(delay.pending()).as("진행 표시 타이머").isZero();
        assertThat(onEdt(panel::spinning)).as("도는 진행 표시").isFalse();
        // 새로고침 아이콘은 진행 표시가 돌던 바퀴를 마저 돌고 멈춘다(#308) — 한 바퀴(600ms) 안에
        await().atMost(Duration.ofSeconds(5)).until(() -> !onEdt(panel::refreshTurning));
        ToolkitScreen screen = onEdt(controller::current);
        assertThat(screen.target()).contains(last);
        assertThat(screen.view().map(ToolkitView::path)).contains(last);
        assertThat(screen.loading()).isFalse();

        // then — 대상 하나 몫(기준선)으로 돌아왔다
        assertThat(onEdt(this::measure)).isEqualTo(baseline);
        assertThat(Thread.getAllStackTraces().size()).as("스레드 수").isLessThanOrEqualTo(threads);

        // then — 지난 대상의 도구함 · 줄 컴포넌트와 끝난 조회(콜백 포함)는 수거된다. 지금 보이는 것은 빼고 본다
        Set<Object> live = onEdt(this::liveParts);
        gone.removeIf(reference -> live.contains(reference.get()));
        gone.addAll(query.issued());
        assertThat(gone).hasSizeGreaterThan(TARGETS);
        live.clear();
        awaitCollected(gone);
    }

    /**
     * {@code view} 의 경로로 바꾸고 {@code answer} 대로 응답한다. 지난 대상의 늦은 응답({@code late})은 바꾼 뒤에 준다. 이 대상의 도구함이
     * 보이면 첫 항목을 펼치고 경로 복사를 누른다(✓ 표시는 다음 대상으로 바뀐 뒤에 끝난다). {@link Answer#LATE} 면 아직 주지 않은 응답을 돌려준다(다음 호출이 {@code late} 로 받는다).
     */
    private Optional<ToolkitView> switchTo(ToolkitView view, Answer answer, Optional<ToolkitView> late) {
        WorkspacePath target = view.path();
        return onEdt(() -> {
            controller.signal(new Signal.Selected(target));
            late.ifPresent(stale -> query.complete(stale.path(), stale));
            ui.runAll();
            switch (answer) {
                case FAST -> query.complete(target, view);
                case SLOW -> {
                    delay.advance(PAST_PROGRESS);
                    assertThat(panel.spinning()).as("진행 표시가 돈다").isTrue();
                    query.complete(target, view);
                }
                case LATE -> delay.advance(PAST_PROGRESS);
                case FAILED -> {
                    delay.advance(PAST_PROGRESS);
                    query.fail(target);
                }
            }
            ui.runAll();
            delay.advance(PAST_PROGRESS);
            if (controller.current().view().equals(Optional.of(view))) {
                panel.clickItem(view.items().getFirst());
                panel.clickAction(Msg.TOOLKIT_ACTION_COPY.text());
            }
            return answer == Answer.LATE ? Optional.of(view) : Optional.<ToolkitView>empty();
        });
    }

    private static ToolkitView viewOf(WorkspacePath target) {
        String name = target.segments().getLast();
        return new ToolkitView(
                target,
                List.of(
                        item(ToolkitKind.SKILL, name, ToolkitScope.PROJECT),
                        item(ToolkitKind.MCP_SERVER, name + "-mcp", ToolkitScope.USER)),
                List.of());
    }

    /** 패널의 컴포넌트 수 · 리스너 수와 전역(LaF · 포커스 관리자) 리스너 수. */
    private record Baseline(int components, int listeners, int uiManagerListeners, int focusListeners) {}

    private Baseline measure() {
        List<Component> tree = new ArrayList<>();
        collect(panel.component(), tree);
        int listeners = 0;
        for (Component component : tree) {
            listeners += listenerCount(component);
        }
        return new Baseline(
                tree.size(),
                listeners,
                UIManager.getPropertyChangeListeners().length,
                KeyboardFocusManager.getCurrentKeyboardFocusManager().getPropertyChangeListeners().length);
    }

    private static int listenerCount(Component component) {
        int count = component.getMouseListeners().length
                + component.getMouseMotionListeners().length
                + component.getComponentListeners().length
                + component.getKeyListeners().length
                + component.getFocusListeners().length
                + component.getHierarchyListeners().length
                + component.getPropertyChangeListeners().length;
        if (component instanceof JComponent swing) {
            count += swing.getAncestorListeners().length;
        }
        if (component instanceof AbstractButton button) {
            count += button.getActionListeners().length + button.getChangeListeners().length;
        }
        if (component instanceof JTextComponent text && text.getDocument() instanceof AbstractDocument document) {
            count += document.getDocumentListeners().length;
        }
        return count;
    }

    /** 지금 패널에 붙은 컴포넌트 전부(약한 참조). 다음 대상으로 바뀌면 줄 · 상세는 새로 만들어진다. */
    private List<WeakReference<Object>> shownParts() {
        List<Component> tree = new ArrayList<>();
        collect(panel.component(), tree);
        List<WeakReference<Object>> parts = new ArrayList<>();
        for (Component component : tree) {
            parts.add(new WeakReference<>(component));
        }
        return parts;
    }

    /** 지금 살아 있어야 하는 것 — 패널에 붙은 컴포넌트와 보이는 도구함. */
    private Set<Object> liveParts() {
        Set<Object> live = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Component> tree = new ArrayList<>();
        collect(panel.component(), tree);
        live.addAll(tree);
        controller.current().view().ifPresent(live::add);
        return live;
    }

    private static void collect(Component component, List<Component> out) {
        out.add(component);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                collect(child, out);
            }
        }
    }

    // GC 는 요청일 뿐이다 — 수거될 때까지 다시 요청한다
    private static void awaitCollected(List<WeakReference<?>> references) {
        await().atMost(COLLECT).pollInterval(Duration.ofMillis(100)).until(() -> {
            System.gc();
            return references.stream().allMatch(reference -> reference.get() == null);
        });
    }

    private static <T> T onEdt(Callable<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(action.call());
                } catch (Throwable e) {
                    failure.set(e);
                }
            });
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        if (failure.get() instanceof AssertionError assertion) {
            throw assertion;
        }
        if (failure.get() != null) {
            throw new IllegalStateException(failure.get());
        }
        return result.get();
    }

    /** EDT 로 돌아오는 응답을 모아 두었다가 {@link #runAll} 로 부른다(SwingUtilities.invokeLater 대신). EDT 에서만 쓴다. */
    private static final class QueueExecutor implements Executor {
        private final Queue<Runnable> tasks = new ArrayDeque<>();

        @Override
        public void execute(Runnable task) {
            tasks.add(task);
        }

        void runAll() {
            for (Runnable task = tasks.poll(); task != null; task = tasks.poll()) {
                task.run();
            }
        }

        int size() {
            return tasks.size();
        }
    }

    /** 경로 복사만 켠 동작(클립보드 없이). */
    private static final class CopyOnly implements ToolkitActions {
        @Override
        public boolean canType(ToolkitItem item) {
            return false;
        }

        @Override
        public void typeIntoTerminal(ToolkitItem item) {}

        @Override
        public void openFile(ToolkitItem item) {}

        @Override
        public void copyPath(ToolkitItem item) {}
    }
}
