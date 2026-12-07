package tanager.ui.files;

import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import tanager.application.port.in.ArtifactReport;
import tanager.application.port.in.QueryArtifactsUseCase;
import tanager.application.port.in.QueryToolDataUseCase;
import tanager.application.port.in.ToolDataReport;
import tanager.application.port.in.ToolDataReport.Progress;
import tanager.application.port.out.Subscription;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.ToolDataPart;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Delay;
import tanager.ui.motion.Loading;
import tanager.ui.toolkit.ToolkitTarget;

/**
 * 산출물 · Claude 데이터 화면의 조회 흐름(FR-TK-12 · 13, #330 · #353). 대상({@link ScopeTarget})을 따라가되 화면이 <b>보이는 동안에만</b> 읽는다 — 기록이
 * 수 GB 일 수 있다. 다 읽은 대상은 ↻ 로만 다시 읽고, 대상이 바뀌거나 화면이 가려지면 읽기를 멈춘다. EDT 에서만 쓴다.
 *
 * <p>읽는 동안 '불러오는 중…'을, {@link Loading#SLOW_AFTER} 를 넘기면 '아직 읽는 중…'을 보인다(#387). 새 대상은 {@link
 * Loading#SHOW_AFTER} 안에 끝나면 글자를 보이지 않는다(깜빡임 방지). ↻ 로 다시 읽으면 줄이 있어 보고를 기다리지 않고 바로 읽는 중으로 그린다.
 *
 * @param <R> 조회 보고
 */
public final class FileTreeController<R> {

    /** 화면마다 다른 것. */
    private interface Screen<R> {
        Subscription query(ConversationScope scope, Consumer<R> listener);

        Progress progress(R report);

        /** 다 읽었어도 덧붙일 보고가 더 온다(바뀐 줄 세기, #374) — 조용히 기다리되 대상이 바뀌면 멈춘다. */
        default boolean more(R report) {
            return false;
        }

        List<FileNode> nodes(R report, ConversationTitles titles, Instant now, ZoneId zone);

        Msg title();

        Msg titleOf();

        Msg noTarget();

        /** 고른 대상의 것을 하나도 찾지 못했는가. */
        boolean nothing(R report);

        Msg empty(boolean conversation);

        /** 다 읽었고 찾은 것이 있을 때의 아래 한 줄. */
        String note();
    }

    private final Screen<R> screen;
    private final FileTreePanel panel;
    private final InstantSource clock;
    private final ZoneId zone;
    private final Delay delay;
    private Optional<ConversationScope> target = Optional.empty();
    private Optional<ConversationScope> read = Optional.empty();
    private Optional<Subscription> running = Optional.empty();
    // 목록은 다 읽었고 덧붙일 보고만 기다린다(#374)
    private boolean more;
    private boolean visible;
    private boolean asleep;
    private ConversationTitles titles = ConversationTitles.NONE;
    // 지금 그린 보고 — 제목이 바뀌면 다시 읽지 않고 이것을 다시 그린다
    private Optional<R> last = Optional.empty();
    // 읽기마다 올린다 — 이전 읽기의 '아직 읽는 중' 타이머를 가린다
    private long generation;
    private boolean slow;
    // 읽는 중 글자를 보여도 되는가 — 새 대상은 SHOW_AFTER 뒤, ↻ 는 바로
    private boolean announced;

    private FileTreeController(Screen<R> screen, FileTreePanel panel, InstantSource clock, ZoneId zone, Delay delay) {
        this.screen = screen;
        this.panel = Objects.requireNonNull(panel, "panel");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.zone = Objects.requireNonNull(zone, "zone");
        this.delay = Objects.requireNonNull(delay, "delay");
        panel.onRefresh(this::refresh);
        panel.title(screen.title().text(), "");
        panel.show(List.of(), screen.noTarget().text(), false);
    }

    /** 산출물 화면. {@code delay} 는 '아직 읽는 중' 타이머. */
    public static FileTreeController<ArtifactReport> artifacts(
            QueryArtifactsUseCase query, FileTreePanel panel, InstantSource clock, ZoneId zone, Delay delay) {
        return new FileTreeController<>(
                new Artifacts(Objects.requireNonNull(query, "query")), panel, clock, zone, delay);
    }

    /** Claude 데이터 화면. {@code delay} 는 '아직 읽는 중' 타이머. */
    public static FileTreeController<ToolDataReport> data(
            QueryToolDataUseCase query, FileTreePanel panel, InstantSource clock, ZoneId zone, Delay delay) {
        return new FileTreeController<>(new Data(Objects.requireNonNull(query, "query")), panel, clock, zone, delay);
    }

    /** 대상이 바뀔 수 있는 일이 있었다. */
    public void signal(ToolkitTarget.Signal signal) {
        ScopeTarget.next(target, signal).ifPresent(scope -> {
            target = Optional.of(scope);
            if (visible) {
                ask(scope);
            }
        });
    }

    /** 사이드바의 대화 제목이 바뀌었다 — 이름만 다시 그린다. */
    public void titles(ConversationTitles next) {
        titles = Objects.requireNonNull(next, "next");
        target.ifPresent(this::head);
        last.ifPresent(report -> render(target.orElseThrow(), report));
    }

    /** 화면이 보이거나 가려졌다. 보이면 아직 읽지 않은 대상을 읽고, 가려지면 읽던 것을 멈춘다. */
    public void shown(boolean now) {
        if (visible == now) {
            return;
        }
        visible = now;
        if (!now) {
            stop();
        } else if (asleep || !read.equals(target)) {
            target.ifPresent(this::ask);
        }
    }

    /** 세션이 바뀌었다 — 잠든 WSL 이라 읽지 않은 대상이면 다시 묻는다. */
    public void retry() {
        if (asleep) {
            refresh();
        }
    }

    // ↻. 이미 읽는 중이면 아무 일도 없다. 목록을 다 읽고 덧붙일 것만 기다리는 중(바뀐 줄 세기)이면 그 조회를 끊고 다시 묻는다 — 지난 줄은 둔다
    private void refresh() {
        if (!visible) {
            return;
        }
        if (running.isPresent() && more) {
            running.get().cancel();
            running = Optional.empty();
        }
        if (running.isEmpty()) {
            target.ifPresent(this::ask);
        }
    }

    private void ask(ConversationScope scope) {
        stop();
        more = false;
        asleep = false;
        long asked = ++generation;
        slow = false;
        announced = read.equals(Optional.of(scope));
        if (!announced) {
            // 다른 대상의 줄을 남기지 않는다
            last = Optional.empty();
            panel.show(List.of(), loadingText(), true);
        } else {
            // ↻ — 지난 줄은 두고 바로 읽는 중으로
            last.ifPresent(report -> render(scope, report, Progress.READING));
        }
        delay.after(Loading.SHOW_AFTER, () -> announce(asked, scope));
        delay.after(Loading.SLOW_AFTER, () -> slowed(asked, scope));
        head(scope);
        // 다 읽은 보고가 query 안에서 바로 올 수 있다 — running 을 먼저 정하지 않으면 끝난 조회가 도는 것으로 남는다
        boolean[] done = {false};
        Subscription subscription = screen.query(scope, report -> {
            done[0] |= screen.progress(report) != Progress.READING && !screen.more(report);
            received(scope, report);
        });
        running = done[0] ? Optional.empty() : Optional.of(subscription);
    }

    // 제목에서 폴더인지 대화인지 안다
    private void head(ConversationScope scope) {
        String folder = scope.folder().path();
        String name = scope.conversation()
                .map(id -> ArtifactNodes.label(scope.folder().env(), id, titles))
                .orElseGet(() -> ArtifactNodes.name(scope.folder()));
        panel.title(screen.titleOf().text(name), scope.conversation().isPresent() ? name + " · " + folder : folder);
    }

    private void received(ConversationScope scope, R report) {
        last = Optional.of(report);
        render(scope, report);
        Progress progress = screen.progress(report);
        more = progress != Progress.READING && screen.more(report);
        if (progress != Progress.READING) {
            read = Optional.of(scope);
            asleep = progress == Progress.ASLEEP;
            if (!more) {
                running = Optional.empty();
            }
        }
    }

    // 아직 그 읽기가 도는 중이면 '아직 읽는 중'으로 다시 그린다
    private void slowed(long asked, ConversationScope scope) {
        if (asked != generation || running.isEmpty()) {
            return;
        }
        slow = true;
        redraw(scope);
    }

    // 아직 그 읽기가 도는 중이면 읽는 중 글자를 보인다
    private void announce(long asked, ConversationScope scope) {
        if (asked != generation || running.isEmpty()) {
            return;
        }
        announced = true;
        redraw(scope);
    }

    private void redraw(ConversationScope scope) {
        last.ifPresentOrElse(report -> render(scope, report), () -> panel.show(List.of(), loadingText(), true));
    }

    private String loadingText() {
        if (!announced) {
            return "";
        }
        return (slow ? Msg.LOADING_SLOW : Msg.LOADING_LIST).text();
    }

    private void render(ConversationScope scope, R report) {
        render(scope, report, screen.progress(report));
    }

    private void render(ConversationScope scope, R report, Progress progress) {
        List<FileNode> nodes = screen.nodes(report, titles, clock.instant(), zone);
        String status = switch (progress) {
            case READING -> loadingText();
            case ASLEEP -> Msg.DATA_ASLEEP.text();
            case COMPLETE ->
                screen.nothing(report)
                        ? screen.empty(scope.conversation().isPresent()).text()
                        : screen.note();
        };
        panel.show(nodes, status, progress == Progress.READING);
    }

    private void stop() {
        if (running.isPresent()) {
            running.get().cancel();
            running = Optional.empty();
            read = Optional.empty();
            last = Optional.empty();
            panel.show(List.of(), "", false);
        }
    }

    private record Artifacts(QueryArtifactsUseCase query) implements Screen<ArtifactReport> {
        @Override
        public Subscription query(ConversationScope scope, Consumer<ArtifactReport> listener) {
            return query.query(scope, listener);
        }

        @Override
        public Progress progress(ArtifactReport report) {
            return report.complete() ? Progress.COMPLETE : Progress.READING;
        }

        @Override
        public boolean more(ArtifactReport report) {
            return report.counting();
        }

        @Override
        public List<FileNode> nodes(ArtifactReport report, ConversationTitles titles, Instant now, ZoneId zone) {
            return ArtifactNodes.of(report, titles, now, zone);
        }

        @Override
        public boolean nothing(ArtifactReport report) {
            return report.parts().isEmpty();
        }

        @Override
        public Msg title() {
            return Msg.ARTIFACTS_TITLE;
        }

        @Override
        public Msg titleOf() {
            return Msg.ARTIFACTS_TITLE_OF;
        }

        @Override
        public Msg noTarget() {
            return Msg.ARTIFACTS_NO_TARGET;
        }

        @Override
        public Msg empty(boolean conversation) {
            return conversation ? Msg.ARTIFACTS_EMPTY_CONVERSATION : Msg.ARTIFACTS_EMPTY;
        }

        @Override
        public String note() {
            return "";
        }
    }

    private record Data(QueryToolDataUseCase query) implements Screen<ToolDataReport> {
        @Override
        public Subscription query(ConversationScope scope, Consumer<ToolDataReport> listener) {
            return query.query(scope, listener);
        }

        @Override
        public Progress progress(ToolDataReport report) {
            return report.progress();
        }

        @Override
        public List<FileNode> nodes(ToolDataReport report, ConversationTitles titles, Instant now, ZoneId zone) {
            return DataNodes.of(report, titles, now, zone);
        }

        // Global 은 어느 대상에나 있다
        @Override
        public boolean nothing(ToolDataReport report) {
            return report.parts().stream().noneMatch(ToolDataPart.OfConversation.class::isInstance);
        }

        @Override
        public Msg title() {
            return Msg.DATA_TITLE;
        }

        @Override
        public Msg titleOf() {
            return Msg.DATA_TITLE_OF;
        }

        @Override
        public Msg noTarget() {
            return Msg.DATA_NO_TARGET;
        }

        @Override
        public Msg empty(boolean conversation) {
            return conversation ? Msg.DATA_EMPTY_CONVERSATION : Msg.DATA_EMPTY;
        }

        @Override
        public String note() {
            return Msg.DATA_NOTE.text();
        }
    }
}
