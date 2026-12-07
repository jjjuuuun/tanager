package tanager.domain.toolkit;

import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 도구의 버전 {@code 주.부.수}(#392). 비교는 부분마다 수로 한다(2.10.0 &gt; 2.9.9).
 *
 * @param major 0 이상
 * @param minor 0 이상
 * @param patch 0 이상
 */
public record ToolVersion(int major, int minor, int patch) implements Comparable<ToolVersion> {
    // 버전 뒤에 괄호 안 이름 하나까지 받는다 — claude --version 은 "2.1.336 (Claude Code)"
    private static final Pattern FORM =
            Pattern.compile("(\\d{1,9})\\.(\\d{1,9})\\.(\\d{1,9})(?: \\(([^()\\p{Cntrl}]{1,64})\\))?");
    private static final Comparator<ToolVersion> ORDER = Comparator.comparingInt(ToolVersion::major)
            .thenComparingInt(ToolVersion::minor)
            .thenComparingInt(ToolVersion::patch);

    public ToolVersion {
        if (major < 0 || minor < 0 || patch < 0) {
            throw new IllegalArgumentException("버전의 부분은 0 이상이다: " + major + "." + minor + "." + patch);
        }
    }

    /**
     * {@code --version} 출력의 버전. 비지 않은 첫 줄이 {@code 2.1.336} 또는 {@code 2.1.336 (이름)} 꼴이어야 한다 — 그 밖(접두사 v, 꼬리표,
     * 부분 수가 다름, 너무 큰 수)은 모름(empty). 순수 함수다.
     */
    public static Optional<ToolVersion> parse(String output) {
        for (String line : output.split("\\R", -1)) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            Matcher m = FORM.matcher(trimmed);
            if (!m.matches()) {
                return Optional.empty();
            }
            return Optional.of(new ToolVersion(
                    Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))));
        }
        return Optional.empty();
    }

    /** {@code other} 보다 앞선(낮은) 버전인가. */
    public boolean isBefore(ToolVersion other) {
        return compareTo(other) < 0;
    }

    @Override
    public int compareTo(ToolVersion other) {
        return ORDER.compare(this, other);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
