package tanager.ui.status;

import tanager.domain.monitor.UsageLevel;
import tanager.ui.theme.ColorToken;

/**
 * 사용률 단계 → 값 글자 · 그래프 선의 색 토큰(#295). 낮음 = ok, 보통 = text, 높음 = warn, 위험 = bad. 보통에 accent 를 쓰지 않는 까닭: 라이트
 * 테마의 accent 는 ok 와 거의 같은 초록이라 낮음과 구분되지 않는다.
 */
public final class LevelTone {
    private LevelTone() {}

    public static ColorToken of(UsageLevel level) {
        return switch (level) {
            case LOW -> ColorToken.OK;
            case MODERATE -> ColorToken.TEXT;
            case HIGH -> ColorToken.WARN;
            case CRITICAL -> ColorToken.BAD;
        };
    }
}
