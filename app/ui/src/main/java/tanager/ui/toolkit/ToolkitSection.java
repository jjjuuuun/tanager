package tanager.ui.toolkit;

import java.util.List;
import java.util.Objects;
import tanager.domain.toolkit.ToolkitKind;
import tanager.ui.i18n.Msg;

/**
 * 도구함 패널의 접는 종류 섹션 5개(ADR-0006 개정 #203 — 도구함 C). 범위 그룹마다 있다. 선언 순서 = 화면 순서. 이름은 {@link ToolkitFold} 의 저장
 * id 에 들어간다(SDD §9.2) — 바꾸면 사용자의 접기가 풀린다.
 */
public enum ToolkitSection {
    SKILL(Msg.TOOLKIT_SECTION_SKILL, ToolkitKind.SKILL, ToolkitKind.COMMAND),
    AGENT(Msg.TOOLKIT_SECTION_AGENT, ToolkitKind.SUBAGENT),
    MEMORY(Msg.TOOLKIT_SECTION_MEMORY, ToolkitKind.MEMORY, ToolkitKind.AUTO_MEMORY, ToolkitKind.RULE),
    MCP(Msg.TOOLKIT_SECTION_MCP, ToolkitKind.MCP_SERVER),
    HOOK(Msg.TOOLKIT_SECTION_HOOK, ToolkitKind.HOOK, ToolkitKind.PERMISSION);

    private final Msg label;
    private final List<ToolkitKind> kinds;

    ToolkitSection(Msg label, ToolkitKind... kinds) {
        this.label = label;
        this.kinds = List.of(kinds);
    }

    /** 화면 글자. */
    public String label() {
        return label.text();
    }

    /** 이 섹션에 드는 종류. */
    public List<ToolkitKind> kinds() {
        return kinds;
    }

    /** {@code kind} 가 드는 섹션. */
    public static ToolkitSection of(ToolkitKind kind) {
        Objects.requireNonNull(kind, "kind");
        for (ToolkitSection section : values()) {
            if (section.kinds.contains(kind)) {
                return section;
            }
        }
        throw new IllegalStateException("섹션 없는 종류: " + kind);
    }
}
