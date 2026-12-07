package tanager.ui.notice;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import tanager.ui.chrome.ChromeIcon;
import tanager.ui.chrome.ClickCard;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Motion;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Spacing;
import tanager.ui.theme.ThemeColors;
import tanager.ui.theme.Themed;

/**
 * 레일 아래쪽 알림 아이콘(#391). 상태줄에 긴 문장을 쓰는 대신 여기에 쌓는다: 평소 흐린 종, 새 알림이 오면 주의 색(warn)으로 몇 번 깜빡인 뒤
 * 주의 색으로 남고 안 읽은 수 배지가 붙는다(애니메이션을 껐으면 깜빡이지 않고 색만). 안 읽은 주의 단계 알림이 있으면 ⚠ 모양. 누르면 카드(사용률 카드와
 * 같은 {@link ClickCard} — 밖을 누르면 닫힌다)에 최근 알림이 보이고, 연 순간 모두 읽은 것으로 쳐 기본 색으로 돌아간다. 짧은 확인 문구는 {@link
 * #flash} 로 아이콘 옆에 잠깐 띄운다. EDT 에서만 만진다.
 */
public final class NoticeView {
    /** 테마 파일의 깜빡임 반 박자 키(ms). */
    static final String BLINK_KEY = "Tanager.motion.blink";
    /** 테마 파일의 확인 문구 시간 키(ms). */
    static final String TOAST_KEY = "Tanager.motion.toast";

    private static final int ICON = 16;
    // 테마에 확인 문구 시간이 없을 때(외부 LaF) — 이슈의 1~2초 가운데
    private static final int TOAST_FALLBACK_MS = 1500;

    /** 시간이 지나면 부르는 일. 실제는 Swing 타이머(EDT), 테스트는 손으로 부른다. */
    interface Timers {
        /** {@code millis} 마다 {@code tick} 을 부른다. 돌려준 것을 부르면 멈춘다. */
        Runnable repeat(int millis, Runnable tick);

        /** {@code millis} 뒤 {@code task} 를 한 번 부른다. 돌려준 것을 부르면 취소한다. */
        Runnable once(int millis, Runnable task);

        Timers SWING = new Timers() {
            @Override
            public Runnable repeat(int millis, Runnable tick) {
                Timer timer = new Timer(millis, e -> tick.run());
                timer.start();
                return timer::stop;
            }

            @Override
            public Runnable once(int millis, Runnable task) {
                Timer timer = new Timer(millis, e -> task.run());
                timer.setRepeats(false);
                timer.start();
                return timer::stop;
            }
        };
    }

    private static final Runnable NOTHING = () -> {};

    private final AbstractButton button;
    private final Supplier<Motion> motion;
    private final InstantSource clock;
    private final Consumer<String> clipboard;
    private final Timers timers;
    private final NoticeCard card;
    private final ClickCard popup;
    // 키보드로 연 카드의 Esc(#391). 마우스로 연 카드는 키를 듣지 않는다 — 터미널(Claude Code)의 Esc 를 먹지 않게
    private final KeyEventDispatcher escape = this::escapePressed;
    private boolean watchingEscape;
    // 카드를 닫은 Esc 의 나머지(입력 글자 · 뗌)도 터미널로 보내지 않는다
    private boolean swallowingEscape;
    private final ToastLabel toast = new ToastLabel();
    private NoticeBoard board = NoticeBoard.empty();
    // 깜빡이는 중이면 프레임들과 지금 프레임. 비면 깜빡이지 않는다
    private List<Boolean> frames = List.of();
    private int frame;
    private Runnable stopBlink = NOTHING;
    private Runnable cancelToast = NOTHING;

    /**
     * @param button 레일의 알림 버튼
     * @param zone 알림 시각을 보일 시간대
     * @param clipboard 글자를 클립보드에 넣는다
     */
    public NoticeView(
            AbstractButton button,
            Supplier<Motion> motion,
            InstantSource clock,
            ZoneId zone,
            Consumer<String> clipboard) {
        this(button, motion, clock, zone, clipboard, Timers.SWING);
    }

    NoticeView(
            AbstractButton button,
            Supplier<Motion> motion,
            InstantSource clock,
            ZoneId zone,
            Consumer<String> clipboard,
            Timers timers) {
        this.button = Objects.requireNonNull(button, "button");
        this.motion = Objects.requireNonNull(motion, "motion");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.clipboard = Objects.requireNonNull(clipboard, "clipboard");
        this.timers = Objects.requireNonNull(timers, "timers");
        this.card = new NoticeCard(this::copy, zone, this::placeCard);
        this.popup = new ClickCard(button, card, this::opened);
        renderIcon();
    }

    /** 사용자 동작의 결과 알림 하나. 경로는 문장에서 찾는다({@link NoticePaths}). */
    public void post(NoticeLevel level, String text) {
        post(new Notice(level, text, Optional.empty(), Notice.Repeat.ALERT));
    }

    /** 사용자 동작의 결과 알림 하나 — 경로를 아는 쪽은 직접 넘긴다(가운데 줄임 · 복사). */
    public void post(NoticeLevel level, String text, Optional<String> path) {
        post(new Notice(level, text, path, Notice.Repeat.ALERT));
    }

    /** 알림 하나. 경로를 주지 않았으면 문장에서 찾는다. 같은 문장이 다시 올 때는 {@link Notice#repeat()} 를 따른다. */
    public void post(Notice notice) {
        Optional<String> path = notice.path().or(() -> NoticePaths.find(notice.text()));
        NoticeBoard next = board.post(notice.level(), notice.text(), path, notice.repeat(), clock.instant());
        if (next == board) {
            return;
        }
        // 새 줄이 안 읽은 채 들어왔을 때만 알린다 — 읽은 자동 반복 알림은 시각만 바뀐다
        boolean fresh = next.entries().getFirst().unread();
        board = next;
        if (popup.shown()) {
            // 보고 있는 중이다 — 목록에 바로 넣고 읽은 것으로 친다
            card.show(board.entries(), clock.instant());
            board = board.read();
            popup.place();
        } else if (fresh) {
            startBlink();
        }
        renderIcon();
    }

    /** 짧은 확인 문구를 아이콘 옆에 {@value #TOAST_KEY} 동안 띄운다. 카드가 떠 있으면 카드 옆이다. */
    public void flash(String text) {
        JRootPane root = SwingUtilities.getRootPane(button);
        if (root == null || !button.isShowing()) {
            return;
        }
        cancelToast.run();
        JLayeredPane layers = root.getLayeredPane();
        toast.setFont(UIManager.getFont("Label.font"));
        toast.setForeground(ThemeColors.get(ColorToken.TEXT));
        toast.setText(text);
        if (toast.getParent() != layers) {
            layers.add(toast, JLayeredPane.POPUP_LAYER);
        }
        Point at = SwingUtilities.convertPoint(button, 0, 0, layers);
        Optional<Rectangle> cardBounds = popup.shown() ? Optional.of(card.getBounds()) : Optional.empty();
        toast.setBounds(Toast.bounds(
                new Rectangle(at, button.getSize()),
                cardBounds,
                toast.getPreferredSize(),
                new Dimension(layers.getWidth(), layers.getHeight())));
        layers.moveToFront(toast);
        toast.validate();
        layers.repaint(toast.getBounds());
        int shown = UIManager.getInt(TOAST_KEY);
        cancelToast = timers.once(shown > 0 ? shown : TOAST_FALLBACK_MS, this::hideToast);
    }

    /**
     * 메뉴 · 명령 팔레트의 "알림 보기" — 닫혀 있으면 아이콘을 누른 것처럼 열고, 열려 있으면 닫는다. 이렇게 연 카드는 Esc 로도 닫힌다(그 Esc 는 터미널로
     * 가지 않는다).
     */
    public void toggle() {
        if (popup.shown()) {
            popup.hide();
            unwatchEscape();
            return;
        }
        popup.show();
        if (popup.shown() && !watchingEscape) {
            watchingEscape = true;
            KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(escape);
        }
    }

    // 키보드로 연 카드가 떠 있는 동안의 키. 가로챘으면 true
    boolean escapePressed(KeyEvent event) {
        if (!watchingEscape) {
            return false;
        }
        boolean esc = event.getKeyCode() == KeyEvent.VK_ESCAPE || event.getKeyChar() == KeyEvent.VK_ESCAPE;
        if (swallowingEscape) {
            if (event.getID() == KeyEvent.KEY_RELEASED && esc) {
                unwatchEscape();
                return true;
            }
            if (event.getID() == KeyEvent.KEY_TYPED && esc) {
                return true;
            }
        }
        if (!popup.shown()) {
            // 카드 밖을 눌러 닫혔다
            if (!swallowingEscape) {
                unwatchEscape();
            }
            return false;
        }
        if (event.getID() == KeyEvent.KEY_PRESSED && esc) {
            popup.hide();
            swallowingEscape = true;
            return true;
        }
        return false;
    }

    private void unwatchEscape() {
        swallowingEscape = false;
        if (watchingEscape) {
            watchingEscape = false;
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(escape);
        }
    }

    /** 창을 닫는다 — 타이머를 멈추고 카드 · 문구를 내린다. */
    public void close() {
        stopBlinking();
        cancelToast.run();
        hideToast();
        popup.hide();
        unwatchEscape();
    }

    // 카드를 여는 순간: 안 읽은 줄을 표시한 채 그리고 모두 읽은 것으로 친다
    private void opened() {
        card.show(board.entries(), clock.instant());
        board = board.read();
        stopBlinking();
        renderIcon();
    }

    private void placeCard() {
        popup.place();
    }

    private void copy(String path) {
        clipboard.accept(path);
        flash(Msg.NOTICES_COPIED.text());
    }

    private void startBlink() {
        stopBlinking();
        int half = UIManager.getInt(BLINK_KEY);
        frames = Blink.frames(motion.get().instant() || half <= 0);
        frame = 0;
        if (!frames.isEmpty()) {
            stopBlink = timers.repeat(half, this::blinkStep);
        }
    }

    private void stopBlinking() {
        stopBlink.run();
        stopBlink = NOTHING;
        frames = List.of();
        frame = 0;
    }

    /** 다음 깜빡임 프레임. 다 돌면 멈춘다. */
    void blinkStep() {
        if (frames.isEmpty()) {
            return;
        }
        frame++;
        if (frame >= frames.size()) {
            stopBlinking();
        }
        renderIcon();
    }

    private void renderIcon() {
        NoticeLook look = board.look();
        boolean lit = frames.isEmpty() ? look.alert() : frames.get(frame);
        Optional<ColorToken> tint = lit && look.alert() ? Optional.of(ColorToken.WARN) : Optional.empty();
        ChromeIcon.Shape shape = switch (look.glyph()) {
            case BELL -> ChromeIcon.Shape.BELL;
            case WARNING -> ChromeIcon.Shape.WARNING;
        };
        button.setIcon(new NoticeIcon(shape, ICON, tint, look.badge()));
        String name = board.unread() == 0 ? Msg.NOTICES_TITLE.text() : Msg.NOTICES_UNREAD.text(board.unread());
        button.getAccessibleContext().setAccessibleName(name);
        // 카드가 떠 있는 동안 툴팁은 쉰다(ClickCard 가 닫을 때 되돌린다)
        if (!popup.shown()) {
            button.setToolTipText(name);
        }
    }

    /** 확인 문구를 내린다. */
    void hideToast() {
        cancelToast = NOTHING;
        if (toast.getParent() instanceof JLayeredPane layers) {
            Rectangle covered = toast.getBounds();
            layers.remove(toast);
            layers.repaint(covered);
        }
    }

    /** 아이콘 옆 확인 문구: header 바탕 · border 테두리 · text 글자. 바탕은 그릴 때, 글자색은 띄울 때 토큰에서 읽는다(테마를 바꿔도 남지 않게). */
    private static final class ToastLabel extends JLabel {
        ToastLabel() {
            setOpaque(false);
            setBorder(BorderFactory.createCompoundBorder(
                    Themed.line(1, 1, 1, 1, ColorToken.BORDER),
                    BorderFactory.createEmptyBorder(
                            Spacing.ROW_Y.px(), Spacing.ROW_X.px(), Spacing.ROW_Y.px(), Spacing.ROW_X.px())));
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(ThemeColors.get(ColorToken.HEADER));
            g.fillRect(0, 0, getWidth(), getHeight());
            super.paintComponent(g);
        }
    }

    // ---- 테스트 ----

    NoticeCard card() {
        return card;
    }

    boolean cardShown() {
        return popup.shown();
    }

    boolean blinking() {
        return !frames.isEmpty();
    }

    Optional<JLabel> toast() {
        return toast.getParent() == null ? Optional.empty() : Optional.of(toast);
    }

    Optional<String> toastText() {
        return toast().map(JLabel::getText);
    }
}
