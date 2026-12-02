package tanager.ui.terminal;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Path2D;

/**
 * 상자 그림(U+2500–257F)과 블록 요소(U+2580–259F) 문자를 글꼴 없이 칸을 꽉 채워 그린다(#321). 좌표는 모두 화면(장치) 픽셀 정수라 이웃 칸과
 * 같은 픽셀에서 만난다. 색은 {@code g} 의 지금 색을 쓴다.
 */
final class BoxGlyphs {
    private static final char FIRST = '─';
    private static final char FIRST_BLOCK = '▀';
    private static final char LAST = '▟';

    private static final int NONE = 0;
    private static final int HEAVY = 2;
    private static final int DOUBLE = 3;

    // U+2500–257F 의 팔 굵기 네 자리: 왼쪽 · 위 · 오른쪽 · 아래(0 없음 · 1 가는 선 · 2 굵은 선 · 3 두 줄). 점선 · 대각선은 0000
    private static final String ARMS = "1010202001010202" + "0000000000000000" // ─━│┃┄┅┆┇
            + "0000000000000000" + "0011002100120022" // ┈┉┊┋┌┍┎┏
            + "1001200110022002" + "0110012002100220" // ┐┑┒┓└┕┖┗
            + "1100210012002200" + "0111012102110112" // ┘┙┚┛├┝┞┟
            + "0212022101220222" + "1101210112011102" // ┠┡┢┣┤┥┦┧
            + "1202220121022202" + "1011201110212021" // ┨┩┪┫┬┭┮┯
            + "1012201210222022" + "1110211011202120" // ┰┱┲┳┴┵┶┷
            + "1210221012202220" + "1111211111212121" // ┸┹┺┻┼┽┾┿
            + "1211111212122211" + "1221211211222221" // ╀╁╂╃╄╅╆╇
            + "2122221212222222" + "0000000000000000" // ╈╉╊╋╌╍╎╏
            + "3030030300310013" + "0033300110033003" // ═║╒╓╔╕╖╗
            + "0130031003303100" + "1300330001310313" // ╘╙╚╛╜╝╞╟
            + "0333310113033303" + "3031101330333130" // ╠╡╢╣╤╥╦╧
            + "1310333031311313" + "3333001110011100" // ╨╩╪╫╬╭╮╯
            + "0110000000000000" + "1000010000100001" // ╰╱╲╳╴╵╶╷
            + "2000020000200002" + "1020010220100201"; // ╸╹╺╻╼╽╾╿

    // U+2596–259F 의 사분면: 1 왼위 · 2 오른위 · 4 왼아래 · 8 오른아래
    private static final int[] QUADRANTS = {4, 8, 1, 13, 9, 7, 11, 2, 6, 14};

    private static final Composite[] SHADES = {
        AlphaComposite.SrcOver.derive(0.25f), AlphaComposite.SrcOver.derive(0.5f), AlphaComposite.SrcOver.derive(0.75f)
    };

    private final Graphics2D g;
    // 지금 그리는 칸(장치 픽셀)과 가는 선 굵기
    private int left;
    private int top;
    private int width;
    private int height;
    private int light;

    BoxGlyphs(Graphics2D g) {
        this.g = g;
    }

    /** 직접 그리는 문자인지. */
    static boolean handles(char c) {
        return c >= FIRST && c <= LAST;
    }

    /** {@code c} 를 칸({@code left}, {@code top}, {@code width} × {@code height}) 안에 그린다. */
    void draw(char c, int left, int top, int width, int height, int light) {
        this.left = left;
        this.top = top;
        this.width = width;
        this.height = height;
        this.light = light;
        if (c >= FIRST_BLOCK) {
            block(c);
            return;
        }
        switch (c) {
            case '┄', '┅' -> dashes(true, 3, c == '┅');
            case '┆', '┇' -> dashes(false, 3, c == '┇');
            case '┈', '┉' -> dashes(true, 4, c == '┉');
            case '┊', '┋' -> dashes(false, 4, c == '┋');
            case '╌', '╍' -> dashes(true, 2, c == '╍');
            case '╎', '╏' -> dashes(false, 2, c == '╏');
            case '╭', '╮', '╯', '╰' -> arc(c == '╭' || c == '╰', c == '╭' || c == '╮');
            case '╱', '╲', '╳' -> diagonals(c != '╲', c != '╱');
            default -> arms(c);
        }
    }

    private void block(char c) {
        switch (c) {
            case '▀' -> fill(0, 0, width, eighths(height, 4));
            case '▐' -> fill(eighths(width, 4), 0, width, height);
            case '░', '▒', '▓' -> {
                Composite saved = g.getComposite();
                g.setComposite(SHADES[c - '░']);
                fill(0, 0, width, height);
                g.setComposite(saved);
            }
            case '▔' -> fill(0, 0, width, Math.max(1, eighths(height, 1)));
            case '▕' -> fill(Math.min(width - 1, eighths(width, 7)), 0, width, height);
            default -> {
                if (c <= '█') {
                    // ▁(1/8) … █(8/8): 아래에서 위로
                    fill(0, Math.min(height - 1, eighths(height, '█' - c)), width, height);
                } else if (c <= '▏') {
                    // ▉(7/8) … ▏(1/8): 왼쪽에서 오른쪽으로
                    fill(0, 0, Math.max(1, eighths(width, '▏' - c + 1)), height);
                } else {
                    quadrants(QUADRANTS[c - '▖']);
                }
            }
        }
    }

    private void quadrants(int bits) {
        int middleX = eighths(width, 4);
        int middleY = eighths(height, 4);
        if ((bits & 1) != 0) {
            fill(0, 0, middleX, middleY);
        }
        if ((bits & 2) != 0) {
            fill(middleX, 0, width, middleY);
        }
        if ((bits & 4) != 0) {
            fill(0, middleY, middleX, height);
        }
        if ((bits & 8) != 0) {
            fill(middleX, middleY, width, height);
        }
    }

    private static int eighths(int length, int count) {
        return (length * count + 4) / 8;
    }

    private void arms(char c) {
        int at = (c - FIRST) * 4;
        int toLeft = ARMS.charAt(at) - '0';
        int toUp = ARMS.charAt(at + 1) - '0';
        int toRight = ARMS.charAt(at + 2) - '0';
        int toDown = ARMS.charAt(at + 3) - '0';
        axis(true, toLeft, toRight, toUp, toDown);
        axis(false, toUp, toDown, toLeft, toRight);
    }

    // 한 축의 두 팔(before = 왼쪽 · 위, after = 오른쪽 · 아래). 가운데에서는 가로지르는 선(low · high)의 굵기에 맞춰 멈춘다
    private void axis(boolean horizontal, int before, int after, int low, int high) {
        int length = horizontal ? width : height;
        if (before != NONE) {
            int end = center(length, meeting(before, after, low, high), false);
            arm(horizontal, before, 0, end, low == DOUBLE, high == DOUBLE, true);
        }
        if (after != NONE) {
            int start = center(length, meeting(after, before, low, high), true);
            arm(horizontal, after, start, length, low == DOUBLE, high == DOUBLE, false);
        }
    }

    // 팔이 가운데에서 멈출 곳: 0 은 가로지르는 가는 선(두 줄이면 안쪽)의 가까운 쪽 변, 나머지는 그 굵기 선의 먼 쪽 변
    private static int meeting(int arm, int opposite, int low, int high) {
        if (low == HEAVY || high == HEAVY) {
            return HEAVY;
        }
        if (low != high || arm == opposite) {
            return low == DOUBLE || high == DOUBLE ? DOUBLE : 1;
        }
        return low == NONE ? 1 : 0;
    }

    private int center(int length, int meeting, boolean fromAfter) {
        int lightStart = (length - light) / 2;
        int lightEnd = lightStart + light;
        int heavyStart = (length - 2 * light) / 2;
        return switch (meeting) {
            case 0 -> fromAfter ? lightEnd : lightStart;
            case HEAVY -> fromAfter ? heavyStart : heavyStart + 2 * light;
            case DOUBLE -> fromAfter ? lightStart - light : lightEnd + light;
            default -> fromAfter ? lightStart : lightEnd;
        };
    }

    private void arm(
            boolean horizontal, int weight, int start, int end, boolean lowDouble, boolean highDouble, boolean before) {
        int across = horizontal ? height : width;
        int lightStart = (across - light) / 2;
        int lightEnd = lightStart + light;
        if (weight == HEAVY) {
            int heavyStart = (across - 2 * light) / 2;
            band(horizontal, start, end, heavyStart, heavyStart + 2 * light);
        } else if (weight == DOUBLE) {
            // 두 줄끼리 만나는 쪽 가닥은 안쪽 모서리에서 멈춰 가운데가 비게 한다
            int length = horizontal ? width : height;
            int inner = center(length, 0, !before);
            int lowInner = lowDouble ? inner : before ? end : start;
            int highInner = highDouble ? inner : before ? end : start;
            band(horizontal, before ? start : lowInner, before ? lowInner : end, lightStart - light, lightStart);
            band(horizontal, before ? start : highInner, before ? highInner : end, lightEnd, lightEnd + light);
        } else {
            band(horizontal, start, end, lightStart, lightEnd);
        }
    }

    private void band(boolean horizontal, int start, int end, int acrossStart, int acrossEnd) {
        if (horizontal) {
            fill(start, acrossStart, end, acrossEnd);
        } else {
            fill(acrossStart, start, acrossEnd, end);
        }
    }

    // 칸마다 같은 간격으로 반복돼 옆 칸의 점선과 이어진다. 칸이 좁으면 점 수를 줄인다
    private void dashes(boolean horizontal, int count, boolean heavy) {
        int length = horizontal ? width : height;
        int across = horizontal ? height : width;
        int thickness = heavy ? 2 * light : light;
        int acrossStart = (across - thickness) / 2;
        int shown = Math.max(1, Math.min(count, length / (2 * light)));
        int gap = Math.max(light, length / (shown * 3));
        for (int i = 0; i < shown; i++) {
            int start = length * i / shown;
            int end = Math.max(start + 1, length * (i + 1) / shown - gap);
            band(horizontal, start, end, acrossStart, acrossStart + thickness);
        }
    }

    // 둥근 모서리: 두 변의 가는 선과 같은 자리에서 시작해 가운데에서 휜다
    private void arc(boolean toRight, boolean toDown) {
        double centerX = (width - light) / 2 + light / 2.0;
        double centerY = (height - light) / 2 + light / 2.0;
        double endX = toRight ? width : 0;
        double endY = toDown ? height : 0;
        double radius = Math.max(0, Math.min(Math.abs(endX - centerX), Math.abs(endY - centerY)) - 1);
        double bendX = centerX + (toRight ? radius : -radius);
        double bendY = centerY + (toDown ? radius : -radius);
        Path2D.Double path = new Path2D.Double();
        path.moveTo(left + centerX, top + endY);
        path.lineTo(left + centerX, top + bendY);
        path.quadTo(left + centerX, top + centerY, left + bendX, top + centerY);
        path.lineTo(left + endX, top + centerY);
        stroke(path, BasicStroke.CAP_BUTT);
    }

    private void diagonals(boolean rising, boolean falling) {
        Path2D.Double path = new Path2D.Double();
        if (rising) {
            path.moveTo(left, top + height);
            path.lineTo(left + width, top);
        }
        if (falling) {
            path.moveTo(left, top);
            path.lineTo(left + width, top + height);
        }
        // 모서리까지 채우고 칸 밖은 자른다
        g.clipRect(left, top, width, height);
        stroke(path, BasicStroke.CAP_SQUARE);
    }

    private void stroke(Path2D path, int cap) {
        Stroke savedStroke = g.getStroke();
        Object savedAntialiasing = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        Object savedControl = g.getRenderingHint(RenderingHints.KEY_STROKE_CONTROL);
        g.setStroke(new BasicStroke(light, cap, BasicStroke.JOIN_ROUND));
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.draw(path);
        g.setRenderingHint(
                RenderingHints.KEY_ANTIALIASING,
                savedAntialiasing == null ? RenderingHints.VALUE_ANTIALIAS_DEFAULT : savedAntialiasing);
        g.setRenderingHint(
                RenderingHints.KEY_STROKE_CONTROL,
                savedControl == null ? RenderingHints.VALUE_STROKE_DEFAULT : savedControl);
        g.setStroke(savedStroke);
    }

    private void fill(int startX, int startY, int endX, int endY) {
        g.fillRect(left + startX, top + startY, endX - startX, endY - startY);
    }
}
