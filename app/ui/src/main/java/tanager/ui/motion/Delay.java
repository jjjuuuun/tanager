package tanager.ui.motion;

import java.time.Duration;

/** 일회용 타이머: {@code delay} 뒤 {@code task} 를 EDT 에서 한 번 부른다(#387). 테스트는 손으로 돌린다. */
@FunctionalInterface
public interface Delay {
    /** 아무것도 부르지 않는다(연결하기 전 · 테스트). */
    Delay NEVER = (delay, task) -> {};

    void after(Duration delay, Runnable task);
}
