package tanager.ui.status;

import java.awt.Cursor;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import tanager.application.port.in.ResourceReport;
import tanager.application.port.in.WatchResourcesUseCase;
import tanager.application.port.out.MonitorItem;
import tanager.application.port.out.Subscription;
import tanager.domain.monitor.UsageLevel;
import tanager.ui.html.Html;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 상태줄의 리소스 항목들(FR-MON-01 · 03 · 04, #188). 두 줄이다(#286): 첫 줄 = Windows 의 CPU · 메모리 · 디스크(상태줄 오른쪽), 둘째 줄 =
 * WSL 배포판의 메모리 · 디스크({@link #wslRow()}, WSL 값이 있을 때만 — 수집기가 WSL 창이 열려 있을 때만 잰다). 두 줄일 때만 줄 이름표
 * "Windows" · "WSL 배포판" 을 단다. CPU · 메모리는 이름표 앞에 최근 사용률 그래프를 단다. 누르면 OS 도구를 열고, 우클릭 메뉴로 항목을 끄고
 * 켠다(그 수집도 멈춘다). 폭이 모자라면 줄마다 {@link StatusFit} 순서로 숨긴다. EDT 에서만 만진다 — 보고는 유스케이스가 UI 스레드로 보낸다.
 */
public final class ResourceStatus {
    private static final int GAP = 14;

    private final WatchResourcesUseCase resources;
    private final Locale locale;
    private final ZoneId zone;
    private final MouseAdapter popup = new PopupTrigger();
    private final Row host = new Row();
    private final Row wsl = new Row();
    // 두 줄일 때만 보이는 첫 줄 이름표. 누르면 CPU 처럼 작업 관리자를 연다
    private final ItemLabel hostName = new ItemLabel();
    private Optional<ResourceReport> last = Optional.empty();
    // 메뉴로 끄고 켠 것. 그 전에 잰 보고가 늦게 와도 되살리지 않게, 보고의 항목이 같아질 때까지 보고보다 앞선다
    private final Map<MonitorItem, Boolean> pending = new EnumMap<>(MonitorItem.class);
    // 그래프의 최근 표본(#286). 보고마다 하나씩 쌓고, 꺼진 항목은 버려 다시 켜면 새로 쌓는다. WSL 은 VM 메모리이고 배포판이 바뀌면 새로 쌓는다
    private final Map<MonitorItem, UsageTrend> trends = new EnumMap<>(MonitorItem.class);
    private Optional<String> trendDistro = Optional.empty();

    /**
     * @param locale 화면 언어(앱은 표시 언어)
     * @param zone 마지막 갱신 시각을 보일 시간대
     */
    public ResourceStatus(WatchResourcesUseCase resources, Locale locale, ZoneId zone) {
        this.resources = Objects.requireNonNull(resources, "resources");
        this.locale = Objects.requireNonNull(locale, "locale");
        this.zone = Objects.requireNonNull(zone, "zone");
        host.panel.add(hostName);
        hostName.setVisible(false);
        // 둘째 줄은 오른쪽에 붙인다 — 첫 줄의 리소스 항목과 끝이 맞는다
        wsl.panel.add(Box.createHorizontalGlue());
        wsl.panel.setVisible(false);
        wsl.panel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                fitWslWithin(wsl.panel.getWidth());
            }
        });
    }

    /** 상태줄 첫 줄 오른쪽에 놓을 부품(Windows 항목). */
    public JComponent component() {
        return host.panel;
    }

    /** 상태줄 둘째 줄(WSL 항목). WSL 값이 있을 때만 보이고, 줄 전체 폭을 쓴다. */
    public JComponent wslRow() {
        return wsl.panel;
    }

    /** 보고 구독을 시작한다. 해제하면 (다른 구독이 없을 때) 수집도 멈춘다. */
    public Subscription start() {
        return resources.subscribe(this::show);
    }

    /** {@code target} 을 우클릭해도 항목 메뉴가 뜬다(항목을 모두 꺼 빈 상태줄에서도 다시 켤 수 있게). */
    public void installMenu(JComponent target) {
        target.addMouseListener(popup);
    }

    /** 한 주기의 보고를 그린다. */
    public void show(ResourceReport report) {
        last = Optional.of(report);
        pending.entrySet().removeIf(entry -> report.items().contains(entry.getKey()) == entry.getValue());
        Set<MonitorItem> shown = effectiveItems();
        record(MonitorItem.CPU, shown.contains(MonitorItem.CPU), report.sample().cpuLoad());
        record(
                MonitorItem.MEMORY,
                shown.contains(MonitorItem.MEMORY),
                report.sample().memory().ratio());
        Optional<String> distro = report.sample().wsl().map(w -> w.distro());
        if (!distro.equals(trendDistro)) {
            trends.remove(MonitorItem.WSL);
            trendDistro = distro;
        }
        report.sample()
                .wsl()
                .ifPresent(w -> record(
                        MonitorItem.WSL,
                        shown.contains(MonitorItem.WSL),
                        w.vmMemory().ratio()));
        render();
    }

    private void record(MonitorItem item, boolean shown, double ratio) {
        if (shown) {
            trends.put(item, trends.getOrDefault(item, UsageTrend.empty()).with(ratio));
        } else {
            trends.remove(item);
        }
    }

    /** 첫 줄 리소스 항목이 쓸 수 있는 폭(px). 모자라면 그래프 → 디스크 → 메모리 순으로 숨긴다. */
    public void fitWithin(int width) {
        host.available = Math.max(0, width);
        fitHost();
    }

    /** 둘째 줄(WSL)이 쓸 수 있는 폭(px). 모자라면 그래프 → WSL 항목 전체 순으로 숨긴다. 줄 크기가 바뀌면 스스로 부른다. */
    void fitWslWithin(int width) {
        wsl.available = Math.max(0, width);
        wsl.fit(0);
    }

    /** 설정을 다시 읽었다 — 설정의 항목이 상태줄에서 끄고 켠 것을 덮으므로(ResourceWatcher) 메뉴로 바꾼 것을 잊는다. */
    public void settingsChanged() {
        pending.clear();
        render();
    }

    /** 항목마다 보이기 · 숨기기를 고르는 메뉴. */
    JPopupMenu menu() {
        Set<MonitorItem> shown = effectiveItems();
        JPopupMenu menu = new JPopupMenu();
        for (MonitorItem item : MonitorItem.values()) {
            JCheckBoxMenuItem row = new JCheckBoxMenuItem(name(item), shown.contains(item));
            row.addActionListener(e -> toggle(item, row.isSelected()));
            menu.add(row);
        }
        return menu;
    }

    private void toggle(MonitorItem item, boolean visible) {
        pending.put(item, visible);
        resources.setItemVisible(item, visible);
        render();
    }

    private Set<MonitorItem> effectiveItems() {
        Set<MonitorItem> items = EnumSet.noneOf(MonitorItem.class);
        last.ifPresent(report -> items.addAll(report.items()));
        pending.forEach((item, visible) -> {
            if (visible) {
                items.add(item);
            } else {
                items.remove(item);
            }
        });
        return items;
    }

    private void render() {
        List<ItemText> items = last.map(report -> ResourceText.format(
                        new ResourceReport(report.sample(), report.levels(), effectiveItems(), report.wslUnavailable()),
                        locale,
                        zone))
                .orElse(List.of());
        List<ItemText> hostItems = new ArrayList<>();
        List<ItemText> wslItems = new ArrayList<>();
        for (ItemText item : items) {
            (item.item() == MonitorItem.WSL ? wslItems : hostItems).add(item);
        }
        host.render(hostItems);
        wsl.render(wslItems);
        boolean twoRows = !wslItems.isEmpty();
        wsl.panel.setVisible(twoRows);
        hostName.display(new ItemText(
                MonitorItem.CPU,
                Msg.STATUS_ROW_WINDOWS.text(),
                UsageLevel.NORMAL,
                false,
                List.of(Msg.STATUS_TIP_ROW_WINDOWS.text(), Msg.STATUS_TIP_CLICK.text())));
        hostName.setVisible(twoRows && !hostItems.isEmpty());
        fitHost();
        wsl.fit(0);
    }

    private void fitHost() {
        host.fit(hostName.isVisible() ? hostName.getPreferredSize().width : 0);
    }

    private static String name(MonitorItem item) {
        return switch (item) {
            case CPU -> Msg.STATUS_MENU_CPU.text();
            case MEMORY -> Msg.STATUS_MENU_MEMORY.text();
            case DISK -> Msg.STATUS_MENU_DISK.text();
            case WSL -> Msg.STATUS_MENU_WSL.text();
        };
    }

    /** 한 줄의 항목들. 줄 이름표(첫 줄의 "Windows")는 이 목록 밖이다. */
    private final class Row {
        private final JPanel panel = new JPanel();
        private final List<ItemLabel> labels = new ArrayList<>();
        private int available = Integer.MAX_VALUE;

        Row() {
            panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));
            panel.setOpaque(false);
            panel.addMouseListener(popup);
        }

        void render(List<ItemText> items) {
            while (labels.size() < items.size()) {
                ItemLabel label = new ItemLabel();
                labels.add(label);
                panel.add(label);
            }
            while (labels.size() > items.size()) {
                panel.remove(labels.removeLast());
            }
            for (int i = 0; i < items.size(); i++) {
                labels.get(i).display(items.get(i));
            }
        }

        // reserved = 줄 이름표처럼 숨기지 않는 몫
        void fit(int reserved) {
            List<StatusFit.Width> widths = new ArrayList<>();
            for (ItemLabel label : labels) {
                widths.add(new StatusFit.Width(label.item, label.textWidth(), label.graphWidth()));
            }
            StatusFit.Fit fit = StatusFit.fit(widths, Math.max(0, available - reserved));
            for (ItemLabel label : labels) {
                label.setVisible(fit.items().contains(label.item));
                label.showGraph(fit.graphs());
            }
            panel.revalidate();
            panel.repaint();
        }
    }

    // Windows 는 놓을 때, macOS 는 누를 때가 팝업 신호다
    private final class PopupTrigger extends MouseAdapter {
        @Override
        public void mousePressed(MouseEvent e) {
            maybeShow(e);
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            maybeShow(e);
        }

        private void maybeShow(MouseEvent e) {
            if (e.isPopupTrigger()) {
                menu().show(e.getComponent(), e.getX(), e.getY());
            }
        }
    }

    /** 항목 하나. 색은 토큰으로 들고 테마가 바뀌면(updateUI) 새 테마에서 다시 읽는다. */
    private final class ItemLabel extends JLabel {
        private MonitorItem item = MonitorItem.CPU;
        private ColorToken token = ColorToken.MUTED;
        private Optional<Sparkline> graph = Optional.empty();

        ItemLabel() {
            setBorder(new EmptyBorder(0, GAP, 0, 0));
            setIconTextGap(6);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(popup);
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        resources.openTool(item);
                    }
                }
            });
        }

        void display(ItemText text) {
            item = text.item();
            token = text.level() == UsageLevel.WARN ? ColorToken.WARN : ColorToken.MUTED;
            setText(text.text());
            setForeground(ThemeColors.get(token));
            graph = text.graph()
                    ? Optional.of(new Sparkline(trends.getOrDefault(item, UsageTrend.empty()), text.level()))
                    : Optional.empty();
            setIcon(graph.orElse(null));
            setToolTipText(Html.lines(text.tooltip()));
        }

        // 그래프는 이름표 앞(아이콘 자리)에 붙는다. 폭은 그래프를 뺀 글자 몫과 그래프 몫으로 나눠 StatusFit 에 준다
        int graphWidth() {
            return graph.map(icon -> icon.getIconWidth() + getIconTextGap()).orElse(0);
        }

        int textWidth() {
            int width = getPreferredSize().width;
            return getIcon() == null ? width : width - graphWidth();
        }

        void showGraph(boolean shown) {
            setIcon(shown ? graph.orElse(null) : null);
        }

        // 부모 생성자가 필드보다 먼저 부른다 — 그때 token 은 아직 없다
        @Override
        public void updateUI() {
            super.updateUI();
            if (token != null) {
                setForeground(ThemeColors.get(token));
            }
        }
    }
}
