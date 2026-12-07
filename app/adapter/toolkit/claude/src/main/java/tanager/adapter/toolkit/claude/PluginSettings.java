package tanager.adapter.toolkit.claude;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 범위마다의 설정을 합친 플러그인 켜짐 · 계정 동기화(#389). 키마다 우선순위가 가장 높은 범위의 값을 쓴다 — 사용자 {@code ~/.claude/settings.json}
 * &lt; 프로젝트 {@code .claude/settings.json} &lt; 로컬 {@code .claude/settings.local.json} &lt; 관리형({@code managed-settings.json}
 * 다음 {@code managed-settings.d/*.json} 이름순). 문서 plugins/loading "Find where a plugin is enabled"(2026-12-05 확인). 동기화 키
 * {@code syncClaudeAiSkills} · {@code syncClaudeAiPlugins} 는 사용자 · 로컬 · 관리형만 읽고, 그중 어디든 {@code false} 가 있으면 끈다 — 덮어쓰기가 아니라 관리형 {@code true} 보다도 {@code false} 가 이긴다(settings-reference).
 *
 * <p>설정 파일은 {@link Collector#peek} 로 읽는다 — 지문 재기도 같은 길(어느 플러그인 폴더를 볼지)을 걷는다. 형식 경고는 {@link
 * SettingsReader} 가 이미 낸다.
 *
 * @param enabled 플러그인 식별자 → 켜짐(설정이 말한 것만)
 * @param syncSkills 계정 스킬을 읽는가
 * @param syncPlugins 계정 플러그인을 읽는가
 */
record PluginSettings(Map<String, Boolean> enabled, boolean syncSkills, boolean syncPlugins) {

    /** 설정 파일에서 읽는 최대 바이트. 넘으면 형식 오류로 보고 그 파일은 없는 셈 친다. */
    static final int MAX_BYTES = 1024 * 1024;

    private static final String SKILLS = "skills";
    private static final String PLUGINS = "plugins";

    PluginSettings {
        enabled = Map.copyOf(enabled);
    }

    static PluginSettings read(ClaudeLayout layout, Collector out) {
        Map<String, Boolean> enabled = new HashMap<>();
        Map<String, Boolean> sync = new HashMap<>();
        layout.locations()
                .userDir()
                .flatMap(dir -> dir.child(SettingsReader.SETTINGS_FILE))
                .ifPresent(file -> apply(out, file, enabled, Optional.of(sync)));
        Optional<Location> project = layout.base().flatMap(base -> base.child(layout.projectDirName()));
        project.flatMap(dir -> dir.child(SettingsReader.SETTINGS_FILE))
                .ifPresent(file -> apply(out, file, enabled, Optional.empty()));
        project.flatMap(dir -> dir.child(SettingsReader.LOCAL_FILE))
                .ifPresent(file -> apply(out, file, enabled, Optional.of(sync)));
        layout.managed().ifPresent(dir -> {
            dir.child(SettingsReader.MANAGED_FILE).ifPresent(file -> apply(out, file, enabled, Optional.of(sync)));
            dir.child(SettingsReader.MANAGED_DROP_INS).ifPresent(dropIns -> {
                for (Location file : out.list(dropIns)) {
                    if (SettingsReader.isDropIn(file.name())) {
                        apply(out, file, enabled, Optional.of(sync));
                    }
                }
            });
        });
        return new PluginSettings(
                enabled, !Boolean.FALSE.equals(sync.get(SKILLS)), !Boolean.FALSE.equals(sync.get(PLUGINS)));
    }

    /** 그 플러그인을 설정이 켰거나 끈 값. 말하지 않았으면 empty. */
    Optional<Boolean> enabledOf(String id) {
        return Optional.ofNullable(enabled.get(Objects.requireNonNull(id, "id")));
    }

    private static void apply(
            Collector out, Location file, Map<String, Boolean> enabled, Optional<Map<String, Boolean>> sync) {
        out.peek(file, MAX_BYTES, PluginJson::settings)
                .flatMap(read -> read.value())
                .ifPresent(settings -> {
                    enabled.putAll(settings.enabled());
                    // false 만 적는다 — 어느 출처든 false 가 있으면 관리형 true 보다도 이긴다(settings-reference)
                    sync.ifPresent(values -> {
                        settings.syncSkills().filter(on -> !on).ifPresent(off -> values.put(SKILLS, off));
                        settings.syncPlugins().filter(on -> !on).ifPresent(off -> values.put(PLUGINS, off));
                    });
                });
    }
}
