package tanager.ui.palette;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** 명령 팔레트의 찾기(#275). 순수 함수다 — 이름 · 별칭 부분 일치(대소문자 무시, 한글은 그대로), 최근 쓴 명령이 위로. 한글 초성 찾기는 나중. */
final class PaletteSearch {
    /** 기억하는 최근 명령 수. */
    static final int RECENT_LIMIT = 20;

    private PaletteSearch() {}

    /**
     * {@code query} 에 맞는 명령. 최근 쓴 것({@code recent}, 최근 것이 앞)이 먼저, 나머지는 {@code all} 순서. 같은 id 는 처음 것만 남긴다.
     */
    static List<PaletteCommand> find(List<PaletteCommand> all, String query, List<String> recent) {
        Objects.requireNonNull(all, "all");
        Objects.requireNonNull(recent, "recent");
        String needle = fold(Objects.requireNonNull(query, "query").strip());
        Set<String> seen = new HashSet<>();
        List<PaletteCommand> found = new ArrayList<>();
        for (PaletteCommand command : all) {
            if (seen.add(command.id()) && matches(command, needle)) {
                found.add(command);
            }
        }
        // 정렬은 안정적이라 최근이 아닌 명령은 원래 순서를 지킨다
        found.sort(Comparator.comparingInt(command -> rank(recent, command.id())));
        return List.copyOf(found);
    }

    /** {@code id} 를 방금 썼다 — 맨 앞으로 옮긴 새 최근 목록({@value #RECENT_LIMIT} 개까지). */
    static List<String> used(List<String> recent, String id) {
        Objects.requireNonNull(id, "id");
        List<String> next = new ArrayList<>();
        next.add(id);
        for (String other : recent) {
            if (!other.equals(id) && next.size() < RECENT_LIMIT) {
                next.add(other);
            }
        }
        return List.copyOf(next);
    }

    private static boolean matches(PaletteCommand command, String needle) {
        if (needle.isEmpty() || fold(command.label()).contains(needle)) {
            return true;
        }
        for (String alias : command.aliases()) {
            if (fold(alias).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static int rank(List<String> recent, String id) {
        int index = recent.indexOf(id);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    private static String fold(String text) {
        return text.toLowerCase(Locale.ROOT);
    }
}
