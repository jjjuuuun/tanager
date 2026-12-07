package tanager.domain.history;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * AI 도구의 이전 대화 하나(FR-TK-09). 트리 투영의 입력이라 history 에 둔다. {@code title} 은 첫 사용자
 * 메시지의 앞부분을 {@link #summarize} 로 줄인 것이고, 없으면 empty. {@code customTitle} 은 도구 안에서 사용자가 붙인 이름(Claude Code
 * {@code /rename}, #377)을 같은 규칙으로 줄인 것이고, 없으면 empty. 대화 내용은 개인 정보라(NFR-06) 메모리에만 둔다 — 저장 · 로그하지 않는다.
 * 불변식: title · customTitle 이 있으면 이미 요약 규칙대로다({@code summarize(title) == title}).
 */
public record PastConversation(
        VisitSource source,
        ConversationId id,
        WorkspacePath cwd,
        Optional<String> title,
        Instant lastActive,
        Optional<String> customTitle) {

    /** 요약의 최대 길이(코드 포인트). */
    public static final int TITLE_MAX_CODE_POINTS = 80;

    public PastConversation {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(cwd, "cwd");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(lastActive, "lastActive");
        Objects.requireNonNull(customTitle, "customTitle");
        if (title.isPresent() && !summarize(title.get()).equals(title)) {
            throw new IllegalArgumentException("대화 제목이 요약 규칙(공백 접기 · 80 코드 포인트 · 제어 문자 없음)에 맞지 않는다");
        }
        if (customTitle.isPresent() && !summarize(customTitle.get()).equals(customTitle)) {
            throw new IllegalArgumentException("대화 이름이 요약 규칙(공백 접기 · 80 코드 포인트 · 제어 문자 없음)에 맞지 않는다");
        }
    }

    /** 도구 안에서 붙인 이름이 없는 대화. */
    public PastConversation(
            VisitSource source, ConversationId id, WorkspacePath cwd, Optional<String> title, Instant lastActive) {
        this(source, id, cwd, title, lastActive, Optional.empty());
    }

    /** Tanager 표시 정보(이름 · 보관)의 키 — 출처 · cwd 의 환경 · ID(#377). */
    public ConversationKey key() {
        return new ConversationKey(new ImportOrigin(source, cwd.env()), id);
    }

    /** 보일 제목: 도구 안에서 붙인 이름, 없으면 첫 메시지 요약. Tanager 이름은 {@link ConversationLabel} 이 따로 든다. */
    public Optional<String> shownTitle() {
        return customTitle.or(() -> title);
    }

    /** 이 대화의 정체(실행 중인 대화와 맞출 때). */
    public ConversationRef ref() {
        return new ConversationRef(source, id);
    }

    /**
     * 원문을 목록에 그릴 요약으로 줄인다. 공백류(줄바꿈 · 탭 포함)는 하나로 접고, 제어 · 서식(방향 제어, 폭 없는 문자) 문자는 지우고, 앞뒤 공백을
     * 벗겨 {@value #TITLE_MAX_CODE_POINTS} 코드 포인트로 자른다. 보이는 글자가 없으면 empty.
     */
    public static Optional<String> summarize(String raw) {
        Objects.requireNonNull(raw, "raw");
        StringBuilder out = new StringBuilder();
        int count = 0;
        boolean pendingSpace = false;
        for (int i = 0; i < raw.length() && count < TITLE_MAX_CODE_POINTS; ) {
            int cp = raw.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                pendingSpace = count > 0;
            } else if (!isInvisible(cp)) {
                if (pendingSpace) {
                    out.append(' ');
                    count++;
                    pendingSpace = false;
                    if (count == TITLE_MAX_CODE_POINTS) {
                        break;
                    }
                }
                out.appendCodePoint(cp);
                count++;
            }
        }
        String s = out.toString().strip();
        return s.isEmpty() ? Optional.empty() : Optional.of(s);
    }

    private static boolean isInvisible(int cp) {
        int type = Character.getType(cp);
        return Character.isISOControl(cp)
                || type == Character.FORMAT
                || type == Character.LINE_SEPARATOR
                || type == Character.PARAGRAPH_SEPARATOR;
    }
}
