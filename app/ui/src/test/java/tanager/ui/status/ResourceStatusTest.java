package tanager.ui.status;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.awt.event.MouseEvent;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JLabel;
import javax.swing.JPopupMenu;
import javax.swing.LookAndFeel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ResourceReport;
import tanager.application.port.in.WatchResourcesUseCase;
import tanager.application.port.out.DirectUiDispatcher;
import tanager.application.port.out.FakeResourceProbe;
import tanager.application.port.out.FakeScheduler;
import tanager.application.port.out.MonitorItem;
import tanager.application.port.out.RecordingSystemTools;
import tanager.application.port.out.Subscription;
import tanager.application.service.ResourceWatcher;
import tanager.application.state.AppState;
import tanager.application.state.FakeClock;
import tanager.application.state.StateActor;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.WorkHistory;
import tanager.domain.monitor.ResourceLevels;
import tanager.domain.monitor.UsageLevel;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.SoftLightLaf;
import tanager.ui.theme.ThemeColors;

/** 상태줄 리소스 항목(Swing, FR-MON-01 · 03 · 04, #188). 모두 EDT 에서 돈다. */
class ResourceStatusTest {
    private final RecordingResources resources = new RecordingResources();
    private LookAndFeel previous;
    private ResourceStatus status;

    @BeforeEach
    void setUp() {
        onEdt(() -> {
            previous = UIManager.getLookAndFeel();
            install(new SoftDarkLaf());
            status = new ResourceStatus(resources, Locale.KOREA, ZoneOffset.UTC);
            return null;
        });
    }

    @AfterEach
    void tearDown() {
        onEdt(() -> {
            install(previous);
            return null;
        });
    }

    @Test
    @DisplayName("보고를 받으면 항목마다 글자 · 툴팁을 보이고, 보통 항목은 보조 글자색이다")
    void showsItems() {
        // when
        List<String> texts = onEdt(() -> {
            status.show(ResourceTextTest.full());
            return visibleTexts();
        });

        // then
        assertThat(texts)
                .containsExactly(
                        "Windows",
                        "CPU 23%",
                        "메모리 9.1/31.8 GB",
                        "디스크 C: 44%",
                        "WSL Ubuntu",
                        "메모리 3.2/16.0 GB",
                        "디스크 41.0/1007 GB");
        assertThat(onEdt(() -> status.wslRow().isVisible())).isTrue();
        onEdt(() -> {
            JLabel cpu = label("CPU 23%");
            assertThat(cpu.getForeground()).isEqualTo(ThemeColors.get(ColorToken.MUTED));
            assertThat(cpu.getToolTipText()).startsWith("<html>").contains("CPU 사용률 23% · 코어 8개");
            return null;
        });
    }

    @Test
    @DisplayName("메모리가 WARN 이면 글자와 그래프가 warn 토큰 색이고 툴팁에 사용 가능 메모리가 있다. CPU 그래프는 강조색이다")
    void warnColor() {
        // given
        ResourceReport report = ResourceTextTest.report(
                ResourceTextTest.host(0.23, ResourceTextTest.gb(28, 32)),
                new ResourceLevels(
                        UsageLevel.NORMAL, UsageLevel.WARN, Optional.empty(), Optional.empty(), Optional.empty()),
                EnumSet.of(MonitorItem.CPU, MonitorItem.MEMORY));

        // when / then
        onEdt(() -> {
            status.show(report);
            JLabel memory = label("메모리 28.0/32.0 GB");
            assertThat(memory.getForeground()).isEqualTo(ThemeColors.get(ColorToken.WARN));
            assertThat(graph(memory).line()).isEqualTo(ThemeColors.get(ColorToken.WARN));
            assertThat(memory.getToolTipText()).contains("사용 가능 4.0 GB");
            assertThat(graph(label("CPU 23%")).line()).isEqualTo(ThemeColors.get(ColorToken.ACCENT));
            return null;
        });
    }

    @Test
    @DisplayName("CPU · 메모리(Windows · WSL)만 이름표 앞(왼쪽)에 그래프가 있고 디스크 · 줄 이름표에는 없다(#286)")
    void graphsBeforeCpuAndMemory() {
        onEdt(() -> {
            status.show(ResourceTextTest.full());
            for (String text : List.of("CPU 23%", "메모리 9.1/31.8 GB", "메모리 3.2/16.0 GB")) {
                JLabel label = label(text);
                assertThat(label.getIcon()).as(text).isInstanceOf(Sparkline.class);
                assertThat(label.getHorizontalTextPosition()).as(text).isEqualTo(SwingConstants.TRAILING);
            }
            assertThat(graph(label("메모리 9.1/31.8 GB")).line()).isEqualTo(ThemeColors.get(ColorToken.ACCENT));
            for (String text : List.of("Windows", "디스크 C: 44%", "WSL Ubuntu", "디스크 41.0/1007 GB")) {
                assertThat(label(text).getIcon()).as(text).isNull();
            }
            return null;
        });
    }

    @Test
    @DisplayName("보고가 올 때마다 그래프에 표본이 하나씩 쌓이고, 최근 60개만 남는다(#286)")
    void graphsAccumulate() {
        onEdt(() -> {
            // when
            for (double cpu : new double[] {0.1, 0.2, 0.3}) {
                status.show(ResourceTextTest.report(
                        ResourceTextTest.host(cpu, ResourceTextTest.gb(8, 32)),
                        ResourceTextTest.normal(),
                        EnumSet.of(MonitorItem.CPU, MonitorItem.MEMORY)));
            }

            // then
            assertThat(graph(label("CPU 30%")).trend().values()).containsExactly(0.1, 0.2, 0.3);
            assertThat(graph(label("메모리 8.0/32.0 GB")).trend().values()).containsExactly(0.25, 0.25, 0.25);

            // when
            for (int i = 0; i < 70; i++) {
                status.show(ResourceTextTest.full());
            }

            // then
            assertThat(graph(label("CPU 23%")).trend().values()).hasSize(UsageTrend.CAPACITY);
            return null;
        });
    }

    @Test
    @DisplayName("메뉴로 CPU 를 껐다 켜면 그래프는 새로 쌓이고, 끈 채로 온 보고는 쌓지 않는다(#286)")
    void graphRestartsAfterOff() {
        onEdt(() -> {
            // given
            status.show(ResourceTextTest.full());
            status.show(ResourceTextTest.full());

            // when: 끔 → 끈 동안 보고 → 켬 → 다음 보고
            checkbox(status.menu(), "CPU").doClick();
            ResourceReport withoutCpu = new ResourceReport(
                    ResourceTextTest.full().sample(),
                    ResourceTextTest.full().levels(),
                    EnumSet.of(MonitorItem.MEMORY, MonitorItem.DISK, MonitorItem.WSL),
                    Optional.empty());
            status.show(withoutCpu);
            checkbox(status.menu(), "CPU").doClick();
            status.show(ResourceTextTest.full());

            // then
            assertThat(graph(label("CPU 23%")).trend().values()).hasSize(1);
            assertThat(graph(label("메모리 9.1/31.8 GB")).trend().values()).hasSize(4);
            return null;
        });
    }

    @Test
    @DisplayName("첫 줄 폭이 글자에는 맞고 그래프까지는 모자라면 그래프만 숨기고 항목은 모두 보인다(#286)")
    void fitHidesGraphsFirst() {
        onEdt(() -> {
            // given
            status.show(ResourceTextTest.full());
            status.fitWithin(10_000);
            int withGraphs = totalWidth();

            // when
            status.fitWithin(withGraphs - 1);

            // then
            assertThat(hostTexts()).containsExactly("Windows", "CPU 23%", "메모리 9.1/31.8 GB", "디스크 C: 44%");
            assertThat(label("CPU 23%").getIcon()).isNull();
            assertThat(label("메모리 9.1/31.8 GB").getIcon()).isNull();
            assertThat(totalWidth()).isLessThan(withGraphs);

            // when: 다시 넓어짐
            status.fitWithin(withGraphs);

            // then
            assertThat(label("CPU 23%").getIcon()).isInstanceOf(Sparkline.class);
            return null;
        });
    }

    @Test
    @DisplayName("테마가 바뀌면 항목 · 그래프 색이 새 테마 토큰이다")
    void themeChange() {
        // given
        ResourceReport report = ResourceTextTest.report(
                ResourceTextTest.host(0.23, ResourceTextTest.gb(28, 32)),
                new ResourceLevels(
                        UsageLevel.NORMAL, UsageLevel.WARN, Optional.empty(), Optional.empty(), Optional.empty()),
                EnumSet.of(MonitorItem.CPU, MonitorItem.MEMORY));
        onEdt(() -> {
            status.show(report);
            return null;
        });

        // when / then
        onEdt(() -> {
            java.awt.Color darkMuted = ThemeColors.get(ColorToken.MUTED);
            install(new SoftLightLaf());
            SwingUtilities.updateComponentTreeUI(status.component());
            assertThat(ThemeColors.get(ColorToken.MUTED)).isNotEqualTo(darkMuted);
            assertThat(label("CPU 23%").getForeground()).isEqualTo(ThemeColors.get(ColorToken.MUTED));
            JLabel memory = label("메모리 28.0/32.0 GB");
            assertThat(memory.getForeground()).isEqualTo(ThemeColors.get(ColorToken.WARN));
            assertThat(graph(memory).line()).isEqualTo(ThemeColors.get(ColorToken.WARN));
            return null;
        });
    }

    @Test
    @DisplayName("WSL 값이 없으면 한 줄(줄 이름표 없음), 생기면 'Windows' · 'WSL 배포판' 두 줄이고, 다시 없어지면 한 줄이다(#286)")
    void wslFollowsFocus() {
        // given
        ResourceReport windows = ResourceTextTest.report(
                ResourceTextTest.host(0.23, ResourceTextTest.gb(9.1, 31.8)),
                ResourceTextTest.normal(),
                EnumSet.allOf(MonitorItem.class));

        // when / then
        onEdt(() -> {
            status.show(windows);
            assertThat(visibleTexts()).noneMatch(text -> text.startsWith("WSL")).doesNotContain("Windows");
            assertThat(status.wslRow().isVisible()).isFalse();
            status.show(ResourceTextTest.full());
            assertThat(status.wslRow().isVisible()).isTrue();
            assertThat(visibleTexts()).contains("Windows", "WSL Ubuntu", "메모리 3.2/16.0 GB", "디스크 41.0/1007 GB");
            status.show(windows);
            assertThat(visibleTexts()).containsExactly("CPU 23%", "메모리 9.1/31.8 GB");
            assertThat(status.wslRow().isVisible()).isFalse();
            return null;
        });
    }

    @Test
    @DisplayName("우클릭 메뉴에서 디스크를 끄면 항목이 바로 사라지고 setItemVisible(DISK, false) 를 부른다")
    void menuHidesItem() {
        // given
        onEdt(() -> {
            status.show(ResourceTextTest.full());
            return null;
        });

        // when
        onEdt(() -> {
            checkbox(status.menu(), "디스크").doClick();
            return null;
        });

        // then
        assertThat(resources.visibility).containsExactly("DISK=false");
        assertThat(onEdt(this::visibleTexts)).doesNotContain("디스크 C: 44%").contains("CPU 23%");
        // 끄기 전에 잰 보고가 늦게 와도 다시 나타나지 않는다
        assertThat(onEdt(() -> {
                    status.show(ResourceTextTest.full());
                    return visibleTexts();
                }))
                .doesNotContain("디스크 C: 44%");
        assertThat(onEdt(() -> checkbox(status.menu(), "디스크").isSelected())).isFalse();
        assertThat(onEdt(() -> checkbox(status.menu(), "CPU").isSelected())).isTrue();
    }

    @Test
    @DisplayName("끈 항목을 메뉴에서 다시 켜면 setItemVisible(true) 를 부르고 다음 보고부터 보인다")
    void menuShowsItemAgain() {
        // given: 설정에서 디스크를 끈 보고
        ResourceReport withoutDisk = new ResourceReport(
                ResourceTextTest.full().sample(),
                ResourceTextTest.full().levels(),
                EnumSet.of(MonitorItem.CPU, MonitorItem.MEMORY, MonitorItem.WSL),
                Optional.empty());
        onEdt(() -> {
            status.show(withoutDisk);
            return null;
        });

        // when
        onEdt(() -> {
            checkbox(status.menu(), "디스크").doClick();
            return null;
        });

        // then
        assertThat(resources.visibility).containsExactly("DISK=true");
        assertThat(onEdt(() -> {
                    status.show(ResourceTextTest.full());
                    return visibleTexts();
                }))
                .contains("디스크 C: 44%");
    }

    @Test
    @DisplayName("설정이 바뀌면 메뉴로 끄고 켠 것보다 보고의 항목을 따른다")
    void settingsWin() {
        // given
        onEdt(() -> {
            status.show(ResourceTextTest.full());
            checkbox(status.menu(), "디스크").doClick();
            return null;
        });

        // when: 설정 파일이 항목을 바꿨다(ResourceWatcher 가 상태줄에서 끈 것을 덮는다)
        List<String> texts = onEdt(() -> {
            status.settingsChanged();
            status.show(ResourceTextTest.full());
            return visibleTexts();
        });

        // then
        assertThat(texts).contains("디스크 C: 44%");
    }

    @Test
    @DisplayName("CPU 항목을 누르면 openTool(CPU), 디스크를 누르면 openTool(DISK) 이다. 우클릭은 도구를 열지 않는다")
    void clickOpensTool() {
        // when
        onEdt(() -> {
            status.show(ResourceTextTest.full());
            click(label("CPU 23%"), MouseEvent.BUTTON1);
            click(label("디스크 C: 44%"), MouseEvent.BUTTON1);
            click(label("CPU 23%"), MouseEvent.BUTTON3);
            return null;
        });

        // then
        assertThat(resources.opened).containsExactly(MonitorItem.CPU, MonitorItem.DISK);
    }

    @Test
    @DisplayName("첫 줄 폭이 모자라면 디스크 → 메모리 순으로 숨기고 CPU 는 남긴다. WSL 줄은 제 폭으로 따로 줄인다(#286)")
    void fitsWidth() {
        onEdt(() -> {
            // given
            status.show(ResourceTextTest.full());

            // when
            status.fitWithin(1);

            // then
            assertThat(hostTexts()).containsExactly("Windows", "CPU 23%");
            assertThat(wslTexts()).containsExactly("WSL Ubuntu", "메모리 3.2/16.0 GB", "디스크 41.0/1007 GB");

            // when: WSL 줄이 좁음
            status.fitWslWithin(1);

            // then
            assertThat(wslTexts()).isEmpty();

            // when: 다시 넓어짐
            status.fitWithin(10_000);
            status.fitWslWithin(10_000);

            // then
            assertThat(hostTexts()).hasSize(4);
            assertThat(wslTexts()).hasSize(3);
            return null;
        });
    }

    @Test
    @DisplayName("WSL 메모리 그래프도 보고마다 쌓이고, 배포판이 바뀌면 새로 쌓는다(#286)")
    void wslGraphFollowsDistro() {
        onEdt(() -> {
            // given
            status.show(ResourceTextTest.full());
            status.show(ResourceTextTest.full());
            assertThat(graph(label("메모리 3.2/16.0 GB")).trend().values()).hasSize(2);

            // when: 다른 배포판
            ResourceReport debian = new ResourceReport(
                    new tanager.domain.monitor.ResourceSample(
                            ResourceTextTest.AT,
                            0.23,
                            8,
                            ResourceTextTest.gb(9.1, 31.8),
                            Optional.empty(),
                            Optional.of(new tanager.domain.monitor.WslUsage(
                                    "Debian", ResourceTextTest.gb(3.2, 16), ResourceTextTest.gb(41, 1007)))),
                    ResourceTextTest.full().levels(),
                    EnumSet.allOf(MonitorItem.class),
                    Optional.empty());
            status.show(debian);

            // then
            assertThat(visibleTexts()).contains("WSL Debian");
            assertThat(graph(label("메모리 3.2/16.0 GB")).trend().values()).hasSize(1);
            return null;
        });
    }

    @Test
    @DisplayName("실제 수집기: 항목을 누르면 SystemTools 가 열고, 메뉴로 모두 끄면 수집이 멈춘다")
    void withWatcher() {
        // given
        StateActor state = new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), Runnable::run);
        FakeResourceProbe probe = new FakeResourceProbe();
        RecordingSystemTools tools = new RecordingSystemTools();
        FakeScheduler scheduler = new FakeScheduler();
        FakeClock clock = FakeClock.atEpoch();
        ResourceWatcher watcher =
                new ResourceWatcher(state, probe, tools, scheduler, Runnable::run, clock, new DirectUiDispatcher());
        ResourceStatus live = onEdt(() -> new ResourceStatus(watcher, Locale.KOREA, ZoneOffset.UTC));
        Subscription subscription = onEdt(() -> {
            Subscription s = live.start();
            scheduler.advance(Duration.ZERO);
            return s;
        });

        // when: CPU 를 누름
        onEdt(() -> {
            click(labelIn(live, "CPU 10%"), MouseEvent.BUTTON1);
            return null;
        });

        // then
        assertThat(tools.opened()).containsExactly(MonitorItem.CPU);

        // when: 네 항목을 모두 끔
        int before = onEdt(() -> {
            JPopupMenu menu = live.menu();
            for (String name : List.of("CPU", "메모리", "디스크", "WSL")) {
                checkbox(menu, name).doClick();
            }
            return probe.hostCalls();
        });
        onEdt(() -> {
            for (int s = 0; s < 10; s++) {
                clock.advance(Duration.ofSeconds(1));
                scheduler.advance(Duration.ofSeconds(1));
            }
            return null;
        });

        // then
        assertThat(probe.hostCalls()).isEqualTo(before);
        assertThat(onEdt(() -> visibleTextsIn(live))).isEmpty();
        subscription.cancel();
    }

    // --- 도우미

    private List<String> visibleTexts() {
        return visibleTextsIn(status);
    }

    private List<String> hostTexts() {
        return texts(status.component());
    }

    private List<String> wslTexts() {
        return status.wslRow().isVisible() ? texts(status.wslRow()) : List.of();
    }

    // 첫 줄(Windows) 다음 둘째 줄(WSL, 보일 때만)
    private static List<String> visibleTextsIn(ResourceStatus target) {
        List<String> texts = new ArrayList<>(texts(target.component()));
        if (target.wslRow().isVisible()) {
            texts.addAll(texts(target.wslRow()));
        }
        return texts;
    }

    private static List<String> texts(java.awt.Container row) {
        List<String> texts = new ArrayList<>();
        for (Component child : row.getComponents()) {
            if (child instanceof JLabel label && label.isVisible()) {
                texts.add(label.getText());
            }
        }
        return texts;
    }

    private int totalWidth() {
        int width = 0;
        for (Component child : status.component().getComponents()) {
            if (child.isVisible()) {
                width += child.getPreferredSize().width;
            }
        }
        return width;
    }

    private static Sparkline graph(JLabel label) {
        assertThat(label.getIcon()).as(label.getText()).isInstanceOf(Sparkline.class);
        return (Sparkline) label.getIcon();
    }

    private JLabel label(String text) {
        return labelIn(status, text);
    }

    private static JLabel labelIn(ResourceStatus target, String text) {
        List<Component> children = new ArrayList<>(List.of(target.component().getComponents()));
        if (target.wslRow().isVisible()) {
            children.addAll(List.of(target.wslRow().getComponents()));
        }
        for (Component child : children) {
            if (child instanceof JLabel label
                    && label.isVisible()
                    && label.getText().equals(text)) {
                return label;
            }
        }
        throw new AssertionError("항목 없음: " + text + " — " + visibleTextsIn(target));
    }

    private static JCheckBoxMenuItem checkbox(JPopupMenu menu, String text) {
        for (Component child : menu.getComponents()) {
            if (child instanceof JCheckBoxMenuItem item && item.getText().equals(text)) {
                return item;
            }
        }
        throw new AssertionError("메뉴 항목 없음: " + text);
    }

    private static void click(JLabel label, int button) {
        int modifiers = button == MouseEvent.BUTTON1 ? MouseEvent.BUTTON1_DOWN_MASK : MouseEvent.BUTTON3_DOWN_MASK;
        for (int id : new int[] {MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED}) {
            label.dispatchEvent(new MouseEvent(
                    label, id, 0L, id == MouseEvent.MOUSE_CLICKED ? 0 : modifiers, 2, 2, 1, false, button));
        }
    }

    private static void install(LookAndFeel laf) {
        try {
            UIManager.setLookAndFeel(laf);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static <T> T onEdt(Supplier<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(action.get());
                } catch (Throwable t) {
                    failure.set(t);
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

    /** 끄고 켠 항목과 연 도구를 기록만 하는 유스케이스. */
    private static final class RecordingResources implements WatchResourcesUseCase {
        final List<String> visibility = new ArrayList<>();
        final List<MonitorItem> opened = new ArrayList<>();

        @Override
        public Subscription subscribe(Consumer<ResourceReport> listener) {
            return () -> {};
        }

        @Override
        public void setItemVisible(MonitorItem item, boolean visible) {
            visibility.add(item + "=" + visible);
        }

        @Override
        public void openTool(MonitorItem item) {
            opened.add(item);
        }
    }
}
