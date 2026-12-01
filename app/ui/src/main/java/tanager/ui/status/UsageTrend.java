package tanager.ui.status;

import java.util.ArrayList;
import java.util.List;

/**
 * CPU · 메모리 그래프의 최근 사용 비율(순수, #286). 저장하지 않는 일시 상태라 상태줄(UI)에만 둔다 — 도메인 {@code monitor} 처럼 지난 값을
 * 남기지 않는다.
 *
 * @param values 오래된 것부터 0~1, 최대 {@link #CAPACITY} 개
 */
record UsageTrend(List<Double> values) {
    /** 남길 표본 수. 수집 주기가 기본 2초면 호스트는 최근 2분, 새로 잰 값만 쌓는 WSL 은 6초 간격이라 최근 6분쯤이다. */
    static final int CAPACITY = 60;

    UsageTrend {
        values = List.copyOf(values);
    }

    static UsageTrend empty() {
        return new UsageTrend(List.of());
    }

    /** {@code ratio} 를 0~1 로 잘라 끝에 더한 새 이력. 넘치면 가장 오래된 것부터 버린다. */
    UsageTrend with(double ratio) {
        List<Double> next = new ArrayList<>(values);
        next.add(Math.clamp(ratio, 0.0, 1.0));
        int overflow = next.size() - CAPACITY;
        return new UsageTrend(overflow > 0 ? next.subList(overflow, next.size()) : next);
    }
}
