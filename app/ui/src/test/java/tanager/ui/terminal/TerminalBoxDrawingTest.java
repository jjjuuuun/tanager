package tanager.ui.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.TerminalPanel;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 블록 요소(U+2580–259F)와 상자 그림(U+2500–257F) 문자는 글꼴 대신 칸에 맞춰 그려 줄 · 칸 사이가 이어진다(#321). */
class TerminalBoxDrawingTest {
    private enum Side {
        LEFT,
        UP,
        RIGHT,
        DOWN
    }

    private static Set<Integer> colors(BufferedImage image, Rectangle area) {
        Set<Integer> found = new TreeSet<>();
        for (int y = area.y; y < area.y + area.height; y++) {
            for (int x = area.x; x < area.x + area.width; x++) {
                found.add(image.getRGB(x, y));
            }
        }
        return found;
    }

    // 그 변에 닿은 픽셀 한 줄: 배경이 아니면 '#'
    private static String edge(BufferedImage image, Rectangle cell, Side side) {
        StringBuilder line = new StringBuilder();
        boolean horizontal = side == Side.LEFT || side == Side.RIGHT;
        int length = horizontal ? cell.height : cell.width;
        for (int i = 0; i < length; i++) {
            int x = switch (side) {
                case LEFT -> cell.x;
                case RIGHT -> cell.x + cell.width - 1;
                case UP, DOWN -> cell.x + i;
            };
            int y = switch (side) {
                case UP -> cell.y;
                case DOWN -> cell.y + cell.height - 1;
                case LEFT, RIGHT -> cell.y + i;
            };
            line.append(image.getRGB(x, y) == TerminalCanvas.background() ? '.' : '#');
        }
        return line.toString();
    }

    /** 문자 이름(유니코드)에서 네 변의 선 굵기를 읽는다 — 그리기 표와 따로 만든 기대값. */
    private static Map<Side, String> armsFromName(int codePoint) {
        String name = Character.getName(codePoint)
                .replace("BOX DRAWINGS ", "")
                .replace(" AND", "")
                .replace("ARC ", "")
                .replace("SINGLE", "LIGHT")
                .replace("HORIZONTAL", "LEFT RIGHT")
                .replace("VERTICAL", "UP DOWN");
        Set<String> weights = Set.of("LIGHT", "HEAVY", "DOUBLE");
        List<String> tokens = List.of(name.split(" "));
        // "UP HEAVY RIGHT DOWN LIGHT" 처럼 굵기가 방향 뒤에 오면 뒤집어 읽는다
        if (!weights.contains(tokens.getFirst())) {
            tokens = tokens.reversed();
        }
        Map<Side, String> arms = new EnumMap<>(Side.class);
        String weight = "";
        for (String token : tokens) {
            if (weights.contains(token)) {
                weight = token;
            } else {
                arms.put(Side.valueOf(token), weight);
            }
        }
        return arms;
    }

    @ParameterizedTest
    @CsvSource({
        "14, 1.2, 1.0",
        "14, 1.2, 1.25",
        "14, 1.2, 1.5",
        "14, 1.2, 1.75",
        "14, 1.0, 1.0",
        "14, 2.0, 1.0",
        "8, 1.2, 1.0",
        "11, 1.5, 1.25",
        "17, 1.1, 1.0",
        "32, 1.3, 2.0"
    })
    @DisplayName("█ 을 쌓으면 글꼴 크기 · 줄 간격 · 화면 배율과 상관없이 틈 없이 채워지고 옆 칸은 건드리지 않는다")
    void fullBlocksTile(int size, double lineHeight, double scale) throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(size, lineHeight, scale)) {
            // given
            canvas.write("████ ", "████ ", "████ ");

            // when
            BufferedImage image = canvas.paint();

            // then
            assertThat(colors(image, canvas.pixels(0, 0, 4, 3))).containsExactly(TerminalCanvas.foreground());
            assertThat(colors(image, canvas.pixels(4, 0, 1, 3))).containsExactly(TerminalCanvas.background());
            assertThat(colors(image, canvas.pixels(0, 3, 4, 1))).containsExactly(TerminalCanvas.background());
        }
    }

    @ParameterizedTest
    @CsvSource({"▀, ▄", "▌, ▐", "▘, ▟", "▝, ▙", "▖, ▜", "▗, ▛", "▚, ▞", "▔, ▇", "▉, ▕"})
    @DisplayName("서로 나머지인 블록 두 개는 칸을 겹침 없이 나눠 채운다")
    void complementaryBlocksPartitionTheCell(String first, String second) throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, 1.0)) {
            // given
            canvas.write(first, second);

            // when
            BufferedImage image = canvas.paint();

            // then
            Rectangle a = canvas.pixels(0, 0, 1, 1);
            Rectangle b = canvas.pixels(0, 1, 1, 1);
            for (int y = 0; y < a.height; y++) {
                for (int x = 0; x < a.width; x++) {
                    boolean inFirst = image.getRGB(a.x + x, a.y + y) == TerminalCanvas.foreground();
                    boolean inSecond = image.getRGB(b.x + x, b.y + y) == TerminalCanvas.foreground();
                    assertThat(inFirst).as("%d,%d", x, y).isNotEqualTo(inSecond);
                }
            }
        }
    }

    @Test
    @DisplayName("░ ▒ ▓ 은 이음새 없는 한 색이고 차례로 진해진다")
    void shadesAreFlatAndOrdered() throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, 1.0)) {
            // given
            canvas.write("░░▒▒▓▓██", "░░▒▒▓▓██");

            // when
            BufferedImage image = canvas.paint();

            // then
            List<Integer> greens = new ArrayList<>();
            for (int column = 0; column < 8; column += 2) {
                Set<Integer> shade = colors(image, canvas.pixels(column, 0, 2, 2));
                assertThat(shade).hasSize(1);
                greens.add(shade.iterator().next() >> 8 & 0xFF);
            }
            assertThat(greens).isSorted().doesNotHaveDuplicates();
        }
    }

    @ParameterizedTest
    @CsvSource({"14, 1.2, 1.0", "14, 1.2, 1.5", "9, 1.0, 1.0", "20, 1.5, 1.25"})
    @DisplayName("상자 그림 문자는 이름이 말하는 변까지 그 굵기로 닿고 나머지 변은 비어 있다 — 어느 이웃과도 이어진다")
    void boxArmsReachTheirEdges(int size, double lineHeight, double scale) throws Exception {
        Map<String, String> rowLines = Map.of("LIGHT", "─", "HEAVY", "━", "DOUBLE", "═");
        Map<String, String> columnLines = Map.of("LIGHT", "│", "HEAVY", "┃", "DOUBLE", "║");
        try (TerminalCanvas canvas = TerminalCanvas.open(size, lineHeight, scale)) {
            for (int codePoint = 0x2500; codePoint <= 0x257F; codePoint++) {
                String name = Character.getName(codePoint);
                if (name.contains("DASH") || name.contains("DIAGONAL")) {
                    continue;
                }
                // given
                Map<Side, String> arms = armsFromName(codePoint);
                String shown = Character.toString(codePoint);
                canvas.write(shown);

                // when
                BufferedImage image = canvas.paint();

                // then
                for (Side side : Side.values()) {
                    String actual = edge(image, canvas.pixels(0, 0, 1, 1), side);
                    String expected = ".".repeat(actual.length());
                    if (arms.containsKey(side)) {
                        boolean horizontal = side == Side.LEFT || side == Side.RIGHT;
                        canvas.write((horizontal ? rowLines : columnLines).get(arms.get(side)));
                        expected = edge(canvas.paint(), canvas.pixels(0, 0, 1, 1), side);
                    }
                    assertThat(actual).as("%s %s %s", shown, name, side).isEqualTo(expected);
                }
            }
        }
    }

    @Test
    @DisplayName("─ · ━ · ═ 의 굵기는 서로 다르고 │ 를 쌓으면 줄 사이가 이어진다")
    void lineWeightsDifferAndColumnsJoin() throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, 1.0)) {
            // given
            canvas.write("│", "│", "─", "━", "═");

            // when
            BufferedImage image = canvas.paint();

            // then
            String column = edge(image, canvas.pixels(0, 0, 1, 1), Side.UP);
            assertThat(column).matches("\\.+#+\\.+");
            Rectangle two = canvas.pixels(0, 0, 1, 2);
            for (int y = two.y; y < two.y + two.height; y++) {
                assertThat(edge(image, new Rectangle(two.x, y, two.width, 1), Side.UP))
                        .isEqualTo(column);
            }
            assertThat(edge(image, canvas.pixels(0, 2, 1, 1), Side.LEFT)).matches("\\.+#\\.+");
            assertThat(edge(image, canvas.pixels(0, 3, 1, 1), Side.LEFT)).matches("\\.+##\\.+");
            assertThat(edge(image, canvas.pixels(0, 4, 1, 1), Side.LEFT)).matches("\\.+#\\.#\\.+");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"┄", "┅", "┆", "┇", "┈", "┉", "┊", "┋", "╌", "╍", "╎", "╏", "╱", "╲", "╳"})
    @DisplayName("점선 · 대각선 문자는 칸 안에만 그려지고 칸을 다 채우지 않는다")
    void dashesAndDiagonalsStayInsideTheCell(String shown) throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, 1.0)) {
            // given
            canvas.write("   ", " " + shown + " ", "   ");

            // when
            BufferedImage image = canvas.paint();

            // then
            int background = TerminalCanvas.background();
            assertThat(colors(image, canvas.pixels(1, 1, 1, 1)))
                    .contains(background)
                    .hasSizeGreaterThan(1);
            assertThat(colors(image, canvas.pixels(0, 0, 3, 1))).containsExactly(background);
            assertThat(colors(image, canvas.pixels(0, 2, 3, 1))).containsExactly(background);
            assertThat(colors(image, canvas.pixels(0, 1, 1, 1))).containsExactly(background);
            assertThat(colors(image, canvas.pixels(2, 1, 1, 1))).containsExactly(background);
        }
    }

    @Test
    @DisplayName("블록 · 상자 그림 문자는 한 칸을 차지한다(East Asian Ambiguous = 1칸)")
    void blocksTakeOneColumn() throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, 1.0)) {
            for (int codePoint = 0x2500; codePoint <= 0x259F; codePoint++) {
                // when
                canvas.write(Character.toString(codePoint));

                // then
                assertThat(canvas.widget.getTerminal().getCursorX())
                        .as("U+%04X", codePoint)
                        .isEqualTo(2);
            }
        }
    }

    @Test
    @DisplayName("선택한 블록은 선택 색으로 그린다")
    void selectedBlockUsesSelectionColors() throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, 1.0)) {
            // given
            canvas.write("▀▀", "▀▀");
            TerminalCanvas.onEdt(() -> {
                canvas.widget.getTerminalPanel().selectAll();
                return null;
            });

            // when
            BufferedImage image = canvas.paint();

            // then
            assertThat(colors(image, canvas.pixels(0, 0, 1, 1)))
                    .containsExactlyInAnyOrder(
                            TerminalCanvas.selectionForeground(), TerminalCanvas.selectionBackground());
        }
    }

    @ParameterizedTest
    @ValueSource(doubles = {1.0, 1.25, 2.0})
    @DisplayName("한글 · 일반 글자는 JediTerm 이 그리던 그대로다")
    void otherTextIsDrawnAsBefore(double scale) throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, scale)) {
            // given
            String[] lines = {"AgW|_ 한글 가나다", "é → ★ ⠋ ● ✻ ■ □ ▲", "jq{}[]()~`"};
            TerminalPanel plain = TerminalCanvas.onEdt(() -> {
                JediTermWidget widget = new JediTermWidget(canvas.settings);
                for (int row = 0; row < lines.length; row++) {
                    widget.getTerminal().cursorPosition(1, row + 1);
                    widget.getTerminal().writeCharacters(lines[row]);
                }
                TerminalPanel panel = widget.getTerminalPanel();
                panel.setSize(canvas.widget.getTerminalPanel().getSize());
                panel.setCursorVisible(false);
                return panel;
            });
            canvas.write(lines);

            // when
            BufferedImage actual = canvas.paint();

            // then
            BufferedImage expected = TerminalCanvas.onEdt(() -> TerminalCanvas.paint(plain, scale));
            assertThat(rgb(actual)).isEqualTo(rgb(expected));
        }
    }

    @ParameterizedTest
    @ValueSource(doubles = {1.0, 1.25, 1.5})
    @DisplayName("Swing 이 일부만 다시 그리라고 하면 그 밖의 픽셀은 하나도 바꾸지 않고, 안쪽은 전체를 그린 것과 같다")
    void partialRepaintStaysInsideTheSwingClip(double scale) throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, scale)) {
            // given
            canvas.write("████████████", "████████████", "╭──────╳───╮", "│한글 abc░▒▓", "████████████");
            TerminalPanel panel = canvas.widget.getTerminalPanel();
            BufferedImage full = canvas.paint();
            int untouched = TerminalCanvas.selectionBackground();
            BufferedImage image = new BufferedImage(full.getWidth(), full.getHeight(), BufferedImage.TYPE_INT_RGB);
            // 칸 · 줄 경계와 어긋난 영역
            Rectangle clip = new Rectangle(TerminalCanvas.INSET_X + 10, 9, 60, 83);

            // when
            TerminalCanvas.onEdt(() -> {
                Graphics2D g = image.createGraphics();
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        image.setRGB(x, y, untouched);
                    }
                }
                g.scale(scale, scale);
                g.setClip(clip);
                panel.paintComponent(g);
                assertThat(g.getClip().getBounds()).as("끝난 뒤 클립").isEqualTo(clip);
                g.dispose();
                return null;
            });

            // then
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    boolean inside = clip.contains((x + 0.5) / scale, (y + 0.5) / scale);
                    assertThat(image.getRGB(x, y))
                            .as("%d,%d %s", x, y, inside ? "안" : "밖")
                            .isEqualTo(inside ? full.getRGB(x, y) : untouched);
                }
            }
            Rectangle blocks = canvas.pixels(2, 1, 7, 1);
            assertThat(colors(image, blocks)).containsExactly(TerminalCanvas.foreground());
        }
    }

    private static int[] rgb(BufferedImage image) {
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }
}
