package tanager.domain.toolkit;

/**
 * AI 도구 대화 하나의 컨텍스트 사용률(#376) — 대화가 컨텍스트 창을 얼마나 채웠는가. Claude Code 는 자동 압축 창 대비 %를 준다(상태줄 입력의 {@code
 * context_window.used_percentage}). 저장하지 않는 일시 값이다.
 *
 * @param ratio 0~1. 0 보다 작거나 1 보다 크면 끝으로 맞춘다
 */
public record ContextUsage(double ratio) {
    public ContextUsage {
        if (!Double.isFinite(ratio)) {
            throw new IllegalArgumentException("사용률이 수가 아니다: " + ratio);
        }
        ratio = Math.clamp(ratio, 0.0, 1.0);
    }

    /** 퍼센트(0~100, 넘치면 끝으로 맞춘다)로 만든다. */
    public static ContextUsage ofPercent(double percent) {
        if (!Double.isFinite(percent)) {
            throw new IllegalArgumentException("사용률이 수가 아니다: " + percent);
        }
        return new ContextUsage(percent / 100);
    }

    /** 화면에 보일 정수 퍼센트 — 내림이다(99.6% 를 100% 로 보이면 꽉 찬 것으로 읽힌다). */
    public int percent() {
        // 0.29 * 100 = 28.999… 처럼 나눗셈이 남긴 오차로 한 칸 내려가지 않게
        return (int) Math.floor(ratio * 100 + 1e-9);
    }
}
