package tanager.ui.toolkit;

import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import tanager.domain.toolkit.OutdatedTool;
import tanager.domain.toolkit.ProviderId;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 도구함 위의 띠: 그 환경에 깔린 AI 도구가 최소 버전보다 낮다(#392). 도구마다 한 줄 "Claude Code 2.1.275 이상이 필요합니다 — 지금 2.1.200", 툴팁에
 * 어느 환경에서 읽었는지. 비면 숨는다. 글자는 HTML 로 해석하지 않는다. EDT 에서만 쓴다.
 */
final class OutdatedBanner {
    private static final ProviderId CLAUDE_CODE = new ProviderId("claude-code");
    private static final int ICON_SIZE = 12;

    private final JPanel panel = new JPanel();
    private final List<JLabel> labels = new ArrayList<>();

    OutdatedBanner() {
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        Themed.background(panel, ColorToken.HEADER);
        panel.setOpaque(true);
        panel.setBorder(new EmptyBorder(6, ToolkitPanel.SECTION_INDENT + 2, 6, ToolkitPanel.SECTION_INDENT));
        panel.setVisible(false);
    }

    /** 놓을 컴포넌트. */
    JComponent component() {
        return panel;
    }

    /** 낮은 도구들을 보인다. 비면 숨는다. */
    void show(List<OutdatedTool> outdated) {
        Objects.requireNonNull(outdated, "outdated");
        panel.removeAll();
        labels.clear();
        for (OutdatedTool tool : outdated) {
            JLabel label = new JLabel(Msg.TOOLKIT_OUTDATED.text(
                    name(tool.provider()),
                    tool.required().toString(),
                    tool.actual().toString()));
            label.putClientProperty("html.disable", Boolean.TRUE);
            label.setIcon(new ToolkitIcon(ToolkitIcon.Shape.WARN, ColorToken.WARN, ICON_SIZE));
            label.setIconTextGap(6);
            Themed.foreground(label, ColorToken.TEXT);
            label.setToolTipText(Msg.TOOLKIT_OUTDATED_TIP.text(ToolkitWarnings.environment(tool.env())));
            label.setAlignmentX(Component.LEFT_ALIGNMENT);
            labels.add(label);
            panel.add(label);
        }
        panel.setVisible(!outdated.isEmpty());
        panel.revalidate();
        panel.repaint();
    }

    // 화면에 보일 도구 이름. 모르는 공급자는 식별자 그대로
    private static String name(ProviderId provider) {
        return provider.equals(CLAUDE_CODE) ? Msg.TOOL_CLAUDE_CODE.text() : provider.value();
    }

    // ---- 테스트용 ----

    boolean visible() {
        return panel.isVisible();
    }

    List<String> lines() {
        return labels.stream().map(JLabel::getText).toList();
    }

    List<String> tooltips() {
        return labels.stream().map(JLabel::getToolTipText).toList();
    }

    List<JLabel> labels() {
        return List.copyOf(labels);
    }
}
