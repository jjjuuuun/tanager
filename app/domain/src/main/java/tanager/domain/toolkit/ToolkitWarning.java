package tanager.domain.toolkit;

import java.util.Objects;
import java.util.OptionalInt;
import tanager.domain.history.ShellEnvironment;

/**
 * 도구함을 읽다 생긴 문제. 화면 문장은 UI 가 만든다(#137). 파서 메시지는 원문(비밀값 포함 가능) 조각이 들어 있을 수 있어 담지 않는다.
 */
public sealed interface ToolkitWarning {

    /** 파일을 읽지 못했다(권한 · 입출력). */
    record Unreadable(SourceRef source) implements ToolkitWarning {
        public Unreadable {
            Objects.requireNonNull(source, "source");
        }
    }

    /** 파일 형식이 틀렸다. 줄 번호(1부터)와 무엇이 틀렸는지만 담는다(#325). */
    record Malformed(SourceRef source, OptionalInt line, Problem problem) implements ToolkitWarning {
        public Malformed {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(line, "line");
            Objects.requireNonNull(problem, "problem");
            if (line.isPresent() && line.getAsInt() < 1) {
                throw new IllegalArgumentException("줄 번호는 1 이상이다: " + line.getAsInt());
            }
        }

        /** JSON 파일의 형식 오류. */
        public Malformed(SourceRef source, OptionalInt line) {
            this(source, line, Problem.JSON);
        }

        /** 무엇이 틀렸는가. 프런트매터는 Markdown 맨 앞 {@code ---} 사이의 YAML 이다. */
        public enum Problem {
            /** JSON 으로 읽을 수 없거나 모양이 다르다. */
            JSON,
            /** 프런트매터를 닫는 {@code ---} 가 없다. */
            FRONTMATTER_NOT_CLOSED,
            /** 프런트매터 값의 따옴표 짝이 맞지 않는다. */
            QUOTES,
            /** 프런트매터를 YAML 로 읽을 수 없다. */
            YAML,
            /** 프런트매터가 {@code 키: 값} 모음이 아니다. */
            NOT_KEY_VALUE
        }
    }

    /**
     * 폴더의 항목이 많아 앞의 {@code shown} 개만 읽었다(#379 자동 메모리).
     *
     * @param source 그 폴더
     * @param shown 읽은 수(0 이상)
     * @param total 폴더에 있던 수({@code shown} 보다 크다)
     */
    record Truncated(SourceRef source, int shown, int total) implements ToolkitWarning {
        public Truncated {
            Objects.requireNonNull(source, "source");
            if (shown < 0 || total <= shown) {
                throw new IllegalArgumentException("읽은 수는 0 이상, 전체 수보다 작다: " + shown + " / " + total);
            }
        }
    }

    /** 공급자 전체가 실패했다. */
    record ProviderFailed(ProviderId provider) implements ToolkitWarning {
        public ProviderFailed {
            Objects.requireNonNull(provider, "provider");
        }
    }

    /** 그 환경의 홈을 몰라 사용자 범위를 읽지 못했다(FR-TK-04). */
    record HomeUnknown(ShellEnvironment env) implements ToolkitWarning {
        public HomeUnknown {
            Objects.requireNonNull(env, "env");
        }
    }

    /**
     * 설정(config {@code toolkit.paths})에 적은 위치를 이 환경에서 쓰지 못해 그 다음 후보(환경 변수 · 기본 위치)를 읽었다(#251).
     *
     * @param key 공급자가 정한 설정 키(예 {@code userDir})
     */
    record PathIgnored(ProviderId provider, String key, ShellEnvironment env, Reason reason) implements ToolkitWarning {
        public PathIgnored {
            Objects.requireNonNull(provider, "provider");
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(env, "env");
            Objects.requireNonNull(reason, "reason");
            if (key.isBlank()) {
                throw new IllegalArgumentException("설정 키가 비어 있다");
            }
        }

        /** 쓰지 못한 이유. */
        public enum Reason {
            /** 풀 수 없는 변수가 있거나 그 환경의 절대 경로가 아니다. */
            INVALID,
            /** 그 위치가 없다. */
            MISSING
        }
    }
}
