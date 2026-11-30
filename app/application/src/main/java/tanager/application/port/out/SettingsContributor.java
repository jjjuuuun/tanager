package tanager.application.port.out;

import java.util.List;

/**
 * 설정 창에 섹션을 더하는 모듈(SPI, #274 — ADR-0006 개정 설정 창 S1 확장 모델). {@code ServiceLoader} 로 여럿 찾는다. 예: toolkit 어댑터는
 * 위치 지정 키({@link ToolkitProvider#pathKeys()})로 섹션을 만들고, 화면은 키 바로 가기 섹션을 더한다. 새 AI 도구 · 알림 · 색 구성표 묶음도 같은
 * 길이다.
 *
 * <p>항목 key 는 설정 읽기 규칙이 읽는 config.json 경로여야 한다 — 그래야 바꾼 값이 반영된다. 글자는 {@link SettingsSection#texts()} 의 모음에
 * 둔다(화면 코드에 글자를 넣지 않는다). 순수 · 빠르다 — 시작할 때 한 번 부른다.
 */
@FunctionalInterface
public interface SettingsContributor {

    /** 더할 섹션들. */
    List<SettingsSection> sections();
}
