package tanager.ui.terminal;

import com.jediterm.core.Color;
import com.jediterm.terminal.Terminal;
import com.jediterm.terminal.ui.TerminalPanel;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import javax.swing.SwingUtilities;
import tanager.application.port.out.TerminalConfig;
import tanager.ui.font.FontChoice;
import tanager.ui.font.TerminalFontSet;
import tanager.ui.font.TerminalFonts;
import tanager.ui.theme.JediTermColors;
import tanager.ui.theme.SoftTheme;

/** 터미널 그리기 테스트 도구: 번들 글꼴 위젯에 글자를 쓰고 화면 배율을 준 이미지에 그린다. 셸은 없다. */
final class TerminalCanvas implements AutoCloseable {
    static final int COLUMNS = 24;
    static final int ROWS = 8;
    // TerminalPanel.getInsetX() 의 기본값(3.76)
    static final int INSET_X = 4;
    static final JediTermColors COLORS = JediTermColors.of(SoftTheme.DARK);

    final TanagerTermWidget widget;
    final TerminalSettings settings;
    final Dimension cell;
    private final double scale;

    private TerminalCanvas(TanagerTermWidget widget, TerminalSettings settings, Dimension cell, double scale) {
        this.widget = widget;
        this.settings = settings;
        this.cell = cell;
        this.scale = scale;
    }

    static TerminalCanvas open(int fontSize, double lineHeight, double scale) throws Exception {
        TerminalSettings settings = settings(fontSize, lineHeight);
        return onEdt(() -> {
            TanagerTermWidget widget = new TanagerTermWidget(settings);
            TerminalPanel panel = widget.getTerminalPanel();
            Dimension cell = settings.cellArea(panel, 1, 1);
            panel.setSize(INSET_X + COLUMNS * cell.width, ROWS * cell.height);
            panel.setCursorVisible(false);
            return new TerminalCanvas(widget, settings, cell, scale);
        });
    }

    static TerminalSettings settings(int fontSize, double lineHeight) {
        TerminalFontSet bundled = TerminalFonts.registerBundled().value().orElseThrow();
        TerminalSettings settings = new TerminalSettings(bundled, COLORS);
        settings.apply(
                new TerminalConfig("D2Coding", fontSize, lineHeight, 100),
                name -> new FontChoice(bundled, Optional.empty()));
        return settings;
    }

    /** 줄마다 1열에서 시작해 쓴다. 커서는 마지막 글자 뒤에 남는다. */
    void write(String... lines) {
        Terminal terminal = widget.getTerminal();
        for (int row = 0; row < lines.length; row++) {
            terminal.cursorPosition(1, row + 1);
            terminal.writeCharacters(lines[row]);
        }
    }

    BufferedImage paint() throws Exception {
        return onEdt(() -> paint(widget.getTerminalPanel(), scale));
    }

    static BufferedImage paint(TerminalPanel panel, double scale) {
        BufferedImage image = new BufferedImage(
                (int) Math.ceil(panel.getWidth() * scale),
                (int) Math.ceil(panel.getHeight() * scale),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.scale(scale, scale);
        panel.paintComponent(g);
        g.dispose();
        return image;
    }

    /** {@code columns} × {@code rows} 칸이 차지하는 이미지 픽셀. */
    Rectangle pixels(int column, int row, int columns, int rows) {
        int left = device(INSET_X + column * cell.width);
        int top = device(row * cell.height);
        return new Rectangle(
                left,
                top,
                device(INSET_X + (column + columns) * cell.width) - left,
                device((row + rows) * cell.height) - top);
    }

    // 픽셀 중심이 안쪽이면 그 칸의 픽셀이다
    private int device(int user) {
        return (int) Math.ceil(user * scale - 0.5);
    }

    static int background() {
        return rgb(COLORS.background().toColor());
    }

    static int selectionForeground() {
        return rgb(COLORS.selection().getForeground().toColor());
    }

    static int selectionBackground() {
        return rgb(COLORS.selection().getBackground().toColor());
    }

    static int foreground() {
        return rgb(COLORS.foreground().toColor());
    }

    static int rgb(Color color) {
        return 0xFF000000 | color.getRed() << 16 | color.getGreen() << 8 | color.getBlue();
    }

    static <T> T onEdt(Callable<T> task) throws Exception {
        FutureTask<T> future = new FutureTask<>(task);
        SwingUtilities.invokeAndWait(future);
        return future.get();
    }

    @Override
    public void close() throws Exception {
        onEdt(() -> {
            widget.close();
            return null;
        });
    }
}
