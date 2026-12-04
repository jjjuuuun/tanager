package tanager.ui.notice;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 레일 알림 아이콘에 쌓인 알림(#391, 순수 값). 최근 것이 맨 앞이고 {@value #LIMIT}개까지 둔다. 같은 문장이 안 읽은 채 있으면 다시 쌓지 않는다 —
 * 창을 열 때마다 설정을 다시 읽어 같은 경고가 또 온다. 읽은 주의 알림이 같은 문장으로 다시 오면 시각만 새로 해 맨 위로 올리고 읽은 채 둔다(같은
 * 까닭이 그대로다). 읽은 정보 알림이 다시 오면 사용자가 같은 일을 또 한 것이라 새 알림이다. 같은 문장의 예전 줄은 뺀다.
 *
 * @param entries 최근 것부터
 * @param nextId 다음 알림의 번호
 */
record NoticeBoard(List<NoticeEntry> entries, long nextId) {
    /** 목록에 두는 알림 수. */
    static final int LIMIT = 50;

    private static final int BADGE_MAX = 9;

    NoticeBoard {
        entries = List.copyOf(entries);
    }

    static NoticeBoard empty() {
        return new NoticeBoard(List.of(), 1);
    }

    /** 알림 하나를 맨 앞에 더한다. 같은 문장이 안 읽은 채 있으면 그대로({@code this})다. */
    NoticeBoard post(NoticeLevel level, String text, Optional<String> path, Instant at) {
        boolean seen = false;
        for (NoticeEntry entry : entries) {
            if (entry.text().equals(text)) {
                if (entry.unread()) {
                    return this;
                }
                seen = true;
            }
        }
        boolean unread = !(seen && level == NoticeLevel.WARNING);
        List<NoticeEntry> next = new ArrayList<>();
        next.add(new NoticeEntry(nextId, at, level, text, path, unread));
        for (NoticeEntry entry : entries) {
            if (entry.text().equals(text)) {
                continue;
            }
            if (next.size() < LIMIT) {
                next.add(entry);
            }
        }
        return new NoticeBoard(next, nextId + 1);
    }

    /** 모두 읽었다 — 카드를 열었다. */
    NoticeBoard read() {
        if (unread() == 0) {
            return this;
        }
        return new NoticeBoard(entries.stream().map(NoticeEntry::read).toList(), nextId);
    }

    /** 안 읽은 알림 수. */
    int unread() {
        int count = 0;
        for (NoticeEntry entry : entries) {
            if (entry.unread()) {
                count++;
            }
        }
        return count;
    }

    /** 아이콘 모양: 안 읽은 주의 알림이 있으면 ⚠, 아니면 종. 안 읽은 것이 있으면 주의 색과 배지(9 넘으면 9+). */
    NoticeLook look() {
        int unread = unread();
        boolean warning = entries.stream().anyMatch(e -> e.unread() && e.level() == NoticeLevel.WARNING);
        Optional<String> badge = unread == 0
                ? Optional.empty()
                : Optional.of(unread > BADGE_MAX ? BADGE_MAX + "+" : Integer.toString(unread));
        return new NoticeLook(warning ? NoticeLook.Glyph.WARNING : NoticeLook.Glyph.BELL, unread > 0, badge);
    }
}
