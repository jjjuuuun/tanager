package tanager.domain.history;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;
import tanager.domain.shared.Result;

/**
 * 대화마다 Tanager 가 붙인 표시 정보(#377). 불변 — 바꾸는 메서드는 새 값을 돌려준다. 빈 표시 정보({@link ConversationLabel#isEmpty})는
 * 담지 않는다 — 같은 상태가 한 모양이어야 바뀜 비교 · 저장 내용이 맞다. 대화 목록에 없는 키도 지우지 않는다 — 기록을 다시 읽기 전이거나 그
 * 환경을 지금 읽지 못할 수 있다.
 */
public record ConversationLabels(Map<ConversationKey, ConversationLabel> labels) {

    private static final ConversationLabels EMPTY = new ConversationLabels(Map.of());

    public ConversationLabels {
        Map<ConversationKey, ConversationLabel> kept = new HashMap<>();
        for (Map.Entry<ConversationKey, ConversationLabel> e : labels.entrySet()) {
            Objects.requireNonNull(e.getKey(), "key");
            if (!e.getValue().isEmpty()) {
                kept.put(e.getKey(), e.getValue());
            }
        }
        labels = Map.copyOf(kept);
    }

    /** 표시 정보가 없다. */
    public static ConversationLabels empty() {
        return EMPTY;
    }

    /** {@code key} 의 표시 정보. 없으면 {@link ConversationLabel#NONE}. */
    public ConversationLabel of(ConversationKey key) {
        return labels.getOrDefault(Objects.requireNonNull(key, "key"), ConversationLabel.NONE);
    }

    /**
     * 이름을 붙이거나 지운다. empty · 빈 값 · 공백뿐인 값은 지움이다(도구 안의 이름 · 요약으로 돌아간다). 그 밖의 값은 {@link Alias#of} 규칙(앞뒤 공백
     * 벗김 · 64 코드 포인트 · 제어 문자 없음)을 따르고, 틀리면 {@link HistoryError.InvalidAlias}.
     */
    public Result<ConversationLabels, HistoryError> rename(ConversationKey key, Optional<String> raw) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(raw, "raw");
        if (raw.isEmpty() || raw.get().isBlank()) {
            return Result.ok(update(key, label -> label.withName(Optional.empty())));
        }
        return Alias.of(raw.get())
                .<HistoryError>mapError(e -> e)
                .map(name -> update(key, label -> label.withName(Optional.of(name))));
    }

    /** 보관하거나 꺼낸다. 이름은 그대로다. */
    public ConversationLabels archive(ConversationKey key, boolean archived) {
        Objects.requireNonNull(key, "key");
        return update(key, label -> label.withArchived(archived));
    }

    private ConversationLabels update(ConversationKey key, UnaryOperator<ConversationLabel> change) {
        Map<ConversationKey, ConversationLabel> next = new HashMap<>(labels);
        next.put(key, change.apply(of(key)));
        return new ConversationLabels(next);
    }
}
