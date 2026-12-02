package tanager.ui.toolkit;

import java.util.Objects;
import tanager.domain.toolkit.ToolkitScope;
import tanager.ui.i18n.Msg;

/**
 * 도구함 목록 맨 위의 범위 그룹 두 개(ADR-0006 개정 2026-12-02, #324). 선언 순서 = 화면 순서. 이름은 한국어 화면에서도 Local · Global 이고 뜻은
 * {@link #hint()} 가 설명한다(사용자 결정).
 */
public enum ToolkitGroup {
    /** 이 폴더에서만 — 프로젝트 · 로컬 · 상위 폴더. */
    LOCAL(Msg.TOOLKIT_GROUP_LOCAL, Msg.TOOLKIT_GROUP_LOCAL_HINT),
    /** 모든 폴더에서 — 사용자 · 조직 배포. */
    GLOBAL(Msg.TOOLKIT_GROUP_GLOBAL, Msg.TOOLKIT_GROUP_GLOBAL_HINT);

    private final Msg label;
    private final Msg hint;

    ToolkitGroup(Msg label, Msg hint) {
        this.label = label;
        this.hint = hint;
    }

    /** 화면 글자. */
    public String label() {
        return label.text();
    }

    /** 그룹 머리의 툴팁. */
    public String hint() {
        return hint.text();
    }

    /** {@code scope} 가 드는 그룹. */
    public static ToolkitGroup of(ToolkitScope scope) {
        Objects.requireNonNull(scope, "scope");
        return switch (scope) {
            case PROJECT, LOCAL, PARENT -> LOCAL;
            case USER, MANAGED -> GLOBAL;
        };
    }
}
