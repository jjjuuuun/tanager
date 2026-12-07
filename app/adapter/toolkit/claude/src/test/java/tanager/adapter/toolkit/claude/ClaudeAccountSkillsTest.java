package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.adapter.toolkit.claude.ClaudeFixture.path;
import static tanager.adapter.toolkit.claude.Scans.item;
import static tanager.adapter.toolkit.claude.Scans.names;
import static tanager.adapter.toolkit.claude.Scans.ok;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.ScanStamp;
import tanager.application.port.out.ToolkitQuery;
import tanager.application.port.out.ToolkitScan;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitOrigin;
import tanager.domain.toolkit.ToolkitScope;

/**
 * 계정에서 받은 스킬 {@code <사용자 폴더>/skills/synced/<버킷>/<이름>/SKILL.md}(#389). Claude Code 문서 skills "Skills synced from
 * claude.ai"(2026-12-05 확인)를 따른다 — 전체 이름은 {@code anthropic-skills:<이름>}. 버킷 이름 · 내용은 모두 합성이다.
 */
class ClaudeAccountSkillsTest {

    private static final ShellEnvironment WSL = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath HOME = path(WSL, "/home/dev");
    private static final WorkspacePath PROJECT = path(WSL, "/srv/work/app");
    private static final String BUCKET = "00000000-0000-4000-8000-00000000000a_00000000-0000-4000-8000-00000000000b";

    @TempDir
    Path tmp;

    private Path homeDir;
    private ClaudeFixture fixture;

    @BeforeEach
    void setUp() throws IOException {
        homeDir = Files.createDirectories(tmp.resolve("home"));
        Path srvDir = Files.createDirectories(tmp.resolve("srv"));
        Files.createDirectories(srvDir.resolve("work").resolve("app"));
        fixture = new ClaudeFixture().mount(HOME, homeDir).mount(path(WSL, "/srv"), srvDir);
    }

    private Path synced() {
        return homeDir.resolve(".claude").resolve("skills").resolve("synced");
    }

    private ToolkitScan scan() {
        return ok(new ClaudeToolkitProvider().scan(query()));
    }

    private ToolkitQuery query() {
        return new ToolkitQuery(PROJECT, Optional.of(HOME), fixture.hostFunction());
    }

    private static Path write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private Path syncedSkill(String bucket, String name, String description) throws IOException {
        return write(
                synced().resolve(bucket).resolve(name).resolve("SKILL.md"),
                "---\nname: " + name + "\ndescription: " + description + "\n---\n\nSynthetic body.\n");
    }

    @Test
    @DisplayName("synced/<버킷>/deep-research/SKILL.md 가 있으면 Global › 스킬에 anthropic-skills:deep-research 가 계정 출처로 보인다")
    void syncedSkillIsListed() throws IOException {
        // given
        syncedSkill(BUCKET, "deep-research", "합성 설명");
        write(synced().resolve(BUCKET).resolve("manifest.json"), "{\"skills\":[]}");

        // when
        ToolkitScan scan = scan();

        // then
        ToolkitItem skill = item(scan, ToolkitKind.SKILL, ToolkitScope.USER, "anthropic-skills:deep-research");
        assertThat(skill.origin()).isEqualTo(new ToolkitOrigin.Account());
        assertThat(skill.description()).contains("합성 설명");
        assertThat(skill.source())
                .isEqualTo(new SourceRef(
                        path(WSL, "/home/dev/.claude/skills/synced/" + BUCKET + "/deep-research/SKILL.md")));
        assertThat(skill.shadowed()).isFalse();
        assertThat(scan.warnings()).isEmpty();
    }

    @Test
    @DisplayName("계정 스킬 폴더가 없으면 오류 없이 지금과 같다 — 보통 스킬만 보인다")
    void noSyncedFolder() throws IOException {
        // given
        write(homeDir.resolve(".claude/skills/tdd/SKILL.md"), "---\nname: tdd\n---\n");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).containsExactly("tdd");
        assertThat(scan.warnings()).isEmpty();
    }

    @Test
    @DisplayName("계정 스킬과 같은 짧은 이름의 사용자 스킬이 있어도 둘 다 보이고 어느 쪽도 가려지지 않는다(전체 이름은 늘 쓸 수 있다)")
    void shortNameClashKeepsBoth() throws IOException {
        // given
        syncedSkill(BUCKET, "pdf", "account");
        write(homeDir.resolve(".claude/skills/pdf/SKILL.md"), "---\nname: pdf\n---\n");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).containsExactly("anthropic-skills:pdf", "pdf");
        assertThat(scan.items()).noneMatch(ToolkitItem::shadowed);
    }

    @Test
    @DisplayName("버킷이 여럿이면 마지막으로 동기화를 마친(.last-complete-round 가 가장 새로운) 버킷만 읽는다")
    void newestBucketWins() throws IOException {
        // given
        String old = BUCKET.replace('a', 'c');
        syncedSkill(old, "stale", "old account");
        Path oldRound = write(synced().resolve(old).resolve(".last-complete-round"), "x");
        Files.setLastModifiedTime(oldRound, FileTime.from(Instant.parse("2026-11-01T00:00:00Z")));
        syncedSkill(BUCKET, "fresh", "current account");
        Path round = write(synced().resolve(BUCKET).resolve(".last-complete-round"), "x");
        Files.setLastModifiedTime(round, FileTime.from(Instant.parse("2026-12-01T00:00:00Z")));

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).containsExactly("anthropic-skills:fresh");
    }

    @Test
    @DisplayName("사용자 설정 syncClaudeAiSkills=false 면 남아 있는 계정 스킬을 보이지 않는다(Claude Code 도 읽지 않는다)")
    void syncTurnedOff() throws IOException {
        // given
        syncedSkill(BUCKET, "pdf", "account");
        write(homeDir.resolve(".claude/settings.json"), "{\"syncClaudeAiSkills\": false}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).isEmpty();
    }

    @Test
    @DisplayName("계정 스킬을 그대로 두면 stamp 가 scan 의 지문과 같고, 스킬이 하나 늘면 달라진다")
    void stamp() throws IOException {
        // given
        syncedSkill(BUCKET, "pdf", "account");
        ClaudeToolkitProvider provider = new ClaudeToolkitProvider();
        ScanStamp scanned = ok(provider.scan(query())).stamp().orElseThrow();

        // when
        Optional<ScanStamp> same = provider.stamp(query());
        syncedSkill(BUCKET, "xlsx", "account");
        Optional<ScanStamp> changed = provider.stamp(query());

        // then
        assertThat(same).contains(scanned);
        assertThat(changed).isPresent().get().isNotEqualTo(scanned);
    }
}
