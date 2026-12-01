package tanager.ui.status;

import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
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
import java.util.function.Supplier;
import javax.swing.BoxLayout;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import tanager.application.port.in.ResourceReport;
import tanager.application.port.in.WatchResourcesUseCase;
import tanager.application.port.out.MonitorItem;
import tanager.application.port.out.Subscription;
import tanager.domain.history.OsFamily;
import tanager.ui.html.Html;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 상태줄의 리소스 항목들(FR-MON-01 · 03 · 04, #188). 한 줄이다(#290): {@code [Windows] CPU ▁▃ 4%  메모리 ▂▃ 10.3/15.7 GB (66%)  디스크 C:
 * 435/456 GB (96%) │ [WSL Ubuntu] CPU ▁ 2%  메모리 ▁▂ 1.6/10.7 GB (15%)  디스크 91/1007 GB (9%)}. 값 글자 · 그래프 선은 사용률 단계 색이다({@link LevelTone}, #295). 호스트 태그 이름은 플랫폼이 준 OS 계열에서 오고, 호스트 항목이 하나라도 보이면
 * 늘 있다. WSL 묶음(구분선 · 태그 · 항목)은 WSL 값이 있을 때만 붙는다 — 수집기가 WSL 창이 열려 있을 때만 잰다. 항목은 명칭 → 그래프 → 값 순이고,
 * 항목 사이 간격은 항목 안 간격보다 넓다. 누르면 OS 도구를 열고, 우클릭 메뉴로 항목을 끄고 켠다(그 수집도 멈춘다). 폭이 모자라면 {@link
 * StatusFit} 순서로 숨긴다. EDT 에서만 만진다 — 보고는 유스케이스가 UI 스레드로 보낸다.
 */
public final class ResourceStatus {
    /** 항목 사이 간격(px). 항목 안 간격 {@link #INNER_GAP} 보다 넉넉하다. */
    private static final int ITEM_GAP = 16;
    /** 명칭과 그래프 · 값 사이 간격(px). */
    private static final int INNER_GAP = 5;
    /** 태그 바탕에 섞는 토큰 색의 비율 — 상태줄 바탕(header)에서 옅게 물든다. */
    static final double TAG_TINT = 0.2;

    private final WatchResourcesUseCase resources;
    private final Locale locale;
    private final ZoneId zone;
    private final MouseAdapter popup = new PopupTrigger();
    private final JPanel panel = new JPanel();
    private final Tag hostTag = new Tag(ColorToken.ACCENT);
    private final Divider divider = new Divider();
    private final Map<Slot, Component> views = new EnumMap<>(Slot.class);
    private int available = Integer.MAX_VALUE;
    private Optional<ResourceReport> last = Optional.empty();
    // 메뉴로 끄고 켠 것. 그 전에 잰 보고가 늦게 와도 되살리지 않게, 보고의 항목이 같아질 때까지 보고보다 앞선다
    private final Map<MonitorItem, Boolean> pending = new EnumMap<>(MonitorItem.class);
    // 그래프의 최근 표본(#286). 보고마다 하나씩 쌓고, 꺼진 항목은 버려 다시 켜면 새로 쌓는다. WSL(CPU · VM 메모리)은 새로 잰 보고에서만 쌓고
    // (그 사이 보고는 앞 값을 다시 쓴다 — 쌓으면 계단이 된다), 배포판이 바뀌면 새로 쌓는다. 그래서 60개가 호스트는 기본 주기 2초로 2분, WSL 은
    // 5초 넘는 간격(주기 2초면 6초)으로 6분쯤이다
    private final Map<Slot, UsageTrend> trends = new EnumMap<>(Slot.class);
    private Optional<String> trendDistro = Optional.empty();
    // 보고에 있는 자리(끈 항목 · 표본에 없는 항목 제외). 폭 맞추기 전
    private Set<Slot> present = EnumSet.noneOf(Slot.class);

    /**
     * @param locale 화면 언어(앱은 표시 언어)
     * @param zone 마지막 갱신 시각을 보일 시간대
     */
    public ResourceStatus(WatchResourcesUseCase resources, Locale locale, ZoneId zone) {
        this.resources = Objects.requireNonNull(resources, "resources");
        this.locale = Objects.requireNonNull(locale, "locale");
        this.zone = Objects.requireNonNull(zone, "zone");
        panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));
        panel.setOpaque(false);
        panel.addMouseListener(popup);
        Messages messages = Messages.of(locale);
        String host = hostName(messages, resources.hostFamily());
        hostTag.setText(host);
        hostTag.setToolTipText(
                Html.lines(List.of(messages.text(Msg.STATUS_TIP_HOST, host), messages.text(Msg.STATUS_TIP_CLICK))));
        hostTag.onClick(MonitorItem.CPU);
        panel.add(hostTag);
        for (Slot slot : Slot.values()) {
            if (slot == Slot.WSL_TAG) {
                panel.add(divider);
                Tag wslTag = new Tag(ColorToken.MUTED);
                wslTag.onClick(MonitorItem.WSL);
                views.put(slot, wslTag);
            } else {
                views.put(slot, new ItemView());
            }
            panel.add(views.get(slot));
        }
        hideAll();
    }

    /** 상태줄 오른쪽에 놓을 부품(한 줄). */
    public JComponent component() {
        return panel;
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
        record(Slot.CPU, shown.contains(MonitorItem.CPU), report.sample().cpuLoad());
        record(
                Slot.MEMORY,
                shown.contains(MonitorItem.MEMORY),
                report.sample().memory().ratio());
        Optional<String> distro = report.sample().wsl().map(w -> w.distro());
        if (!distro.equals(trendDistro)) {
            trends.remove(Slot.WSL_CPU);
            trends.remove(Slot.WSL_MEMORY);
            trendDistro = distro;
        }
        boolean wslShown = shown.contains(MonitorItem.WSL);
        if (report.wslFresh() || !wslShown) {
            report.sample().wsl().ifPresent(w -> {
                w.cpuLoad().ifPresent(load -> record(Slot.WSL_CPU, wslShown, load));
                record(Slot.WSL_MEMORY, wslShown, w.vmMemory().ratio());
            });
        }
        render();
    }

    private void record(Slot slot, boolean shown, double ratio) {
        if (shown) {
            trends.put(slot, trends.getOrDefault(slot, UsageTrend.empty()).with(ratio));
        } else {
            trends.remove(slot);
        }
    }

    /** 리소스 항목이 쓸 수 있는 폭(px). 모자라면 그래프 → 괄호 퍼센트 → WSL 디스크 → 디스크 → WSL 묶음 → 메모리 순으로 숨긴다. */
    public void fitWithin(int width) {
        available = Math.max(0, width);
        fit();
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
                        new ResourceReport(
                                report.sample(),
                                report.levels(),
                                effectiveItems(),
                                report.wslUnavailable(),
                                report.thresholds(),
                                report.wslFresh()),
                        locale,
                        zone))
                .orElse(List.of());
        present = EnumSet.noneOf(Slot.class);
        for (ItemText item : items) {
            present.add(item.slot());
            switch (views.get(item.slot())) {
                case Tag tag -> tag.display(item);
                case ItemView view -> view.display(item);
                default -> throw new IllegalStateException("자리 부품이 아니다: " + item.slot());
            }
        }
        fit();
    }

    // 호스트 태그는 호스트 항목이 하나라도 있으면 늘 보인다 — 그 폭은 먼저 뺀다
    private void fit() {
        boolean hostShown = present.contains(Slot.CPU) || present.contains(Slot.MEMORY) || present.contains(Slot.DISK);
        hostTag.setVisible(hostShown);
        int reserved = hostShown ? hostTag.getPreferredSize().width : 0;
        List<StatusFit.Width> widths = new ArrayList<>();
        for (Slot slot : present) {
            Component view = views.get(slot);
            if (view instanceof ItemView item) {
                widths.add(new StatusFit.Width(slot, item.textWidth(), item.graphWidth(), item.percentWidth()));
            } else {
                // 구분선은 앞에 호스트 묶음이 있을 때만 — WSL 태그와 함께 보이고 숨는다
                int line = hostShown ? divider.getPreferredSize().width : 0;
                widths.add(new StatusFit.Width(slot, view.getPreferredSize().width + line));
            }
        }
        StatusFit.Fit fit = StatusFit.fit(widths, Math.max(0, available - reserved));
        for (Slot slot : Slot.values()) {
            Component view = views.get(slot);
            view.setVisible(fit.slots().contains(slot));
            if (view instanceof ItemView item) {
                item.showGraph(fit.graphs());
                item.showPercent(fit.percents());
            }
        }
        divider.setVisible(hostShown && fit.slots().contains(Slot.WSL_TAG));
        panel.revalidate();
        panel.repaint();
    }

    private void hideAll() {
        hostTag.setVisible(false);
        divider.setVisible(false);
        views.values().forEach(view -> view.setVisible(false));
    }

    private static String hostName(Messages messages, OsFamily family) {
        return messages.text(
                switch (family) {
                    case WINDOWS -> Msg.STATUS_HOST_WINDOWS;
                    case MACOS -> Msg.STATUS_HOST_MACOS;
                    case LINUX -> Msg.STATUS_HOST_LINUX;
                });
    }

    private static String name(MonitorItem item) {
        return switch (item) {
            case CPU -> Msg.STATUS_MENU_CPU.text();
            case MEMORY -> Msg.STATUS_MENU_MEMORY.text();
            case DISK -> Msg.STATUS_MENU_DISK.text();
            case WSL -> Msg.STATUS_MENU_WSL.text();
        };
    }

    // 누르면 OS 도구를 연다. 우클릭은 메뉴(popup)만
    private MouseAdapter opener(Supplier<MonitorItem> item) {
        return new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    resources.openTool(item.get());
                }
            }
        };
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

    /**
     * 항목 하나: 명칭 → (그래프) 값. 그래프는 값 이름표의 아이콘(글자 왼쪽)이라 명칭과 값 사이에 놓인다. 좁으면 값 대신 괄호 퍼센트를 뺀 줄인 값을
     * 보인다(#313). 색은 토큰으로 들고 테마가 바뀌면(updateUI) 새 테마에서 다시 읽는다.
     */
    final class ItemView extends JPanel {
        private final TokenLabel name = new TokenLabel();
        private final TokenLabel value = new TokenLabel();
        private MonitorItem item = MonitorItem.CPU;
        private Optional<Sparkline> graph = Optional.empty();
        private String full = "";
        private String brief = "";
        private boolean percentShown = true;
        // 괄호 퍼센트의 폭을 재는 이름표 — 값 이름표와 같은 글꼴로 줄인 값과 온 값을 재 그 차이를 쓴다
        private final JLabel measure = new JLabel();

        ItemView() {
            setLayout(new BoxLayout(this, BoxLayout.X_AXIS));
            setOpaque(false);
            setBorder(new EmptyBorder(0, ITEM_GAP, 0, 0));
            value.setBorder(new EmptyBorder(0, INNER_GAP, 0, 0));
            value.setIconTextGap(INNER_GAP);
            add(name);
            add(value);
            MouseAdapter open = opener(() -> item);
            for (JComponent part : List.of(this, name, value)) {
                part.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                part.addMouseListener(popup);
                part.addMouseListener(open);
            }
        }

        void display(ItemText item) {
            this.item = item.item();
            this.full = item.value();
            this.brief = item.brief();
            name.tint(ColorToken.MUTED);
            value.tint(LevelTone.of(item.level()));
            name.setText(item.name());
            value.setText(percentShown ? full : brief);
            graph = item.graph()
                    ? Optional.of(new Sparkline(trends.getOrDefault(item.slot(), UsageTrend.empty()), item.level()))
                    : Optional.empty();
            value.setIcon(graph.orElse(null));
            String tooltip = Html.lines(item.tooltip());
            for (JComponent part : List.of(this, name, value)) {
                part.setToolTipText(tooltip);
            }
            // 한 번도 배치되지 않은 패널은 무효 표시가 위로 전해지지 않아 BoxLayout 이 옛 크기를 쥐고 있다
            invalidate();
        }

        /** 명칭과 지금 보이는 값을 한 칸 띄워 이은 글자. */
        String text() {
            return value.getText().isEmpty() ? name.getText() : name.getText() + " " + value.getText();
        }

        JLabel nameLabel() {
            return name;
        }

        JLabel valueLabel() {
            return value;
        }

        // 폭은 그래프를 뺀 글자 몫과 그래프 몫으로 나눠 StatusFit 에 준다
        int graphWidth() {
            return graph.map(icon -> icon.getIconWidth() + value.getIconTextGap())
                    .orElse(0);
        }

        // 그래프를 빼고 괄호 퍼센트까지 넣은 글자 폭 — 지금 무엇이 보이든 같은 값이다
        int textWidth() {
            int width = getPreferredSize().width;
            int text = value.getIcon() == null ? width : width - graphWidth();
            return percentShown ? text : text + percentWidth();
        }

        // 글자 폭 가운데 괄호 퍼센트의 몫. 줄인 값이 값과 같으면(CPU) 0
        int percentWidth() {
            return full.equals(brief) ? 0 : Math.max(0, labelWidth(full) - labelWidth(brief));
        }

        private int labelWidth(String text) {
            measure.setFont(value.getFont());
            measure.setText(text);
            return measure.getPreferredSize().width;
        }

        void showGraph(boolean shown) {
            value.setIcon(shown ? graph.orElse(null) : null);
            invalidate();
        }

        void showPercent(boolean shown) {
            percentShown = shown;
            value.setText(shown ? full : brief);
            invalidate();
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }
    }

    /** 색을 토큰으로 들고 테마가 바뀌면(updateUI) 새 테마에서 다시 읽는 이름표. */
    static final class TokenLabel extends JLabel {
        private ColorToken token = ColorToken.MUTED;

        TokenLabel() {
            tint(ColorToken.MUTED);
        }

        void tint(ColorToken next) {
            token = next;
            setForeground(ThemeColors.get(next));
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

    /** 묶음 이름표({@code [Windows]} · {@code [WSL 배포판]}): 작은 글자, 둥근 모서리, 상태줄 바탕에 토큰 색을 옅게 섞은 바탕(#290). */
    final class Tag extends JLabel {
        private final ColorToken tint;
        private MonitorItem item = MonitorItem.CPU;

        Tag(ColorToken tint) {
            this.tint = tint;
            setBorder(new EmptyBorder(1, 7, 1, 7));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(popup);
            addMouseListener(opener(() -> item));
            restyle();
        }

        void onClick(MonitorItem target) {
            item = target;
        }

        void display(ItemText text) {
            item = text.item();
            setText(text.text());
            setToolTipText(Html.lines(text.tooltip()));
        }

        /** 지금 테마의 바탕색. */
        Color fill() {
            return ThemeColors.mix(ColorToken.HEADER, tint, TAG_TINT);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(fill());
                int height = Math.min(getHeight(), getFontMetrics(getFont()).getHeight() + 4);
                int arc = UIManager.getInt("Tanager.pane.arc");
                g2.fillRoundRect(0, (getHeight() - height) / 2, getWidth(), height, arc, arc);
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }

        // 부모 생성자가 필드보다 먼저 부른다 — 그때 tint 는 아직 없다
        private void restyle() {
            if (tint == null) {
                return;
            }
            setForeground(ThemeColors.get(ColorToken.TEXT));
            setFont(UIManager.getFont("Label.font")
                    .deriveFont(UIManager.getFont("Label.font").getSize2D() - 1));
        }

        @Override
        public void updateUI() {
            super.updateUI();
            restyle();
        }
    }

    /**
     * 호스트 묶음과 WSL 묶음 사이의 세로 구분선. 둘 다 보일 때만 보인다. 상태줄 높이를 다 받아 그 {@value #LINE_RATIO} 배 길이의 1px 선을
     * 가운데 긋고, 좌우에 {@value #MARGIN}px 를 둔다(#295). 색은 테마 별칭 {@value #COLOR_KEY} — border 는 상태줄 바탕 위에서 거의 보이지 않는다.
     */
    static final class Divider extends JComponent {
        static final int MARGIN = 12;
        static final double LINE_RATIO = 0.65;
        static final String COLOR_KEY = "Tanager.status.divider";
        // 배치 전 · 상태줄 밖에서 쓰는 높이. 실제 높이는 상태줄이 준다(getMaximumSize)
        private static final int MIN_HEIGHT = 14;

        Divider() {
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(MARGIN * 2 + 1, MIN_HEIGHT);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(getPreferredSize().width, Short.MAX_VALUE);
        }

        /** 지금 크기에서 선이 차지하는 사각형. */
        Rectangle lineBounds() {
            int length = (int) Math.round(getHeight() * LINE_RATIO);
            return new Rectangle(MARGIN, (getHeight() - length) / 2, 1, length);
        }

        /** 지금 테마의 선 색. */
        Color line() {
            return UIManager.getColor(COLOR_KEY);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Rectangle line = lineBounds();
            g.setColor(line());
            g.fillRect(line.x, line.y, line.width, line.height);
        }
    }
}
