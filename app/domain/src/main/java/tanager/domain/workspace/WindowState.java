package tanager.domain.workspace;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 앱 창의 위치 · 크기 · 최대화와 패널 상태(SDD §5.4 · §9.2, FR-RES-03).
 *
 * <p>불변식: {@code toolkitCollapsed} 의 원소는 비어 있지 않고 겹치지 않는다(순서 유지). 원소는 도구함 그룹 · 섹션 id 원문이다 — 뜻은 UI 가
 * 정하고(#217), 모르는 id 는 UI 가 무시한다.
 *
 * @param bounds 창의 자리. 비면 OS 가 정한 자리. 화면 밖인지는 UI 가 판정한다
 * @param maximized 최대화했는지. 최대화 전 자리는 {@code bounds} 다
 * @param toolkitCollapsed 도구함 패널에서 접은 그룹 · 종류 섹션 id({@code window.toolkit.collapsed})
 * @param sidebarView 사이드바에 보이던 화면 이름({@code window.sidebar.view}, #330). 작업 폴더 · 도구함이면 empty — {@code visible} 두 개가
 *     말한다. 이름의 뜻은 UI 가 정하고, 모르는 이름은 UI 가 무시한다
 */
public record WindowState(
        Optional<Bounds> bounds,
        boolean maximized,
        PanelState sidebar,
        PanelState toolkit,
        List<String> toolkitCollapsed,
        Optional<String> sidebarView) {
    /** 처음 여는 창: OS 가 정한 자리 · 사이드바 236px · 도구함 264px, 둘 다 보임 · 접은 섹션 없음(ADR-0006 배치 D). */
    public static final WindowState DEFAULT =
            new WindowState(Optional.empty(), false, new PanelState(true, 236), new PanelState(true, 264));

    public WindowState {
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(sidebar, "sidebar");
        Objects.requireNonNull(toolkit, "toolkit");
        toolkitCollapsed = List.copyOf(toolkitCollapsed);
        Objects.requireNonNull(sidebarView, "sidebarView");
        if (sidebarView.filter(String::isBlank).isPresent()) {
            throw new IllegalArgumentException("사이드바 화면 이름이 비었다");
        }
        Set<String> seen = new HashSet<>();
        for (String id : toolkitCollapsed) {
            if (id.isBlank()) {
                throw new IllegalArgumentException("접은 섹션 id 가 비었다");
            }
            if (!seen.add(id)) {
                throw new IllegalArgumentException("접은 섹션 id 가 겹친다: " + id);
            }
        }
    }

    /** 사이드바 화면 이름 없이(작업 폴더 · 도구함). */
    public WindowState(
            Optional<Bounds> bounds,
            boolean maximized,
            PanelState sidebar,
            PanelState toolkit,
            List<String> toolkitCollapsed) {
        this(bounds, maximized, sidebar, toolkit, toolkitCollapsed, Optional.empty());
    }

    /** 접은 섹션 없이. */
    public WindowState(Optional<Bounds> bounds, boolean maximized, PanelState sidebar, PanelState toolkit) {
        this(bounds, maximized, sidebar, toolkit, List.of());
    }

    /** 접은 섹션만 바꾼 창 상태. */
    public WindowState withToolkitCollapsed(List<String> collapsed) {
        return new WindowState(bounds, maximized, sidebar, toolkit, collapsed, sidebarView);
    }
}
