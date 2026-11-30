package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.QueryToolkitUseCase.Freshness;
import tanager.application.port.out.FakeHostFiles;
import tanager.application.port.out.FakeScheduler;
import tanager.application.port.out.ScanStamp;
import tanager.application.port.out.ScriptedToolkitProvider;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.port.out.ToolkitScan;
import tanager.application.state.ManualExecutor;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ScopePrecedence;
import tanager.domain.toolkit.Shadowing;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitView;

/** 도구함 상세에 쓰는 조회(#217): 공급자 규칙으로 찾는 가린 항목 · 지난 읽기의 수정 시각. */
class ToolkitQueryServiceDetailsTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final WorkspacePath WORK = path("C:\\work\\a");
    private static final WorkspacePath SKILL_FILE = path("C:\\Users\\me\\.claude\\skills\\deploy\\SKILL.md");
    private static final WorkspacePath COMMAND_FILE = path("C:\\work\\a\\.claude\\commands\\deploy.md");
    private static final Instant MODIFIED = Instant.parse("2026-11-24T09:41:00Z");
    // 스킬 · 커맨드가 이름을 같이 쓰고(대소문자 무시) 스킬이 이긴다 — Claude 표와 같은 모양
    private static final ScopePrecedence SHARED = new ScopePrecedence(Map.of(
                    ToolkitKind.SKILL, List.of(ToolkitScope.USER, ToolkitScope.PROJECT),
                    ToolkitKind.COMMAND, List.of(ToolkitScope.USER, ToolkitScope.PROJECT)))
            .sharing(ScopePrecedence.NameMatch.LOOSE, ToolkitKind.SKILL, ToolkitKind.COMMAND);

    private final ManualExecutor io = new ManualExecutor();
    private final FakeHostFiles hostFiles = new FakeHostFiles().withHome(WIN, path("C:\\Users\\me"));
    private final ScriptedToolkitProvider claude =
            ScriptedToolkitProvider.windowsOnly("claude-code").withPrecedence(SHARED);

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(WIN, raw).value().orElseThrow();
    }

    private static ToolkitItem item(
            ProviderId provider, ToolkitKind kind, String name, ToolkitScope scope, WorkspacePath file) {
        return new ToolkitItem(provider, kind, name, scope, Optional.empty(), new SourceRef(file), List.of(), false);
    }

    private ToolkitQueryService service() {
        return new ToolkitQueryService(List.of(claude), hostFiles, ToolkitConfig::defaults, io, new FakeScheduler());
    }

    private ToolkitView queryNow(ToolkitQueryService service) {
        var stage = service.query(WORK, Freshness.REUSE_IF_UNCHANGED);
        io.runAll();
        return stage.toCompletableFuture().join();
    }

    @Test
    @DisplayName("가려진 커맨드를 가린 항목은 공급자 규칙(이름 공간 · 대소문자 무시)으로 찾는다 — 뷰만으로는 못 찾는 스킬")
    void winnerFollowsProviderRules() {
        // given
        ToolkitItem skill = item(claude.id(), ToolkitKind.SKILL, "Deploy", ToolkitScope.USER, SKILL_FILE);
        ToolkitItem command = item(claude.id(), ToolkitKind.COMMAND, "deploy", ToolkitScope.PROJECT, COMMAND_FILE);
        claude.withScan(Result.ok(
                new ToolkitScan(Shadowing.mark(List.of(skill, command), SHARED), List.of(), Optional.empty())));
        ToolkitQueryService service = service();
        ToolkitView view = queryNow(service);
        ToolkitItem shadowed = view.items().get(1);

        // when
        Optional<ToolkitItem> winner = service.winnerOf(view, shadowed);

        // then
        assertThat(shadowed.shadowed()).isTrue();
        assertThat(view.winnerOf(shadowed)).isEmpty();
        assertThat(winner).map(ToolkitItem::name).contains("Deploy");
        assertThat(winner).map(ToolkitItem::kind).contains(ToolkitKind.SKILL);
    }

    @Test
    @DisplayName("공급자가 규칙 표를 내놓지 않으면 같은 종류 · 이름으로만 찾는다(뷰와 같다)")
    void winnerWithoutProviderRules() {
        // given
        ScriptedToolkitProvider plain = ScriptedToolkitProvider.windowsOnly("plain");
        ToolkitItem user = item(plain.id(), ToolkitKind.SKILL, "x", ToolkitScope.USER, SKILL_FILE);
        ToolkitItem project = item(plain.id(), ToolkitKind.SKILL, "x", ToolkitScope.PROJECT, COMMAND_FILE)
                .withShadowed(true);
        ToolkitView view = new ToolkitView(WORK, List.of(user, project), List.of());
        ToolkitQueryService service =
                new ToolkitQueryService(List.of(plain), hostFiles, ToolkitConfig::defaults, io, new FakeScheduler());

        // when
        Optional<ToolkitItem> winner = service.winnerOf(view, project);

        // then
        assertThat(winner).contains(user);
    }

    @Test
    @DisplayName("등록되지 않은 공급자의 항목도 같은 종류 · 이름으로 찾는다")
    void winnerOfUnknownProvider() {
        // given
        ProviderId gone = new ProviderId("gone");
        ToolkitItem user = item(gone, ToolkitKind.SUBAGENT, "x", ToolkitScope.USER, SKILL_FILE);
        ToolkitItem project = item(gone, ToolkitKind.SUBAGENT, "x", ToolkitScope.PROJECT, COMMAND_FILE)
                .withShadowed(true);
        ToolkitView view = new ToolkitView(WORK, List.of(user, project), List.of());

        // when
        Optional<ToolkitItem> winner = service().winnerOf(view, project);

        // then
        assertThat(winner).contains(user);
    }

    @Test
    @DisplayName("상세의 '수정' 은 지난 읽기의 지문에 적힌 원본 파일의 수정 시각이다 — 파일을 다시 보지 않는다")
    void modifiedComesFromLastStamp() {
        // given
        ToolkitItem skill = item(claude.id(), ToolkitKind.SKILL, "deploy", ToolkitScope.USER, SKILL_FILE);
        Path host = hostFiles.hostPath(SKILL_FILE).orElseThrow();
        claude.withScan(Result.ok(new ToolkitScan(List.of(skill), List.of(), Optional.empty())))
                .withStamp(Optional.of(new ScanStamp(Map.of(host, Optional.of(MODIFIED)))));
        ToolkitQueryService service = service();
        queryNow(service);

        // when
        Optional<Instant> modified = service.modified(WORK, new SourceRef(SKILL_FILE));

        // then
        assertThat(modified).contains(MODIFIED);
        assertThat(service.modified(WORK, new SourceRef(COMMAND_FILE))).isEmpty();
        assertThat(service.modified(path("C:\\other"), new SourceRef(SKILL_FILE)))
                .isEmpty();
    }

    @Test
    @DisplayName("지문 없는 읽기(캐시하지 않음)면 수정 시각을 모른다")
    void modifiedUnknownWithoutStamp() {
        // given
        ToolkitItem skill = item(claude.id(), ToolkitKind.SKILL, "deploy", ToolkitScope.USER, SKILL_FILE);
        claude.withScan(Result.ok(new ToolkitScan(List.of(skill), List.of(), Optional.empty())));
        ToolkitQueryService service = service();
        queryNow(service);

        // when
        Optional<Instant> modified = service.modified(WORK, new SourceRef(SKILL_FILE));

        // then
        assertThat(modified).isEmpty();
    }
}
