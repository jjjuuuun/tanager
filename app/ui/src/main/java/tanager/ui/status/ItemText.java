package tanager.ui.status;

import java.util.List;
import java.util.Objects;
import tanager.application.port.out.MonitorItem;
import tanager.domain.monitor.UsageLevel;

/**
 * 상태줄 리소스 항목 하나의 화면 값(#188). WSL 은 VM 메모리 · 배포판 디스크 두 항목이 같은 {@link MonitorItem#WSL} 이다.
 *
 * @param item 누르기 · 끄기 · 좁은 창에서 숨기기의 단위
 * @param graph 이름표 앞에 최근 사용률 그래프를 붙이는 항목인지(CPU · 메모리, #286). 표본 이력은 상태줄이 들고 있다
 * @param tooltip 툴팁의 줄들(평문). 마지막 줄은 누르기 · 우클릭 안내다
 */
record ItemText(MonitorItem item, String text, UsageLevel level, boolean graph, List<String> tooltip) {

    ItemText {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(level, "level");
        tooltip = List.copyOf(tooltip);
    }
}
