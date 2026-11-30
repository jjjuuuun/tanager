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

    /** 파일 형식이 틀렸다. 줄 번호(1부터)만 담는다. */
    record Malformed(SourceRef source, OptionalInt line) implements ToolkitWarning {
        public Malformed {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(line, "line");
            if (line.isPresent() && line.getAsInt() < 1) {
                throw new IllegalArgumentException("줄 번호는 1 이상이다: " + line.getAsInt());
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
