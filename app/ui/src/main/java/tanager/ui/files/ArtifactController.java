package tanager.ui.files;

import java.time.InstantSource;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.in.ArtifactReport;
import tanager.application.port.in.QueryArtifactsUseCase;
import tanager.application.port.out.Subscription;
import tanager.domain.history.WorkspacePath;
import tanager.ui.i18n.Msg;
import tanager.ui.toolkit.ToolkitTarget;

/**
 * 산출물 화면의 조회 흐름(FR-TK-12, #330). 대상은 도구함과 같은 규칙({@link ToolkitTarget})으로 따라가되, 화면이 <b>보이는 동안에만</b> 읽는다 — 기록이
 * 수 GB 일 수 있다. 대상이 바뀌거나 화면이 가려지면 읽기를 멈춘다. EDT 에서만 쓴다.
 */
public final class ArtifactController {
    private final QueryArtifactsUseCase query;
    private final FileTreePanel panel;
    private final InstantSource clock;
    private final ZoneId zone;
    private Optional<WorkspacePath> target = Optional.empty();
    private Optional<WorkspacePath> read = Optional.empty();
    private Optional<Subscription> running = Optional.empty();
    private boolean visible;
    private ConversationTitles titles = ConversationTitles.NONE;
    // 지금 그린 보고 — 제목이 바뀌면 다시 읽지 않고 이것을 다시 그린다
    private Optional<ArtifactReport> last = Optional.empty();

    public ArtifactController(QueryArtifactsUseCase query, FileTreePanel panel, InstantSource clock, ZoneId zone) {
        this.query = Objects.requireNonNull(query, "query");
        this.panel = Objects.requireNonNull(panel, "panel");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.zone = Objects.requireNonNull(zone, "zone");
        panel.onRefresh(this::refresh);
        panel.show(List.of(), Msg.ARTIFACTS_NO_TARGET.text(), false);
    }

    /** 대상이 바뀔 수 있는 일이 있었다. */
    public void signal(ToolkitTarget.Signal signal) {
        ToolkitTarget.next(target, signal).ifPresent(path -> {
            target = Optional.of(path);
            if (visible) {
                ask(path);
            }
        });
    }

    /** 사이드바의 대화 제목이 바뀌었다 — 이름만 다시 그린다. */
    public void titles(ConversationTitles next) {
        titles = Objects.requireNonNull(next, "next");
        last.ifPresent(this::render);
    }

    /** 화면이 보이거나 가려졌다. 보이면 아직 읽지 않은 대상을 읽고, 가려지면 읽던 것을 멈춘다. */
    public void shown(boolean now) {
        if (visible == now) {
            return;
        }
        visible = now;
        if (!now) {
            stop();
        } else if (!read.equals(target)) {
            target.ifPresent(this::ask);
        }
    }

    /** ↻ · 다시 읽기. 이미 읽는 중이면 아무 일도 없다. */
    public void refresh() {
        if (visible && running.isEmpty()) {
            target.ifPresent(this::ask);
        }
    }

    private void ask(WorkspacePath folder) {
        stop();
        if (!read.equals(Optional.of(folder))) {
            // 다른 폴더의 줄을 남기지 않는다
            last = Optional.empty();
            panel.show(List.of(), Msg.TOOLKIT_LOADING.text(), true);
        }
        panel.title(Msg.ARTIFACTS_TITLE_PATH.text(ArtifactNodes.name(folder)), folder.path());
        // 다 읽은 보고가 query 안에서 바로 올 수 있다 — running 을 먼저 정하지 않으면 끝난 조회가 도는 것으로 남는다
        boolean[] done = {false};
        Subscription subscription = query.query(folder, report -> {
            done[0] |= report.complete();
            received(report);
        });
        running = done[0] ? Optional.empty() : Optional.of(subscription);
    }

    private void received(ArtifactReport report) {
        last = Optional.of(report);
        render(report);
        if (report.complete()) {
            read = Optional.of(report.folder());
            running = Optional.empty();
        }
    }

    private void render(ArtifactReport report) {
        List<FileNode> nodes = ArtifactNodes.of(report, titles, clock.instant(), zone);
        String status = "";
        if (!report.complete()) {
            status = Msg.TOOLKIT_LOADING.text();
        } else if (nodes.isEmpty()) {
            status = Msg.ARTIFACTS_EMPTY.text();
        }
        panel.show(nodes, status, !report.complete());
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
}
