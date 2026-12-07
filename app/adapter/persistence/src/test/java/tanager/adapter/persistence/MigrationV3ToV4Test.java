package tanager.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** state.json v3 → v4 마이그레이션(#377): 대화 이름 · 보관(history.conversationLabels)이 생겼다 — v3 파일은 버전만 바뀐다. */
class MigrationV3ToV4Test {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final MigrationV3ToV4 MIGRATION = new MigrationV3ToV4();

    private static ObjectNode fixture(String name) {
        try (InputStream in = MigrationV3ToV4Test.class.getResourceAsStream("/state/" + name)) {
            return (ObjectNode) JSON.readTree(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("v3 예시는 schemaVersion 만 4 가 되고 나머지(창 · 창별 대화 · 이력)는 그대로다 — 이름 · 보관 없이 읽힘, 알림 없음")
    void onlyVersionChanges() {
        // given
        ObjectNode v3 = fixture("v3.json");
        ObjectNode untouched = v3.deepCopy();

        // when
        Migration.Step step = MIGRATION.apply(v3);

        // then
        ObjectNode expected = v3.deepCopy().put("schemaVersion", 4L);
        assertThat(step.root()).isEqualTo(expected);
        assertThat(step.notices()).isEmpty();
        assertThat(v3).as("입력은 바꾸지 않는다").isEqualTo(untouched);
        assertThat(MIGRATION.from()).isEqualTo(3);
        assertThat(MIGRATION.to()).isEqualTo(4);
    }
}
