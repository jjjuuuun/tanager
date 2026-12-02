package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ArtifactReport;
import tanager.application.port.in.QueryArtifactsUseCase;
import tanager.application.port.out.Subscription;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ConversationFiles;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.TouchedFile;
import tanager.ui.motion.Motion;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.toolkit.ToolkitTarget.Signal;

/** 산출물 화면의 조회 흐름과 트리(FR-TK-12, #330). 화면에 띄우지 않는다. */
class ArtifactControllerTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath A = path("/w/a");
    private static final WorkspacePath B = path("/w/b");

    private final FakeQuery query = new FakeQuery();
    private final List<String> calls = new ArrayList<>();
    private LookAndFeel previous;
    private FileTreePanel panel;
    private ArtifactController controller;

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    @BeforeEach
    void set() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
        panel = new FileTreePanel("산출물", true, () -> new Motion(Duration.ZERO, false), new FileTreePanel.Actions() {
            @Override
            public void open(FileNode.Target target) {
                calls.add("open " + target.path().path());
            }

            @Override
            public void copy(FileNode.Target target) {
                calls.add("copy " + target.path().path());
            }
        });
        controller = new ArtifactController(query, panel, () -> Instant.EPOCH, ZoneId.of("UTC"));
    }

    @AfterEach
    void restore() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    private static final class FakeQuery implements QueryArtifactsUseCase {
        final List<WorkspacePath> asked = new ArrayList<>();
        final List<WorkspacePath> cancelled = new ArrayList<>();
        Consumer<ArtifactReport> listener = report -> {};

        @Override
        public Subscription query(WorkspacePath folder, Consumer<ArtifactReport> next) {
            asked.add(folder);
            listener = next;
            return () -> cancelled.add(folder);
        }

        @Override
        public Optional<Path> hostPath(WorkspacePath path) {
            return Optional.empty();
        }
    }

    private static void layout(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container inner) {
                layout(inner);
            }
        }
    }

    private static ArtifactPart worktree(String name) {
        return new ArtifactPart.Worktree(new StoredItem(path("/w/a/" + name), 1, 1, false, Optional.empty()));
    }

    @Test
    @DisplayName("고른 폴더가 없으면 도구가 아니라 산출물을 말하는 안내를 보인다(#352)")
    void noTargetMessageIsAboutArtifacts() {
        assertThat(panel.statusText()).isEqualTo("사이드바에서 폴더나 대화를 고르면 그 폴더의 산출물이 보인다");
    }

    @Test
    @DisplayName("보이지 않는 동안에는 읽지 않고, 보이면 지금 대상을 읽는다. 다 읽은 대상은 다시 보여도 읽지 않는다")
    void readsOnlyWhileVisible() {
        // when
        controller.signal(new Signal.Selected(A));
        assertThat(query.asked).isEmpty();
        controller.shown(true);
        query.listener.accept(new ArtifactReport(A, List.of(), true));
        controller.shown(false);
        controller.shown(true);

        // then
        assertThat(query.asked).containsExactly(A);
        assertThat(query.cancelled).isEmpty();
        assertThat(panel.statusText()).isEqualTo("이 폴더에서 Claude 가 만든 것을 찾지 못했다");
    }

    @Test
    @DisplayName("대상을 바꾸거나 화면을 가리면 읽던 것을 멈추고, 다시 보이면 처음부터 읽는다")
    void cancelsOnTargetChangeAndHide() {
        // given
        controller.shown(true);

        // when
        controller.signal(new Signal.Selected(A));
        controller.signal(new Signal.Selected(B));
        controller.shown(false);
        controller.shown(true);

        // then
        assertThat(query.asked).containsExactly(A, B, B);
        assertThat(query.cancelled).containsExactly(A, B);
        assertThat(panel.reading()).isTrue();
    }

    @Test
    @DisplayName("↻ 는 다 읽은 뒤에만 다시 묻는다. 부분 보고가 와도 사용자가 접은 묶음 · 고른 줄을 지킨다")
    void refreshAndKeepsExpansion() {
        // given
        controller.shown(true);
        controller.signal(new Signal.Selected(A));
        query.listener.accept(new ArtifactReport(A, List.of(worktree("agent-1")), false));
        assertThat(panel.visibleRows()).containsExactly("서브에이전트 작업 폴더", "agent-1");
        panel.tree().setSelectionRow(1);

        // when
        panel.refreshButton().doClick();
        query.listener.accept(new ArtifactReport(A, List.of(worktree("agent-0"), worktree("agent-1")), true));

        // then
        assertThat(query.asked).hasSize(1);
        assertThat(panel.tree().getSelectionRows()).containsExactly(2);

        // when
        panel.tree().collapseRow(0);
        panel.refreshButton().doClick();
        query.listener.accept(new ArtifactReport(A, List.of(worktree("agent-1")), true));

        // then
        assertThat(query.asked).hasSize(2);
        assertThat(panel.visibleRows()).containsExactly("서브에이전트 작업 폴더");
    }

    @Test
    @DisplayName("대화 제목이 나중에 오면 다시 읽지 않고 이름만 바꿔 그린다 — 다른 대상으로 바꾼 뒤에는 옛 결과를 그리지 않는다")
    void titlesArriveLater() {
        // given
        ConversationId id = new ConversationId("c1");
        controller.shown(true);
        controller.signal(new Signal.Selected(A));
        ArtifactPart files = new ArtifactPart.Files(new ConversationFiles(
                new ProviderId("claude-code"),
                id,
                Instant.EPOCH,
                List.of(new TouchedFile(path("/w/a/f"), TouchedFile.Change.CREATED, true)),
                0));
        query.listener.accept(new ArtifactReport(A, List.of(files), true));
        assertThat(panel.visibleRows()).containsExactly("만들고 고친 파일", "대화 c1");

        // when
        controller.titles(ConversationTitlesTest.titles(UBUNTU, id, Optional.of("로그인 고치기")));

        // then
        assertThat(panel.visibleRows()).containsExactly("만들고 고친 파일", "로그인 고치기");
        assertThat(query.asked).hasSize(1);

        // when
        controller.signal(new Signal.Selected(B));
        controller.titles(ConversationTitles.NONE);

        // then
        assertThat(panel.visibleRows()).isEmpty();
        assertThat(panel.reading()).isTrue();
    }

    @Test
    @DisplayName("줄은 보이는 폭에 맞춰 놓인다 — 이름이 길어도 오른쪽 크기 · 시각이 밖으로 나가지 않는다")
    void rowsFitTheWidth() {
        // given
        controller.shown(true);
        controller.signal(new Signal.Selected(A));
        panel.component().setSize(280, 400);
        layout(panel.component());

        // when
        query.listener.accept(new ArtifactReport(A, List.of(worktree("agent-" + "x".repeat(200))), true));
        Rectangle row = panel.tree().getRowBounds(1);

        // then
        assertThat(row.height).isGreaterThan(0);
        assertThat(row.width).isBetween(150, 280);
        assertThat(row.x + row.width).isLessThanOrEqualTo(280);
    }

    @Test
    @DisplayName("우클릭 메뉴는 열기 · 경로 복사뿐이고, 지금 없는 파일은 복사만 된다 — 지우기 · 이름 바꾸기 · 미리보기는 없다")
    void menuOnlyOpensAndCopies() {
        // when
        var menu = panel.menu(new FileNode.Target(A, FileNode.Opens.FOLDER, true));
        var gone = panel.menu(new FileNode.Target(B, FileNode.Opens.FILE, false));
        ((javax.swing.JMenuItem) menu.getComponent(0)).doClick();
        ((javax.swing.JMenuItem) gone.getComponent(1)).doClick();

        // then
        assertThat(menu.getComponentCount()).isEqualTo(2);
        assertThat(gone.getComponent(0).isEnabled()).isFalse();
        assertThat(calls).containsExactly("open /w/a", "copy /w/b");
    }
}
