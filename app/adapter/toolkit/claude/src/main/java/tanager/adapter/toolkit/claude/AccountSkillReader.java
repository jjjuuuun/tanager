package tanager.adapter.toolkit.claude;

import java.nio.file.Files;
import java.util.List;
import java.util.Optional;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitOrigin;
import tanager.domain.toolkit.ToolkitScope;

/**
 * 계정에서 받은 스킬(#389) — Claude Code 가 claude.ai 계정의 스킬을 내려받아 두는 {@code <사용자 폴더>/skills/synced/<버킷>/<이름>/SKILL.md}.
 * 문서 skills "Skills synced from claude.ai"(2026-12-05 확인): 전체 이름 {@code anthropic-skills:<이름>} 은 늘 쓸 수 있고, 짧은 이름은 다른
 * 명령이 쓰지 않을 때만 — 그래서 항목 이름은 전체 이름이고, 짧은 이름이 같은 다른 스킬과 가려짐을 다투지 않는다(같은 전체 이름이 다른 범위에 있을 때만 다툰다). 사용자 범위(Global)다.
 *
 * <p>버킷은 {@link SyncedBuckets} 가 고른다. 설정 {@code syncClaudeAiSkills=false} 면 Claude Code 가 읽지 않으므로 보이지 않는다. 폴더의
 * {@code manifest.json} 은 읽지 않는다 — Claude Code 가 읽는 것은 각 폴더의 {@code SKILL.md} 이고, 이 PC 에서 본 manifest 의 이름은 폴더 ·
 * 앞머리 {@code name} 과 같았다. 읽기 전용이다.
 */
final class AccountSkillReader {

    /** 계정 스킬의 이름 공간(문서 "Names reserved for synced skills"). */
    static final String NAMESPACE = "anthropic-skills:";

    static final String SYNCED = "synced";

    private AccountSkillReader() {}

    /** {@link PluginReader} 가 플러그인보다 먼저 부른다 — 합친 설정({@link PluginSettings})을 한 번만 읽게. */
    static void read(ClaudeLayout layout, PluginSettings settings, Collector out) {
        Optional<Location> synced =
                layout.locations().userDir().flatMap(dir -> dir.child("skills")).flatMap(dir -> dir.child(SYNCED));
        if (synced.isEmpty() || !settings.syncSkills()) {
            return;
        }
        SyncedBuckets.current(out, synced.get()).ifPresent(bucket -> {
            for (Location dir : out.list(bucket)) {
                if (dir.name().startsWith(".") || !Files.isDirectory(dir.host()) || !out.enter(dir)) {
                    continue;
                }
                dir.child("SKILL.md")
                        .ifPresent(file -> out.frontmatterOrEmpty(file)
                                .ifPresent(fm -> out.item(ClaudeItems.item(
                                                ToolkitKind.SKILL,
                                                ToolkitScope.USER,
                                                NAMESPACE + ClaudeItems.declaredName(fm, dir.name()),
                                                fm,
                                                file,
                                                List.of())
                                        .withOrigin(new ToolkitOrigin.Account()))));
            }
        });
    }
}
