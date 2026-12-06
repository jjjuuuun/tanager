package tanager.ui.toolkit;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import tanager.application.port.in.QueryToolkitUseCase;
import tanager.application.port.in.QueryToolkitUseCase.Freshness;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ToolkitView;
import tanager.ui.motion.Loading;
import tanager.ui.toolkit.ToolkitTarget.Signal;

/**
 * 도구함 조회 흐름(FR-TK-01 · FR-TK-08 · NFR-07, #217). 대상이 바뀌면 묻고, 지금 대상이 아닌 응답(늦게 온 이전 응답)은 버린다. {@value
 * #PROGRESS_MILLIS}ms 안에 오면 진행 표시 없이 바꾸고, 넘으면 진행 표시를 보인다 — 이전 내용은 그대로 둔다(패널이 흐리게 그린다).
 * {@link Loading#SLOW_AFTER} 를 넘기면 '아직 읽는 중'으로 표시한다(#387).
 *
 * <p>EDT 에서만 쓴다. 응답은 {@code ui} 실행기로 EDT 에 돌아온다.
 */
public final class ToolkitController {
    private static final System.Logger LOG = System.getLogger(ToolkitController.class.getName());

    /** 이보다 빨리 오면 진행 표시를 보이지 않는다. */
    static final long PROGRESS_MILLIS = 150;

    /** 일회용 타이머: {@code delay} 뒤 {@code task} 를 한 번 EDT 에서 부른다. */
    @FunctionalInterface
    public interface Delay {
        void after(Duration delay, Runnable task);
    }

    /** 패널이 그릴 것. */
    @FunctionalInterface
    public interface Screen {
        void show(ToolkitScreen screen);
    }

    /**
     * 지금 보일 것.
     *
     * @param target 지금 대상. 아직 고르지 않았으면 empty
     * @param view 마지막으로 받은 지금 대상(또는 직전 대상)의 도구함. 없으면 empty(처음 읽는 중이면 뼈대 줄)
     * @param loading 조회 중인가
     * @param progress 진행 표시를 보이는가(조회가 {@value #PROGRESS_MILLIS}ms 를 넘겼다)
     * @param slow 조회가 {@link Loading#SLOW_AFTER} 를 넘겼다 — '아직 읽는 중'(#387)
     */
    public record ToolkitScreen(
            Optional<WorkspacePath> target,
            Optional<ToolkitView> view,
            boolean loading,
            boolean progress,
            boolean slow) {
        public ToolkitScreen {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(view, "view");
        }

        /** 아직 오래 걸리지 않은 화면. */
        public ToolkitScreen(
                Optional<WorkspacePath> target, Optional<ToolkitView> view, boolean loading, boolean progress) {
            this(target, view, loading, progress, false);
        }

        /** 아무것도 고르지 않았다. */
        public static final ToolkitScreen NONE = new ToolkitScreen(Optional.empty(), Optional.empty(), false, false);
    }

    private final QueryToolkitUseCase query;
    private final Executor ui;
    private final Delay delay;
    private final Screen screen;
    private ToolkitScreen current = ToolkitScreen.NONE;
    // 조회마다 올린다 — 이전 조회의 진행 표시 타이머 · 응답을 가린다
    private long generation;
    // 지금 읽는 중인 조회의 종류(읽는 중이 아니면 의미 없음)
    private Freshness asking = Freshness.REUSE_IF_UNCHANGED;

    public ToolkitController(QueryToolkitUseCase query, Executor ui, Delay delay, Screen screen) {
        this.query = Objects.requireNonNull(query, "query");
        this.ui = Objects.requireNonNull(ui, "ui");
        this.delay = Objects.requireNonNull(delay, "delay");
        this.screen = Objects.requireNonNull(screen, "screen");
    }

    /** 대상이 바뀔 수 있는 일이 있었다. 바뀌면 지난 결과를 재사용해도 되게 묻는다. */
    public void signal(Signal signal) {
        ToolkitTarget.next(current.target(), signal).ifPresent(path -> ask(path, Freshness.REUSE_IF_UNCHANGED));
    }

    /**
     * 새로고침 · 다시 읽기: 지금 대상을 늘 다시 읽는다. 대상이 없거나 새로고침이 이미 읽는 중이면 아무 일도 없다(두 번 눌러도 조회는 하나).
     */
    public void refresh() {
        if (current.loading() && asking == Freshness.FORCE) {
            return;
        }
        current.target().ifPresent(path -> ask(path, Freshness.FORCE));
    }

    /**
     * 대상은 그대로지만 파일이 바뀌었을 수 있다(창 포커스 · 메인 창 활성화, FR-TK-08). 지난 결과를 재사용해도 되게 다시 묻는다 — 공급자는 지문이 같으면
     * 읽지 않는다. 대상이 없거나 이미 읽는 중이면 묻지 않는다.
     */
    public void recheck() {
        if (current.loading()) {
            return;
        }
        current.target().ifPresent(path -> ask(path, Freshness.REUSE_IF_UNCHANGED));
    }

    /** 지금 보이는 것. */
    public ToolkitScreen current() {
        return current;
    }

    private void ask(WorkspacePath path, Freshness freshness) {
        long asked = ++generation;
        asking = freshness;
        publish(new ToolkitScreen(Optional.of(path), current.view(), true, false));
        delay.after(Duration.ofMillis(PROGRESS_MILLIS), () -> {
            if (asked == generation && current.loading()) {
                publish(new ToolkitScreen(current.target(), current.view(), true, true));
            }
        });
        delay.after(Loading.SLOW_AFTER, () -> {
            if (asked == generation && current.loading()) {
                publish(new ToolkitScreen(current.target(), current.view(), true, true, true));
            }
        });
        query.query(path, freshness)
                .whenComplete((view, failure) -> ui.execute(() -> answered(asked, path, view, failure)));
    }

    private void answered(long asked, WorkspacePath path, ToolkitView view, Throwable failure) {
        if (asked != generation || !current.target().equals(Optional.of(path))) {
            return;
        }
        if (failure != null) {
            LOG.log(System.Logger.Level.WARNING, "도구함을 읽지 못했다 — 종료 중이면 정상", failure);
            publish(new ToolkitScreen(current.target(), current.view(), false, false));
            return;
        }
        if (!view.path().equals(path)) {
            return;
        }
        publish(new ToolkitScreen(current.target(), Optional.of(view), false, false));
    }

    private void publish(ToolkitScreen next) {
        current = next;
        screen.show(next);
    }
}
