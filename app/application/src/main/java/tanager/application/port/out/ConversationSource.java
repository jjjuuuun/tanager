package tanager.application.port.out;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.ConversationId;
import tanager.domain.history.RunningTask;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.session.ShellLine;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ContextUsage;

/**
 * AI 도구의 이전 대화 기록을 읽는 공급자(SPI, FR-TK-09). {@code ServiceLoader} 로 여럿 찾는다. 읽기 전용이다 — 사용자 파일을 쓰지 않는다
 * (ADR-0020).
 */
public interface ConversationSource {

    /** 이 공급자가 만든 대화의 출처(예: {@code claude-code}). */
    VisitSource source();

    /** 이 환경의 기록을 읽을 수 있는지. */
    boolean supports(ShellEnvironment env);

    /**
     * 홈을 물을 때 같이 읽을 그 환경의 환경 변수 이름(#251). 값은 {@link ConversationQuery#variables()} 로 온다. 기본은 없음. 위치 지정 키는 같은
     * 도구의 {@link ToolkitProvider#pathKeys()} 와 같다.
     */
    default Set<String> variables() {
        return Set.of();
    }

    /**
     * 그 환경에서 대화 기록을 읽는다. 기록 폴더는 공급자가 쿼리의 홈 · 환경 변수 · 위치 지정으로 정하고 {@link ConversationQuery#host()} 로 연다.
     * 블로킹이고 예외를 던지지 않는다 — {@code StateActor} · EDT 에서 부르지 않는다. 파일 하나가 틀리면 건너뛰고 셀 뿐이다. 기록 폴더 형식 자체를
     * 모르면 err — 부르는 쪽이 기능을 끈다.
     */
    Result<ConversationScan, ConversationError> scan(ConversationQuery query);

    /**
     * 도구가 적어 둔 실행 중 프로세스 기록(#322). 프로세스가 끝난 뒤 남은 기록도 그대로 돌려준다 — 부르는 쪽이 {@link AppProcesses} 로 확인한다. 블로킹이고
     * 예외를 던지지 않는다. 기본은 없음(그 도구의 대화에는 실행 중 표시가 없다).
     */
    default List<ConversationProcess> processes(ConversationQuery query) {
        return List.of();
    }

    /**
     * 실행 중인 프로세스 {@code process} 의 대화가 지금 돌리는 서브에이전트 · 백그라운드 명령(#378). 부르는 쪽은 {@link AppProcesses} 로 이 앱의 창에서
     * 실행 중이라고 확인한 프로세스만 묻는다. 그 프로세스가 시작하기 전에 남은 일(비정상 종료 뒤 이어 연 대화)은 빼고 돌려준다. 이름 · 명령의 비밀값은 가린 뒤
     * 담는다. 블로킹이고 예외를 던지지 않는다. 사용자 파일을 쓰지 않는다. 기본은 없음(빈 목록).
     *
     * @return 도는 일(없으면 빈 목록). 기록이 아직 없거나 위치를 모르면 빈 목록이고, 일시적으로 읽지 못했으면(I/O 실패) 비어 있다 — "모름"이라 부르는
     *     쪽이 직전 값을 잠시 둔다
     */
    default Optional<List<RunningTask>> tasks(ConversationQuery query, ConversationProcess process) {
        return Optional.of(List.of());
    }

    /**
     * 그 대화의 기록이 아직 있어 이어서 할 수 있는가(#386 — 복원 때 이어 열기 전에 본다). 블로킹이고 예외를 던지지 않는다. 확인할 수 없으면(읽기 오류 ·
     * 위치를 모름) true — 이어서 해 보고 도구가 알리게 한다. 기본은 true.
     */
    default boolean hasRecord(ConversationQuery query, ConversationId id) {
        return true;
    }

    /**
     * 그 대화의 컨텍스트 사용률(#376 — 창 머리줄). 도구(사용자의 상태줄 스크립트)가 남긴 그 대화의 파일만 읽는다 — 로그인 정보 · 도구 설정은 읽지 않는다.
     * 값이 없거나 읽지 못하면 empty. 블로킹이고 예외를 던지지 않는다. 기본은 empty(그 도구의 대화에는 컨텍스트 표시가 없다).
     */
    default Optional<ContextUsage> context(ConversationQuery query, ConversationId id) {
        return Optional.empty();
    }

    /** 그 대화를 이어서 하는 명령(예: {@code claude --resume <id>}). Enter 는 넣지 않는다. */
    ShellLine resume(ConversationId id);

    /** 그 폴더의 마지막 대화를 이어서 하는 명령(예: {@code claude --continue}). Enter 는 넣지 않는다. */
    ShellLine continueLatest();
}
