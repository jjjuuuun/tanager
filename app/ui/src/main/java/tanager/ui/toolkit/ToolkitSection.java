package tanager.ui.toolkit;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import tanager.domain.toolkit.ToolkitKind;
import tanager.ui.i18n.Msg;

/**
 * 도구함 패널의 접는 종류 섹션 5개(ADR-0006 개정 #203 — 도구함 C). 선언 순서 = 화면 순서. {@link #id()} 는 {@code state.json} 의 {@code
 * window.toolkit.collapsed} 원소다(SDD §9.2) — 바꾸면 사용자의 접기가 풀린다.
 */
public enum ToolkitSection {
    SKILL(Msg.TOOLKIT_SECTION_SKILL, ToolkitKind.SKILL, ToolkitKind.COMMAND),
    AGENT(Msg.TOOLKIT_SECTION_AGENT, ToolkitKind.SUBAGENT),
    MEMORY(Msg.TOOLKIT_SECTION_MEMORY, ToolkitKind.MEMORY, ToolkitKind.RULE),
    MCP(Msg.TOOLKIT_SECTION_MCP, ToolkitKind.MCP_SERVER),
    HOOK(Msg.TOOLKIT_SECTION_HOOK, ToolkitKind.HOOK, ToolkitKind.PERMISSION);

    private final Msg label;
    private final List<ToolkitKind> kinds;

    ToolkitSection(Msg label, ToolkitKind... kinds) {
        this.label = label;
        this.kinds = List.of(kinds);
    }

    /** 저장 id(이름 그대로, 대소문자 구분). */
    public String id() {
        return name();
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

    /** 저장된 id 들. 모르는 id 는 무시한다(다음 판의 섹션 · 손으로 고친 값). */
    public static Set<ToolkitSection> fromIds(List<String> ids) {
        Set<ToolkitSection> sections = EnumSet.noneOf(ToolkitSection.class);
        for (String id : ids) {
            for (ToolkitSection section : values()) {
                if (section.id().equals(id)) {
                    sections.add(section);
                }
            }
        }
        return sections;
    }

    /** 저장할 id 들(섹션 순서). */
    public static List<String> ids(Set<ToolkitSection> sections) {
        List<String> ids = new ArrayList<>();
        for (ToolkitSection section : values()) {
            if (sections.contains(section)) {
                ids.add(section.id());
            }
        }
        return List.copyOf(ids);
    }
}
