package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ArtifactReport;
import tanager.application.port.out.FakeHostFiles;
import tanager.application.port.out.HomeError;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.QueuedUiDispatcher;
import tanager.application.port.out.ScriptedArtifactSource;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.state.FakeClock;
import tanager.application.state.ManualExecutor;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ChangeSummary;
import tanager.domain.toolkit.ChangedFile;
import tanager.domain.toolkit.ConversationFiles;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.FileChange;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.TouchedFile;

/** 산출물 조회의 부분 보고 · 취소 · 설정(FR-TK-12, #330)과 바뀐 줄(#374). */
class ArtifactQueryServiceTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ConversationScope WORK = ConversationScope.of(path("/home/user/work"));
    private static final ArtifactPart ONE = new ArtifactPart.OlderConversations(1);
    private static final ArtifactPart TWO = new ArtifactPart.OlderConversations(2);

    private final ManualExecutor io = new ManualExecutor();
    private final QueuedUiDispatcher ui = new QueuedUiDispatcher();
    private final FakeClock clock = new FakeClock(Instant.parse("2026-12-02T00:00:00Z"));
    private final FakeHostFiles hostFiles =
            new FakeHostFiles().withHome(UBUNTU, path("/home/user")).withVariable(UBUNTU, "TOOL_DIR", "/data");
    private final ScriptedArtifactSource claude = new ScriptedArtifactSource(new ProviderId("claude-code"));
    private final ScriptedArtifactSource other = new ScriptedArtifactSource(new ProviderId("other"));
    private final List<ArtifactReport> reports = new ArrayList<>();
    private ToolkitConfig config = ToolkitConfig.defaults();
    private final ArtifactQueryService service =
            new ArtifactQueryService(List.of(claude, other), hostFiles, () -> config, io, clock, ui);

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private void settle() {
        io.runAll();
        ui.runAll();
    }

    @Test
    @DisplayName("설정이 고른 공급자를 차례로 읽고, 마지막에 다 읽었다고 알린다 — 홈 · 환경 변수를 같이 준다")
    void readsChosenSourcesThenCompletes() {
        // given
        claude.onScan((scope, sink) -> sink.found(ONE));
        other.onScan((scope, sink) -> sink.found(TWO));

        // when
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports.getLast()).isEqualTo(new ArtifactReport(WORK, List.of(ONE, TWO), true));
        ProviderQuery query = claude.queries().getFirst();
        assertThat(query.home()).isEqualTo(path("/home/user"));
        assertThat(query.variables()).isEqualTo(Map.of("TOOL_DIR", "/data"));

        // when
        config = new ToolkitConfig(List.of("other"), true);
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports.getLast().parts()).containsExactly(TWO);
    }

    @Test
    @DisplayName("찾는 대로 보고하되 간격을 둔다 — 화면을 조각마다 다시 그리지 않게")
    void throttlesPartialReports() {
        // given
        claude.onScan((scope, sink) -> {
            sink.found(ONE);
            sink.found(TWO);
            clock.advance(ArtifactQueryService.REPORT_GAP);
            sink.found(ONE);
        });

        // when
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports)
                .containsExactly(
                        new ArtifactReport(WORK, List.of(ONE), false),
                        new ArtifactReport(WORK, List.of(ONE, TWO, ONE), false),
                        new ArtifactReport(WORK, List.of(ONE, TWO, ONE), true));
    }

    @Test
    @DisplayName("구독을 끊으면 읽는 쪽이 취소를 보고, 이미 UI 로 보낸 보고도 부르지 않는다")
    void cancelStopsScanAndReports() {
        // given
        List<Boolean> cancelled = new ArrayList<>();
        Subscription[] subscription = new Subscription[1];
        claude.onScan((scope, sink) -> {
            cancelled.add(sink.cancelled());
            sink.found(ONE);
            subscription[0].cancel();
            cancelled.add(sink.cancelled());
            sink.found(TWO);
        });

        // when
        subscription[0] = service.query(WORK, reports::add);
        settle();

        // then
        assertThat(cancelled).containsExactly(false, true);
        assertThat(other.queries()).isEmpty();
        assertThat(reports).isEmpty();
    }

    @Test
    @DisplayName("홈을 모르거나 공급자가 예외를 던져도 다 읽었다고 알린다 — 화면이 읽는 중으로 남지 않게")
    void completesOnFailure() {
        // given
        claude.onScan((scope, sink) -> {
            throw new IllegalStateException("synthetic");
        });
        other.onScan((scope, sink) -> sink.found(TWO));

        // when
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports.getLast()).isEqualTo(new ArtifactReport(WORK, List.of(TWO), true));

        // when
        hostFiles.withHomeError(new HomeError.TimedOut(UBUNTU));
        clock.advance(Duration.ofMinutes(1));
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports.getLast()).isEqualTo(new ArtifactReport(WORK, List.of(), true));
    }

    private static final ProviderId CLAUDE = new ProviderId("claude-code");
    private static final ConversationId C1 = new ConversationId("c1");
    private static final TouchedFile A =
            new TouchedFile(path("/home/user/work/a.txt"), TouchedFile.Change.EDITED, true);
    private static final TouchedFile B =
            new TouchedFile(path("/home/user/work/b.txt"), TouchedFile.Change.CREATED, true);
    private static final ArtifactPart.Files FILES =
            new ArtifactPart.Files(new ConversationFiles(CLAUDE, C1, Instant.EPOCH, List.of(A, B), 0));

    private static FileChange lines(String before, String after) {
        return FileChange.between(
                Optional.of(before.getBytes(StandardCharsets.UTF_8)),
                Optional.of(after.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("만든 · 고친 파일을 다 찾으면 목록은 다 읽었다고(세는 중) 먼저 알리고, 파일마다 바뀐 줄을 세어 대화별로 알린 뒤 다 셌다고 알린다")
    void countsChangedLinesAfterScan() {
        // given
        claude.onScan((scope, sink) -> sink.found(FILES));
        claude.onChange(file -> file.file().equals(A) ? lines("a\nb\n", "a\nB\nc\n") : new FileChange.Binary());

        // when
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(claude.asked()).containsExactly(new ChangedFile(CLAUDE, C1, A), new ChangedFile(CLAUDE, C1, B));
        assertThat(reports).contains(new ArtifactReport(WORK, List.of(FILES), true, true));
        assertThat(reports.getLast().counting()).isFalse();
        assertThat(reports.getLast())
                .isEqualTo(new ArtifactReport(
                        WORK,
                        List.of(
                                FILES,
                                new ArtifactPart.Changes(
                                        C1,
                                        Map.of(
                                                A.file(),
                                                ChangeSummary.counted(2, 1),
                                                B.file(),
                                                ChangeSummary.of(ChangeSummary.Kind.BINARY)))),
                        true));
        assertThat(other.asked()).isEmpty();
    }

    @Test
    @DisplayName("세는 파일 수에는 상한이 없다 — 센 파일은 공급자 캐시로 빨리 지나가 ↻ 로 이어 센다")
    void noFileCountLimit() {
        // given
        List<TouchedFile> many = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            many.add(new TouchedFile(path("/home/user/work/f" + i), TouchedFile.Change.EDITED, true));
        }
        claude.onScan((scope, sink) ->
                sink.found(new ArtifactPart.Files(new ConversationFiles(CLAUDE, C1, Instant.EPOCH, many, 0))));
        claude.onChange(file -> new FileChange.Binary());

        // when
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(claude.asked()).hasSize(1000);
        assertThat(reports.getLast().counting()).isFalse();
    }

    @Test
    @DisplayName("세는 시간에는 상한이 있다 — 넘으면 센 데까지 알리고, 남은 대화는 빈 요약을 알려 못 셈으로 보이게 한다")
    void countingTimeBudget() {
        // given
        ArtifactPart.Files second = new ArtifactPart.Files(
                new ConversationFiles(CLAUDE, new ConversationId("c2"), Instant.EPOCH, List.of(A), 0));
        claude.onScan((scope, sink) -> {
            sink.found(FILES);
            sink.found(second);
        });
        claude.onChange(file -> {
            clock.advance(ArtifactQueryService.COUNT_BUDGET);
            return new FileChange.Binary();
        });

        // when
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(claude.asked()).containsExactly(new ChangedFile(CLAUDE, C1, A));
        assertThat(reports.getLast())
                .isEqualTo(new ArtifactReport(
                        WORK,
                        List.of(
                                FILES,
                                second,
                                new ArtifactPart.Changes(
                                        C1, Map.of(A.file(), ChangeSummary.of(ChangeSummary.Kind.BINARY))),
                                new ArtifactPart.Changes(new ConversationId("c2"), Map.of())),
                        true));
    }

    @Test
    @DisplayName("세는 동안 구독을 끊으면 남은 파일은 세지 않는다")
    void cancelStopsCounting() {
        // given
        Subscription[] subscription = new Subscription[1];
        claude.onScan((scope, sink) -> sink.found(FILES));
        claude.onChange(file -> {
            subscription[0].cancel();
            return new FileChange.NoSnapshot();
        });

        // when
        subscription[0] = service.query(WORK, reports::add);
        settle();

        // then
        assertThat(claude.asked()).hasSize(1);
        assertThat(reports).isEmpty();
    }

    @Test
    @DisplayName("세다가 공급자가 예외를 던져도 다 읽었다고 알린다")
    void countingFailureStillCompletes() {
        // given
        claude.onScan((scope, sink) -> sink.found(FILES));
        claude.onChange(file -> {
            throw new IllegalStateException("synthetic");
        });

        // when
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports.getLast()).isEqualTo(new ArtifactReport(WORK, List.of(FILES), true));
    }

    @Test
    @DisplayName("파일 하나의 바뀐 내용을 그 도구의 공급자에게 백그라운드에서 물어 UI 스레드로 한 번 보낸다")
    void readsOneChange() {
        // given
        FileChange change = lines("a\n", "b\n");
        claude.onChange(file -> change);
        List<FileChange> received = new ArrayList<>();

        // when
        service.change(new ChangedFile(CLAUDE, C1, A), received::add);

        // then — 아직 읽지 않았다
        assertThat(claude.asked()).isEmpty();

        // when
        settle();

        // then
        assertThat(received).containsExactly(change);
        assertThat(claude.queries().getLast().home()).isEqualTo(path("/home/user"));
    }

    @Test
    @DisplayName("구독을 끊으면 읽은 바뀐 내용을 보내지 않는다")
    void cancelledChangeIsDropped() {
        // given
        claude.onChange(file -> lines("a\n", "b\n"));
        List<FileChange> received = new ArrayList<>();

        // when
        Subscription subscription = service.change(new ChangedFile(CLAUDE, C1, A), received::add);
        io.runAll();
        subscription.cancel();
        ui.runAll();

        // then
        assertThat(received).isEmpty();
    }

    @Test
    @DisplayName("그 도구의 공급자가 없거나 설정에서 빠졌거나 예외를 던지면 비교할 이전 내용이 없다")
    void noSourceMeansNoSnapshot() {
        // given
        List<FileChange> received = new ArrayList<>();
        claude.onChange(file -> {
            throw new IllegalStateException("synthetic");
        });

        // when
        service.change(new ChangedFile(new ProviderId("unknown"), C1, A), received::add);
        service.change(new ChangedFile(CLAUDE, C1, A), received::add);
        settle();
        config = new ToolkitConfig(List.of("other"), true);
        claude.onChange(file -> lines("a\n", "b\n"));
        service.change(new ChangedFile(CLAUDE, C1, A), received::add);
        settle();

        // then
        assertThat(received).containsOnly(new FileChange.NoSnapshot()).hasSize(3);
    }

    @Test
    @DisplayName("세기 전에 목록을 다 읽었다고(세는 중) 바로 보고한다 — 준비 중 글자가 내려가고 간격 때문에 남은 대화도 숫자보다 먼저 보인다")
    void flushesListBeforeCounting() {
        // given
        ArtifactPart.Files second = new ArtifactPart.Files(
                new ConversationFiles(CLAUDE, new ConversationId("c2"), Instant.EPOCH, List.of(A), 0));
        claude.onScan((scope, sink) -> {
            sink.found(FILES);
            sink.found(second);
        });
        claude.onChange(file -> new FileChange.Binary());

        // when
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports.get(1)).isEqualTo(new ArtifactReport(WORK, List.of(FILES, second), true, true));
    }
}
