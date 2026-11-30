package tanager.ui.palette;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 명령 팔레트의 찾기(#275): 이름 · 별칭 부분 일치(대소문자 무시, 한글 그대로), 최근 쓴 명령이 위로. 순수 함수라 Swing 없이 본다. */
class PaletteSearchTest {
    private static final PaletteCommand SPLIT_RIGHT = command("pane.splitRight", "오른쪽으로 분할");
    private static final PaletteCommand SPLIT_DOWN = command("pane.splitDown", "아래로 분할");
    private static final PaletteCommand NEW_TAB = command("tab.new", "새 탭 (기본 셸)");
    private static final PaletteCommand SETTINGS = command("settings.open", "설정");
    private static final List<PaletteCommand> ALL = List.of(SPLIT_RIGHT, SPLIT_DOWN, NEW_TAB, SETTINGS);

    private static PaletteCommand command(String id, String label) {
        return new PaletteCommand(id, label, List.of(id), Optional.empty(), () -> {});
    }

    private static List<String> ids(List<PaletteCommand> commands) {
        return commands.stream().map(PaletteCommand::id).toList();
    }

    @Test
    @DisplayName("빈 글자면 모든 명령을 원래 순서로 보인다")
    void blankShowsAll() {
        assertThat(ids(PaletteSearch.find(ALL, "", List.of())))
                .containsExactly("pane.splitRight", "pane.splitDown", "tab.new", "settings.open");
        assertThat(ids(PaletteSearch.find(ALL, "  ", List.of()))).hasSize(4);
    }

    @Test
    @DisplayName("이름의 부분 글자로 찾는다 — '분할' 이면 오른쪽으로 분할 · 아래로 분할")
    void substringOfLabel() {
        assertThat(ids(PaletteSearch.find(ALL, "분할", List.of()))).containsExactly("pane.splitRight", "pane.splitDown");
        assertThat(ids(PaletteSearch.find(ALL, " 아래 ", List.of()))).containsExactly("pane.splitDown");
    }

    @Test
    @DisplayName("별칭도 대소문자 없이 찾는다 — 'SPLITR' 은 pane.splitRight")
    void aliasIgnoresCase() {
        assertThat(ids(PaletteSearch.find(ALL, "SPLITR", List.of()))).containsExactly("pane.splitRight");
    }

    @Test
    @DisplayName("맞는 명령이 없으면 빈 목록")
    void noMatch() {
        assertThat(PaletteSearch.find(ALL, "없는명령", List.of())).isEmpty();
    }

    @Test
    @DisplayName("최근 쓴 명령이 위로 — 최근 것일수록 앞, 나머지는 원래 순서")
    void recentFirst() {
        // given: 설정을 먼저, 아래로 분할을 나중에 썼다
        List<String> recent = PaletteSearch.used(PaletteSearch.used(List.of(), "settings.open"), "pane.splitDown");

        // when
        List<PaletteCommand> found = PaletteSearch.find(ALL, "", recent);

        // then
        assertThat(recent).containsExactly("pane.splitDown", "settings.open");
        assertThat(ids(found)).containsExactly("pane.splitDown", "settings.open", "pane.splitRight", "tab.new");
    }

    @Test
    @DisplayName("다시 쓴 명령은 최근 목록 맨 앞으로 옮기고, 최근 목록은 길이가 정해져 있다")
    void usedMovesToFrontAndIsBounded() {
        // given
        List<String> recent = List.of();
        for (int i = 0; i < PaletteSearch.RECENT_LIMIT + 5; i++) {
            recent = PaletteSearch.used(recent, "c" + i);
        }

        // when
        recent = PaletteSearch.used(recent, "c" + (PaletteSearch.RECENT_LIMIT + 1));

        // then
        assertThat(recent).hasSize(PaletteSearch.RECENT_LIMIT).doesNotHaveDuplicates();
        assertThat(recent.getFirst()).isEqualTo("c" + (PaletteSearch.RECENT_LIMIT + 1));
    }

    @Test
    @DisplayName("같은 id 가 두 번 오면(기여자가 겹치면) 처음 것만 보인다")
    void duplicateIdsShownOnce() {
        // given
        PaletteCommand again = command("settings.open", "설정 (다른 곳)");

        // when
        List<PaletteCommand> found = PaletteSearch.find(List.of(SETTINGS, again), "설정", List.of());

        // then
        assertThat(found).extracting(PaletteCommand::label).containsExactly("설정");
    }
}
