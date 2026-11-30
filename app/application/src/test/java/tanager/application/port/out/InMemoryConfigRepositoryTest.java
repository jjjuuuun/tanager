package tanager.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.session.ProfileId;

/** 계약 밖의 Fake 기록 규칙(#272). */
class InMemoryConfigRepositoryTest {

    @Test
    @DisplayName("saves 는 save 에 넘긴 값과 성공한 update 뒤의 설정을 차례로 남긴다 — 쓰기를 세는 테스트가 두 길을 같게 본다")
    void savesRecordsBothWritePaths() {
        // given
        InMemoryConfigRepository config = new InMemoryConfigRepository();
        AppConfig saved = AppConfig.defaults().withDefaultProfile(new ProfileId("cmd"));

        // when
        config.save(saved);
        config.update(Map.of(ConfigPath.DEFAULT_PROFILE, Optional.of(new JsonValue.Text("wsl:A"))));

        // then
        assertThat(config.saves())
                .containsExactly(saved, AppConfig.defaults().withDefaultProfile(new ProfileId("wsl:A")));
        assertThat(config.updates()).hasSize(1);
    }

    @Test
    @DisplayName("쓰기 실패를 정하면 update 도 실패하고 saves 에 남지 않는다")
    void failedUpdateIsNotASave() {
        // given
        InMemoryConfigRepository config = new InMemoryConfigRepository();
        ConfigError error = new ConfigError.WriteFailed("disk");
        config.willFailSave(error);

        // when
        var result = config.update(Map.of(ConfigPath.DEFAULT_PROFILE, Optional.empty()));

        // then
        assertThat(result.error()).contains(error);
        assertThat(config.saves()).isEmpty();
        assertThat(config.updates()).hasSize(1);
    }
}
