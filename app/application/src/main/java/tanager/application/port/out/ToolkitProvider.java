package tanager.application.port.out;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ScopePrecedence;

/**
 * 특정 AI 도구의 구성을 읽는 공급자(SPI, SDD §7.4, ADR-0019). {@code ServiceLoader} 로 여럿 찾는다. 구현은 {@code
 * tanager.adapter.toolkit..} 에만 둔다(ArchUnit). 읽기 전용이다 — 파일을 쓰지 않는다. 비밀값은 읽는 즉시 마스킹한다.
 */
public interface ToolkitProvider {

    /** 공급자 식별자(예 {@code claude-code}). 이 공급자가 돌려주는 항목의 {@code provider} 도 이 값이어야 한다. */
    ProviderId id();

    /**
     * 홈을 물을 때 같이 읽을 그 환경의 환경 변수 이름(#251, 예 {@code CLAUDE_CONFIG_DIR}). 값은 {@link ToolkitQuery#variables()} 로 온다.
     * 기본은 없음.
     */
    default Set<String> variables() {
        return Set.of();
    }

    /**
     * 설정 {@code toolkit.paths.<id>} 에서 이 공급자가 읽는 키와 값 모양(#251). 저장소가 읽을 때 모르는 키 · 틀린 모양을 알린다. 기본은 없음(위치
     * 지정을 받지 않는다).
     */
    default Map<String, PathSetting.Shape> pathKeys() {
        return Map.of();
    }

    /** 이 환경의 구성을 읽을 수 있는지. 순수 · 빠르다. */
    boolean supports(ShellEnvironment env);

    /**
     * 그 경로의 구성을 읽는다. 블로킹이고 예외를 던지지 않는다 — EDT · {@code StateActor} 에서 부르지 않는다. 파일 하나가 틀리면 그 항목 대신
     * 경고를 싣는다. 공급자 전체를 못 읽으면 err.
     */
    Result<ToolkitScan, ToolkitError> scan(ToolkitQuery query);

    /**
     * 지난 scan 의 입력이 그대로인지 파일 시각만으로 싸게 확인할 지문. 지난 scan 의 {@link ToolkitScan#stamp()} 와 같으면 다시 읽지 않는다. 블로킹이고
     * 예외를 던지지 않는다. 기본은 empty(캐시하지 않음).
     */
    default Optional<ScanStamp> stamp(ToolkitQuery query) {
        return Optional.empty();
    }

    /**
     * 이 공급자의 가려짐 규칙 표(ADR-0019, #247). scan 이 {@code shadowed} 를 정할 때 쓴 표와 같아야 한다 — 패널이 '가려 준 항목' 을 같은 규칙으로
     * 찾는다({@code Shadowing.winnerOf}). 순수 · 빠르다. 기본은 규칙 없는 표(같은 종류 · 이름, 대소문자 구분).
     */
    default ScopePrecedence precedence() {
        return new ScopePrecedence(Map.of());
    }
}
