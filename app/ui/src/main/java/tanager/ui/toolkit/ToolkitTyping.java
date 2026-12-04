package tanager.ui.toolkit;

import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;

/** "터미널에 입력"을 할지 정한다(FR-TK-06 · SDD §7.2, #218). 순수 — Swing · 셸을 모른다. */
public final class ToolkitTyping {
    private ToolkitTyping() {}

    /** 왜 누를 수 없는가. */
    public enum Reason {
        /** 스킬 · 커맨드가 아니다. */
        NOT_TYPEABLE,
        /** 이름에 공백 · 제어 · 서식 문자가 있다 — 셸에 엉뚱한 글자가 간다. */
        BAD_NAME,
        /** 포커스 창에 실행 중인 셸이 없다. */
        NO_SESSION,
        /** 꺼진 플러그인의 것이라 Claude Code 에 없다(#389). */
        UNAVAILABLE
    }

    /** 판정. */
    public sealed interface Decision {

        /** {@code text} 를 그대로 보낸다(Enter 없음). */
        record Send(String text) implements Decision {
            public Send {
                Objects.requireNonNull(text, "text");
            }
        }

        /** 버튼을 끈다. */
        record Disabled(Reason reason) implements Decision {
            public Disabled {
                Objects.requireNonNull(reason, "reason");
            }
        }

        /** 버튼은 켜되 보내지 않고 경고한다 — 항목의 환경({@code item})과 포커스 창의 환경({@code pane})이 다르다. */
        record Warn(ShellEnvironment item, ShellEnvironment pane) implements Decision {
            public Warn {
                Objects.requireNonNull(item, "item");
                Objects.requireNonNull(pane, "pane");
            }
        }
    }

    /**
     * @param queried 도구함을 조회한 경로의 환경 — 사용자 범위 항목은 이 환경에서 쓰는 것으로 본다
     * @param pane 포커스 창에서 실행 중인 셸의 환경. 실행 중인 셸이 없으면 empty
     */
    public static Decision decide(ToolkitItem item, ShellEnvironment queried, Optional<ShellEnvironment> pane) {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(queried, "queried");
        Objects.requireNonNull(pane, "pane");
        if (item.kind() != ToolkitKind.SKILL && item.kind() != ToolkitKind.COMMAND) {
            return new Decision.Disabled(Reason.NOT_TYPEABLE);
        }
        if (!item.origin().available()) {
            return new Decision.Disabled(Reason.UNAVAILABLE);
        }
        if (!safe(item.name())) {
            return new Decision.Disabled(Reason.BAD_NAME);
        }
        if (pane.isEmpty()) {
            return new Decision.Disabled(Reason.NO_SESSION);
        }
        ShellEnvironment itemEnv = item.scope() == ToolkitScope.USER
                ? queried
                : item.source().file().env();
        if (!itemEnv.equals(pane.get())) {
            return new Decision.Warn(itemEnv, pane.get());
        }
        return new Decision.Send("/" + item.name() + " ");
    }

    // 제어 문자(ESC 포함)가 없으면 bracketed paste 끝 표시(ESC[201~)도 만들 수 없다. 공백 · 서식 문자(RLO 등)는 보이는 글자와 보낸 글자를 다르게 한다
    private static boolean safe(String name) {
        return name.codePoints()
                .noneMatch(c -> Character.isISOControl(c)
                        || Character.isWhitespace(c)
                        || Character.isSpaceChar(c)
                        || Character.getType(c) == Character.FORMAT);
    }
}
