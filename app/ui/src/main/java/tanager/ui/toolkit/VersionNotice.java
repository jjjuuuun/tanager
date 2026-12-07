package tanager.ui.toolkit;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import tanager.application.port.in.CheckToolVersionsUseCase;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.OutdatedTool;
import tanager.ui.toolkit.ToolkitController.ToolkitScreen;

/**
 * 도구함 위 최소 버전 안내의 흐름(#392). 도구함이 대상의 새 읽기를 시작할 때(대상 · 새로고침 · 창 포커스)마다 그 환경을 묻는다 — 확인은 환경마다 앱 실행 중
 * 한 번만 실제로 읽고(창이 열린 환경만), 그 뒤로는 기억한 답이라 싸다. 지금 대상의 환경이 아닌 늦은 답은 버린다. 다른 환경으로 바뀌면 보이던 안내를 바로 비운다.
 *
 * <p>EDT 에서만 쓴다. 답은 {@code ui} 실행기로 EDT 에 돌아온다.
 */
public final class VersionNotice {
    private static final System.Logger LOG = System.getLogger(VersionNotice.class.getName());

    private final CheckToolVersionsUseCase versions;
    private final Executor ui;
    private final Consumer<List<OutdatedTool>> show;
    private Optional<ShellEnvironment> env = Optional.empty();
    private boolean loading;
    private List<OutdatedTool> shown = List.of();
    // 물을 때마다 올린다 — 이전 물음의 답을 가린다
    private long generation;

    /** @param show 안내를 그린다(빈 목록이면 숨긴다) */
    public VersionNotice(CheckToolVersionsUseCase versions, Executor ui, Consumer<List<OutdatedTool>> show) {
        this.versions = Objects.requireNonNull(versions, "versions");
        this.ui = Objects.requireNonNull(ui, "ui");
        this.show = Objects.requireNonNull(show, "show");
    }

    /** 도구함이 새 화면을 그렸다. */
    public void screen(ToolkitScreen screen) {
        Objects.requireNonNull(screen, "screen");
        Optional<ShellEnvironment> next = screen.target().map(WorkspacePath::env);
        boolean started = screen.loading() && !loading;
        loading = screen.loading();
        if (!next.equals(env)) {
            env = next;
            generation++;
            display(List.of());
            next.ifPresent(this::ask);
        } else if (started && next.isPresent()) {
            ask(next.get());
        }
    }

    private void ask(ShellEnvironment target) {
        long asked = ++generation;
        versions.outdated(target)
                .whenComplete((tools, failure) -> ui.execute(() -> {
                    if (asked != generation || !env.equals(Optional.of(target))) {
                        return;
                    }
                    if (failure != null) {
                        LOG.log(System.Logger.Level.DEBUG, "버전 확인이 끝나지 않았다 — 종료 중이면 정상", failure);
                        return;
                    }
                    display(tools);
                }));
    }

    private void display(List<OutdatedTool> tools) {
        if (!tools.equals(shown)) {
            shown = List.copyOf(tools);
            show.accept(shown);
        }
    }
}
