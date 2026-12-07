package tanager.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** state.json v2 → v3 마이그레이션(#386): 창별 대화가 생겼다 — v2 파일은 버전만 바뀐다. */
class MigrationV2ToV3Test {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final MigrationV2ToV3 MIGRATION = new MigrationV2ToV3();

    private static ObjectNode fixture(String name) {
        try (InputStream in = MigrationV2ToV3Test.class.getResourceAsStream("/state/" + name)) {
            return (ObjectNode) JSON.readTree(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("v2 예시는 schemaVersion 만 3 이 되고 나머지(창 · 이력 · 모르는 키)는 그대로다 — 창별 대화 없이 복원, 알림 없음")
    void onlyVersionChanges() {
        // given
        ObjectNode v2 = fixture("v2.json");
        ObjectNode untouched = v2.deepCopy();

        // when
        Migration.Step step = MIGRATION.apply(v2);

        // then
        ObjectNode expected = v2.deepCopy().put("schemaVersion", 3L);
        assertThat(step.root()).isEqualTo(expected);
        assertThat(step.notices()).isEmpty();
        assertThat(v2).as("입력은 바꾸지 않는다").isEqualTo(untouched);
        assertThat(MIGRATION.from()).isEqualTo(2);
        assertThat(MIGRATION.to()).isEqualTo(3);
    }
}
