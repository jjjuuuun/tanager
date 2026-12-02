package tanager.ui.toolkit;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 접을 수 있는 것 하나 — 범위 그룹, 또는 그 안의 종류 섹션(#324). {@link #id()} 는 {@code state.json} 의 {@code
 * window.toolkit.collapsed} 원소다(SDD §9.2) — 바꾸면 사용자의 접기가 풀린다.
 *
 * @param section 없으면 그룹 전체
 */
public record ToolkitFold(ToolkitGroup group, Optional<ToolkitSection> section) {
    private static final String SEPARATOR = "/";

    public ToolkitFold {
        Objects.requireNonNull(group, "group");
        Objects.requireNonNull(section, "section");
    }

    /** 그룹 전체. */
    public static ToolkitFold of(ToolkitGroup group) {
        return new ToolkitFold(group, Optional.empty());
    }

    /** 그룹 안의 종류 섹션. */
    public static ToolkitFold of(ToolkitGroup group, ToolkitSection section) {
        return new ToolkitFold(group, Optional.of(section));
    }

    /** 저장 id — 그룹 {@code LOCAL}, 섹션 {@code LOCAL/MEMORY}(이름 그대로, 대소문자 구분). */
    public String id() {
        return section.map(s -> group.name() + SEPARATOR + s.name()).orElse(group.name());
    }

    /**
     * 저장된 id 들. 그룹이 없던 때(v1.1.0 까지)의 섹션 id({@code MEMORY})는 두 그룹의 그 섹션으로 읽는다. 모르는 id 는 무시한다(다음 판의 섹션 ·
     * 손으로 고친 값).
     */
    public static Set<ToolkitFold> fromIds(List<String> ids) {
        Set<ToolkitFold> folds = new HashSet<>();
        for (ToolkitFold fold : all()) {
            boolean old = fold.section().map(s -> ids.contains(s.name())).orElse(false);
            if (old || ids.contains(fold.id())) {
                folds.add(fold);
            }
        }
        return Set.copyOf(folds);
    }

    /** 저장할 id 들(화면 순서). */
    public static List<String> ids(Set<ToolkitFold> folds) {
        List<String> ids = new ArrayList<>();
        for (ToolkitFold fold : all()) {
            if (folds.contains(fold)) {
                ids.add(fold.id());
            }
        }
        return List.copyOf(ids);
    }

    private static List<ToolkitFold> all() {
        List<ToolkitFold> all = new ArrayList<>();
        for (ToolkitGroup group : ToolkitGroup.values()) {
            all.add(of(group));
            for (ToolkitSection section : ToolkitSection.values()) {
                all.add(of(group, section));
            }
        }
        return all;
    }
}
