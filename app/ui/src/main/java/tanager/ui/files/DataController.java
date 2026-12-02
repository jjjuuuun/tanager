package tanager.ui.files;

import java.time.InstantSource;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.in.QueryToolDataUseCase;
import tanager.application.port.in.ToolDataReport;
import tanager.application.port.out.Subscription;
import tanager.ui.i18n.Msg;

/**
 * Claude 데이터 화면의 조회 흐름(FR-TK-13, #330). 화면을 보일 때 한 번 재고, 그 뒤는 ↻ 로만 다시 잰다. 화면이 가려지면 멈춘다. EDT 에서만 쓴다.
 */
public final class DataController {
    private final QueryToolDataUseCase query;
    private final FileTreePanel panel;
    private final InstantSource clock;
    private final ZoneId zone;
    private Optional<Subscription> running = Optional.empty();
    private boolean visible;
    private boolean read;
    private ConversationTitles titles = ConversationTitles.NONE;
    // 지금 그린 보고 — 제목이 바뀌면 다시 재지 않고 이것을 다시 그린다
    private Optional<ToolDataReport> last = Optional.empty();

    public DataController(QueryToolDataUseCase query, FileTreePanel panel, InstantSource clock, ZoneId zone) {
        this.query = Objects.requireNonNull(query, "query");
        this.panel = Objects.requireNonNull(panel, "panel");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.zone = Objects.requireNonNull(zone, "zone");
        panel.onRefresh(this::refresh);
    }

    /** 사이드바의 대화 제목이 바뀌었다 — 이름만 다시 그린다. */
    public void titles(ConversationTitles next) {
        titles = Objects.requireNonNull(next, "next");
        last.ifPresent(this::render);
    }

    /** 화면이 보이거나 가려졌다. */
    public void shown(boolean now) {
        if (visible == now) {
            return;
        }
        visible = now;
        if (now && !read) {
            ask();
        } else if (!now && running.isPresent()) {
            running.get().cancel();
            running = Optional.empty();
            last = Optional.empty();
            panel.show(List.of(), "", false);
        }
    }

    private void refresh() {
        if (visible && running.isEmpty()) {
            ask();
        }
    }

    private void ask() {
        if (!read) {
            panel.show(List.of(), Msg.TOOLKIT_LOADING.text(), true);
        }
        read = false;
        boolean[] done = {false};
        Subscription subscription = query.query(report -> {
            done[0] |= report.complete();
            received(report);
        });
        running = done[0] ? Optional.empty() : Optional.of(subscription);
    }

    private void received(ToolDataReport report) {
        last = Optional.of(report);
        render(report);
        if (report.complete()) {
            read = true;
            running = Optional.empty();
        }
    }

    private void render(ToolDataReport report) {
        List<FileNode> nodes = DataNodes.of(report, titles, clock.instant(), zone);
        String status = report.complete() ? Msg.DATA_NOTE.text() : Msg.TOOLKIT_LOADING.text();
        panel.show(nodes, status, !report.complete());
    }
}
