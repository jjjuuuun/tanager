package tanager.ui.toolkit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import tanager.domain.toolkit.Attribute;
import tanager.domain.toolkit.AttributeValue;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitView;

/**
 * 도구함 패널의 목록 모델(ADR-0006 개정 #203 — 도구함 C, #217). 순수 — Swing 을 모른다.
 *
 * <ul>
 *   <li>맨 위는 범위 그룹({@link ToolkitGroup}) Local · Global, 그 안에 종류 섹션(#324). 항목이 있는 그룹 · 섹션만, 순서대로. 머리에 (거른 뒤의)
 *       항목 수.
 *   <li>섹션 안은 이름순(대소문자 무시)이고 자동 메모리는 끝에 모은다(#379). 가려진 항목은 가린 항목이 같은 그룹 · 섹션에 보이면 그 바로 아래에 붙는다.
 *   <li>접은 그룹 · 섹션은 머리만. 거르는 동안은 접은 것도 편다(맞은 항목이 숨지 않게).
 *   <li>거르기는 이름 · 설명에 대소문자 없이 들어 있는지. 맞는 것이 없으면 {@link Row.NoMatch} 한 줄.
 * </ul>
 */
public final class ToolkitRows {
    private static final Comparator<ToolkitItem> BY_NAME =
            Comparator.comparing(ToolkitItem::name, String.CASE_INSENSITIVE_ORDER);
    // 자동 메모리는 수십 개일 수 있어 사람이 쓴 메모리 · 규칙 사이에 섞지 않고 섹션 끝에 모은다. 그 안에서는 세션 시작 때 읽히는
    // 목록 파일(load=index)이 맨 앞이다(#379)
    private static final Comparator<ToolkitItem> IN_SECTION = Comparator.comparing(
                    (ToolkitItem item) -> item.kind() == ToolkitKind.AUTO_MEMORY)
            .thenComparing(item -> !(item.kind() == ToolkitKind.AUTO_MEMORY && isIndex(item)))
            .thenComparing(BY_NAME);
    private static final Attribute INDEX = new Attribute("load", new AttributeValue.Plain("index"));

    private ToolkitRows() {}

    /**
     * 패널의 화면 상태(저장하는 것은 {@code collapsed} 뿐).
     *
     * @param collapsed 접은 그룹 · 섹션
     * @param filter 거르기 칸의 글자(앞뒤 공백은 보지 않는다)
     * @param provider 고른 공급자 칩. empty 면 모두
     * @param expanded 상세를 펼친 항목(한 번에 하나)
     */
    public record State(
            Set<ToolkitFold> collapsed, String filter, Optional<ProviderId> provider, Optional<ToolkitItem> expanded) {
        public State {
            collapsed = Set.copyOf(collapsed);
            Objects.requireNonNull(filter, "filter");
            Objects.requireNonNull(provider, "provider");
            Objects.requireNonNull(expanded, "expanded");
        }

        /** 저장된 접기로 시작하는 상태. */
        public static State initial(Set<ToolkitFold> collapsed) {
            return new State(collapsed, "", Optional.empty(), Optional.empty());
        }

        public State withFilter(String next) {
            return new State(collapsed, next, provider, expanded);
        }

        /** 접었으면 펴고 폈으면 접는다. */
        public State toggleCollapsed(ToolkitFold fold) {
            Set<ToolkitFold> next = new HashSet<>(collapsed);
            if (!next.remove(fold)) {
                next.add(fold);
            }
            return new State(next, filter, provider, expanded);
        }

        /** 그 칩을 고른다. 이미 고른 칩이면 모두로 돌아간다. */
        public State toggleProvider(ProviderId id) {
            Optional<ProviderId> next = provider.equals(Optional.of(id)) ? Optional.empty() : Optional.of(id);
            return new State(collapsed, filter, next, expanded);
        }

        /** 그 항목의 상세를 편다(다른 것은 닫힌다). 이미 펼쳤으면 닫는다. */
        public State toggleExpanded(ToolkitItem item) {
            Optional<ToolkitItem> next = expanded.equals(Optional.of(item)) ? Optional.empty() : Optional.of(item);
            return new State(collapsed, filter, provider, next);
        }

        /** 거르는 중인가. */
        public boolean filtering() {
            return !filter.isBlank();
        }
    }

    /** 목록의 줄 하나. */
    public sealed interface Row {

        /** 범위 그룹 머리. {@code collapsed} 는 지금 보이는 모양(거르는 동안은 늘 편 채). */
        record Group(ToolkitGroup group, int count, boolean collapsed) implements Row {}

        /** 그룹 안의 종류 섹션 머리. {@code collapsed} 는 {@link Group} 과 같다. */
        record Header(ToolkitGroup group, ToolkitSection section, int count, boolean collapsed) implements Row {}

        /** 항목 줄. {@code expanded} 면 그 아래에 상세가 펼쳐진다. */
        record Item(ToolkitItem item, Badge badge, boolean expanded) implements Row {
            public Item {
                Objects.requireNonNull(item, "item");
                Objects.requireNonNull(badge, "badge");
            }
        }

        /** 거르기에 맞는 항목이 없다. */
        record NoMatch() implements Row {}
    }

    /** 공급자 칩 하나: 공급자와 그 항목 수. */
    public record Chip(ProviderId provider, int count) {
        public Chip {
            Objects.requireNonNull(provider, "provider");
        }
    }

    /** 고른 칩을 적용한 뷰(칩이 없으면 그대로). */
    public static ToolkitView visible(ToolkitView view, State state) {
        return state.provider().map(view::only).orElse(view);
    }

    /** 공급자 칩(처음 나온 순서). 공급자가 하나 이하면 칩 줄이 없다(빈 목록). */
    public static List<Chip> chips(ToolkitView view) {
        List<ProviderId> providers = view.providers();
        if (providers.size() < 2) {
            return List.of();
        }
        Map<ProviderId, Integer> counts = new LinkedHashMap<>();
        for (ProviderId provider : providers) {
            counts.put(provider, 0);
        }
        for (ToolkitItem item : view.items()) {
            counts.merge(item.provider(), 1, Integer::sum);
        }
        List<Chip> chips = new ArrayList<>();
        counts.forEach((provider, count) -> chips.add(new Chip(provider, count)));
        return List.copyOf(chips);
    }

    /**
     * 목록 줄. {@code winnerOf} 는 가려진 항목을 가린 항목({@code QueryToolkitUseCase#winnerOf}) — 가려진 항목을 그 아래에 붙이는 데만 쓴다.
     */
    public static List<Row> of(ToolkitView view, State state, Function<ToolkitItem, Optional<ToolkitItem>> winnerOf) {
        Objects.requireNonNull(view, "view");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(winnerOf, "winnerOf");
        String needle = state.filter().strip().toLowerCase(Locale.ROOT);
        Map<ToolkitGroup, List<ToolkitItem>> byGroup = new EnumMap<>(ToolkitGroup.class);
        for (ToolkitItem item : visible(view, state).items()) {
            if (matches(item, needle)) {
                byGroup.computeIfAbsent(ToolkitGroup.of(item.scope()), _ -> new ArrayList<>())
                        .add(item);
            }
        }
        List<Row> rows = new ArrayList<>();
        for (Map.Entry<ToolkitGroup, List<ToolkitItem>> group : byGroup.entrySet()) {
            boolean collapsed = collapsed(state, ToolkitFold.of(group.getKey()));
            rows.add(new Row.Group(group.getKey(), group.getValue().size(), collapsed));
            if (!collapsed) {
                rows.addAll(sections(group.getKey(), group.getValue(), state, winnerOf));
            }
        }
        if (rows.isEmpty() && state.filtering() && !visible(view, state).items().isEmpty()) {
            return List.of(new Row.NoMatch());
        }
        return List.copyOf(rows);
    }

    private static List<Row> sections(
            ToolkitGroup group,
            List<ToolkitItem> items,
            State state,
            Function<ToolkitItem, Optional<ToolkitItem>> winnerOf) {
        Map<ToolkitSection, List<ToolkitItem>> bySection = new EnumMap<>(ToolkitSection.class);
        for (ToolkitItem item : items) {
            bySection
                    .computeIfAbsent(ToolkitSection.of(item.kind()), _ -> new ArrayList<>())
                    .add(item);
        }
        List<Row> rows = new ArrayList<>();
        for (Map.Entry<ToolkitSection, List<ToolkitItem>> section : bySection.entrySet()) {
            boolean collapsed = collapsed(state, ToolkitFold.of(group, section.getKey()));
            rows.add(new Row.Header(group, section.getKey(), section.getValue().size(), collapsed));
            if (collapsed) {
                continue;
            }
            for (ToolkitItem item : ordered(section.getValue(), winnerOf)) {
                rows.add(new Row.Item(item, Badge.of(item), state.expanded().equals(Optional.of(item))));
            }
        }
        return rows;
    }

    private static boolean collapsed(State state, ToolkitFold fold) {
        return !state.filtering() && state.collapsed().contains(fold);
    }

    private static boolean matches(ToolkitItem item, String needle) {
        if (needle.isEmpty()) {
            return true;
        }
        return item.name().toLowerCase(Locale.ROOT).contains(needle)
                || item.description()
                        .map(text -> text.toLowerCase(Locale.ROOT).contains(needle))
                        .orElse(false);
    }

    private static boolean isIndex(ToolkitItem item) {
        return item.attributes().contains(INDEX);
    }

    // 이름순(자동 메모리는 끝에), 그다음 가려진 항목을 가린 항목 바로 아래로 옮긴다(가린 항목이 이 목록에 있을 때만)
    private static List<ToolkitItem> ordered(
            List<ToolkitItem> items, Function<ToolkitItem, Optional<ToolkitItem>> winnerOf) {
        List<ToolkitItem> sorted = new ArrayList<>(items);
        sorted.sort(IN_SECTION);
        Map<ToolkitItem, List<ToolkitItem>> attached = new HashMap<>();
        List<ToolkitItem> placed = new ArrayList<>();
        for (ToolkitItem item : sorted) {
            Optional<ToolkitItem> winner = item.shadowed()
                    ? winnerOf.apply(item).filter(w -> !w.shadowed() && sorted.contains(w))
                    : Optional.empty();
            if (winner.isPresent()) {
                attached.computeIfAbsent(winner.get(), _ -> new ArrayList<>()).add(item);
            } else {
                placed.add(item);
            }
        }
        List<ToolkitItem> out = new ArrayList<>(items.size());
        for (ToolkitItem item : placed) {
            out.add(item);
            out.addAll(attached.getOrDefault(item, List.of()));
        }
        return out;
    }
}
