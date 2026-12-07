package tanager.ui.notice;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.ui.chrome.ChromeIcon;
import tanager.ui.motion.Motion;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;

/**
 * 레일 아래쪽 알림 아이콘과 카드(#391) — 이슈의 인수 조건. 창 없이 루트 페인에 얹어 이벤트를 보낸다(ClickCardTest 와 같은 방식).
 */
class NoticeViewTest {
    private static final Instant NOW = Instant.parse("2026-12-04T05:07:00Z");
    private static final String PATH = "/tmp/claude-1000/s/abc/def/scratchpad/git_tab2.py";
    private static final String FOLDER_INSTEAD = "실행될 수 있는 파일이라 담긴 폴더를 열었다: " + PATH;
    private static final Motion ANIMATED = new Motion(Duration.ofMillis(180), true);
    private static final Motion REDUCED = new Motion(Duration.ofMillis(180), false);

    /** 저절로 흐르지 않는 시간 — 깜빡임 · 문구 내리기는 테스트가 직접 부른다. */
    private static final NoticeView.Timers STILL = new NoticeView.Timers() {
        @Override
        public Runnable repeat(int millis, Runnable tick) {
            return () -> {};
        }

        @Override
        public Runnable once(int millis, Runnable task) {
            return () -> {};
        }
    };

    private final JRootPane root = new JRootPane();
    private final Icon icon = new Icon();
    private final JPanel terminal = new Showing();
    private final List<String> clipboard = new ArrayList<>();
    private Motion motion = ANIMATED;
    private NoticeView view;
    private LookAndFeel previous;

    @BeforeEach
    void setUp() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
        root.getContentPane().setLayout(null);
        root.getContentPane().add(icon);
        root.getContentPane().add(terminal);
        icon.setBounds(4, 700, 40, 40);
        terminal.setBounds(48, 0, 1152, 800);
        Dimension size = new Dimension(1200, 800);
        root.setSize(size);
        root.getLayeredPane().setSize(size);
        root.getContentPane().setSize(size);
        view = new NoticeView(
                icon, () -> motion, InstantSource.fixed(NOW), ZoneId.of("Asia/Seoul"), clipboard::add, STILL);
    }

    @AfterEach
    void tearDown() throws Exception {
        view.close();
        UIManager.setLookAndFeel(previous);
    }

    /** 화면에 있는 척하는 레일 아이콘. */
    private static final class Icon extends JButton {
        @Override
        public boolean isShowing() {
            return true;
        }
    }

    /** 화면에 있는 척하는 터미널. */
    private static final class Showing extends JPanel {
        @Override
        public boolean isShowing() {
            return true;
        }
    }

    private static void mouse(Component target, int id) {
        target.dispatchEvent(new MouseEvent(target, id, System.currentTimeMillis(), 0, 2, 2, 1, false, 1));
    }

    private static void click(Component target) {
        mouse(target, MouseEvent.MOUSE_PRESSED);
        mouse(target, MouseEvent.MOUSE_RELEASED);
    }

    private NoticeIcon shown() {
        return (NoticeIcon) icon.getIcon();
    }

    @Test
    @DisplayName("알림이 없으면 아이콘은 흐린 기본 색 종이고 배지가 없다 — 늘 있다")
    void restingIcon() {
        assertThat(shown().shape()).isEqualTo(ChromeIcon.Shape.BELL);
        assertThat(shown().tint()).isEmpty();
        assertThat(shown().badge()).isEmpty();
        assertThat(icon.getToolTipText()).isEqualTo("알림");
    }

    @Test
    @DisplayName("AC1: 폴더를 대신 연 알림이 오면 아이콘이 주황(warn)으로 바뀌어 깜빡이며 배지 1 이 보인다")
    void newNoticeBlinksWithBadge() {
        // when
        view.post(NoticeLevel.INFO, FOLDER_INSTEAD, Optional.of(PATH));

        // then — 주의 색으로 시작해 깜빡인다
        assertThat(view.blinking()).isTrue();
        assertThat(shown().tint()).contains(ColorToken.WARN);
        assertThat(shown().badge()).contains("1");
        view.blinkStep();
        assertThat(shown().tint()).isEmpty();

        // when — 다 깜빡이면
        while (view.blinking()) {
            view.blinkStep();
        }

        // then — 주의 색으로 남는다
        assertThat(shown().tint()).contains(ColorToken.WARN);
        assertThat(shown().badge()).contains("1");
        assertThat(icon.getToolTipText()).contains("1");
    }

    @Test
    @DisplayName("AC2: 아이콘을 누르면 카드에 알림이 보이고 경로는 가운데가 줄여져 있으며 경로 복사가 된다")
    void cardShowsShortenedPathAndCopies() {
        // given
        view.post(NoticeLevel.INFO, FOLDER_INSTEAD, Optional.of(PATH));

        // when
        click(icon);

        // then
        NoticeCard card = view.card();
        assertThat(view.cardShown()).isTrue();
        assertThat(card.rowCount()).isEqualTo(1);
        assertThat(card.summary(0)).isEqualTo("실행될 수 있는 파일이라 담긴 폴더를 열었다: /tmp/…/git_tab2.py");
        assertThat(card.time(0)).isEqualTo("14:07");
        assertThat(card.tooltip(0)).contains("git_tab2.py").contains("scratchpad");

        // when
        card.copyButton(0).orElseThrow().doClick(0);

        // then — 전체 경로가 복사되고 짧은 확인 문구가 뜬다
        assertThat(clipboard).containsExactly(PATH);
        assertThat(view.toastText()).contains("복사됨");
    }

    @Test
    @DisplayName("메뉴 · 명령 팔레트의 '알림 보기'(toggle)는 아이콘을 누른 것처럼 카드를 열고 읽음으로 친다 — 다시 고르면 닫힌다")
    void toggleOpensAndCloses() {
        // given
        view.post(NoticeLevel.WARNING, "키 설정을 읽지 못했다");

        // when
        view.toggle();

        // then
        assertThat(view.cardShown()).isTrue();
        assertThat(view.card().rowCount()).isEqualTo(1);
        assertThat(view.blinking()).isFalse();
        assertThat(shown().badge()).isEmpty();

        // when — 다시 고른다
        view.toggle();

        // then
        assertThat(view.cardShown()).isFalse();
    }

    @Test
    @DisplayName("키보드로 연 카드는 Esc 로 닫히고, 그 Esc 는 터미널로 가지 않는다 — 닫힌 뒤의 Esc 는 그대로 간다")
    void escapeClosesKeyboardCard() {
        // given
        view.toggle();

        // when
        boolean consumed = view.escapePressed(key(KeyEvent.VK_ESCAPE));

        // then
        assertThat(consumed).isTrue();
        assertThat(view.cardShown()).isFalse();
        assertThat(view.escapePressed(key(KeyEvent.VK_ESCAPE))).isFalse();
    }

    @Test
    @DisplayName("키보드로 연 카드에서 Esc 가 아닌 키는 그대로 간다")
    void otherKeysPassThrough() {
        // given
        view.toggle();

        // when · then
        assertThat(view.escapePressed(key(KeyEvent.VK_A))).isFalse();
        assertThat(view.cardShown()).isTrue();
    }

    @Test
    @DisplayName("마우스로 연 카드는 Esc 를 가로채지 않는다 — 터미널(Claude Code)의 Esc 를 먹지 않는다")
    void mouseCardLeavesEscape() {
        // given
        click(icon);

        // when · then
        assertThat(view.escapePressed(key(KeyEvent.VK_ESCAPE))).isFalse();
        assertThat(view.cardShown()).isTrue();
    }

    private KeyEvent key(int code) {
        return new KeyEvent(icon, KeyEvent.KEY_PRESSED, 0L, 0, code, KeyEvent.CHAR_UNDEFINED);
    }

    @Test
    @DisplayName("알림 줄을 누르면 전체 문장이 펼쳐지고 다시 누르면 접힌다")
    void rowExpands() {
        // given
        view.post(NoticeLevel.INFO, FOLDER_INSTEAD, Optional.of(PATH));
        click(icon);
        NoticeCard card = view.card();

        // when · then
        assertThat(card.expanded(0)).isFalse();
        card.toggle(0);
        assertThat(card.expanded(0)).isTrue();
        assertThat(card.fullText(0)).contains("scratchpad").contains("git_tab2.py");
        card.toggle(0);
        assertThat(card.expanded(0)).isFalse();
    }

    @Test
    @DisplayName("경로가 없는 알림에는 경로 복사 버튼이 없다")
    void noPathNoCopy() {
        // given
        view.post(NoticeLevel.WARNING, "키 설정을 읽지 못했다");

        // when
        click(icon);

        // then
        assertThat(view.card().copyButton(0)).isEmpty();
    }

    @Test
    @DisplayName("경로를 주지 않으면 문장에서 찾는다")
    void findsPathInText() {
        // given
        view.post(NoticeLevel.WARNING, "설정 파일을 열지 못했다 — 이 경로를 복사해 직접 여세요: C:\\Users\\me\\config.json");
        click(icon);

        // when
        view.card().copyButton(0).orElseThrow().doClick(0);

        // then
        assertThat(clipboard).containsExactly("C:\\Users\\me\\config.json");
    }

    @Test
    @DisplayName("AC3: 카드 밖을 누르면 닫히고 배지가 사라지며 아이콘이 기본 색으로 돌아온다")
    void closingOutsideClearsBadge() {
        // given
        view.post(NoticeLevel.INFO, FOLDER_INSTEAD, Optional.of(PATH));
        click(icon);

        // when
        mouse(terminal, MouseEvent.MOUSE_PRESSED);

        // then
        assertThat(view.cardShown()).isFalse();
        assertThat(view.blinking()).isFalse();
        assertThat(shown().badge()).isEmpty();
        assertThat(shown().tint()).isEmpty();
        assertThat(shown().shape()).isEqualTo(ChromeIcon.Shape.BELL);
        assertThat(icon.getToolTipText()).isEqualTo("알림");
    }

    @Test
    @DisplayName("자동으로 반복되는 경고(창마다 설정 경고)는 읽은 뒤 다시 와도 깜빡이지 않는다")
    void repeatedQuietWarningDoesNotAlert() {
        // given
        view.post(Notice.warning("키 설정을 읽지 못했다").quiet());
        click(icon);
        mouse(terminal, MouseEvent.MOUSE_PRESSED);

        // when
        view.post(Notice.warning("키 설정을 읽지 못했다").quiet());

        // then
        assertThat(view.blinking()).isFalse();
        assertThat(shown().badge()).isEmpty();
    }

    @Test
    @DisplayName("사용자 동작으로 같은 경고가 다시 오면 깜빡이고 배지 1 이다")
    void repeatedUserWarningAlertsAgain() {
        // given — 산출물을 열지 못했고, 카드를 열어 읽었다
        view.post(Notice.warning("열지 못했다 — 이 경로를 복사해 직접 여세요: /tmp/a/b.txt"));
        click(icon);
        mouse(terminal, MouseEvent.MOUSE_PRESSED);

        // when — 같은 파일을 또 열었다
        view.post(Notice.warning("열지 못했다 — 이 경로를 복사해 직접 여세요: /tmp/a/b.txt"));

        // then
        assertThat(view.blinking()).isTrue();
        assertThat(shown().badge()).contains("1");
        assertThat(shown().tint()).contains(ColorToken.WARN);
    }

    @Test
    @DisplayName("사용자 동작으로 같은 경고가 읽기 전에 또 와도 다시 깜빡인다 — 배지는 1 그대로")
    void repeatedUnreadUserWarningBlinksAgain() {
        // given
        view.post(Notice.warning("저장하지 못했다"));
        while (view.blinking()) {
            view.blinkStep();
        }

        // when
        view.post(Notice.warning("저장하지 못했다"));

        // then
        assertThat(view.blinking()).isTrue();
        assertThat(shown().badge()).contains("1");
    }

    @Test
    @DisplayName("AC4: 주의 단계 알림(저장 파일 복구 등)이 오면 ⚠ 모양이다 — 카드 줄도 ⚠")
    void warningShowsTriangle() {
        // when
        view.post(NoticeLevel.WARNING, "작업 기록 파일이 손상돼 백업으로 되살렸다");

        // then
        assertThat(shown().shape()).isEqualTo(ChromeIcon.Shape.WARNING);

        // when
        click(icon);

        // then
        assertThat(view.card().glyph(0)).isEqualTo(ChromeIcon.Shape.WARNING);
    }

    @Test
    @DisplayName("정보 알림의 카드 줄은 ⓘ 모양이다")
    void infoRowShowsInfo() {
        // given
        view.post(NoticeLevel.INFO, "이 창 하나뿐인 탭이다");

        // when
        click(icon);

        // then
        assertThat(view.card().glyph(0)).isEqualTo(ChromeIcon.Shape.INFO);
    }

    @Test
    @DisplayName("AC5: 애니메이션 줄이기면 깜빡이지 않고 색만 바뀐다")
    void reducedMotionOnlyChangesColor() {
        // given
        motion = REDUCED;

        // when
        view.post(NoticeLevel.INFO, FOLDER_INSTEAD, Optional.of(PATH));

        // then
        assertThat(view.blinking()).isFalse();
        assertThat(shown().tint()).contains(ColorToken.WARN);
        assertThat(shown().badge()).contains("1");
    }

    @Test
    @DisplayName("카드가 떠 있는 동안 온 알림은 바로 목록에 보이고 읽은 것으로 친다")
    void postWhileOpenIsRead() {
        // given
        click(icon);

        // when
        view.post(NoticeLevel.WARNING, "저장하지 못했다");

        // then
        assertThat(view.card().rowCount()).isEqualTo(1);
        assertThat(view.blinking()).isFalse();
        assertThat(shown().badge()).isEmpty();
    }

    @Test
    @DisplayName("알림이 없을 때 카드를 열면 '없음' 안내가 보인다")
    void emptyCard() {
        // when
        click(icon);

        // then
        assertThat(view.card().rowCount()).isZero();
        assertThat(view.card().emptyShown()).isTrue();
    }

    @Test
    @DisplayName("짧은 확인 문구는 아이콘 옆에 잠깐 떴다가 사라진다")
    void flashShowsBriefly() {
        // when
        view.flash("복사됨");

        // then
        assertThat(view.toastText()).contains("복사됨");
        JLabel toast = view.toast().orElseThrow();
        assertThat(toast.getParent()).isSameAs(root.getLayeredPane());
        assertThat(toast.getX()).isGreaterThan(icon.getX() + icon.getWidth());

        // when — 시간이 다 되면
        view.hideToast();

        // then
        assertThat(view.toastText()).isEmpty();
        assertThat(toast.getParent()).isNull();
    }
}
