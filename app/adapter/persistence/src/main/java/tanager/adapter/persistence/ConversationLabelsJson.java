package tanager.adapter.persistence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tanager.domain.history.Alias;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationKey;
import tanager.domain.history.ConversationLabel;
import tanager.domain.history.ConversationLabels;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * state.json 의 {@code history.conversationLabels} — Tanager 에서 바꾼 대화 이름 · 보관(#377, schemaVersion 4, SDD §9.2).
 * {@code [{"source": "claude-code", "env": {…}, "id": "…", "name": "…", "archived": true}]}. 이름이 없으면 {@code name} 을 쓰지 않는다. 대화
 * 내용 · 요약은 쓰지 않는다 — 사용자가 Tanager 에서 붙인 이름과 보관 여부뿐이다.
 */
final class ConversationLabelsJson {
    private static final String SOURCE = "source";
    private static final String ENV = "env";
    private static final String ID = "id";
    private static final String NAME = "name";
    private static final String ARCHIVED = "archived";

    // 파일 순서: 출처 → 환경 → ID. Map 순회 순서와 무관하게 결정적이다.
    private static final Comparator<Map.Entry<ConversationKey, ConversationLabel>> FILE_ORDER = Comparator.comparing(
                    (Map.Entry<ConversationKey, ConversationLabel> e) ->
                            e.getKey().origin().source().id())
            .thenComparing(e -> Environments.orderKey(e.getKey().origin().env()))
            .thenComparing(e -> e.getKey().id().value());

    private ConversationLabelsJson() {}

    /**
     * 없거나 배열이 아니면 빈 값이다(v3 이전 파일 호환). 출처 · 환경 · ID 가 틀린 원소는 버리고, 이름이 틀리면(제어 문자 · 너무 김) 이름만 버린다.
     * 같은 대화가 여럿이면 합친다 — 이름은 먼저 나온 것, 보관은 하나라도 보관이면 보관.
     */
    static ConversationLabels read(JsonNode node) {
        if (!(node instanceof ArrayNode array)) {
            return ConversationLabels.empty();
        }
        Map<ConversationKey, ConversationLabel> out = new HashMap<>();
        for (JsonNode element : array) {
            if (!(element instanceof ObjectNode o)) {
                continue;
            }
            Optional<VisitSource> source = JsonValues.string(o.get(SOURCE)).flatMap(VisitSource::parse);
            Optional<ShellEnvironment> env = Environments.read(o.get(ENV));
            Optional<ConversationId> id = JsonValues.string(o.get(ID)).flatMap(ConversationId::parse);
            if (source.isEmpty() || env.isEmpty() || id.isEmpty()) {
                continue;
            }
            Optional<Alias> name =
                    JsonValues.string(o.get(NAME)).flatMap(raw -> Alias.of(raw).value());
            JsonNode archivedNode = o.get(ARCHIVED);
            boolean archived = archivedNode != null && archivedNode.isBoolean() && archivedNode.booleanValue();
            out.merge(
                    new ConversationKey(new ImportOrigin(source.get(), env.get()), id.get()),
                    new ConversationLabel(name, archived),
                    ConversationLabelsJson::merged);
        }
        return new ConversationLabels(out);
    }

    static ArrayNode write(ConversationLabels labels) {
        List<Map.Entry<ConversationKey, ConversationLabel>> sorted =
                new ArrayList<>(labels.labels().entrySet());
        sorted.sort(FILE_ORDER);
        ArrayNode out = JsonNodeFactory.instance.arrayNode();
        for (Map.Entry<ConversationKey, ConversationLabel> e : sorted) {
            ObjectNode node = out.addObject();
            node.put(SOURCE, e.getKey().origin().source().id());
            Environments.write(node.putObject(ENV), e.getKey().origin().env());
            node.put(ID, e.getKey().id().value());
            e.getValue().name().ifPresent(name -> node.put(NAME, name.value()));
            node.put(ARCHIVED, e.getValue().archived());
        }
        return out;
    }

    private static ConversationLabel merged(ConversationLabel first, ConversationLabel later) {
        return new ConversationLabel(first.name().or(later::name), first.archived() || later.archived());
    }
}
