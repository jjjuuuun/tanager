package tanager.domain.toolkit;

import java.util.Objects;

/**
 * 파일 하나의 바뀐 줄 요약(#374) — 산출물 목록의 {@code +N −M}. 불변식: 수는 0 이상이고, {@link Kind#COUNTED} 가 아니면 0 이고 근사도
 * 아니다.
 *
 * @param added 더한 줄 수
 * @param removed 뺀 줄 수
 * @param approximate 비교가 계산 예산을 넘어 수가 최소보다 클 수 있다
 */
public record ChangeSummary(Kind kind, int added, int removed, boolean approximate) {

    /** 요약의 종류. */
    public enum Kind {
        /** 줄 수를 셌다. */
        COUNTED,
        /** 비교할 이전 내용이 없다. */
        NO_SNAPSHOT,
        /** 이진 파일. */
        BINARY,
        /** 너무 커서 세지 않았다. */
        TOO_LARGE
    }

    public ChangeSummary {
        Objects.requireNonNull(kind, "kind");
        if (added < 0 || removed < 0) {
            throw new IllegalArgumentException("줄 수는 음수일 수 없다: +" + added + " -" + removed);
        }
        if (kind != Kind.COUNTED && (added != 0 || removed != 0 || approximate)) {
            throw new IllegalArgumentException("세지 않은 요약에 줄 수가 있다: " + kind);
        }
    }

    /** 근사가 아닌 요약. */
    public ChangeSummary(Kind kind, int added, int removed) {
        this(kind, added, removed, false);
    }

    /** 센 요약. */
    public static ChangeSummary counted(int added, int removed) {
        return new ChangeSummary(Kind.COUNTED, added, removed);
    }

    /** 근사로 센 요약(계산 예산을 넘어 최소보다 클 수 있다). */
    public static ChangeSummary estimated(int added, int removed) {
        return new ChangeSummary(Kind.COUNTED, added, removed, true);
    }

    /** 숫자 없는 요약. */
    public static ChangeSummary of(Kind kind) {
        if (kind == Kind.COUNTED) {
            throw new IllegalArgumentException("센 요약은 counted 로 만든다");
        }
        return new ChangeSummary(kind, 0, 0);
    }
}
