package tanager.ui.toolkit;

import java.util.Optional;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.ui.i18n.Msg;

/**
 * 항목 줄 오른쪽의 2글자 배지(ADR-0006 개정 #203). 이 프로젝트(PROJECT) · 사용자(USER)는 그룹({@link
 * ToolkitGroup})이 말해 주므로 배지가 없다(#324). 가려진 항목은 범위 배지 자리에 {@link #SHADOWED}
 * 를 단다.
 */
public enum Badge {
    NONE(Optional.empty()),
    LOCAL(Optional.of(Msg.TOOLKIT_BADGE_LOCAL)),
    PARENT(Optional.of(Msg.TOOLKIT_BADGE_PARENT)),
    MANAGED(Optional.of(Msg.TOOLKIT_BADGE_MANAGED)),
    /** 도구가 스스로 쌓은 메모리(#379) — 범위보다 "사람이 쓰지 않았다"가 더 알릴 일이다. */
    AUTO(Optional.of(Msg.TOOLKIT_BADGE_AUTO)),
    SHADOWED(Optional.of(Msg.TOOLKIT_BADGE_SHADOWED));

    private final Optional<Msg> label;

    Badge(Optional<Msg> label) {
        this.label = label;
    }

    /** 배지 글자. 없으면 empty. */
    public Optional<String> label() {
        return label.map(Msg::text);
    }

    /** {@code item} 의 배지. */
    public static Badge of(ToolkitItem item) {
        if (item.shadowed()) {
            return SHADOWED;
        }
        if (item.kind() == ToolkitKind.AUTO_MEMORY) {
            return AUTO;
        }
        return switch (item.scope()) {
            case PROJECT, USER -> NONE;
            case LOCAL -> LOCAL;
            case PARENT -> PARENT;
            case MANAGED -> MANAGED;
        };
    }
}
