package tanager.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import tanager.application.port.in.AwaitingInputUseCase;
import tanager.application.port.in.ChooseShellUseCase;
import tanager.application.port.in.ClosePaneUseCase;
import tanager.application.port.in.FocusPaneUseCase;
import tanager.application.port.in.ManageTabUseCase;
import tanager.application.port.in.MovePaneUseCase;
import tanager.application.port.in.OpenError;
import tanager.application.port.in.Remembered;
import tanager.application.port.in.Reopened;
import tanager.application.port.in.ResizePaneUseCase;
import tanager.application.port.in.ShellChoices;
import tanager.application.port.in.SplitPaneUseCase;
import tanager.application.port.in.SwapPaneUseCase;
import tanager.application.port.in.ZoomPaneUseCase;
import tanager.application.port.out.ConfigError;
import tanager.domain.layout.Direction;
import tanager.domain.layout.DropZone;
import tanager.domain.layout.LayoutError;
import tanager.domain.layout.Orientation;
import tanager.domain.layout.Ratio;
import tanager.domain.layout.Rect;
import tanager.domain.layout.SplitPath;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.domain.shared.TabId;
import tanager.domain.workspace.PaneSpec;
import tanager.domain.workspace.TabError;
import tanager.domain.workspace.Workspace;

/** 창 유스케이스들의 가짜. 부른 순서대로 호출을 글자로 남기고, {@link #reply} 를 돌려준다. */
final class FakePanes
        implements SplitPaneUseCase,
                ResizePaneUseCase,
                FocusPaneUseCase,
                ZoomPaneUseCase,
                SwapPaneUseCase,
                MovePaneUseCase,
                ClosePaneUseCase,
                ManageTabUseCase,
                ChooseShellUseCase,
                AwaitingInputUseCase {
    final List<String> calls = new ArrayList<>();
    Result<Workspace, LayoutError> reply = Result.ok(Workspace.initial());

    PaneCommands commands() {
        return PaneCommands.of(this, this);
    }

    private CompletionStage<Result<Workspace, LayoutError>> record(String call) {
        calls.add(call);
        return CompletableFuture.completedFuture(reply);
    }

    @Override
    public CompletionStage<Result<Workspace, LayoutError>> split(Orientation orientation) {
        return record("split " + orientation);
    }

    @Override
    public CompletionStage<Result<Workspace, LayoutError>> split(Orientation orientation, ShellProfile shell) {
        return record("split " + orientation + " " + shell.id().value());
    }

    @Override
    public CompletionStage<Result<Workspace, LayoutError>> resize(Direction direction) {
        return record("resize " + direction);
    }

    @Override
    public CompletionStage<Result<Workspace, LayoutError>> resizeTo(SplitPath path, Ratio ratio) {
        return record("resizeTo " + path + " " + ratio);
    }

    @Override
    public CompletionStage<Result<Workspace, LayoutError>> focus(PaneId pane) {
        return record("focus " + pane.value());
    }

    @Override
    public CompletionStage<Result<Workspace, LayoutError>> focus(Direction direction, Rect bounds, int gap) {
        return record("focus " + direction + " " + bounds + " " + gap);
    }

    @Override
    public CompletionStage<Result<Workspace, LayoutError>> toggle() {
        return record("zoom");
    }

    @Override
    public CompletionStage<Result<Workspace, LayoutError>> swap(Direction direction, Rect bounds, int gap) {
        return record("swap " + direction + " " + bounds + " " + gap);
    }

    @Override
    public CompletionStage<Result<Workspace, LayoutError>> move(PaneId pane, DropZone zone) {
        return record("move " + pane.value() + " " + zone);
    }

    @Override
    public CompletionStage<Result<Workspace, TabError>> moveToTab(PaneId pane, TabId tab) {
        calls.add("moveToTab " + pane.value() + " " + tab.value());
        return CompletableFuture.completedFuture(Result.ok(Workspace.initial()));
    }

    @Override
    public CompletionStage<Result<Workspace, TabError>> moveToNewTab(PaneId pane) {
        calls.add("moveToNewTab " + pane.value());
        return CompletableFuture.completedFuture(Result.ok(Workspace.initial()));
    }

    @Override
    public CompletionStage<Result<Workspace, LayoutError>> close(PaneId pane) {
        return record("close " + pane.value());
    }

    private CompletionStage<Result<Workspace, TabError>> tab(String call) {
        calls.add(call);
        return CompletableFuture.completedFuture(Result.ok(Workspace.initial()));
    }

    @Override
    public CompletionStage<Result<Workspace, TabError>> create() {
        return tab("tab create");
    }

    @Override
    public CompletionStage<Result<Workspace, TabError>> close(TabId tab) {
        return tab("tab close " + tab.value());
    }

    @Override
    public CompletionStage<Result<Workspace, TabError>> rename(TabId tab, Optional<String> name) {
        return tab("tab rename " + tab.value() + " " + name);
    }

    @Override
    public CompletionStage<Result<Workspace, TabError>> move(TabId tab, int toIndex) {
        return tab("tab move " + tab.value() + " " + toIndex);
    }

    @Override
    public CompletionStage<Result<Workspace, TabError>> select(TabId tab) {
        return tab("tab select " + tab.value());
    }

    @Override
    public CompletionStage<Result<Workspace, TabError>> selectRelative(int delta) {
        return tab("tab selectRelative " + delta);
    }

    @Override
    public CompletionStage<Result<Workspace, TabError>> selectIndex(int index) {
        return tab("tab selectIndex " + index);
    }

    @Override
    public ShellChoices choices() {
        calls.add("shells choices");
        return new ShellChoices(List.of(), Optional.empty());
    }

    @Override
    public CompletionStage<Result<Workspace, TabError>> openTab(ShellProfile shell) {
        calls.add("shells openTab " + shell.id().value());
        return CompletableFuture.completedFuture(Result.ok(Workspace.initial()));
    }

    @Override
    public CompletionStage<Result<Reopened, OpenError>> reopen(PaneId pane, ShellProfile shell) {
        calls.add("shells reopen " + pane.value() + " " + shell.id().value());
        return CompletableFuture.completedFuture(Result.ok(
                new Reopened(new PaneSpec(pane, Optional.of(shell.id()), Optional.empty()), Optional.empty())));
    }

    @Override
    public Result<Remembered, ConfigError> makeDefault(ShellProfile shell) {
        calls.add("shells makeDefault " + shell.id().value());
        return Result.ok(Remembered.SAVED);
    }

    @Override
    public CompletionStage<Boolean> seen(PaneId pane) {
        calls.add("seen " + pane.value());
        return CompletableFuture.completedFuture(true);
    }
}
