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
import javax.swing.border.EmptyBorder;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.DocumentFilter;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.KeyHelp;
import tanager.ui.keys.Keymap;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 제목 표시줄 검색 상자(#255, ADR-0006 개정 시안 A). 검색 로직은 갖지 않는 사이드바 검색(Ctrl+Shift+F)의 입구다 — 누르면(포커스) 빈 글자로, 글자를
 * 치면 그 글자로 {@code open} 을 부르고 칸에는 아무것도 남기지 않는다. 창 폭이 {@value #COMPACT_BELOW} 미만이면 {@value #NARROW}×{@value
 * #HEIGHT} 돋보기 버튼으로 줄어든다. EDT 에서만 만진다.
 */
public final class TitleSearch {
    /** 검색 칸 폭. */
    public static final int WIDE = 280;
    /** 돋보기 버튼 폭. */
    public static final int NARROW = 32;
    /** 높이(칸 · 버튼). */
    public static final int HEIGHT = 28;
    /** 이 창 폭부터는 넓은 칸이다. */
    static final int COMPACT_BELOW = 1100;

    // 테마마다 고르는 토큰이 달라(다크 window · 라이트 term) 테마 파일이 정한다. FlatLaf 스타일은 LaF 를 바꿀 때 다시 읽는다
    private static final String FIELD_STYLE = "background: $Tanager.search.background";

    private final Consumer<String> open;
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
    private final JTextField field = new JTextField();
    private final JButton button = new JButton(new FlatSearchIcon());
    private final JLabel shortcut = new JLabel();
    private boolean compact;

    /** @param open 사이드바 검색을 열고 친 글자(누르기만 했으면 빈 글자)를 넘긴다 */
    public TitleSearch(Consumer<String> open, Keymap keymap) {
        this.open = Objects.requireNonNull(open, "open");
        panel.setOpaque(false);
        field.putClientProperty(FlatClientProperties.STYLE, FIELD_STYLE);
        field.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, Msg.TITLE_SEARCH_PLACEHOLDER.text());
        field.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, new FlatSearchIcon());
        field.putClientProperty(FlatClientProperties.TEXT_FIELD_TRAILING_COMPONENT, shortcut);
        ((AbstractDocument) field.getDocument()).setDocumentFilter(new HandOver());
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                open.accept("");
            }
        });
        Themed.foreground(shortcut, ColorToken.MUTED);
        Themed.background(shortcut, ColorToken.HEADER);
        shortcut.setOpaque(true);
        shortcut.setBorder(new EmptyBorder(1, 6, 1, 6));
        // 포커스를 받지 않아 눌러도 키보드 포커스가 사이드바 검색으로 바로 간다
        button.setFocusable(false);
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        button.addActionListener(e -> open.accept(""));
        keysChanged(keymap);
        panel.add(field, BorderLayout.CENTER);
    }

    /** 창 폭 {@code windowWidth} 에서 돋보기로 줄이는가. */
    public static boolean compact(int windowWidth) {
        return windowWidth < COMPACT_BELOW;
    }

    /** 제목 표시줄에 놓을 컴포넌트. 크기는 {@link #fit} 한 모양을 따른다. */
    public JComponent component() {
        return panel;
    }

    /** 창 폭에 맞게 칸 · 돋보기를 고른다. 모양이 바뀌었으면 true — 배치 중에 불러도 되게 다시 배치를 요청하지 않는다. */
    public boolean fit(int windowWidth) {
        boolean next = compact(windowWidth);
        if (next == compact) {
            return false;
        }
        compact = next;
        panel.removeAll();
        panel.add(next ? button : field, BorderLayout.CENTER);
        return true;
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

    /** 검색 칸(테스트용). */
    JTextField field() {
        return field;
    }

    /** 돋보기 버튼(테스트용). */
    JButton button() {
        return button;
    }

    /** 단축키 표시(테스트용). */
    JLabel shortcut() {
        return shortcut;
    }

    private Dimension boxSize() {
        return new Dimension(compact ? NARROW : WIDE, HEIGHT);
    }

    /** 친 글자를 칸에 넣지 않고 사이드바 검색으로 넘긴다. */
    private final class HandOver extends DocumentFilter {
        @Override
        public void insertString(FilterBypass fb, int offset, String text, AttributeSet attrs) {
            handOver(text);
        }

        @Override
        public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs) {
            handOver(text);
        }

        private void handOver(String text) {
            if (text != null && !text.isEmpty()) {
                open.accept(text);
            }
        }
    }
}
