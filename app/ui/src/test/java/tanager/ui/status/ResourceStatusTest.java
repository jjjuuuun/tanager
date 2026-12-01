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
import javax.swing.JComponent;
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
import tanager.domain.history.OsFamily;
import tanager.domain.history.WorkHistory;
import tanager.domain.monitor.ResourceLevels;
import tanager.domain.monitor.Thresholds;
import tanager.domain.monitor.UsageLevel;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.SoftLightLaf;
import tanager.ui.theme.ThemeColors;

/** 상태줄 리소스 항목(Swing, FR-MON-01 · 03 · 04, #188 · #290). 한 줄: [호스트 태그] 항목들 │ [WSL 태그] 항목들. 모두 EDT 에서 돈다. */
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
    @DisplayName("보고를 받으면 항목마다 글자 · 툴팁을 보이고, 명칭은 보조 글자색 · 낮음 값은 ok 색이다")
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
                        "메모리 9.1/31.8 GB (29%)",
                        "디스크 C: 210/476 GB (44%)",
                        "|",
                        "WSL Ubuntu",
                        "CPU 12%",
                        "메모리 3.2/16.0 GB (20%)",
                        "디스크 41.0/1007 GB (4%)");
        onEdt(() -> {
            ResourceStatus.ItemView cpu = item("CPU 23%");
            assertThat(cpu.nameLabel().getForeground()).isEqualTo(ThemeColors.get(ColorToken.MUTED));
            assertThat(cpu.valueLabel().getForeground()).isEqualTo(ThemeColors.get(ColorToken.OK));
            assertThat(cpu.valueLabel().getToolTipText()).startsWith("<html>").contains("CPU 사용률 23% · 코어 8개");
            assertThat(cpu.nameLabel().getToolTipText())
                    .isEqualTo(cpu.valueLabel().getToolTipText());
            return null;
        });
    }

    @Test
    @DisplayName("메모리가 위험이면 글자와 그래프가 bad 토큰 색이고 툴팁에 사용 가능 메모리가 있다. 낮음 CPU 그래프는 ok 색이다")
    void warnColor() {
        // given
        ResourceReport report = ResourceTextTest.report(
                ResourceTextTest.host(0.23, ResourceTextTest.gb(28, 32)),
                new ResourceLevels(
                        UsageLevel.LOW,
                        UsageLevel.CRITICAL,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty()),
                EnumSet.of(MonitorItem.CPU, MonitorItem.MEMORY));

        // when / then
        onEdt(() -> {
            status.show(report);
            ResourceStatus.ItemView memory = item("메모리 28.0/32.0 GB (88%)");
            assertThat(memory.valueLabel().getForeground()).isEqualTo(ThemeColors.get(ColorToken.BAD));
            assertThat(graph(memory).line()).isEqualTo(ThemeColors.get(ColorToken.BAD));
            assertThat(memory.valueLabel().getToolTipText()).contains("사용 가능 4.0 GB");
            assertThat(graph(item("CPU 23%")).line()).isEqualTo(ThemeColors.get(ColorToken.OK));
            return null;
        });
    }

    @Test
    @DisplayName("항목은 명칭 → 그래프 → 값 순이다. 그래프는 CPU · 메모리(Windows · WSL)에만 있다(#286, #290, #295)")
    void nameGraphValue() {
        onEdt(() -> {
            status.show(ResourceTextTest.full());
            for (String text : List.of("CPU 23%", "메모리 9.1/31.8 GB (29%)", "CPU 12%", "메모리 3.2/16.0 GB (20%)")) {
                ResourceStatus.ItemView view = item(text);
                List<Component> parts = List.of(view.getComponents());
                assertThat(parts.indexOf(view.nameLabel())).as(text).isLessThan(parts.indexOf(view.valueLabel()));
                assertThat(view.nameLabel().getIcon()).as(text).isNull();
                assertThat(view.valueLabel().getIcon()).as(text).isInstanceOf(Sparkline.class);
                assertThat(view.valueLabel().getHorizontalTextPosition())
                        .as(text)
                        .isEqualTo(SwingConstants.TRAILING);
            }
            assertThat(item("CPU 23%").nameLabel().getText()).isEqualTo("CPU");
            assertThat(item("CPU 23%").valueLabel().getText()).isEqualTo("23%");
            assertThat(graph(item("메모리 9.1/31.8 GB (29%)")).line()).isEqualTo(ThemeColors.get(ColorToken.OK));
            for (String text : List.of("디스크 C: 210/476 GB (44%)", "디스크 41.0/1007 GB (4%)")) {
                assertThat(item(text).valueLabel().getIcon()).as(text).isNull();
            }
            return null;
        });
    }

    @Test
    @DisplayName("묶음 구분선은 1px · 상태줄 높이의 60~70% · 좌우 여백 10~12px 이고 테마 별칭 색이다 — 다크 · 라이트(#295)")
    void dividerIsVisible() {
        onEdt(() -> {
            // given: 상태줄과 같은 높이 28px
            status.show(ResourceTextTest.full());
            JComponent bar = status.component();
            for (LookAndFeel laf : List.of(new SoftDarkLaf(), new SoftLightLaf())) {
                install(laf);
                SwingUtilities.updateComponentTreeUI(bar);
                bar.setSize(2_000, 28);
                bar.doLayout();
                ResourceStatus.Divider divider = divider();

                // when
                java.awt.Rectangle line = divider.lineBounds();

                // then
                assertThat(divider.getHeight()).as("상태줄 높이를 다 받는다").isEqualTo(28);
                assertThat(line.width).isEqualTo(1);
                assertThat(line.height / 28.0).isBetween(0.6, 0.7);
                assertThat(line.y + line.height / 2.0).isCloseTo(14.0, org.assertj.core.api.Assertions.within(1.0));
                assertThat(line.x).isBetween(10, 12);
                assertThat(divider.getWidth() - line.x - line.width).isBetween(10, 12);
                assertThat(divider.line()).isNotNull().isEqualTo(UIManager.getColor("Tanager.status.divider"));
                assertThat(divider.line()).isNotEqualTo(ThemeColors.get(ColorToken.BORDER));
            }
            return null;
        });
    }

    @Test
    @DisplayName("항목 사이 간격은 항목 안(명칭 · 값 사이) 간격보다 넓다(#290)")
    void gapBetweenItemsIsWider() {
        onEdt(() -> {
            status.show(ResourceTextTest.full());
            ResourceStatus.ItemView memory = item("메모리 9.1/31.8 GB (29%)");
            int inner = memory.valueLabel().getInsets().left;
            assertThat(memory.getInsets().left).isGreaterThan(inner * 2);
            return null;
        });
    }

    @Test
    @DisplayName("[Windows] · [WSL 배포판] 은 둥근 태그다 — 작은 글자, 서로 다른 옅은 토큰 바탕, 다크 · 라이트 모두(#290)")
    void tags() {
        onEdt(() -> {
            status.show(ResourceTextTest.full());
            for (LookAndFeel laf : List.of(new SoftDarkLaf(), new SoftLightLaf())) {
                install(laf);
                SwingUtilities.updateComponentTreeUI(status.component());
                ResourceStatus.Tag host = tag("Windows");
                ResourceStatus.Tag wsl = tag("WSL Ubuntu");
                assertThat(host.fill()).isEqualTo(ThemeColors.mix(ColorToken.HEADER, ColorToken.ACCENT, 0.2));
                assertThat(wsl.fill()).isEqualTo(ThemeColors.mix(ColorToken.HEADER, ColorToken.MUTED, 0.2));
                assertThat(host.fill()).isNotEqualTo(wsl.fill());
                assertThat(host.getForeground()).isEqualTo(ThemeColors.get(ColorToken.TEXT));
                assertThat(host.getFont().getSize2D())
                        .isLessThan(item("CPU 23%").nameLabel().getFont().getSize2D());
                assertThat(host.getToolTipText()).contains("Windows — 이 묶음은 이 컴퓨터 전체의 CPU · 메모리 · 디스크다");
            }
            return null;
        });
    }

    @Test
    @DisplayName("호스트 태그 이름은 플랫폼이 준 OS 계열에서 온다 — macOS 면 [macOS](#290)")
    void hostTagFromPlatform() {
        // given
        resources.family = OsFamily.MACOS;
        ResourceStatus mac = onEdt(() -> new ResourceStatus(resources, Locale.KOREA, ZoneOffset.UTC));

        // when
        List<String> texts = onEdt(() -> {
            mac.show(ResourceTextTest.report(
                    ResourceTextTest.host(0.23, ResourceTextTest.gb(9.1, 31.8)),
                    ResourceTextTest.normal(),
                    EnumSet.of(MonitorItem.CPU)));
            return visibleTextsIn(mac);
        });

        // then
        assertThat(texts).containsExactly("macOS", "CPU 23%");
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
            assertThat(graph(item("CPU 30%")).trend().values()).containsExactly(0.1, 0.2, 0.3);
            assertThat(graph(item("메모리 8.0/32.0 GB (25%)")).trend().values()).containsExactly(0.25, 0.25, 0.25);

            // when
            for (int i = 0; i < 70; i++) {
                status.show(ResourceTextTest.full());
            }

            // then
            assertThat(graph(item("CPU 23%")).trend().values()).hasSize(UsageTrend.CAPACITY);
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
                    Optional.empty(),
                    Thresholds.DEFAULT);
            status.show(withoutCpu);
            checkbox(status.menu(), "CPU").doClick();
            status.show(ResourceTextTest.full());

            // then
            assertThat(graph(item("CPU 23%")).trend().values()).hasSize(1);
            assertThat(graph(item("메모리 9.1/31.8 GB (29%)")).trend().values()).hasSize(4);
            return null;
        });
    }

    @Test
    @DisplayName("폭이 글자에는 맞고 그래프까지는 모자라면 그래프만 숨기고 항목은 모두 보인다(#286)")
    void fitHidesGraphsFirst() {
        onEdt(() -> {
            // given
            status.show(ResourceTextTest.full());
            status.fitWithin(10_000);
            int withGraphs = totalWidth();

            // when
            status.fitWithin(withGraphs - 1);

            // then
            assertThat(visibleTexts()).hasSize(9);
            assertThat(item("CPU 23%").valueLabel().getIcon()).isNull();
            assertThat(item("메모리 9.1/31.8 GB (29%)").valueLabel().getIcon()).isNull();
            assertThat(item("메모리 3.2/16.0 GB (20%)").valueLabel().getIcon()).isNull();
            assertThat(totalWidth()).isLessThan(withGraphs);

            // when: 다시 넓어짐
            status.fitWithin(withGraphs);

            // then
            assertThat(item("CPU 23%").valueLabel().getIcon()).isInstanceOf(Sparkline.class);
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
                        UsageLevel.LOW,
                        UsageLevel.CRITICAL,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty()),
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
            assertThat(item("CPU 23%").valueLabel().getForeground()).isEqualTo(ThemeColors.get(ColorToken.OK));
            assertThat(item("CPU 23%").nameLabel().getForeground()).isEqualTo(ThemeColors.get(ColorToken.MUTED));
            ResourceStatus.ItemView memory = item("메모리 28.0/32.0 GB (88%)");
            assertThat(memory.valueLabel().getForeground()).isEqualTo(ThemeColors.get(ColorToken.BAD));
            assertThat(graph(memory).line()).isEqualTo(ThemeColors.get(ColorToken.BAD));
            return null;
        });
    }

    @Test
    @DisplayName("한 줄이다. [Windows] 태그는 늘 있고, WSL 값이 있을 때만 구분선 · [WSL 배포판] 묶음이 붙는다(#286, #290)")
    void wslFollowsFocus() {
        // given
        ResourceReport windows = ResourceTextTest.report(
                ResourceTextTest.host(0.23, ResourceTextTest.gb(9.1, 31.8)),
                ResourceTextTest.normal(),
                EnumSet.allOf(MonitorItem.class));

        // when / then
        onEdt(() -> {
            status.show(windows);
            assertThat(visibleTexts()).containsExactly("Windows", "CPU 23%", "메모리 9.1/31.8 GB (29%)");
            status.show(ResourceTextTest.full());
            assertThat(visibleTexts())
                    .containsSubsequence(
                            "Windows",
                            "CPU 23%",
                            "|",
                            "WSL Ubuntu",
                            "CPU 12%",
                            "메모리 3.2/16.0 GB (20%)",
                            "디스크 41.0/1007 GB (4%)");
            status.show(windows);
            assertThat(visibleTexts()).containsExactly("Windows", "CPU 23%", "메모리 9.1/31.8 GB (29%)");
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
        assertThat(onEdt(this::visibleTexts))
                .doesNotContain("디스크 C: 210/476 GB (44%)")
                .contains("CPU 23%");
        // 끄기 전에 잰 보고가 늦게 와도 다시 나타나지 않는다
        assertThat(onEdt(() -> {
                    status.show(ResourceTextTest.full());
                    return visibleTexts();
                }))
                .doesNotContain("디스크 C: 210/476 GB (44%)");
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
                Optional.empty(),
                Thresholds.DEFAULT);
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
                .contains("디스크 C: 210/476 GB (44%)");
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
        assertThat(texts).contains("디스크 C: 210/476 GB (44%)");
    }

    @Test
    @DisplayName("CPU 항목을 누르면 openTool(CPU), 디스크를 누르면 openTool(DISK) 이다. 우클릭은 도구를 열지 않는다")
    void clickOpensTool() {
        // when
        onEdt(() -> {
            status.show(ResourceTextTest.full());
            click(item("CPU 23%"), MouseEvent.BUTTON1);
            click(item("디스크 C: 210/476 GB (44%)"), MouseEvent.BUTTON1);
            click(item("CPU 23%"), MouseEvent.BUTTON3);
            return null;
        });

        // then
        assertThat(resources.opened).containsExactly(MonitorItem.CPU, MonitorItem.DISK);
    }

    @Test
    @DisplayName("폭이 모자라면 그래프 → 괄호 퍼센트 → WSL 디스크 → Windows 디스크 → WSL 묶음 → 메모리 순으로 숨긴다. 태그는 묶음이 보이는 한 남는다(#290, #313)")
    void fitsWidth() {
        onEdt(() -> {
            // given
            status.show(ResourceTextTest.full());
            status.fitWithin(10_000);
            int full = totalWidth();
            int graphs = graphsWidth();

            // when: 그래프를 빼면 꼭 맞는 폭
            status.fitWithin(full - graphs);

            // then: 퍼센트는 남는다
            assertThat(visibleTexts())
                    .containsExactly(
                            "Windows",
                            "CPU 23%",
                            "메모리 9.1/31.8 GB (29%)",
                            "디스크 C: 210/476 GB (44%)",
                            "|",
                            "WSL Ubuntu",
                            "CPU 12%",
                            "메모리 3.2/16.0 GB (20%)",
                            "디스크 41.0/1007 GB (4%)");

            // when: 1px 더 좁음
            status.fitWithin(full - graphs - 1);

            // then: 항목은 모두 남고 메모리 · 디스크의 괄호 퍼센트만 빠진다
            assertThat(visibleTexts())
                    .containsExactly(
                            "Windows",
                            "CPU 23%",
                            "메모리 9.1/31.8 GB",
                            "디스크 C: 210/476 GB",
                            "|",
                            "WSL Ubuntu",
                            "CPU 12%",
                            "메모리 3.2/16.0 GB",
                            "디스크 41.0/1007 GB");
            int brief = totalWidth();
            int wslDisk = item("디스크 41.0/1007 GB").getPreferredSize().width;

            // when: 퍼센트 없이도 WSL 디스크만큼 모자람
            status.fitWithin(brief - wslDisk);

            // then
            assertThat(visibleTexts())
                    .containsExactly(
                            "Windows",
                            "CPU 23%",
                            "메모리 9.1/31.8 GB",
                            "디스크 C: 210/476 GB",
                            "|",
                            "WSL Ubuntu",
                            "CPU 12%",
                            "메모리 3.2/16.0 GB");

            // when: 더 좁음
            status.fitWithin(1);

            // then: 호스트 태그와 CPU 는 남는다
            assertThat(visibleTexts()).containsExactly("Windows", "CPU 23%");

            // when: 다시 넓어짐
            status.fitWithin(10_000);

            // then: 퍼센트 · 그래프도 돌아온다
            assertThat(visibleTexts()).hasSize(9).contains("메모리 9.1/31.8 GB (29%)", "디스크 41.0/1007 GB (4%)");
            assertThat(totalWidth()).isEqualTo(full);
            return null;
        });
    }

    @Test
    @DisplayName("메뉴로 Windows 항목을 모두 끄면 [Windows] 태그 · 구분선도 없고 WSL 묶음만 남는다(#290)")
    void hostTagFollowsHostItems() {
        onEdt(() -> {
            // given
            status.show(ResourceTextTest.full());

            // when
            for (String name : List.of("CPU", "메모리", "디스크")) {
                checkbox(status.menu(), name).doClick();
            }

            // then
            assertThat(visibleTexts())
                    .containsExactly("WSL Ubuntu", "CPU 12%", "메모리 3.2/16.0 GB (20%)", "디스크 41.0/1007 GB (4%)");
            return null;
        });
    }

    @Test
    @DisplayName("WSL CPU · 메모리 그래프도 보고마다 쌓이고, 배포판이 바뀌면 새로 쌓는다(#286, #295)")
    void wslGraphFollowsDistro() {
        onEdt(() -> {
            // given
            status.show(ResourceTextTest.full());
            status.show(ResourceTextTest.full());
            assertThat(graph(item("메모리 3.2/16.0 GB (20%)")).trend().values()).hasSize(2);
            assertThat(graph(item("CPU 12%")).trend().values()).containsExactly(0.12, 0.12);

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
                    Optional.empty(),
                    Thresholds.DEFAULT);
            status.show(debian);

            // then
            assertThat(visibleTexts()).contains("WSL Debian").doesNotContain("CPU 12%");
            assertThat(graph(item("메모리 3.2/16.0 GB (20%)")).trend().values()).hasSize(1);
            return null;
        });
    }

    @Test
    @DisplayName("다시 쓴(새로 재지 않은) WSL 값은 WSL 그래프에 쌓지 않는다 — 호스트 그래프는 보고마다 쌓인다")
    void reusedWslValueDoesNotStack() {
        onEdt(() -> {
            // given
            status.show(ResourceTextTest.full());

            // when: 다음 두 주기는 WSL 을 새로 재지 않고 앞 값을 다시 쓴다
            ResourceReport full = ResourceTextTest.full();
            ResourceReport reused = new ResourceReport(
                    full.sample(), full.levels(), full.items(), full.wslUnavailable(), full.thresholds(), false);
            status.show(reused);
            status.show(reused);

            // then
            assertThat(visibleTexts()).contains("CPU 12%", "메모리 3.2/16.0 GB (20%)");
            assertThat(graph(item("CPU 12%")).trend().values()).containsExactly(0.12);
            assertThat(graph(item("메모리 3.2/16.0 GB (20%)")).trend().values()).hasSize(1);
            assertThat(graph(item("CPU 23%")).trend().values()).hasSize(3);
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
            click(itemIn(live, "CPU 10%"), MouseEvent.BUTTON1);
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

    // 보이는 부품을 왼쪽부터: 태그 · 항목은 글자, 구분선은 "|"
    private static List<String> visibleTextsIn(ResourceStatus target) {
        List<String> texts = new ArrayList<>();
        for (Component child : target.component().getComponents()) {
            if (!child.isVisible()) {
                continue;
            }
            if (child instanceof ResourceStatus.Tag tag) {
                texts.add(tag.getText());
            } else if (child instanceof ResourceStatus.ItemView view) {
                texts.add(view.text());
            } else if (child instanceof ResourceStatus.Divider) {
                texts.add("|");
            }
        }
        return texts;
    }

    private ResourceStatus.Divider divider() {
        for (Component child : status.component().getComponents()) {
            if (child instanceof ResourceStatus.Divider divider) {
                return divider;
            }
        }
        throw new AssertionError("구분선이 없다");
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

    // 보이는 그래프들의 폭(아이콘 + 간격)
    private int graphsWidth() {
        int width = 0;
        for (Component child : status.component().getComponents()) {
            if (child.isVisible()
                    && child instanceof ResourceStatus.ItemView view
                    && view.valueLabel().getIcon() != null) {
                width += view.valueLabel().getIcon().getIconWidth()
                        + view.valueLabel().getIconTextGap();
            }
        }
        return width;
    }

    private static Sparkline graph(ResourceStatus.ItemView view) {
        assertThat(view.valueLabel().getIcon()).as(view.text()).isInstanceOf(Sparkline.class);
        return (Sparkline) view.valueLabel().getIcon();
    }

    private ResourceStatus.ItemView item(String text) {
        return itemIn(status, text);
    }

    private static ResourceStatus.ItemView itemIn(ResourceStatus target, String text) {
        for (Component child : target.component().getComponents()) {
            if (child instanceof ResourceStatus.ItemView view
                    && view.isVisible()
                    && view.text().equals(text)) {
                return view;
            }
        }
        throw new AssertionError("항목 없음: " + text + " — " + visibleTextsIn(target));
    }

    private ResourceStatus.Tag tag(String text) {
        for (Component child : status.component().getComponents()) {
            if (child instanceof ResourceStatus.Tag tag
                    && tag.isVisible()
                    && tag.getText().equals(text)) {
                return tag;
            }
        }
        throw new AssertionError("태그 없음: " + text + " — " + visibleTexts());
    }

    private static JCheckBoxMenuItem checkbox(JPopupMenu menu, String text) {
        for (Component child : menu.getComponents()) {
            if (child instanceof JCheckBoxMenuItem item && item.getText().equals(text)) {
                return item;
            }
        }
        throw new AssertionError("메뉴 항목 없음: " + text);
    }

    private static void click(ResourceStatus.ItemView view, int button) {
        click(view.nameLabel(), button);
    }

    private static void click(JComponent label, int button) {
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
        OsFamily family = OsFamily.WINDOWS;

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

        @Override
        public OsFamily hostFamily() {
            return family;
        }
    }
}
