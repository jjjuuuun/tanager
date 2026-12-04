package tanager.ui.terminal;

import com.jediterm.terminal.TerminalCopyPasteHandler;
import com.jediterm.terminal.TerminalDisplay;
import com.jediterm.terminal.TerminalStarter;
import com.jediterm.terminal.TextStyle;
import com.jediterm.terminal.TtyBasedArrayDataStream;
import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.model.JediTerminal;
import com.jediterm.terminal.model.SelectionUtil;
import com.jediterm.terminal.model.StyleState;
import com.jediterm.terminal.model.TerminalSelection;
import com.jediterm.terminal.model.TerminalTextBuffer;
import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.TerminalAction;
import com.jediterm.terminal.ui.TerminalPanel;
import com.jediterm.terminal.ui.settings.SettingsProvider;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.HeadlessException;
import java.awt.Shape;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.StringSelection;
import java.awt.event.InputMethodEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.text.AttributedString;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.swing.JScrollBar;
import tanager.application.port.out.TerminalSize;
import tanager.ui.measure.PaneMeter;

/**
 * 세션 하나를 보여 주는 JediTerm 위젯. 세션마다 새로 만든다 — {@code start()} 를 다시 부르면 키 리스너가 두 번 붙고
 * {@code close()} 는 executor 를 끝내 다시 쓸 수 없다(ADR-0011).
 *
 * <p>설정({@link TerminalSettings})이 바뀌면 다시 만들지 않고 따라간다(#185): 색은 다시 그리고, 글꼴은 칸 크기를 다시 재 달라졌으면 셸에
 * resize 를 한 번 보내고, 스크롤백은 넘치는 오래된 줄을 버린다. {@link #close()} 하면 설정에서 떨어진다.
 *
 * <p>안쪽 프로그램이 키 전달 방식(kitty 키보드 프로토콜 등)을 켜면 그 방식으로 키를 보낸다({@link KeyProtocolTracker} ·
 * {@link ExtendedKeys}, #329). 상태는 위젯마다 따로라 세션을 다시 띄우면 꺼진 채 시작한다.
 *
 * <p>선택하면 복사(#388)가 켜져 있으면 마우스로 고르기를 끝낼 때 — 끌기는 버튼을 놓을 때, 단어 · 줄은 더블 · 세 번 클릭으로 고른 때 — 한 번
 * 시스템 클립보드에 넣는다. 프로그램이 마우스를 쓰는 중이면 JediTerm 처럼 Shift 를 누른 끌기 · 클릭만 고르기다.
 *
 * <p>측정 모드(#222)이면 키({@code KEY_TYPED}) · 버퍼 변경 · 그림 끝을 {@link PaneMeter} 에 알린다. 꺼져 있으면 버퍼 고리를 달지 않는다.
 */
public final class TanagerTermWidget extends JediTermWidget {
    private final TerminalSettings settings;
    private final TerminalSettings.Listener listener = this::settingsChanged;

    public TanagerTermWidget(TerminalSettings settings) {
        this(settings, PaneMeter.OFF);
    }

    /** @param meter 이 창의 입력 반응 측정(#222). 측정 모드가 아니면 {@link PaneMeter#OFF} */
    public TanagerTermWidget(TerminalSettings settings, PaneMeter meter) {
        this(settings, meter, Toolkit.getDefaultToolkit()::getSystemClipboard);
    }

    /** @param clipboard 선택하면 복사(#388)가 넣을 클립보드. 화면 없는 테스트는 시스템 클립보드 대신 다른 것을 준다 */
    TanagerTermWidget(TerminalSettings settings, PaneMeter meter, Supplier<Clipboard> clipboard) {
        super(settings);
        this.settings = settings;
        // JediTerm 버퍼의 상한은 설정 최댓값이다 — 줄이 늘 때마다 지금 스크롤백으로 자른다
        getTerminalTextBuffer().addModelListener(this::trimHistory);
        settings.addListener(listener);
        if (Objects.requireNonNull(meter, "meter") != PaneMeter.OFF) {
            getTerminalTextBuffer().addModelListener(meter::output);
            ((BundledBoldPanel) getTerminalPanel()).meter = meter;
        }
        ((BundledBoldPanel) getTerminalPanel()).clipboard = Objects.requireNonNull(clipboard, "clipboard");
    }

    @Override
    public void close() {
        settings.removeListener(listener);
        super.close();
    }

    private void settingsChanged(TerminalSettings.Change change) {
        switch (change) {
            case COLORS -> {}
            case FONT -> ((BundledBoldPanel) getTerminalPanel()).refit();
            case SCROLLBACK -> trimHistory();
        }
        getTerminalPanel().repaint();
        repaint();
    }

    // 버퍼 잠금은 재진입 가능하다 — 에뮬레이터가 잠근 채 알려도, EDT 에서 불러도 같다
    private void trimHistory() {
        TerminalTextBuffer buffer = getTerminalTextBuffer();
        int limit = settings.scrollback();
        if (buffer.getHistoryLinesCount() <= limit) {
            return;
        }
        buffer.modify(() -> {
            while (buffer.getHistoryLinesCount() > limit) {
                buffer.getHistoryLinesStorage().removeFromTop();
            }
        });
    }

    // 상위 생성자 안에서 불린다(mySettingsProvider 는 이미 있다) — 읽히지 않는 ANSI 조합을 보정하는 스타일 상태(#113)
    @Override
    protected StyleState createDefaultStyle() {
        return ((TerminalSettings) mySettingsProvider).styleState();
    }

    // 상위 생성자 안에서 불린다(이 클래스의 필드는 아직 없다) — 글꼴은 넘어온 설정에서 꺼낸다
    @Override
    protected TerminalPanel createTerminalPanel(
            SettingsProvider settingsProvider, StyleState styleState, TerminalTextBuffer terminalTextBuffer) {
        return new BundledBoldPanel((TerminalSettings) settingsProvider, terminalTextBuffer, styleState);
    }

    // 상위 생성자 안에서 불린다. 화면은 createTerminalPanel 이 만든 패널이다
    @Override
    protected JediTerminal createTerminal(TerminalDisplay display, TerminalTextBuffer buffer, StyleState style) {
        return new KeyProtocolTerminal((BundledBoldPanel) display, buffer, style);
    }

    @Override
    protected TerminalStarter createTerminalStarter(JediTerminal terminal, TtyConnector connector) {
        KeyProtocolTracker tracker = ((KeyProtocolTerminal) terminal).tracker;
        return new TerminalStarter(
                terminal,
                connector,
                new TrackedDataStream(connector, getTypeAheadManager()::onTerminalStateChanged, tracker),
                getTypeAheadManager(),
                getExecutorServiceManager());
    }

    /** 에뮬레이터가 한 글자씩 읽는 순간 키 전달 방식을 따라가게 한다. 묶어 읽는 일반 글자에는 시퀀스가 없다. */
    private static final class TrackedDataStream extends TtyBasedArrayDataStream {
        private final KeyProtocolTracker tracker;

        TrackedDataStream(TtyConnector connector, Runnable beforeWait, KeyProtocolTracker tracker) {
            super(connector, beforeWait);
            this.tracker = tracker;
        }

        @Override
        public char getChar() throws IOException {
            char c = super.getChar();
            tracker.accept(c);
            return c;
        }
    }

    /**
     * 켜진 방식의 바이트를 먼저 쓰는 터미널. JediTerm 의 키 처리기는 단축키(복사 · 붙여넣기)를 먼저 보고 나서 이 표를 묻는다 — 여기서 답하면 그 뒤의
     * 글자 이벤트도 JediTerm 이 삼킨다.
     */
    private static final class KeyProtocolTerminal extends JediTerminal {
        private final BundledBoldPanel panel;
        private final KeyProtocolTracker tracker = new KeyProtocolTracker(this::deviceStatusReport);

        KeyProtocolTerminal(BundledBoldPanel panel, TerminalTextBuffer buffer, StyleState style) {
            super(panel, buffer, style);
            this.panel = panel;
            panel.keys = tracker;
        }

        @Override
        public byte[] getCodeForKey(int key, int modifiersEx) {
            return panel.pressed
                    .filter(press -> press.getKeyCode() == key)
                    .flatMap(press -> ExtendedKeys.encode(tracker.protocol(), press))
                    .orElseGet(() -> super.getCodeForKey(key, modifiersEx));
        }
    }

    /** 지금 컴포넌트 크기에 들어가는 열 · 행. 아직 배치되지 않아 크기가 없으면 비어 있다. */
    public Optional<TerminalSize> currentSize() {
        return Optional.ofNullable(getTerminalPanel().getTerminalSizeFromComponent())
                .map(size -> TerminalSizes.of(size.getColumns(), size.getRows()));
    }

    /**
     * 붙여넣기에서 클립보드에 글자가 없고 파일 목록이 있으면 넣을 글자(#384). 창이 셸을 띄울 때 그 셸 형식으로 바꾸는 함수를 단다. EDT 에서 부른다.
     */
    public void pasteFilesAs(Function<List<Path>, Optional<String>> format) {
        ((BundledBoldPanel) getTerminalPanel()).paste.filesAs(format);
    }

    /**
     * {@code text} 를 붙여넣기로 셸에 보낸다(#384 — 끌어 놓은 경로). JediTerm 의 붙여넣기 동작이 클립보드 대신 이 글자를 한 번 받아 보낸다 —
     * 안쪽 프로그램이 켠 bracketed paste · 키 입력과의 순서 · 맨 아래로 스크롤이 붙여넣기와 같다. Enter 는 붙이지 않는다. EDT 에서 부른다.
     */
    public void paste(String text) {
        FilePasteHandler handler = ((BundledBoldPanel) getTerminalPanel()).paste;
        handler.pasteOnce(Objects.requireNonNull(text, "text"));
        try {
            String name = settings.getPasteActionPresentation().getName();
            KeyEvent none = new KeyEvent(
                    getTerminalPanel(),
                    KeyEvent.KEY_PRESSED,
                    System.currentTimeMillis(),
                    0,
                    KeyEvent.VK_UNDEFINED,
                    KeyEvent.CHAR_UNDEFINED);
            for (TerminalAction action : getTerminalPanel().getActions()) {
                if (action.getName().equals(name)) {
                    action.actionPerformed(none);
                    return;
                }
            }
        } finally {
            // 동작을 못 찾았거나 셸이 없어 읽지 않았으면 다음 붙여넣기로 새지 않게
            handler.clearOnce();
        }
    }

    /** JediTerm 의 찾기 결과 표시용 스크롤바 대신 테마(FlatLaf)가 그리는 기본 스크롤바. */
    @Override
    protected JScrollBar createScrollBar() {
        return new JScrollBar();
    }

    /**
     * 굵은 글자를 합성 굵게({@code deriveFont(BOLD)}) 대신 설정의 굵은 글꼴(번들 Bold)로 그린다. 글꼴이 바뀌면 그때 다시 고른다. 상자
     * 그림 · 블록 문자는 글꼴 대신 칸에 맞춰 그리고({@link CellGraphics}, #321), IME 조합 글자는 확정 뒤와 같은 자리에 그린다
     * ({@link ImeComposition}, #320). 테스트가 글꼴 선택을 보려고 패키지 전용.
     */
    static final class BundledBoldPanel extends TerminalPanel {
        private static final System.Logger LOG = System.getLogger(BundledBoldPanel.class.getName());
        private final TerminalSettings settings;
        private Font bold;
        private Font boldItalic;
        // EDT 전용. 위젯 생성자가 상위 생성자 뒤에 넣는다
        private PaneMeter meter = PaneMeter.OFF;
        // 조합 중인 글자(EDT 전용)와, JediTerm 도 조합 중으로 알고 있는지
        private ImeComposition composition = ImeComposition.NONE;
        private boolean jediTermComposing;
        private int spaceBelow;
        // 커서 칸(0부터)과 줄(1부터) — JediTerm 의 커서는 private 이라 따로 기억한다
        private volatile int cursorColumn;
        private volatile int cursorLine;
        // 지금 처리 중인 누름(EDT 전용). JediTerm 은 getCodeForKey 에 글자 · 숫자패드 여부를 넘기지 않는다
        private Optional<KeyEvent> pressed = Optional.empty();
        private KeyProtocolTracker keys;
        // 선택하면 복사(EDT 전용). 클립보드는 위젯 생성자가 상위 생성자 뒤에 넣는다
        private Supplier<Clipboard> clipboard;
        private boolean dragSelecting;
        // 상위 생성자 안(createCopyPasteHandler)에서 넣는다 — 초기값을 두면 상위 생성자 뒤에 덮인다
        private FilePasteHandler paste;

        BundledBoldPanel(TerminalSettings settings, TerminalTextBuffer buffer, StyleState styleState) {
            super(settings, buffer, styleState);
            this.settings = settings;
            pickBold();
        }

        // 상위 생성자 안에서 불린다 — 글자가 없을 때 탐색기에서 복사한 파일을 경로로 붙여넣는다(#384)
        @Override
        protected TerminalCopyPasteHandler createCopyPasteHandler() {
            // 클립보드 필드는 상위 생성자 뒤에 들어온다 — 붙여넣을 때 읽는다(선택하면 복사와 같은 클립보드)
            paste = new FilePasteHandler(() -> clipboard.get());
            return paste;
        }

        /** 바뀐 글꼴 · 줄 높이로 칸 크기를 다시 잰다. 열 · 행이 달라졌으면 JediTerm 이 셸에 resize 를 한 번 보낸다. */
        void refit() {
            pickBold();
            reinitFontAndResize();
        }

        private void pickBold() {
            bold = settings.fonts().bold();
            boldItalic = bold.deriveFont(bold.getStyle() | Font.ITALIC);
        }

        @Override
        public void processKeyEvent(KeyEvent e) {
            // 셸로 보내기 전에 잰다 — 보내는 데 걸린 시간도 반응 시간이다
            if (e.getID() == KeyEvent.KEY_TYPED) {
                meter.keyTyped();
            }
            if (e.getID() != KeyEvent.KEY_PRESSED) {
                super.processKeyEvent(e);
                return;
            }
            // JediTerm 은 글자가 ' ' 인 Ctrl+누름을 표를 묻기 전에 NUL 로 보낸다
            if (e.getKeyChar() == ' ' && ExtendedKeys.encode(keys.protocol(), e).isPresent()) {
                e.setKeyChar(KeyEvent.CHAR_UNDEFINED);
            }
            pressed = Optional.of(e);
            try {
                super.processKeyEvent(e);
            } finally {
                pressed = Optional.empty();
            }
        }

        // 선택하면 복사(#388). JediTerm 의 리스너가 선택을 끝낸 뒤에 본다 — 끌기는 놓을 때, 단어 · 줄은 그 클릭 뒤 한 번
        @Override
        protected void processMouseEvent(MouseEvent e) {
            super.processMouseEvent(e);
            switch (e.getID()) {
                case MouseEvent.MOUSE_PRESSED -> dragSelecting = false;
                case MouseEvent.MOUSE_RELEASED -> {
                    if (dragSelecting) {
                        dragSelecting = false;
                        copyOnSelect();
                    }
                }
                case MouseEvent.MOUSE_CLICKED -> {
                    // JediTerm 은 두 번(단어) · 세 번(줄)째 클릭에서만 고른다 — 네 번째부터는 지난 선택이 그대로라 다시 넣지 않는다
                    int count = e.getClickCount();
                    if (e.getButton() == MouseEvent.BUTTON1 && (count == 2 || count == 3) && isLocalMouseAction(e)) {
                        copyOnSelect();
                    }
                }
                default -> {}
            }
        }

        // 프로그램이 마우스를 쓰는 중의 그냥 끌기는 프로그램 몫이다 — JediTerm 이 고르는 끌기만 센다
        @Override
        protected void processMouseMotionEvent(MouseEvent e) {
            super.processMouseMotionEvent(e);
            if (e.getID() == MouseEvent.MOUSE_DRAGGED && isLocalMouseAction(e)) {
                dragSelecting = true;
            }
        }

        // JediTerm 의 복사(Ctrl+Shift+C)와 같은 글자를 시스템 클립보드에 넣는다
        private void copyOnSelect() {
            TerminalSelection selection = getSelection();
            if (!settings.copyOnMouseSelect() || selection == null || selection.getEnd() == null) {
                return;
            }
            TerminalTextBuffer buffer = getTerminalTextBuffer();
            // JediTerm 의 복사는 private myTermSize.getColumns() 를 쓴다. 버퍼 폭은 같은 크기로 resize 된 값이라 같고(크기를 바꾸는 사이
            // 에뮬레이터 스레드가 버퍼를 바꾸기 전 잠깐만 다르다), 폭은 선택 끝 칸을 자르는 데만 쓴다
            var points = selection.pointsForRun(buffer.getWidth());
            String text = SelectionUtil.getSelectionText(points.getFirst(), points.getSecond(), buffer);
            if (text.isEmpty()) {
                return;
            }
            try {
                clipboard.get().setContents(new StringSelection(text), null);
            } catch (IllegalStateException | HeadlessException e) {
                // Windows 는 다른 프로그램이 클립보드를 잡고 있으면 거절한다 — 선택은 남으니 키로 다시 복사할 수 있다
                LOG.log(System.Logger.Level.WARNING, "선택한 글자를 클립보드에 넣지 못했다", e);
            }
        }

        @Override
        protected void processInputMethodEvent(InputMethodEvent e) {
            super.processInputMethodEvent(e);
            composition = ImeComposition.of(e);
            // 확정이 섞인 이벤트는 JediTerm 이 조합 중으로 보지 않는다
            jediTermComposing = e.getCommittedCharacterCount() == 0 && !composition.isEmpty();
            // JediTerm 은 조합이 바뀌어도 다시 그리지 않는다(커서가 깜빡일 때에야 보인다)
            repaint();
        }

        // 에뮬레이터 스레드가 부른다
        @Override
        public void setCursor(int x, int y) {
            super.setCursor(x, y);
            cursorColumn = x;
            cursorLine = y;
        }

        @Override
        protected void initFont() {
            super.initFont();
            // JediTerm 이 줄 간격을 위아래로 나누는 식과 같다(establishFontMetrics)
            Graphics2D g = createBufferedImage(1, 1).createGraphics();
            int textHeight = g.getFontMetrics(settings.getTerminalFont()).getHeight();
            g.dispose();
            spaceBelow = Math.max(0, (myCharSize.height - textHeight) / 2);
        }

        @Override
        public void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g;
            paintWithoutComposition(new CellGraphics(g2, myCharSize));
            paintComposition(g2);
            meter.painted();
        }

        // JediTerm 은 조합 글자를 커서 다음 칸 · 칸 아래에서 3px 위 기준선에 그리고 윗줄 아래 3px 을 지운다(private 이라 바꿀 수 없다).
        // 그리는 동안만 조합이 없는 것으로 하고 되돌린다 — 조합 중에 키를 셸로 보내지 않는 판단은 그대로 JediTerm 이 한다
        private void paintWithoutComposition(Graphics2D g) {
            if (!jediTermComposing) {
                super.paintComponent(g);
                return;
            }
            super.processInputMethodEvent(composing(""));
            try {
                super.paintComponent(g);
            } finally {
                super.processInputMethodEvent(composing(composition.text()));
            }
        }

        private InputMethodEvent composing(String text) {
            return new InputMethodEvent(
                    this,
                    InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
                    new AttributedString(text).getIterator(),
                    0,
                    null,
                    null);
        }

        private void paintComposition(Graphics2D g) {
            int row = cursorLine - 1 - myClientScrollOrigin;
            if (composition.isEmpty() || row < 0 || row >= getHeight() / myCharSize.height) {
                return;
            }
            // 줄 끝에서도 다 보이게 왼쪽으로 당긴다
            int columns = composition.columns();
            int lastStart = (getWidth() - getInsetX()) / myCharSize.width - columns;
            int left = getInsetX() + Math.max(0, Math.min(cursorColumn, lastStart)) * myCharSize.width;
            int top = row * myCharSize.height;
            g.setColor(getBackground());
            g.fillRect(left, top, columns * myCharSize.width, myCharSize.height);
            g.setColor(getForeground());
            g.setFont(settings.getTerminalFont());
            // 125% 같은 배율에서 글자 가장자리가 옆 칸으로 번지지 않게(확정 글자는 옆 칸 배경이 덮는다)
            Shape clip = g.getClip();
            g.clipRect(left, top, columns * myCharSize.width, myCharSize.height);
            composition.paint(g, left, top, myCharSize, spaceBelow);
            g.setClip(clip);
        }

        @Override
        protected Font getFontToDisplay(char[] text, int start, int end, TextStyle style) {
            // 상위 구현이 고른 굵기 · 기울임(선 문자 굵게 예외 포함)을 따르고 굵은 글꼴만 바꾼다
            Font chosen = super.getFontToDisplay(text, start, end, style);
            if (!chosen.isBold()) {
                return chosen;
            }
            return chosen.isItalic() ? boldItalic : bold;
        }
    }
}
