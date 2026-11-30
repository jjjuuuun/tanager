package tanager.ui;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import tanager.application.port.in.OpenError;
import tanager.application.port.in.ResumeConversationUseCase;
import tanager.application.port.out.OpenPlacement;
import tanager.domain.history.PastConversation;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;
import tanager.domain.workspace.PaneSpec;
import tanager.ui.i18n.NoticeText;
import tanager.ui.sidebar.SidebarConversations;

/**
 * 사이드바의 이어서 하기를 {@link ResumeConversationUseCase} 로 잇는다(#219). 유스케이스는 셸 탐지 · 설정 읽기로 블로킹될 수 있어 {@code
 * background} 에서 부르고, 열지 못한 이유는 {@code ui} 에서 상태줄 알림으로 보인다. 새 창은 {@code LayoutChanged} 로, 명령을 건너뛴 이유는
 * {@code StartupCommandSkipped} 알림으로 온다.
 */
final class ConversationOpener implements SidebarConversations {
    private static final System.Logger LOG = System.getLogger(ConversationOpener.class.getName());

    private final ResumeConversationUseCase useCase;
    private final Executor background;
    private final Executor ui;
    private final Consumer<List<String>> notify;

    ConversationOpener(
            ResumeConversationUseCase useCase, Executor background, Executor ui, Consumer<List<String>> notify) {
        this.useCase = Objects.requireNonNull(useCase, "useCase");
        this.background = Objects.requireNonNull(background, "background");
        this.ui = Objects.requireNonNull(ui, "ui");
        this.notify = Objects.requireNonNull(notify, "notify");
    }

    @Override
    public void resume(PastConversation conversation, Optional<OpenPlacement> placement) {
        run(() -> useCase.resume(conversation, placement));
    }

    @Override
    public void continueLatest(WorkspacePath folder, VisitSource source, Optional<OpenPlacement> placement) {
        run(() -> useCase.continueLatest(folder, source, placement));
    }

    private void run(Supplier<CompletionStage<Result<PaneSpec, OpenError>>> call) {
        background.execute(() -> {
            try {
                call.get().whenComplete((result, failure) -> {
                    if (failure != null) {
                        LOG.log(System.Logger.Level.WARNING, "대화를 이어 할 창을 열지 못했다", failure);
                        return;
                    }
                    result.error().ifPresent(error -> {
                        String text = NoticeText.DEFAULT.of(error);
                        ui.execute(() -> notify.accept(List.of(text)));
                    });
                });
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "대화를 이어 할 창을 열지 못했다", e);
            }
        });
    }
}
