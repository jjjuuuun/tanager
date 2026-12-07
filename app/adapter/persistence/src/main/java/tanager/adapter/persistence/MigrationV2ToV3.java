package tanager.adapter.persistence;

import java.util.List;
import tools.jackson.databind.node.ObjectNode;

/**
 * v2 → v3(#386). 창의 {@code conversation}(그 창에서 돌던 대화)이 생겼다. v2 파일에는 없으므로 모양은 그대로 두고 버전만 올린다 — 모든 창이 대화
 * 없이(셸만) 복원된다. 새 필드를 모르는 이전 앱이 그 대화를 조용히 버리고 덮어쓰지 않게 버전을 올린다(이전 앱은 상위 버전 파일을 읽기 전용으로 연다).
 */
final class MigrationV2ToV3 implements Migration {

    @Override
    public long from() {
        return 2;
    }

    @Override
    public Step apply(ObjectNode root) {
        ObjectNode out = root.deepCopy();
        out.put("schemaVersion", to());
        return new Step(out, List.of());
    }
}
