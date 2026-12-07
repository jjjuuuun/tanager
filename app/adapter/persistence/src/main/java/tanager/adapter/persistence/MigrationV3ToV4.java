package tanager.adapter.persistence;

import java.util.List;
import tools.jackson.databind.node.ObjectNode;

/**
 * v3 → v4(#377). 이력의 {@code conversationLabels}(Tanager 에서 바꾼 대화 이름 · 보관)가 생겼다. v3 파일에는 없으므로 모양은 그대로 두고 버전만
 * 올린다 — 모든 대화가 이름 · 보관 없이 읽힌다. 새 필드를 모르는 이전 앱이 그 값을 조용히 버리고 덮어쓰지 않게 버전을 올린다(이전 앱은 상위 버전 파일을
 * 읽기 전용으로 연다).
 */
final class MigrationV3ToV4 implements Migration {

    @Override
    public long from() {
        return 3;
    }

    @Override
    public Step apply(ObjectNode root) {
        ObjectNode out = root.deepCopy();
        out.put("schemaVersion", to());
        return new Step(out, List.of());
    }
}
