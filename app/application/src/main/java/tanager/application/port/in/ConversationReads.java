package tanager.application.port.in;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.ShellEnvironment;

/**
 * 이번 실행에서 처음 읽는 중인 대화 기록(#387) — origin 마다 읽기를 맡긴 시각. 읽은 결과가 상태에 반영되거나(실패 포함) 읽지 못하고 그만두면
 * 빠진다. 다 읽은 origin 을 다시 읽을 때는 넣지 않는다 — 이미 대화 수가 보인다. 화면 문장은 UI 가 만든다(#137).
 *
 * @param loading origin → 읽기를 맡긴 시각
 */
public record ConversationReads(Map<ImportOrigin, Instant> loading) {
    /** 읽는 중인 것이 없다. */
    public static final ConversationReads NONE = new ConversationReads(Map.of());

    public ConversationReads {
        loading = Map.copyOf(loading);
    }

    /** {@code env} 의 대화를 처음 읽는 중이면 그중 가장 먼저 맡긴 시각. */
    public Optional<Instant> since(ShellEnvironment env) {
        Optional<Instant> earliest = Optional.empty();
        for (Map.Entry<ImportOrigin, Instant> entry : loading.entrySet()) {
            if (entry.getKey().env().equals(env)
                    && earliest.map(e -> entry.getValue().isBefore(e)).orElse(true)) {
                earliest = Optional.of(entry.getValue());
            }
        }
        return earliest;
    }
}
