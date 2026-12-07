package tanager.ui.notice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 레일 알림 아이콘이 보일 모양 · 안 읽은 수 · 목록(#391). Swing 없는 순수 판정이다. */
class NoticeBoardTest {
    private static final Instant AT = Instant.parse("2026-12-04T05:00:00Z");

    private static NoticeBoard post(NoticeBoard board, NoticeLevel level, String text) {
        return board.post(level, text, Optional.empty(), AT);
    }

    @Test
    @DisplayName("알림이 없으면 흐린 종 모양이고 배지가 없다")
    void emptyIsQuietBell() {
        // given
        NoticeBoard board = NoticeBoard.empty();

        // then
        assertThat(board.unread()).isZero();
        assertThat(board.look()).isEqualTo(new NoticeLook(NoticeLook.Glyph.BELL, false, Optional.empty()));
        assertThat(board.entries()).isEmpty();
    }

    @Test
    @DisplayName("정보 알림이 오면 주의 색으로 바뀌고 배지 1 이 붙는다 — 모양은 종이다")
    void infoAlertsWithBell() {
        // when
        NoticeBoard board = post(NoticeBoard.empty(), NoticeLevel.INFO, "a");

        // then
        assertThat(board.unread()).isEqualTo(1);
        assertThat(board.look()).isEqualTo(new NoticeLook(NoticeLook.Glyph.BELL, true, Optional.of("1")));
    }

    @Test
    @DisplayName("안 읽은 주의 단계 알림이 하나라도 있으면 ⚠ 모양이다")
    void warningShowsWarningGlyph() {
        // when
        NoticeBoard board = post(post(NoticeBoard.empty(), NoticeLevel.WARNING, "w"), NoticeLevel.INFO, "i");

        // then
        assertThat(board.look()).isEqualTo(new NoticeLook(NoticeLook.Glyph.WARNING, true, Optional.of("2")));
    }

    @Test
    @DisplayName("읽으면 기본 색 · 종 모양으로 돌아가고 배지가 사라지지만 목록은 남는다")
    void readReturnsToRest() {
        // given
        NoticeBoard board = post(NoticeBoard.empty(), NoticeLevel.WARNING, "w");

        // when
        NoticeBoard read = board.read();

        // then
        assertThat(read.unread()).isZero();
        assertThat(read.look()).isEqualTo(new NoticeLook(NoticeLook.Glyph.BELL, false, Optional.empty()));
        assertThat(read.entries()).extracting(NoticeEntry::text).containsExactly("w");
        assertThat(read.entries()).noneMatch(NoticeEntry::unread);
    }

    @Test
    @DisplayName("최근 알림이 맨 위다")
    void newestFirst() {
        // when
        NoticeBoard board = post(post(NoticeBoard.empty(), NoticeLevel.INFO, "a"), NoticeLevel.INFO, "b");

        // then
        assertThat(board.entries()).extracting(NoticeEntry::text).containsExactly("b", "a");
        assertThat(board.entries().get(0).id())
                .isNotEqualTo(board.entries().get(1).id());
    }

    private static NoticeBoard quiet(NoticeBoard board, NoticeLevel level, String text, Instant at) {
        return board.post(level, text, Optional.empty(), Notice.Repeat.QUIET, at);
    }

    @Test
    @DisplayName("자동으로 반복되는 알림(창마다 설정을 다시 읽음)은 같은 문장이 안 읽은 채 있으면 다시 쌓지 않는다")
    void quietSameUnreadIsIgnored() {
        // given
        NoticeBoard board = quiet(NoticeBoard.empty(), NoticeLevel.WARNING, "w", AT);

        // when
        NoticeBoard again = quiet(board, NoticeLevel.WARNING, "w", AT.plusSeconds(1));

        // then
        assertThat(again).isSameAs(board);
    }

    @Test
    @DisplayName("자동으로 반복되는 알림을 읽은 뒤 같은 문장이 다시 오면 시각만 새로 해 맨 위로 — 읽은 채 둔다")
    void quietSameAfterReadStaysRead() {
        // given
        NoticeBoard board = post(quiet(NoticeBoard.empty(), NoticeLevel.WARNING, "w", AT), NoticeLevel.INFO, "b")
                .read();
        Instant later = AT.plusSeconds(60);

        // when
        NoticeBoard again = quiet(board, NoticeLevel.WARNING, "w", later);

        // then
        assertThat(again.entries()).extracting(NoticeEntry::text).containsExactly("w", "b");
        assertThat(again.entries().getFirst().at()).isEqualTo(later);
        assertThat(again.unread()).isZero();
    }

    @Test
    @DisplayName("사용자 동작의 결과는 읽은 뒤 같은 경고가 다시 와도 새 알림이다 — 예전 줄은 빠진다")
    void alertSameAfterReadIsNew() {
        // given
        NoticeBoard board = post(post(NoticeBoard.empty(), NoticeLevel.WARNING, "a"), NoticeLevel.INFO, "b")
                .read();

        // when
        NoticeBoard again = post(board, NoticeLevel.WARNING, "a");

        // then
        assertThat(again.entries()).extracting(NoticeEntry::text).containsExactly("a", "b");
        assertThat(again.entries().getFirst().unread()).isTrue();
        assertThat(again.unread()).isEqualTo(1);
    }

    @Test
    @DisplayName("사용자 동작의 결과가 안 읽은 같은 문장으로 다시 오면 새 줄로 바꿔 맨 위에 둔다 — 안 읽은 수는 그대로")
    void alertSameUnreadIsRefreshed() {
        // given
        NoticeBoard board = post(post(NoticeBoard.empty(), NoticeLevel.WARNING, "a"), NoticeLevel.INFO, "b");
        long before = board.entries().get(1).id();

        // when
        NoticeBoard again = post(board, NoticeLevel.WARNING, "a");

        // then
        assertThat(again.entries()).extracting(NoticeEntry::text).containsExactly("a", "b");
        assertThat(again.entries().getFirst().id()).isNotEqualTo(before);
        assertThat(again.unread()).isEqualTo(2);
    }

    @Test
    @DisplayName("목록은 최근 " + NoticeBoard.LIMIT + "개까지 — 오래된 것부터 버린다")
    void keepsRecentOnly() {
        // given
        NoticeBoard board = NoticeBoard.empty();

        // when
        for (int i = 0; i < NoticeBoard.LIMIT + 5; i++) {
            board = post(board, NoticeLevel.INFO, "n" + i);
        }

        // then
        assertThat(board.entries()).hasSize(NoticeBoard.LIMIT);
        assertThat(board.entries().getFirst().text()).isEqualTo("n" + (NoticeBoard.LIMIT + 4));
        assertThat(board.entries().getLast().text()).isEqualTo("n5");
        assertThat(board.unread()).isEqualTo(NoticeBoard.LIMIT);
    }

    @ParameterizedTest(name = "안 읽은 {0}개 → 배지 {1}")
    @CsvSource({"1, 1", "9, 9", "10, 9+", "30, 9+"})
    @DisplayName("배지는 9 를 넘으면 9+ 다")
    void badgeCaps(int count, String badge) {
        // given
        NoticeBoard board = NoticeBoard.empty();

        // when
        for (int i = 0; i < count; i++) {
            board = post(board, NoticeLevel.INFO, "n" + i);
        }

        // then
        assertThat(board.look().badge()).contains(badge);
    }

    @Test
    @DisplayName("경로 · 시각 · 단계를 그대로 담는다")
    void keepsFields() {
        // when
        NoticeBoard board = NoticeBoard.empty().post(NoticeLevel.WARNING, "t", Optional.of("/tmp/a"), AT);

        // then
        NoticeEntry entry = board.entries().getFirst();
        assertThat(entry.level()).isEqualTo(NoticeLevel.WARNING);
        assertThat(entry.path()).contains("/tmp/a");
        assertThat(entry.at()).isEqualTo(AT);
        assertThat(entry.unread()).isTrue();
    }
}
