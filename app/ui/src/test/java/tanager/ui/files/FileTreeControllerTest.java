package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javax.swing.JLabel;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import javax.swing.plaf.basic.BasicHTML;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ArtifactReport;
import tanager.application.port.in.QueryArtifactsUseCase;
import tanager.application.port.in.QueryToolDataUseCase;
import tanager.application.port.in.ToolDataReport;
import tanager.application.port.in.ToolDataReport.Progress;
import tanager.application.port.out.Subscription;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ChangedFile;
import tanager.domain.toolkit.ConversationFiles;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.FileChange;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.ToolDataPart;
import tanager.domain.toolkit.TouchedFile;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.ManualDelay;
import tanager.ui.motion.Motion;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.toolkit.ToolkitTarget.Signal;

/** 산출물 · Claude 데이터 화면의 조회 흐름과 트리(FR-TK-12 · 13, #330 · #353). 화면에 띄우지 않는다. */
class FileTreeControllerTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ConversationScope A = ConversationScope.of(path("/w/a"));
    private static final ConversationScope B = ConversationScope.of(path("/w/b"));
    private static final ConversationId ID = new ConversationId("c1");
    private static final ConversationScope TALK = new ConversationScope(A.folder(), Optional.of(ID));

    private final FakeQuery query = new FakeQuery();
    private final List<String> calls = new ArrayList<>();
    private final ManualDelay delay = new ManualDelay();
    private LookAndFeel previous;
    private FileTreePanel panel;
    private FileTreeController<ArtifactReport> controller;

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

            @Override
            public void compare(FileNode.Target target) {
                calls.add("compare " + target.path().path());
            }
        });
        controller = FileTreeController.artifacts(query, panel, () -> Instant.EPOCH, ZoneId.of("UTC"), delay);
    }

    @AfterEach
    void restore() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    private static final class FakeQuery implements QueryArtifactsUseCase {
        final List<ConversationScope> asked = new ArrayList<>();
        final List<ConversationScope> cancelled = new ArrayList<>();
        Consumer<ArtifactReport> listener = report -> {};

        @Override
        public Subscription query(ConversationScope scope, Consumer<ArtifactReport> next) {
            asked.add(scope);
            listener = next;
            return () -> cancelled.add(scope);
        }

        @Override
        public Subscription change(ChangedFile file, Consumer<FileChange> next) {
            return () -> {};
        }

        @Override
        public Optional<Path> hostPath(WorkspacePath path) {
            return Optional.empty();
        }
    }

    private static final class FakeDataQuery implements QueryToolDataUseCase {
        final List<ConversationScope> asked = new ArrayList<>();
        Consumer<ToolDataReport> listener = report -> {};

        @Override
        public Subscription query(ConversationScope scope, Consumer<ToolDataReport> next) {
            asked.add(scope);
            listener = next;
            return () -> {};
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

    private static FileNode leaf(String label) {
        return new FileNode(label, label, "", "", false, Optional.empty(), List.of());
    }

    @Test
    @DisplayName("펼친 자식이 있는 묶음을 접으면 다시 그려도 접힌 채이고, 다시 펼치면 자식은 펼쳐져 있다(#360)")
    void collapsedGroupStaysCollapsed() {
        // given
        FileNode child =
                FileNode.group("kind", "대화 기록", "", "", List.of(leaf("대화"))).look(FileNode.Look.OPEN);
        FileNode local = FileNode.group("LOCAL", "Local", "", "", List.of(child));
        panel.show(List.of(local), "", false);
        assertThat(panel.visibleRows()).containsExactly("Local", "대화 기록", "대화");

        // when
        panel.tree().collapseRow(0);
        panel.show(List.of(local, leaf("새 줄")), "", false);

        // then
        assertThat(panel.visibleRows()).containsExactly("Local", "새 줄");

        // when
        panel.tree().expandRow(0);

        // then
        assertThat(panel.visibleRows()).containsExactly("Local", "대화 기록", "대화", "새 줄");
    }

    @Test
    @DisplayName("HTML 로 시작하는 이름도 글자 그대로 보인다(#360)")
    void namesAreNotHtml() {
        // given
        panel.show(List.of(leaf("<html><b>x")), "", false);

        // when
        Component row = panel.tree()
                .getCellRenderer()
                .getTreeCellRendererComponent(
                        panel.tree(),
                        panel.tree().getPathForRow(0).getLastPathComponent(),
                        false,
                        false,
                        true,
                        0,
                        false);

        // then
        JLabel name = (JLabel) ((Container) row).getComponent(0);
        assertThat(name.getText()).isEqualTo("<html><b>x");
        assertThat(name.getClientProperty(BasicHTML.propertyKey)).isNull();
    }

    @Test
    @DisplayName("툴팁도 HTML 로 읽히지 않는다 — 대화 이름은 사용자가 쓴 글이다(#408)")
    void tooltipsAreNotHtml() {
        // given
        FileNode named =
                new FileNode("c1", "<html><b>x", "", "<html><b>x · 대화 ID c1", false, Optional.empty(), List.of());
        panel.show(List.of(named), "", false);
        Rectangle row = panel.tree().getRowBounds(0);

        // when
        String tip = panel.tree()
                .getToolTipText(
                        new MouseEvent(panel.tree(), MouseEvent.MOUSE_MOVED, 0, 0, row.x + 1, row.y + 1, 0, false));
        panel.title("산출물 · <html><b>x", "<html><b>x · /w/a");

        // then
        assertThat(tip).contains("&lt;html&gt;&lt;b&gt;x").doesNotContain("<b>");
        assertThat(panel.titleTooltip()).contains("&lt;html&gt;&lt;b&gt;x").doesNotContain("<b>");
    }

    @Test
    @DisplayName("고른 폴더가 없으면 도구가 아니라 산출물을 말하는 안내를 보인다(#352)")
    void noTargetMessageIsAboutArtifacts() {
        assertThat(panel.statusText()).isEqualTo("사이드바에서 폴더나 대화를 고르면 산출물이 보인다");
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
    @DisplayName("목록을 다 읽고 바뀐 줄을 세는 동안에는 준비 중 글자가 없지만, 대상을 바꾸면 세던 것을 멈춘다(#374)")
    void countingIsQuietButCancellable() {
        // given
        controller.shown(true);
        controller.signal(new Signal.Selected(A));

        // when
        query.listener.accept(new ArtifactReport(A, List.of(worktree("agent-1")), true, true));
        delay.advance(Duration.ofSeconds(30));

        // then — 준비 중 · 아직 읽는 중 글자가 없다
        assertThat(panel.statusText()).isEmpty();
        assertThat(panel.placeholderText()).isEmpty();
        assertThat(panel.visibleRows()).containsExactly("서브에이전트 작업 폴더", "agent-1");

        // when
        controller.signal(new Signal.Selected(B));

        // then
        assertThat(query.cancelled).containsExactly(A);
    }

    @Test
    @DisplayName("세는 중에 ↻ 를 누르면 그 조회를 끊고 지난 줄을 둔 채 다시 묻는다. 가렸다 보이면 처음부터 다시 읽는다(#374)")
    void refreshWhileCounting() {
        // given
        controller.shown(true);
        controller.signal(new Signal.Selected(A));
        query.listener.accept(new ArtifactReport(A, List.of(worktree("agent-1")), true, true));

        // when
        panel.refreshButton().doClick();

        // then
        assertThat(query.asked).containsExactly(A, A);
        assertThat(query.cancelled).containsExactly(A);
        assertThat(panel.visibleRows()).containsExactly("서브에이전트 작업 폴더", "agent-1");

        // when — 다시 세는 중에 가렸다 보인다
        query.listener.accept(new ArtifactReport(A, List.of(worktree("agent-1")), true, true));
        controller.shown(false);
        controller.shown(true);

        // then
        assertThat(query.cancelled).containsExactly(A, A);
        assertThat(query.asked).containsExactly(A, A, A);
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
    @DisplayName("처음 읽는 동안 목록 자리에 '불러오는 중…'이, 10초가 넘으면 '아직 읽는 중…'이 보이고, 찾은 것이 오거나 다 읽으면 사라진다(#387)")
    void firstReadShowsLoadingInList() {
        // given
        controller.shown(true);

        // when
        controller.signal(new Signal.Selected(A));

        // then — 150ms 전에는 깜빡이지 않게 글자가 없다(↻ 는 돈다)
        assertThat(panel.placeholderText()).isEmpty();
        assertThat(panel.statusText()).isEmpty();
        assertThat(panel.reading()).isTrue();

        // when — 아직 아무것도 찾지 못한 부분 보고가 150ms 안에 온다
        query.listener.accept(new ArtifactReport(A, List.of(), false));

        // then
        assertThat(panel.placeholderText()).isEmpty();

        // when
        delay.advance(Duration.ofMillis(150));

        // then
        assertThat(panel.placeholderText()).isEqualTo(Msg.LOADING_LIST.text());
        assertThat(panel.statusText()).isEmpty();

        // when
        delay.advance(Duration.ofSeconds(10));

        // then
        assertThat(panel.placeholderText()).isEqualTo(Msg.LOADING_SLOW.text());

        // when — 찾은 것이 생기면 줄이 보이고 글자는 아래 한 줄로 간다
        query.listener.accept(new ArtifactReport(A, List.of(worktree("agent-1")), false));

        // then
        assertThat(panel.placeholderText()).isEmpty();
        assertThat(panel.statusText()).isEqualTo(Msg.LOADING_SLOW.text());

        // when
        query.listener.accept(new ArtifactReport(A, List.of(worktree("agent-1")), true));
        delay.advance(Duration.ofSeconds(30));

        // then
        assertThat(panel.placeholderText()).isEmpty();
        assertThat(panel.statusText()).isEmpty();
    }

    @Test
    @DisplayName("150ms 안에 다 읽으면 '불러오는 중…'은 한 번도 보이지 않는다 — 깜빡임 방지(#387)")
    void fastReadNeverFlashesLoading() {
        // given
        controller.shown(true);
        List<String> seen = new ArrayList<>();

        // when
        controller.signal(new Signal.Selected(A));
        seen.add(panel.placeholderText());
        query.listener.accept(new ArtifactReport(A, List.of(), true));
        delay.advance(Duration.ofSeconds(30));
        seen.add(panel.placeholderText());

        // then
        assertThat(seen).containsOnly("");
        assertThat(panel.statusText()).isEqualTo("이 폴더에서 Claude 가 만든 것을 찾지 못했다");
    }

    @Test
    @DisplayName("다른 대상으로 바꾸면 이전 읽기의 10초 타이머는 무시한다(#387)")
    void slowTimerOfOldTargetIsIgnored() {
        // given
        controller.shown(true);
        controller.signal(new Signal.Selected(A));
        delay.advance(Duration.ofSeconds(6));

        // when
        controller.signal(new Signal.Selected(B));
        delay.advance(Duration.ofSeconds(6));

        // then
        assertThat(panel.placeholderText()).isEqualTo(Msg.LOADING_LIST.text());

        // when
        delay.advance(Duration.ofSeconds(4));

        // then
        assertThat(panel.placeholderText()).isEqualTo(Msg.LOADING_SLOW.text());
    }

    @Test
    @DisplayName("다 읽은 대상에서 ↻ 를 누르면 보고를 기다리지 않고 바로 읽는 중이 된다 — 줄은 그대로, 아래 한 줄에 '불러오는 중…'(#387)")
    void refreshShowsReadingImmediately() {
        // given
        controller.shown(true);
        controller.signal(new Signal.Selected(A));
        query.listener.accept(new ArtifactReport(A, List.of(worktree("agent-1")), true));

        // when
        panel.refreshButton().doClick();

        // then
        assertThat(query.asked).hasSize(2);
        assertThat(panel.visibleRows()).containsExactly("서브에이전트 작업 폴더", "agent-1");
        assertThat(panel.statusText()).isEqualTo(Msg.LOADING_LIST.text());
        assertThat(panel.reading()).isTrue();

        // when
        query.listener.accept(new ArtifactReport(A, List.of(worktree("agent-1")), true));

        // then
        assertThat(panel.statusText()).isEmpty();
    }

    @Test
    @DisplayName("대화 제목이 나중에 오면 다시 읽지 않고 이름만 바꿔 그린다 — 다른 대상으로 바꾼 뒤에는 옛 결과를 그리지 않는다")
    void titlesArriveLater() {
        // given
        controller.shown(true);
        controller.signal(new Signal.Selected(A));
        ArtifactPart files = new ArtifactPart.Files(new ConversationFiles(
                new ProviderId("claude-code"),
                ID,
                Instant.EPOCH,
                List.of(new TouchedFile(path("/w/a/f"), TouchedFile.Change.CREATED, true)),
                0));
        query.listener.accept(new ArtifactReport(A, List.of(files), true));
        assertThat(panel.visibleRows()).containsExactly("만들고 고친 파일", "대화 c1");

        // when
        controller.titles(ConversationTitlesTest.titles(UBUNTU, ID, Optional.of("로그인 고치기")));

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
    @DisplayName("제목에서 폴더인지 대화인지 안다 — 대화를 고르면 그 대화만 묻고, 같은 폴더를 고르면 폴더로 돌아간다(#353)")
    void titleTellsTheTarget() {
        // given
        controller.shown(true);
        controller.titles(ConversationTitlesTest.titles(UBUNTU, ID, Optional.of("로그인 고치기")));
        assertThat(panel.titleText()).isEqualTo("산출물");

        // when
        controller.signal(new Signal.Selected(A));
        String folder = panel.titleText();
        controller.signal(new Signal.Selected(TALK));
        String conversation = panel.titleText();
        query.listener.accept(new ArtifactReport(TALK, List.of(), true));
        String empty = panel.statusText();
        controller.titles(ConversationTitles.NONE);
        String unnamed = panel.titleText();
        controller.signal(new Signal.Selected(A));

        // then
        assertThat(folder).isEqualTo("산출물 · a");
        assertThat(conversation).isEqualTo("산출물 · 로그인 고치기");
        assertThat(empty).isEqualTo("이 대화에서 Claude 가 만든 것을 찾지 못했다");
        assertThat(unnamed).isEqualTo("산출물 · 대화 c1");
        assertThat(panel.titleText()).isEqualTo("산출물 · a");
        assertThat(query.asked).containsExactly(A, TALK, A);
    }

    @Test
    @DisplayName("Claude 데이터도 고른 대상이 없으면 안내하고, 보이는 동안 대상이 바뀌면 다시 잰다(#353)")
    void dataFollowsTheTarget() {
        // given
        FakeDataQuery data = new FakeDataQuery();
        FileTreeController<ToolDataReport> screen =
                FileTreeController.data(data, panel, () -> Instant.EPOCH, ZoneId.of("UTC"), delay);
        screen.shown(true);
        assertThat(panel.statusText()).isEqualTo("사이드바에서 폴더나 대화를 고르면 Claude 데이터가 보인다");
        assertThat(data.asked).isEmpty();

        // when
        screen.signal(new Signal.Selected(A));
        ToolDataPart shared = new ToolDataPart.Internal(
                "sessions", new StoredItem(path("/h/sessions"), 1, 1, false, Optional.empty()));
        data.listener.accept(new ToolDataReport(A, List.of(shared), Progress.COMPLETE));
        String empty = panel.statusText();
        assertThat(panel.visibleRows()).containsExactly("Global", "sessions");
        screen.signal(new Signal.Selected(B));
        ToolDataPart part = new ToolDataPart.OfConversation(
                ToolDataPart.Kind.REWIND, ID, new StoredItem(path("/h/c1"), 1, 1, false, Optional.empty()));
        data.listener.accept(new ToolDataReport(B, List.of(part), Progress.COMPLETE));

        // then
        assertThat(data.asked).containsExactly(A, B);
        assertThat(empty).isEqualTo("이 폴더의 Claude 데이터를 찾지 못했다");
        assertThat(panel.titleText()).isEqualTo("Claude 데이터 · b");
        assertThat(panel.statusText()).isEqualTo("크기만 보인다. 내용은 열지 않는다");
    }

    @Test
    @DisplayName("Claude 데이터는 Local 을 대화까지 펼치고 Global 의 기록 없는 대화는 접어 둔다. Local · Global 머리는 도구함처럼 굵다(#353)")
    void dataOpensLocalAndFoldsOrphans() {
        // given
        FakeDataQuery data = new FakeDataQuery();
        FileTreeController<ToolDataReport> screen =
                FileTreeController.data(data, panel, () -> Instant.EPOCH, ZoneId.of("UTC"), delay);
        StoredItem item = new StoredItem(path("/h/c1"), 1, 1, false, Optional.empty());
        screen.shown(true);
        screen.signal(new Signal.Selected(A));

        // when
        data.listener.accept(new ToolDataReport(
                A,
                List.of(
                        new ToolDataPart.OfConversation(ToolDataPart.Kind.REWIND, ID, item),
                        new ToolDataPart.Orphan(ToolDataPart.Kind.REWIND, "c9", item)),
                Progress.COMPLETE));

        // then
        assertThat(panel.visibleRows()).containsExactly("Local", "되감기 스냅샷", "대화 c1", "Global", "되감기 스냅샷 · 기록 없는 대화");
        assertThat(bold(0)).isTrue();
        assertThat(bold(1)).isFalse();
        assertThat(bold(3)).isTrue();

        // when: 사용자가 접은 묶음은 다시 재도 접혀 있다
        panel.tree().collapseRow(1);
        panel.refreshButton().doClick();
        data.listener.accept(new ToolDataReport(
                A, List.of(new ToolDataPart.OfConversation(ToolDataPart.Kind.REWIND, ID, item)), Progress.COMPLETE));

        // then
        assertThat(panel.visibleRows()).containsExactly("Local", "되감기 스냅샷");
    }

    private boolean bold(int row) {
        Object node = panel.tree().getPathForRow(row).getLastPathComponent();
        Container drawn = (Container) panel.tree()
                .getCellRenderer()
                .getTreeCellRendererComponent(panel.tree(), node, false, true, false, row, false);
        return drawn.getComponent(0).getFont().isBold();
    }

    @Test
    @DisplayName("잠든 WSL 이라 재지 않았으면 그렇게 알리고, 세션이 바뀌면 다시 묻는다 — 잰 뒤에는 묻지 않는다(#353)")
    void asksAgainWhenTheDistroWakes() {
        // given
        FakeDataQuery data = new FakeDataQuery();
        FileTreeController<ToolDataReport> screen =
                FileTreeController.data(data, panel, () -> Instant.EPOCH, ZoneId.of("UTC"), delay);
        screen.shown(true);
        screen.signal(new Signal.Selected(A));
        data.listener.accept(new ToolDataReport(A, List.of(), Progress.ASLEEP));
        assertThat(panel.statusText()).isEqualTo("이 WSL 에 실행 중인 창이 없어 재지 않았다");

        // when
        screen.retry();
        data.listener.accept(new ToolDataReport(A, List.of(), Progress.COMPLETE));
        screen.retry();

        // then
        assertThat(data.asked).containsExactly(A, A);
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
        var menu = panel.menu(new FileNode.Target(A.folder(), FileNode.Opens.FOLDER, true));
        var gone = panel.menu(new FileNode.Target(B.folder(), FileNode.Opens.FILE, false));
        ((javax.swing.JMenuItem) menu.getComponent(0)).doClick();
        ((javax.swing.JMenuItem) gone.getComponent(1)).doClick();

        // then
        assertThat(menu.getComponentCount()).isEqualTo(2);
        assertThat(gone.getComponent(0).isEnabled()).isFalse();
        assertThat(calls).containsExactly("open /w/a", "copy /w/b");
    }

    @Test
    @DisplayName("바뀐 내용을 볼 수 있는 파일의 메뉴에만 바뀐 내용 보기가 있고, 누르면 그 파일을 비교한다(#374)")
    void viewChangesMenu() {
        // given
        TouchedFile touched = new TouchedFile(path("/w/a/x.txt"), TouchedFile.Change.EDITED, true);
        FileNode.Target comparable = new FileNode.Target(
                touched.file(),
                FileNode.Opens.FILE,
                true,
                Optional.of(new ChangedFile(new ProviderId("claude-code"), ID, touched)));
        FileNode.Target plain = new FileNode.Target(touched.file(), FileNode.Opens.FILE, true);

        // when
        javax.swing.JPopupMenu menu = panel.menu(comparable);
        javax.swing.JPopupMenu plainMenu = panel.menu(plain);

        // then
        assertThat(plainMenu.getComponentCount()).isEqualTo(2);
        javax.swing.JMenuItem compare = (javax.swing.JMenuItem) menu.getComponent(0);
        assertThat(compare.getText()).isEqualTo("바뀐 내용 보기");
        compare.doClick();
        assertThat(calls).containsExactly("compare /w/a/x.txt");
    }
}
