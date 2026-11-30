package tanager.ui.toolkit;

import java.util.Optional;
import tanager.domain.toolkit.ToolkitItem;
import tanager.ui.i18n.Msg;

/**
 * 항목 줄 오른쪽의 2글자 배지(ADR-0006 개정 #203). 이 프로젝트(PROJECT)는 기본이라 배지가 없다. 가려진 항목은 범위 배지 자리에 {@link #SHADOWED}
 * 를 단다.
 */
public enum Badge {
    NONE(Optional.empty()),
    USER(Optional.of(Msg.TOOLKIT_BADGE_USER)),
    LOCAL(Optional.of(Msg.TOOLKIT_BADGE_LOCAL)),
    PARENT(Optional.of(Msg.TOOLKIT_BADGE_PARENT)),
    MANAGED(Optional.of(Msg.TOOLKIT_BADGE_MANAGED)),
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
        return switch (item.scope()) {
            case PROJECT -> NONE;
            case USER -> USER;
            case LOCAL -> LOCAL;
            case PARENT -> PARENT;
            case MANAGED -> MANAGED;
        };
    }
}
