package tanager.ui.tabs;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.icons.FlatSearchIcon;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.KeyHelp;
import tanager.ui.keys.Keymap;
import tanager.ui.sidebar.FindQuery;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 가운데 찾기 상자 한 곳(#273, ADR-0006 개정 창 구성 A "찾기 상자 (한 곳)"). 사이드바 폴더 찾기의 칸을 품는다 — 찾기 로직(거르기 · Esc · ↓)은
 * 사이드바 것이고, 이 상자는 자리 · 모양만 맡는다. {@code >} 로 시작하면 {@link #onCommand} 로 넘긴다(명령 팔레트, #275). 창 폭이 {@value
 * #COMPACT_BELOW} 미만이면 {@value #NARROW}×{@value #HEIGHT} 돋보기 버튼으로 줄고, 누르거나 글자가 있으면 칸으로 펼친다. EDT 에서만 만진다.
 */
public final class TitleSearch {
    /** 찾기 칸 폭. */
    public static final int WIDE = 380;
    /** 돋보기 버튼 폭. */
    public static final int NARROW = 32;
    /** 높이(칸 · 버튼). */
    public static final int HEIGHT = 28;
    /** 이 창 폭부터는 넓은 칸이다. */
    static final int COMPACT_BELOW = 1100;

    // 테마마다 고르는 토큰이 달라(다크 window · 라이트 term) 테마 파일이 정한다. FlatLaf 스타일은 LaF 를 바꿀 때 다시 읽는다
    private static final String FIELD_STYLE = "background: $Tanager.search.background";

    private final JPanel panel = new JPanel(new BorderLayout()) {
        @Override
        public Dimension getPreferredSize() {
            return boxSize();
        }

        @Override
        public Dimension getMinimumSize() {
            return boxSize();
        }

        @Override
        public Dimension getMaximumSize() {
            return boxSize();
        }
    };
    private final JTextField field;
    private final JButton button = new JButton(new FlatSearchIcon());
    private final JLabel shortcut = new JLabel();
    private Consumer<String> command = _ -> {};
    private int windowWidth = COMPACT_BELOW;
    private boolean expanded;
    private boolean wide = true;

    /** @param field 사이드바 폴더 찾기 칸 — 이 상자가 화면에 놓는다 */
    public TitleSearch(JTextField field, Keymap keymap) {
        this.field = Objects.requireNonNull(field, "field");
        panel.setOpaque(false);
        field.putClientProperty(FlatClientProperties.STYLE, FIELD_STYLE);
        field.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, Msg.TITLE_SEARCH_PLACEHOLDER.text());
        field.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, new FlatSearchIcon());
        field.putClientProperty(FlatClientProperties.TEXT_FIELD_TRAILING_COMPONENT, shortcut);
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                changed();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                changed();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                changed();
            }
        });
        // 좁은 창에서 펼친 칸은 비운 채 떠나면 다시 돋보기로
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                if (expanded && field.getText().isEmpty()) {
                    expanded = false;
                    refit();
                }
            }
        });
        Themed.foreground(shortcut, ColorToken.MUTED);
        Themed.background(shortcut, ColorToken.HEADER);
        shortcut.setOpaque(true);
        shortcut.setBorder(new EmptyBorder(1, 6, 1, 6));
        // 포커스를 받지 않아 눌러도 키보드 포커스가 펼친 칸으로 바로 간다
        button.setFocusable(false);
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        button.addActionListener(e -> expand());
        keysChanged(keymap);
        panel.add(field, BorderLayout.CENTER);
    }

    /** {@code >} 로 시작하는 글자가 바뀔 때마다 표시 뒤 글자로 부른다(명령 팔레트, #275). */
    public void onCommand(Consumer<String> action) {
        this.command = Objects.requireNonNull(action, "action");
    }

    /** 창 폭 {@code windowWidth} 에서 돋보기로 줄이는가. */
    public static boolean compact(int windowWidth) {
        return windowWidth < COMPACT_BELOW;
    }

    /** 칸으로 놓는가: 넓은 창, 또는 좁은 창이라도 펼쳤거나 글자가 있으면. */
    static boolean wide(int windowWidth, boolean expanded, boolean hasText) {
        return !compact(windowWidth) || expanded || hasText;
    }

    /** 제목 표시줄에 놓을 컴포넌트. 크기는 {@link #fit} 한 모양을 따른다. */
    public JComponent component() {
        return panel;
    }

    /** 품은 찾기 칸. */
    public JTextField field() {
        return field;
    }

    /** 칸을 펼치고(좁은 창) 포커스를 넣는다 — Ctrl+Shift+F · 돋보기 · 폴더에서 열기. */
    public void expand() {
        expanded = true;
        if (refit()) {
            panel.revalidate();
            SwingUtilities.invokeLater(field::requestFocusInWindow);
        }
        field.requestFocusInWindow();
    }

    /** 창 폭에 맞게 칸 · 돋보기를 고른다. 모양이 바뀌었으면 true — 배치 중에 불러도 되게 다시 배치를 요청하지 않는다. */
    public boolean fit(int width) {
        windowWidth = width;
        return refit();
    }

    /** 키 표가 바뀌었다(#183) — 단축키 표시 · 툴팁을 지금 키로 다시 쓴다. 키가 없으면 단축키 표시를 숨긴다. */
    public void keysChanged(Keymap keymap) {
        Objects.requireNonNull(keymap, "keymap");
        KeyAction search = new KeyAction.SearchTree();
        String tooltip = KeyHelp.withKey(keymap, Msg.KEYS_TREE_SEARCH.text(), search);
        field.setToolTipText(tooltip);
        button.setToolTipText(tooltip);
        keymap.keyOf(search)
                .ifPresentOrElse(
                        key -> {
                            shortcut.setText(key);
                            shortcut.setVisible(true);
                        },
                        () -> shortcut.setVisible(false));
    }

    /** 돋보기 버튼(테스트용). */
    JButton button() {
        return button;
    }

    /** 단축키 표시(테스트용). */
    JLabel shortcut() {
        return shortcut;
    }

    private void changed() {
        if (FindQuery.of(field.getText()) instanceof FindQuery.Command(String text)) {
            command.accept(text);
        }
        if (!field.getText().isEmpty() && refit()) {
            panel.revalidate();
        }
    }

    private boolean refit() {
        boolean next = wide(windowWidth, expanded, !field.getText().isEmpty());
        if (next == wide) {
            return false;
        }
        wide = next;
        panel.removeAll();
        panel.add(next ? field : button, BorderLayout.CENTER);
        return true;
    }

    private Dimension boxSize() {
        return new Dimension(wide ? WIDE : NARROW, HEIGHT);
    }
}
