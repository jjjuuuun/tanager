package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.OpenError;
import tanager.application.port.in.ResumeConversationUseCase;
import tanager.application.port.out.OpenPlacement;
import tanager.domain.history.ConversationId;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkspacePath;
import tanager.domain.session.ProfileId;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.domain.workspace.PaneSpec;
import tanager.ui.i18n.NoticeText;
import tanager.ui.notice.Notice;

/** 사이드바의 이어서 하기를 {@link ResumeConversationUseCase} 로 잇는다(#219). 블로킹 호출은 백그라운드, 실패 알림은 UI 에서. */
class ConversationOpenerTest {
    private static final WorkspacePath WORK =
            WorkspacePath.of(new ShellEnvironment.Windows(), "C:\\work").value().orElseThrow();
    private static final PastConversation TALK = new PastConversation(
            VisitSource.CLAUDE_CODE, new ConversationId("c1"), WORK, Optional.of("요약"), Instant.EPOCH);

    private final FakeResume useCase = new FakeResume();
    private final List<String> threads = new ArrayList<>();
    private final Executor background = task -> {
        threads.add("background");
        task.run();
    };
    private final Executor ui = task -> {
        threads.add("ui");
        task.run();
    };
    private final List<Notice> notices = new ArrayList<>();
    private final ConversationOpener opener = new ConversationOpener(useCase, background, ui, notices::add);

    @Test
    @DisplayName("이어서 하기는 백그라운드에서 resume(c, 자리) 를 부르고, 열리면 알림이 없다")
    void resumeRunsInBackground() {
        // when
        opener.resume(TALK, Optional.of(OpenPlacement.NEW_TAB));

        // then
        assertThat(useCase.calls).containsExactly("resume c1 NEW_TAB");
        assertThat(threads).containsExactly("background");
        assertThat(notices).isEmpty();
    }

    @Test
    @DisplayName("공급자가 없어 열지 못하면 UI 에서 주의 알림을 띄운다")
    void resumeErrorNotifiesOnUi() {
        // given
        OpenError error = new OpenError.UnknownSource(VisitSource.CLAUDE_CODE);
        useCase.next = Result.err(error);

        // when
        opener.continueLatest(WORK, VisitSource.CLAUDE_CODE, Optional.empty());

        // then
        assertThat(useCase.calls).containsExactly("continue C:\\work claude-code -");
        assertThat(notices).containsExactly(Notice.warning(NoticeText.DEFAULT.of(error)));
        assertThat(threads).containsExactly("background", "ui");
    }

    @Test
    @DisplayName("셸과 환경이 다른 폴더면 그 경로를 통째로 넘긴다 — 공백 든 폴더도 앞부분만 복사하지 않는다(#391)")
    void mismatchCarriesWholePath() {
        // given
        WorkspacePath folder = WorkspacePath.of(new ShellEnvironment.Windows(), "C:\\x\\My Project")
                .value()
                .orElseThrow();
        OpenError error = new OpenError.EnvironmentMismatch(new ProfileId("cmd"), folder);
        useCase.next = Result.err(error);

        // when
        opener.continueLatest(folder, VisitSource.CLAUDE_CODE, Optional.empty());

        // then
        assertThat(notices)
                .containsExactly(Notice.warning(NoticeText.DEFAULT.of(error)).at("C:\\x\\My Project"));
    }

    @Test
    @DisplayName("유스케이스가 예외를 던지면 알리지 않고 끝난다")
    void exceptionIsSwallowed() {
        // given
        useCase.fail = true;

        // when
        opener.resume(TALK, Optional.empty());

        // then
        assertThat(notices).isEmpty();
    }

    private static final class FakeResume implements ResumeConversationUseCase {
        final List<String> calls = new ArrayList<>();
        Result<PaneSpec, OpenError> next =
                Result.ok(new PaneSpec(new PaneId("p1"), Optional.empty(), Optional.empty()));
        boolean fail;

        @Override
        public CompletionStage<Result<PaneSpec, OpenError>> resume(
                PastConversation conversation, Optional<OpenPlacement> placement) {
            if (fail) {
                throw new IllegalStateException("고장");
            }
            calls.add("resume " + conversation.id().value() + " "
                    + placement.map(Enum::name).orElse("-"));
            return CompletableFuture.completedFuture(next);
        }

        @Override
        public CompletionStage<Result<PaneSpec, OpenError>> continueLatest(
                WorkspacePath folder, VisitSource source, Optional<OpenPlacement> placement) {
            calls.add("continue " + folder.path() + " " + source.id() + " "
                    + placement.map(Enum::name).orElse("-"));
            return CompletableFuture.completedFuture(next);
        }
    }
}
