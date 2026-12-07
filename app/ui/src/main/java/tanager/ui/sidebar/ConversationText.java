package tanager.ui.sidebar;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.ToIntFunction;
import tanager.domain.history.PastConversation;
import tanager.domain.history.TreeNode;
import tanager.ui.i18n.Msg;

/**
 * 대화 줄의 글자(시안 B, ADR-0006 개정 #203) — 요약, 검색 강조, 맞은 곳이 보이게 앞 자르기, 폭에 맞춘 끝 말줄임. 순수. 맞았는지는 트리 투영이
 * 정하고({@code TreeNode.Conversation.matched}) 여기서는 강조할 자리만 찾는다.
 */
final class ConversationText {
    /** 말줄임표. */
    static final String ELLIPSIS = "…";

    // 맞은 곳이 이 글자 수보다 뒤면 앞을 자른다. 자른 뒤에도 맞은 곳 앞의 글자를 조금 남긴다
    private static final int FRONT = 12;
    private static final int CONTEXT = 6;

    private ConversationText() {}

    /** 요약 글자 안의 강조 구간 [start, end). */
    record Highlight(int start, int end) {
        Highlight {
            if (start < 0 || end <= start) {
                throw new IllegalArgumentException("강조 구간이 틀렸다: " + start + ".." + end);
            }
        }
    }

    /** 그릴 글자와 그 안의 강조. */
    record Line(String text, Optional<Highlight> highlight) {
        Line {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(highlight, "highlight");
            highlight.ifPresent(h -> {
                if (h.end() > text.length()) {
                    throw new IllegalArgumentException("강조 구간이 글자 밖이다: " + h);
                }
            });
        }
    }

    /** 요약, 없으면 "(제목 없음)". */
    static String summary(PastConversation conversation) {
        return conversation.title().orElseGet(Msg.SIDEBAR_CONVERSATION_UNTITLED::text);
    }

    /** 줄에 보일 이름: Tanager 이름 > Claude Code {@code /rename} 이름 > 요약, 모두 없으면 "(제목 없음)"(#377). */
    static String label(TreeNode.Conversation row) {
        return row.label().orElseGet(Msg.SIDEBAR_CONVERSATION_UNTITLED::text);
    }

    /** {@code text} 에서 {@code query}(앞뒤 공백 무시, 대소문자 무시)가 처음 나오는 자리. 빈 검색어면 없다. */
    static Optional<Highlight> find(String text, String query) {
        String needle = query.strip();
        if (needle.isEmpty()) {
            return Optional.empty();
        }
        String lowered = needle.toLowerCase(Locale.ROOT);
        for (int i = 0; i + needle.length() <= text.length(); i++) {
            if (text.regionMatches(true, i, lowered, 0, needle.length())) {
                return Optional.of(new Highlight(i, i + needle.length()));
            }
        }
        return Optional.empty();
    }

    /** 맞은 곳이 앞 {@value #FRONT}자 뒤면 앞을 말줄임표로 잘라 맞은 곳이 보이게 한다. */
    static Line revealMatch(Line line) {
        if (line.highlight().isEmpty() || line.highlight().get().start() <= FRONT) {
            return line;
        }
        Highlight h = line.highlight().get();
        int cut = h.start() - CONTEXT;
        // 서로게이트 쌍 가운데에서 자르지 않는다
        if (Character.isLowSurrogate(line.text().charAt(cut))) {
            cut--;
        }
        int shift = cut - ELLIPSIS.length();
        return new Line(
                ELLIPSIS + line.text().substring(cut), Optional.of(new Highlight(h.start() - shift, h.end() - shift)));
    }

    /** 폭 {@code width} 를 넘으면 끝을 말줄임표로 줄인다. 강조는 보이는 데까지만 남는다. */
    static Line fit(Line line, int width, ToIntFunction<String> measure) {
        String text = line.text();
        if (measure.applyAsInt(text) <= width) {
            return line;
        }
        int keep = text.length();
        while (keep > 0 && measure.applyAsInt(text.substring(0, keep) + ELLIPSIS) > width) {
            keep--;
            if (keep > 0 && Character.isLowSurrogate(text.charAt(keep))) {
                keep--;
            }
        }
        int visible = keep;
        Optional<Highlight> highlight = line.highlight()
                .filter(h -> h.start() < visible)
                .map(h -> new Highlight(h.start(), Math.min(h.end(), visible)));
        return new Line(text.substring(0, keep) + ELLIPSIS, highlight);
    }
}
