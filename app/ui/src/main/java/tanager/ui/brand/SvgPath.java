package tanager.ui.brand;

import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 로고 원본 SVG(docs/brand)의 경로 · 변환 글자를 Java2D 로 옮긴다(#114). 원본과 같은 글자를 그대로 쓰려고 둔 작은 해석기라 원본이 쓰는 것만
 * 읽는다: 경로는 절대 좌표 {@code M L C Z}, 변환은 {@code translate · rotate · scale}.
 */
final class SvgPath {
    private static final Pattern PATH_TOKEN = Pattern.compile("[A-Za-z]|-?(?:\\d+\\.?\\d*|\\.\\d+)");
    private static final Pattern TRANSFORM = Pattern.compile("\\s*([a-zA-Z]+)\\(([^)]*)\\)\\s*");

    private SvgPath() {}

    /** 경로 {@code d} 글자를 도형으로. 상대 좌표 · 그 밖의 명령은 {@link IllegalArgumentException}. */
    static Path2D.Double parse(String d) {
        List<String> tokens = new ArrayList<>();
        Matcher m = PATH_TOKEN.matcher(d);
        while (m.find()) {
            tokens.add(m.group());
        }
        Path2D.Double path = new Path2D.Double();
        int i = 0;
        char command = 0;
        while (i < tokens.size()) {
            String token = tokens.get(i);
            if (Character.isLetter(token.charAt(0))) {
                command = token.charAt(0);
                i++;
            }
            switch (command) {
                case 'M' -> path.moveTo(number(tokens, i), number(tokens, i + 1));
                case 'L' -> lineTo(path, number(tokens, i), number(tokens, i + 1));
                case 'C' -> {
                    requireStarted(path);
                    path.curveTo(
                            number(tokens, i),
                            number(tokens, i + 1),
                            number(tokens, i + 2),
                            number(tokens, i + 3),
                            number(tokens, i + 4),
                            number(tokens, i + 5));
                }
                case 'Z' -> {
                    requireStarted(path);
                    path.closePath();
                    if (i < tokens.size() && !Character.isLetter(tokens.get(i).charAt(0))) {
                        throw new IllegalArgumentException("Z 뒤에 숫자가 왔다: " + d);
                    }
                }
                default -> throw new IllegalArgumentException("지원하지 않는 경로 명령: " + command + " — " + d);
            }
            i += switch (command) {
                case 'M', 'L' -> 2;
                case 'C' -> 6;
                default -> 0;
            };
        }
        return path;
    }

    /** {@code transform} 글자를 변환으로. SVG 처럼 왼쪽 것이 바깥이다(점에는 오른쪽부터 적용된다). */
    static AffineTransform transform(String text) {
        AffineTransform result = new AffineTransform();
        Matcher m = TRANSFORM.matcher(text);
        int end = 0;
        while (m.lookingAt()) {
            result.concatenate(operation(m.group(1), numbers(m.group(2))));
            end = m.end();
            m.region(end, text.length());
        }
        if (!text.substring(end).isBlank()) {
            throw new IllegalArgumentException("읽을 수 없는 변환: " + text);
        }
        return result;
    }

    private static AffineTransform operation(String name, double[] args) {
        return switch (name) {
            case "translate" -> {
                requireArgs(name, args, 2);
                yield AffineTransform.getTranslateInstance(args[0], args[1]);
            }
            case "rotate" -> {
                requireArgs(name, args, 3);
                yield AffineTransform.getRotateInstance(Math.toRadians(args[0]), args[1], args[2]);
            }
            case "scale" -> {
                if (args.length == 1) {
                    yield AffineTransform.getScaleInstance(args[0], args[0]);
                }
                requireArgs(name, args, 2);
                yield AffineTransform.getScaleInstance(args[0], args[1]);
            }
            default -> throw new IllegalArgumentException("지원하지 않는 변환: " + name);
        };
    }

    private static void requireArgs(String name, double[] args, int count) {
        if (args.length != count) {
            throw new IllegalArgumentException(name + " 는 숫자 " + count + "개를 받는다: " + args.length);
        }
    }

    private static double[] numbers(String text) {
        String trimmed = text.strip();
        if (trimmed.isEmpty()) {
            return new double[0];
        }
        String[] parts = trimmed.split("[\\s,]+");
        double[] values = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            values[i] = Double.parseDouble(parts[i]);
        }
        return values;
    }

    private static void lineTo(Path2D.Double path, double x, double y) {
        requireStarted(path);
        path.lineTo(x, y);
    }

    private static void requireStarted(Path2D.Double path) {
        if (path.getCurrentPoint() == null) {
            throw new IllegalArgumentException("경로가 M 으로 시작하지 않는다");
        }
    }

    private static double number(List<String> tokens, int index) {
        if (index >= tokens.size() || Character.isLetter(tokens.get(index).charAt(0))) {
            throw new IllegalArgumentException("경로의 숫자가 모자란다: " + tokens);
        }
        return Double.parseDouble(tokens.get(index));
    }
}
