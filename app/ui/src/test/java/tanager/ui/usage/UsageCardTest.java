package tanager.ui.usage;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.UsageReport;
import tanager.application.port.in.WatchUsageUseCase;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.UsageLink;
import tanager.application.port.out.UsageLinkState;
import tanager.application.port.out.UsageSetup;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolUsage;
import tanager.domain.toolkit.UsageLimit;
import tanager.ui.chrome.ChromeButton;
import tanager.ui.chrome.ChromeIcon;
import tanager.ui.i18n.Messages;
import tanager.ui.motion.Motion;
import tanager.ui.notice.Notice;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.toolkit.ToolkitIcon;

/** 레일의 사용률 아이콘과 막대(FR-TK-11, #326). 화면에 띄우지 않는다. */
class UsageCardTest {
    private static final Instant NOW = Instant.parse("2026-12-02T03:00:00Z");
    private final FakeUsage usage = new FakeUsage();
    private final List<Runnable> edt = new ArrayList<>();
    private final List<Notice> notices = new ArrayList<>();
    private LookAndFeel previous;

    @BeforeEach
    void installTheme() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
    }

    @AfterEach
    void restoreTheme() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    private static final class FakeUsage implements WatchUsageUseCase {
        Consumer<UsageReport> listener = report -> {};
        int refreshes;
        int setupsAsked;
        final CompletableFuture<Void> refreshed = new CompletableFuture<>();

        @Override
        public Subscription subscribe(Consumer<UsageReport> next) {
            listener = next;
            return () -> {};
        }

        @Override
        public CompletionStage<Void> refresh() {
            refreshes++;
            return refreshed;
        }

        @Override
        public CompletionStage<List<UsageSetup>> setups() {
            setupsAsked++;
            return CompletableFuture.completedFuture(List.of());
        }
    }

    private UsageView view(ChromeButton button) {
        return new UsageView(
                usage,
                button,
                () -> new Motion(java.time.Duration.ZERO, false),
                () -> NOW,
                new UsageText(Messages.of(Locale.KOREAN), ZoneId.of("UTC")),
                edt::add,
                text -> {},
                notices::addAll);
    }

    private static ChromeButton button() {
        return new ChromeButton(ChromeIcon.Shape.USAGE, 16, new java.awt.Dimension(40, 40), ChromeButton.Mark.NONE);
    }

    private static UsageReport report(double ratio) {
        return new UsageReport(Optional.of(new ToolUsage(
                new ProviderId("claude-code"),
                new ShellEnvironment.Windows(),
                NOW,
                List.of(new UsageLimit(UsageLimit.Window.FIVE_HOUR, ratio, Optional.empty())))));
    }

    private static Optional<ColorToken> tint(ChromeButton button) {
        return ((ChromeIcon) button.getIcon()).tint();
    }

    @Test
    @DisplayName("아이콘은 높은 쪽 단계의 상태줄 색이고, 값이 없으면 회색(단계 색 없음)이다")
    void iconFollowsLevel() {
        // given
        ChromeButton button = button();
        view(button).start();
        assertThat(tint(button)).isEmpty();

        // when · then
        usage.listener.accept(report(0.2));
        assertThat(tint(button)).contains(ColorToken.OK);
        usage.listener.accept(report(0.75));
        assertThat(tint(button)).contains(ColorToken.WARN);
        usage.listener.accept(report(0.9));
        assertThat(tint(button)).contains(ColorToken.BAD);
        usage.listener.accept(UsageReport.none());
        assertThat(tint(button)).isEmpty();
    }

    @Test
    @DisplayName("값이 있으면 막대 줄과 기준 시각을, 없으면 연결 안내를 보인다 — 연결 방법 아이콘은 늘 있고 안내가 이 아이콘을 알려 준다")
    void cardShowsBarsOrGuide() {
        // given
        UsageView view = view(button());
        view.start();

        // then
        assertThat(view.card().rowCount()).isZero();
        assertThat(view.card().guideShown()).isTrue();
        assertThat(view.card().guideText()).contains("플러그 아이콘").contains("연결 방법");
        assertThat(view.card().connectButton().isVisible()).isTrue();

        // when
        usage.listener.accept(report(0.2));

        // then
        assertThat(view.card().rowCount()).isEqualTo(1);
        assertThat(view.card().guideShown()).isFalse();
        assertThat(view.card().basisText()).isEqualTo("Windows · 방금 값");
        assertThat(view.card().connectButton().isVisible()).isTrue();
    }

    @Test
    @DisplayName("연결 방법은 ↻ 옆의 같은 모양 아이콘 단추다 — 글자 없이 툴팁 · 접근성 이름만 있고 포커스를 받지 않는다(#366)")
    void connectIsIconBesideRefresh() {
        // given
        UsageCard card = view(button()).card();
        JButton connect = card.connectButton();
        JButton refresh = card.refreshButton();

        // then
        assertThat(connect.getParent()).isSameAs(refresh.getParent());
        assertThat(connect.getText()).isEmpty();
        assertThat(connect.getIcon()).isInstanceOf(ToolkitIcon.class);
        assertThat(connect.getToolTipText()).isEqualTo("연결 방법");
        assertThat(connect.getAccessibleContext().getAccessibleName()).isEqualTo("연결 방법");
        assertThat(connect.getPreferredSize()).isEqualTo(refresh.getPreferredSize());
        assertThat(connect.isFocusable()).isFalse();
        assertThat(connect.isBorderPainted()).isFalse();
        assertThat(connect.isContentAreaFilled()).isFalse();
    }

    @Test
    @DisplayName("연결 방법 아이콘을 누르면 붙일 조각을 받아 연결 방법 창을 띄우는 일을 EDT 로 넘긴다")
    void connectOpensSetup() {
        // given
        UsageView view = view(button());

        // when
        view.card().connectButton().doClick();

        // then
        assertThat(usage.setupsAsked).isEqualTo(1);
        assertThat(edt).hasSize(1);
    }

    @Test
    @DisplayName("연결 방법을 누르면 열린 카드가 닫힌다 — 카드가 연결 방법 창 뒤에 남지 않게")
    void connectClosesCard() {
        // given 창 없이 화면에 있는 것으로 만든다
        ChromeButton button = button();
        UsageView view = view(button);
        JRootPane root = new JRootPane();
        root.getContentPane().add(button);
        JPanel window = new JPanel();
        window.add(root);
        window.addNotify();
        button.doClick();
        assertThat(view.card().getParent()).isSameAs(root.getLayeredPane());

        // when
        view.card().connectButton().doClick();

        // then
        assertThat(view.card().getParent()).isNull();
    }

    @Test
    @DisplayName("↻ 는 다시 읽기를 한 번 맡기고 끝날 때까지 돌린다 — 도는 중에 또 눌러도 한 번이다")
    void refreshOnce() {
        // given
        UsageView view = view(button());
        view.start();

        // when
        view.card().refreshButton().doClick();
        view.card().refreshButton().doClick();

        // then
        assertThat(usage.refreshes).isEqualTo(1);
        assertThat(view.card().refreshing()).isTrue();

        // when 다 읽었다 — 결과는 EDT 로 온다
        usage.refreshed.complete(null);

        // then
        assertThat(edt).hasSize(1);
    }

    @Test
    @DisplayName("자동 연결 결과는 상태줄 알림으로 한 번만 보인다 — 방금 연결 · 깨진 설정 · 쓰기 실패(#390)")
    void announcesLinks() {
        // given
        view(button()).start();
        ShellEnvironment ubuntu = new ShellEnvironment.Wsl("Ubuntu");

        // when
        usage.listener.accept(new UsageReport(
                Optional.empty(),
                List.of(
                        new UsageLink(new ShellEnvironment.Windows(), UsageLinkState.CONNECTED, true),
                        UsageLink.of(ubuntu, UsageLinkState.BROKEN_SETTINGS),
                        UsageLink.of(ubuntu, UsageLinkState.FAILED))));
        usage.listener.accept(report(0.2));

        // then
        assertThat(notices)
                .containsExactly(
                        // 연결 성공은 정보(ⓘ), 문제는 주의 — 설정이 바뀌면 다시 시도하는 자동 반복이라 같은 문장은 다시 깜빡이지 않는다(#391)
                        Notice.info("Claude Code 사용률을 자동으로 연결했다 — Windows"),
                        Notice.warning(
                                        "WSL · Ubuntu 의 Claude Code settings.json 을 읽을 수 없어(올바른 JSON · UTF-8 이 아님) 사용률을 연결하지 않았다")
                                .quiet(),
                        Notice.warning("WSL · Ubuntu 의 Claude Code 사용률을 연결하지 못했다(파일을 쓰지 못함) — 사용률 아이콘의 연결 방법을 본다")
                                .quiet());
    }
}
