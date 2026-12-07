package tanager.ui.pane;

import java.util.Optional;
import javax.swing.JLabel;
import javax.swing.border.EmptyBorder;
import tanager.application.port.in.UsageReport;
import tanager.domain.monitor.UsageLevel;
import tanager.domain.toolkit.ContextUsage;
import tanager.ui.html.Html;
import tanager.ui.i18n.Msg;
import tanager.ui.status.LevelTone;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 창 머리줄의 Claude Code 컨텍스트 사용률(#376) — 예: {@code ctx 45%}. 이 창에서 도는 대화의 값이 있을 때만 보인다. 높음 단계부터는 사용률 아이콘과
 * 같은 단계 색(경고 · 위험)이고, 그 아래는 흐린 글자색이다 — 머리줄이 늘 알록달록하지 않게. 색은 테마 토큰이다. EDT 에서만 쓴다.
 */
final class ContextBadge {
    private static final int RIGHT = 8;

    private final JLabel label = new JLabel();
    private Optional<ContextUsage> shown = Optional.empty();

    ContextBadge() {
        label.setBorder(new EmptyBorder(0, 0, 0, RIGHT));
        Themed.foreground(label, ColorToken.MUTED);
        label.setVisible(false);
    }

    /** 머리줄에 놓을 부품. */
    JLabel component() {
        return label;
    }

    /** 값이 있으면 보이고, 없으면 숨는다. */
    void show(Optional<ContextUsage> usage) {
        if (usage.equals(shown)) {
            return;
        }
        shown = usage;
        if (usage.isPresent()) {
            int percent = usage.get().percent();
            label.setText(Msg.PANE_CONTEXT.text(percent));
            label.setToolTipText(Html.tooltip(Msg.PANE_CONTEXT_TIP.text(percent)));
            Themed.foreground(label, tone(usage.get()));
        } else {
            label.setToolTipText(null);
        }
        label.setVisible(usage.isPresent());
        label.revalidate();
        label.repaint();
    }

    /** 글자색 — 높음 단계부터 사용률과 같은 단계 색. */
    static ColorToken tone(ContextUsage usage) {
        UsageLevel level = UsageReport.level(usage.ratio());
        return level.compareTo(UsageLevel.HIGH) >= 0 ? LevelTone.of(level) : ColorToken.MUTED;
    }
}
