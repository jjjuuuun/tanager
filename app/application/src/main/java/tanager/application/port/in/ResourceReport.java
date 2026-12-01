package tanager.application.port.in;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.application.port.out.MonitorItem;
import tanager.application.port.out.ProbeError;
import tanager.domain.monitor.ResourceLevels;
import tanager.domain.monitor.ResourceSample;
import tanager.domain.monitor.Thresholds;

/**
 * 한 주기의 리소스 표시 값(FR-MON-01~03).
 *
 * @param levels 항목별 사용률 단계(낮음 · 보통 · 높음 · 위험, #295)
 * @param items 지금 보일 항목(설정 + 상태줄에서 끄고 켠 것). 끈 항목은 표본에도 없다(디스크 · WSL) — CPU · 메모리는 한 번에 재므로 값은 있다
 * @param wslUnavailable 포커스 창이 WSL 인데 그 지표를 읽지 못한 이유. 있으면 {@code sample.wsl()} 은 비어 있다 — 상태줄은 '—'
 * @param thresholds 판정에 쓴 임계값. 툴팁이 단계 경계를 보인다
 * @param wslFresh 이 보고의 WSL 결과(값 또는 읽지 못한 이유)를 이번 주기에 새로 쟀는가. 아니면 앞 주기의 결과를 다시 쓴 것이다 — WSL 은 5초 넘게
 *     간격을 두고 잰다. 상태줄 그래프는 새로 잰 값만 쌓는다. WSL 결과가 없으면 뜻이 없다
 */
public record ResourceReport(
        ResourceSample sample,
        ResourceLevels levels,
        Set<MonitorItem> items,
        Optional<ProbeError> wslUnavailable,
        Thresholds thresholds,
        boolean wslFresh) {

    public ResourceReport {
        Objects.requireNonNull(sample, "sample");
        Objects.requireNonNull(levels, "levels");
        items = Collections.unmodifiableSet(
                items.isEmpty() ? EnumSet.noneOf(MonitorItem.class) : EnumSet.copyOf(items));
        Objects.requireNonNull(wslUnavailable, "wslUnavailable");
        Objects.requireNonNull(thresholds, "thresholds");
        if (wslUnavailable.isPresent() && sample.wsl().isPresent()) {
            throw new IllegalArgumentException("WSL 지표가 있는데 읽지 못한 이유도 있다");
        }
    }

    /** WSL 결과를 이번 주기에 새로 잰 보고. */
    public ResourceReport(
            ResourceSample sample,
            ResourceLevels levels,
            Set<MonitorItem> items,
            Optional<ProbeError> wslUnavailable,
            Thresholds thresholds) {
        this(sample, levels, items, wslUnavailable, thresholds, true);
    }
}
