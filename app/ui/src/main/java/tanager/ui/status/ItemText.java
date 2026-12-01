package tanager.ui.status;

import java.util.List;
import java.util.Objects;
import tanager.application.port.out.MonitorItem;
import tanager.domain.monitor.UsageLevel;

/**
 * 상태줄 리소스 항목 하나의 화면 값(#188). WSL 은 태그 · VM 메모리 · 배포판 디스크 세 항목이 같은 {@link MonitorItem#WSL} 이다. 화면은 명칭 →
 * 그래프 → 값 순으로 놓는다(#290).
 *
 * @param item 누르기 · 끄기의 단위
 * @param slot 한 줄 안의 자리 · 좁은 창에서 숨기기의 단위
 * @param name 명칭(CPU · 메모리 · 디스크, WSL 태그는 'WSL 배포판')
 * @param value 값(23% · 9.1/31.8 GB (29%)). 태그는 비어 있다
 * @param brief 좁을 때 보일 값 — 메모리 · 디스크는 괄호 퍼센트를 뺀 사용/전체(9.1/31.8 GB, #313), 나머지는 값 그대로
 * @param graph 명칭과 값 사이에 최근 사용률 그래프를 붙이는 항목인지(CPU · 메모리, #286). 표본 이력은 상태줄이 들고 있다
 * @param tooltip 툴팁의 줄들(평문). 마지막 줄은 누르기 · 우클릭 안내다
 */
record ItemText(
        MonitorItem item,
        Slot slot,
        String name,
        String value,
        String brief,
        UsageLevel level,
        boolean graph,
        List<String> tooltip) {

    ItemText {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(slot, "slot");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(brief, "brief");
        Objects.requireNonNull(level, "level");
        tooltip = List.copyOf(tooltip);
    }

    /** 명칭과 값을 한 칸 띄워 이은 글자(툴팁 · 테스트용). */
    String text() {
        return value.isEmpty() ? name : name + " " + value;
    }
}
