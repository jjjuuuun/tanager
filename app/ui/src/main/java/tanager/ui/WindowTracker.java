package tanager.ui;

import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import tanager.application.port.in.RecordWindowStateUseCase;
import tanager.domain.layout.Rect;
import tanager.domain.workspace.Bounds;
import tanager.domain.workspace.WindowState;

/**
 * 메인 창의 자리 · 크기 · 최대화 · 사이드바(보이는 화면 #287 · 폭 #294) · 도구함 접은 섹션(#217)을 복원하고 따라가 기록한다(FR-RES-03, #180). EDT 에서만
 * 쓴다.
 *
 * <p>이동 · 크기 · 창 상태 이벤트와 사이드바 접기는 {@value #QUIET_MILLIS}ms 모아 한 번 기록한다 — 끄는 동안 수십 번 보내지 않게. 기록할
 * 때 프레임을 그때 읽는다: 최대화 · 최소화로 가는 도중의 자리가 보통 크기로 들어가지 않는다(Windows 는 최대화 때 이동 이벤트가 창 상태보다 먼저
 * 올 수 있다).
 *
 * <p>모니터를 빼거나 해상도가 바뀌면 같은 때에 창을 남은 화면에 맞춘다({@link WindowRefit}, #421).
 */
final class WindowTracker {
    private static final System.Logger LOG = System.getLogger(WindowTracker.class.getName());
    private static final long QUIET_MILLIS = 250;
    private static final Duration RECHECK = Duration.ofSeconds(1);

    private final JFrame frame;
    private final SidebarSlot sidebar;
    private final Supplier<List<String>> collapsed;
    private final RecordWindowStateUseCase recorder;
    private final Coalescer coalescer;
    private final WindowRefit refit = new WindowRefit(workAreas(), System::nanoTime);
    private boolean recheckArmed;
    private WindowState current;

    private WindowTracker(
            JFrame frame,
            SidebarSlot sidebar,
            Supplier<List<String>> collapsed,
            RecordWindowStateUseCase recorder,
            WindowState placed) {
        this.frame = frame;
        this.sidebar = sidebar;
        this.collapsed = collapsed;
        this.recorder = recorder;
        this.current = placed;
        this.coalescer =
                new Coalescer(Duration.ofMillis(QUIET_MILLIS), Coalescer.Timer.swing(), System::nanoTime, this::record);
    }

    /**
     * 창을 띄우기 전에 부른다(최소 크기를 정한 뒤). 저장된 자리가 지금 모니터들에 보이면 그 자리, 아니면 주 모니터 가운데에 {@code
     * fallback} 크기. 저장된 크기가 화면보다 크면 줄인다(#421). 최대화였으면 그 자리 위에서 최대화한다 — 최대화를 풀면 그 자리로 돌아온다. 그 뒤의 변화를 따라간다.
     */
    static WindowTracker place(
            JFrame frame,
            WindowState saved,
            SidebarSlot sidebar,
            Supplier<List<String>> collapsed,
            RecordWindowStateUseCase recorder,
            Dimension fallback) {
        Objects.requireNonNull(frame, "frame");
        Objects.requireNonNull(saved, "saved");
        Objects.requireNonNull(sidebar, "sidebar");
        Objects.requireNonNull(collapsed, "collapsed");
        Objects.requireNonNull(recorder, "recorder");
        Optional<Bounds> fitted = saved.bounds()
                .flatMap(bounds -> WindowPlacement.fit(bounds, screens()))
                .map(bounds -> WindowPlacement.shrink(bounds, workAreas()));
        if (fitted.isPresent()) {
            Bounds bounds = fitted.get();
            frame.setBounds(bounds.x(), bounds.y(), bounds.width(), bounds.height());
        } else {
            Bounds bounds = WindowPlacement.centered(fallback.width, fallback.height, workAreas());
            frame.setBounds(bounds.x(), bounds.y(), bounds.width(), bounds.height());
        }
        // 최대화하기 전의 자리가 보통 크기다 — 최대화를 풀면 돌아올 자리
        Rectangle normal = frame.getBounds();
        WindowState placed = WindowCapture.sidebar(
                new WindowState(
                        Optional.of(new Bounds(normal.x, normal.y, normal.width, normal.height)),
                        saved.maximized(),
                        sidebar.state(),
                        saved.toolkit(),
                        collapsed.get()),
                sidebar.state(),
                sidebar.view());
        if (saved.maximized()) {
            frame.setExtendedState(frame.getExtendedState() | Frame.MAXIMIZED_BOTH);
        }
        WindowTracker tracker = new WindowTracker(frame, sidebar, collapsed, recorder, placed);
        tracker.listen();
        // 화면 밖이라 옮긴 자리 · 줄인 사이드바 폭도 기록한다(같으면 기록기가 무시한다)
        tracker.coalescer.poke();
        return tracker;
    }

    /** 사이드바를 접었거나 폈거나 화면 · 폭을 바꿨다. */
    void sidebarChanged() {
        coalescer.poke();
    }

    /** 도구함의 접은 섹션을 바꿨다(#217). */
    void toolkitChanged() {
        coalescer.poke();
    }

    /** 모아 둔 기록을 바로 보낸다 — 창을 닫기 전에(프레임이 아직 있을 때) 부른다. */
    void flush() {
        coalescer.flush();
    }

    private void listen() {
        frame.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentMoved(ComponentEvent e) {
                coalescer.poke();
            }

            @Override
            public void componentResized(ComponentEvent e) {
                coalescer.poke();
            }
        });
        frame.addWindowStateListener(e -> coalescer.poke());
        // 모니터를 빼거나 해상도 · 배율이 바뀌면 AWT 가 프레임의 화면 구성을 바꾼다
        frame.addPropertyChangeListener("graphicsConfiguration", e -> SwingUtilities.invokeLater(coalescer::poke));
        // 화면 구성 알림을 놓쳤어도 돌아와서 쓸 때는 맞춘다
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowActivated(WindowEvent e) {
                coalescer.poke();
            }
        });
    }

    private void fitToScreens() {
        Rectangle now = frame.getBounds();
        if (now.width < 1 || now.height < 1) {
            return;
        }
        int state = frame.getExtendedState();
        refit.next(workAreas(), new Bounds(now.x, now.y, now.width, now.height), state, current.bounds())
                .ifPresent(move -> {
                    Bounds to = move.bounds();
                    if (move.maximize()) {
                        frame.setExtendedState(state & ~Frame.MAXIMIZED_BOTH);
                    }
                    frame.setBounds(to.x(), to.y(), to.width(), to.height());
                    if (move.maximize()) {
                        frame.setExtendedState(state);
                        // 최대화 중에는 프레임에서 보통 자리를 읽을 수 없다 — 방금 놓은 자리를 기록한다
                        current = new WindowState(
                                Optional.of(to),
                                true,
                                current.sidebar(),
                                current.toolkit(),
                                current.toolkitCollapsed(),
                                current.sidebarView());
                    }
                });
        // OS 가 창 · 작업 표시줄을 늦게 옮기면 이벤트가 오지 않을 수 있다 — 자리 잡을 때까지 다시 본다
        if (refit.settling() && !recheckArmed && (state & Frame.ICONIFIED) == 0) {
            recheckArmed = true;
            Coalescer.Timer.swing().after(RECHECK, () -> {
                recheckArmed = false;
                coalescer.poke();
            });
        }
    }

    private void record() {
        fitToScreens();
        WindowState framed = WindowCapture.framed(current, frame.getBounds(), frame.getExtendedState());
        current =
                WindowCapture.toolkit(WindowCapture.sidebar(framed, sidebar.state(), sidebar.view()), collapsed.get());
        recorder.record(current).whenComplete((done, failure) -> {
            if (failure != null) {
                LOG.log(System.Logger.Level.DEBUG, "창 상태를 기록하지 못했다 — 종료 중이면 정상", failure);
            }
        });
    }

    // 작업 표시줄을 뺀 영역. 겹치는 모니터가 없을 때 쓰도록 주 모니터를 먼저 둔다
    private static List<Rect> workAreas() {
        GraphicsEnvironment environment = GraphicsEnvironment.getLocalGraphicsEnvironment();
        GraphicsDevice[] devices = environment.getScreenDevices();
        if (devices.length == 0) {
            // 구성이 바뀌는 도중이다. 이때 getDefaultScreenDevice 는 AWTError 를 던진다
            return List.of();
        }
        GraphicsDevice primary = environment.getDefaultScreenDevice();
        List<Rect> areas = new ArrayList<>();
        for (GraphicsDevice device : devices) {
            GraphicsConfiguration screen = device.getDefaultConfiguration();
            Rectangle bounds = screen.getBounds();
            Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(screen);
            Rect area = new Rect(
                    bounds.x + insets.left,
                    bounds.y + insets.top,
                    Math.max(1, bounds.width - insets.left - insets.right),
                    Math.max(1, bounds.height - insets.top - insets.bottom));
            areas.add(device.equals(primary) ? 0 : areas.size(), area);
        }
        return areas;
    }

    private static List<Rect> screens() {
        List<Rect> screens = new ArrayList<>();
        for (GraphicsDevice device :
                GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            Rectangle bounds = device.getDefaultConfiguration().getBounds();
            screens.add(new Rect(bounds.x, bounds.y, bounds.width, bounds.height));
        }
        return screens;
    }
}
