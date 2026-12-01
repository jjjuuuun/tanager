package tanager.ui.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.AnimationMode;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.AppearanceConfig;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.ProfileSettings;
import tanager.application.port.out.ThemeMode;
import tanager.domain.session.ProfileId;

/** 설정 창 안의 값(#310): 읽은 설정 위에 저장하지 않은 변경을 얹는다 — 저장 · 다시 읽기 · 버리기. */
class SettingsDraftTest {
    private static final ConfigPath THEME = ConfigPath.of("appearance", "theme");
    private static final ConfigPath SIZE = ConfigPath.of("terminal", "size");
    private static final JsonValue DARK = new JsonValue.Text("DARK");
    private static final JsonValue LIGHT = new JsonValue.Text("LIGHT");

    private static AppConfig theme(ThemeMode theme) {
        AppConfig base = AppConfig.defaults();
        return new AppConfig(
                base.defaultProfile(),
                base.profiles(),
                base.openPlacement(),
                new AppearanceConfig(theme, AnimationMode.AUTO),
                base.terminal(),
                base.history(),
                base.monitor(),
                base.keys(),
                base.toolkit());
    }

    @Test
    @DisplayName("값을 바꾸면 창 안 값만 바뀌고 저장한 값은 그대로다")
    void editChangesOnlyTheDraft() {
        // given
        SettingsDraft draft = SettingsDraft.of(AppConfig.defaults());

        // when
        SettingsDraft edited = draft.edit(Map.of(THEME, Optional.of(DARK)));

        // then
        assertThat(edited.valueOf(THEME)).contains(DARK);
        assertThat(edited.saved()).isEqualTo(AppConfig.defaults());
        assertThat(edited.pending()).containsExactly(Map.entry(THEME, Optional.of(DARK)));
        assertThat(edited.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("저장한 값과 같게 되돌리면 저장하지 않은 변경에서 빠진다")
    void editBackToSavedIsNoChange() {
        // given
        SettingsDraft edited = SettingsDraft.of(AppConfig.defaults()).edit(Map.of(THEME, Optional.of(DARK)));

        // when
        SettingsDraft back = edited.edit(Map.of(THEME, Optional.of(new JsonValue.Text("SYSTEM"))));

        // then
        assertThat(back.isEmpty()).isTrue();
    }

    @Test
    @DisplayName("키를 지우는 변경(기본값으로)은 기본값을 보이고, 이미 기본값이면 변경이 아니다")
    void removingKeyShowsDefault() {
        // given
        SettingsDraft dark = SettingsDraft.of(theme(ThemeMode.DARK));

        // when
        SettingsDraft reset = dark.edit(Map.of(THEME, Optional.empty()));
        SettingsDraft none = SettingsDraft.of(AppConfig.defaults()).edit(Map.of(THEME, Optional.empty()));

        // then
        assertThat(reset.valueOf(THEME)).contains(new JsonValue.Text("SYSTEM"));
        assertThat(reset.count()).isEqualTo(1);
        assertThat(none.isEmpty()).isTrue();
    }

    @Test
    @DisplayName("설정을 다시 읽으면 변경이 없는 키는 새 값을, 변경이 있는 키는 사용자 값을 보인다")
    void rebaseKeepsUserChanges() {
        // given 크기만 바꿨다
        SettingsDraft edited =
                SettingsDraft.of(AppConfig.defaults()).edit(Map.of(SIZE, Optional.of(new JsonValue.Int(16))));

        // when 밖에서 테마가 라이트로 바뀌었다
        SettingsDraft rebased = edited.rebase(theme(ThemeMode.LIGHT));

        // then
        assertThat(rebased.valueOf(THEME)).contains(LIGHT);
        assertThat(rebased.valueOf(SIZE)).contains(new JsonValue.Int(16));
        assertThat(rebased.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("다시 읽은 값이 사용자 변경과 같아지면 그 변경은 빠진다(저장이 끝났다)")
    void rebaseDropsSavedChanges() {
        // given
        SettingsDraft edited = SettingsDraft.of(AppConfig.defaults()).edit(Map.of(THEME, Optional.of(DARK)));

        // when
        SettingsDraft rebased = edited.rebase(theme(ThemeMode.DARK));

        // then
        assertThat(rebased.isEmpty()).isTrue();
        assertThat(rebased.valueOf(THEME)).contains(DARK);
    }

    @Test
    @DisplayName("저장이 끝나면 보낸 변경만 빠지고, 그 사이 새로 바꾼 값은 남는다")
    void savedRemovesOnlySentChanges() {
        // given
        SettingsDraft edited = SettingsDraft.of(AppConfig.defaults()).edit(Map.of(THEME, Optional.of(DARK)));
        Map<ConfigPath, Optional<JsonValue>> sent = edited.pending();
        SettingsDraft more = edited.edit(Map.of(SIZE, Optional.of(new JsonValue.Int(16))));

        // when 쓴 뒤 다시 읽은 설정이 기본값과 같다고 해도(읽기 규칙으로 정리돼도) 보낸 키는 빠진다
        SettingsDraft saved = more.afterSave(sent, AppConfig.defaults());

        // then
        assertThat(saved.pending()).containsOnlyKeys(SIZE);
    }

    @Test
    @DisplayName("버리면 저장한 값으로 돌아간다")
    void discardReturnsToSaved() {
        // given
        SettingsDraft edited = SettingsDraft.of(theme(ThemeMode.LIGHT)).edit(Map.of(THEME, Optional.of(DARK)));

        // when
        SettingsDraft discarded = edited.discard();

        // then
        assertThat(discarded.isEmpty()).isTrue();
        assertThat(discarded.valueOf(THEME)).contains(LIGHT);
    }

    @Test
    @DisplayName("셸별 표는 저장한 칸 위에 바꾼 칸을 얹고, 새 셸 id 도 보인다")
    void profileTableOverlaysCells() {
        // given
        AppConfig saved = new AppConfig(
                Optional.empty(), Map.of(new ProfileId("cmd"), new ProfileSettings(Optional.of("C:\\work"))));
        ConfigPath cmd = ConfigPath.of("profiles", "cmd", "startDir");
        ConfigPath wsl = ConfigPath.of("profiles", "wsl-ubuntu", "startDir");

        // when
        SettingsDraft edited = SettingsDraft.of(saved)
                .edit(Map.of(cmd, Optional.empty(), wsl, Optional.of(new JsonValue.Text("/home"))));

        // then
        assertThat(edited.valueOf(cmd)).isEmpty();
        assertThat(edited.valueOf(wsl)).contains(new JsonValue.Text("/home"));
        assertThat(edited.profileIds()).contains("cmd", "wsl-ubuntu");
        assertThat(edited.valueOf(ConfigPath.of("profiles")))
                .contains(new JsonValue.Obj(
                        Map.of("wsl-ubuntu", new JsonValue.Obj(Map.of("startDir", new JsonValue.Text("/home"))))));
    }

    @Test
    @DisplayName("키 표는 바꾼 바인딩을 얹어 충돌 검사에 쓴다")
    void keysOverlayBindings() {
        // given
        ConfigPath split = ConfigPath.of("keys", "bindings", "pane.splitRight");

        // when
        SettingsDraft edited = SettingsDraft.of(AppConfig.defaults())
                .edit(Map.of(split, Optional.of(new JsonValue.Text("ctrl shift D"))));

        // then
        assertThat(edited.keys().bindings()).containsEntry("pane.splitRight", "ctrl shift D");
        assertThat(edited.keys().prefix()).isEmpty();
    }
}
