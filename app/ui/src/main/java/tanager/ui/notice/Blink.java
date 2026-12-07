package tanager.ui.notice;

import java.util.ArrayList;
import java.util.List;

/** 새 알림이 오면 아이콘이 깜빡이는 순서(#391, 순수). 프레임 하나는 반 박자({@code Tanager.motion.blink}, ms)다. */
final class Blink {
    /** 꺼졌다 다시 켜지는 횟수. */
    static final int TIMES = 3;

    private Blink() {}

    /**
     * 프레임마다 주의 색으로 켜졌는가. 켜진 채 시작해 {@value #TIMES}번 꺼졌다 켜지고 켜진 채 끝난다. 애니메이션을 껐으면({@code instant}) 프레임이
     * 없다 — 바로 주의 색이다.
     */
    static List<Boolean> frames(boolean instant) {
        if (instant) {
            return List.of();
        }
        List<Boolean> frames = new ArrayList<>();
        frames.add(true);
        for (int i = 0; i < TIMES; i++) {
            frames.add(false);
            frames.add(true);
        }
        return List.copyOf(frames);
    }
}
