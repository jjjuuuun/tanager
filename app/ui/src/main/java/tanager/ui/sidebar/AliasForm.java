package tanager.ui.sidebar;

import java.awt.BorderLayout;
import java.util.Optional;
import java.util.function.Function;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import tanager.domain.history.Alias;
import tanager.domain.history.AliasProblem;
import tanager.domain.history.HistoryError;
import tanager.ui.i18n.Msg;
import tanager.ui.i18n.NoticeText;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 별칭 입력칸(#86) — 대화 이름(#377)도 같은 규칙이라 같이 쓴다. 확인할 때 도메인 규칙({@link Alias#of})으로 검사한다. 틀리면 칸 아래에 이유를
 * 보이고 결과를 주지 않는다 — 대화 상자는 닫히지 않는다. 빈 값은 별칭을 지운다.
 */
final class AliasForm extends JPanel {
    private final JTextField field = new JTextField(24);
    private final JLabel error = new JLabel();
    private final Function<AliasProblem, String> problemText;
    // 이 값을 고치지 않고 확인하면 검사 없이 돌려준다(대화 이름, #377)
    private final Optional<String> unchecked;

    AliasForm(Optional<String> current) {
        this(current, Msg.ALIAS_HINT.text(), NoticeText.DEFAULT::of, Optional.empty());
    }

    /**
     * 대화 이름 입력칸(#377). 미리 채운 값(Claude Code {@code /rename} 이름은 80자까지 올 수 있다)을 고치지 않고 확인하면 64자 검사 없이 그 값을 돌려준다 —
     * 받는 쪽이 그 값을 "Tanager 이름 없음"으로 다룬다.
     */
    static AliasForm conversationName(Optional<String> current) {
        return new AliasForm(current, Msg.CONVERSATION_NAME_HINT.text(), NoticeText.DEFAULT::conversationName, current);
    }

    private AliasForm(
            Optional<String> current,
            String hintText,
            Function<AliasProblem, String> problemText,
            Optional<String> unchecked) {
        super(new BorderLayout(0, 6));
        this.problemText = problemText;
        this.unchecked = unchecked;
        setOpaque(false);
        field.setText(current.orElse(""));
        Themed.foreground(error, ColorToken.BAD);
        error.setVisible(false);
        JLabel hint = new JLabel(hintText);
        Themed.foreground(hint, ColorToken.MUTED);
        setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        add(hint, BorderLayout.NORTH);
        add(field, BorderLayout.CENTER);
        add(error, BorderLayout.SOUTH);
    }

    /** 확인: 맞으면 결과(빈 값 = 지움), 틀리면 오류를 보이고 비어 있다. */
    Optional<Optional<String>> submit() {
        String raw = field.getText();
        if (raw.isBlank()) {
            error.setVisible(false);
            return Optional.of(Optional.empty());
        }
        if (unchecked.filter(raw::equals).isPresent()) {
            error.setVisible(false);
            return Optional.of(Optional.of(raw));
        }
        return Alias.of(raw)
                .fold(
                        alias -> {
                            error.setVisible(false);
                            return Optional.of(Optional.of(alias.value()));
                        },
                        (HistoryError.InvalidAlias invalid) -> {
                            error.setText(problemText.apply(invalid.problem()));
                            error.setVisible(true);
                            return Optional.empty();
                        });
    }

    JTextField field() {
        return field;
    }

    JLabel error() {
        return error;
    }
}
