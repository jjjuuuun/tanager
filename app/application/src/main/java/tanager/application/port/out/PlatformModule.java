package tanager.application.port.out;

import java.util.List;
import java.util.Map;
import tanager.application.platform.OperatingSystem;
import tanager.application.platform.OsInfo;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.WorkingDir;
import tanager.domain.shared.PaneId;

/**
 * OS 별 차이(셸 탐지 · 경로 변환 · 셸 통합 · 리소스 · 외관)를 숨기는 출력 포트(ADR-0002).
 * 구현은 app/platform/&lt;os&gt; 모듈에 있고 META-INF/services 로 등록한다. 기능은 마일스톤마다 늘어난다.
 */
public interface PlatformModule {

    /** 짧은 식별자. 예: "windows", "macos". */
    String id();

    /** 이 구현이 주어진 OS 에서 동작하는가. */
    boolean supports(OperatingSystem os);

    /**
     * 이 OS 에서 띄울 수 있는 셸 프로파일을 탐지한다.
     *
     * <p>예외를 던지지 않는다. 일부 탐지가 실패하면(WSL 미설치 등) 그 항목만 빠진다. 외부 명령을 실행하므로 최대 수 초
     * 블로킹될 수 있어 EDT 에서 부르지 않는다. 순서는 탐지 순서(Windows 는 WSL 배포판 → PowerShell → cmd → Git Bash)이고, 기본
     * 프로파일 결정은 ListProfiles · 설정(FR-SES-02)이 한다. 돌려주는 목록은 수정할 수 없다.
     */
    List<ShellProfile> shells();

    /**
     * {@code chosen}(사용자가 지정한 실행 파일, #328)을 적용한 {@link #shells()}. 지정한 파일을 쓸 수 없으면 자동으로 찾은 파일을 쓴다. 위치를 바꿀
     * 수 있는 셸이 없는 OS 는 {@code chosen} 을 보지 않는다.
     */
    default List<ShellProfile> shells(Map<ShellTool, String> chosen) {
        return shells();
    }

    /** 셸 실행 파일의 위치(#328). 돌려주는 것만으로는 아무것도 보지 않는다. */
    default ShellExecutables shellExecutables() {
        return ShellExecutables.none();
    }

    /**
     * {@code profile} 셸을 {@code dir} 에서 띄우는 PTY 명령을 만든다(ADR-0007 · 0009). 외부 상태를 보지 않는 순수 계산이다 —
     * 경로가 실제로 있는지는 확인하지 않는다. {@link WorkingDir.Home} 을 그 환경의 홈으로 바꾸는 일도 여기서 한다.
     *
     * <p>{@code integration} 은 셸 통합 설치 결과다(ADR-0014). {@link Integration.Installed} 면 셸에 통합 스크립트를 주입하고,
     * {@link Integration.Unavailable} 이면 통합 없이 띄우는 명령을 만든다.
     *
     * @throws IllegalArgumentException {@code dir} 이 경로이고 그 환경이 {@code profile} 의 환경과 다를 때, 또는 만든 argv 를 OS
     *     명령줄로 옮기면 인자가 갈라질 때(#107 — {@code WorkspacePath} 가 먼저 막으므로 둘 다 호출자의 버그다)
     */
    LaunchCommand launchCommand(ShellProfile profile, WorkingDir dir, Integration integration);

    /**
     * 창 {@code pane} 의 셸을 띄우는 {@link #launchCommand(ShellProfile, WorkingDir, Integration)}. 셸 안의 프로세스가 어느 창의 것인지
     * {@link AppProcesses#paneOf} 가 알 수 있게 창 표시를 더할 수 있다(#386 — 예: WSL 셸의 환경 변수). 기본은 창을 모르는 명령 그대로다.
     */
    default LaunchCommand launchCommand(ShellProfile profile, WorkingDir dir, Integration integration, PaneId pane) {
        return launchCommand(profile, dir, integration);
    }

    /** 앱 데이터 폴더 등 OS 별 위치. 계산만 하고 디렉터리를 만들지 않는다. */
    PlatformDirs dirs();

    /** 이 OS 의 셸 통합 스크립트 설치기(ADR-0014). 돌려주는 것만으로는 아무것도 쓰지 않는다 — {@code install()} 이 쓴다. */
    ShellIntegration integration();

    /** 환경 사이의 경로 변환(#90). "다른 프로파일로 열기"가 쓴다. */
    PathTranslation paths();

    /** 작업 경로가 있는지 확인하는 블로킹 확인기(#53). 복원 전 · 사라진 경로 표시에 쓴다. */
    DirectoryProbe directories();

    /**
     * 환경의 파일을 이 앱이 읽을 경로와 환경의 홈(FR-TK-04, #205). 도구함 · Claude 대화 읽기가 쓴다. 같은 인스턴스를 돌려준다 — 홈을 앱이 끝날 때까지
     * 기억하므로.
     */
    HostFiles hostFiles();

    /**
     * 지금의 OS 외관 설정(다크/라이트 · 애니메이션, #152 · #184). 예외를 던지지 않는다 — 읽지 못한 값은 {@link SystemAppearance#DEFAULT}
     * 의 값이다. 외부 명령을 실행할 수 있어 EDT 에서 부르지 않는다. 변경 알림은 없다 — application 이 주기적으로 다시 부른다(ADR-0018).
     * 그래서 한 번은 짧아야 한다(수십 ms).
     */
    SystemAppearance appearance();

    /**
     * 정보 창에 보일 OS 이름 · 버전 · 아키텍처(#319). {@code os} 는 자바가 알려 준 값이고, 더 알아낸 것(에디션 · 23H2)을 더해 돌려준다. 예외를 던지지
     * 않는다 — 알아내지 못한 값은 {@code os} 의 것이다. 외부 명령을 실행할 수 있어 EDT 에서 부르지 않는다.
     */
    OsInfo osInfo(OperatingSystem os);

    /** 프로세스가 이 앱의 창에서 도는지(#322). 사이드바의 실행 중인 대화 표시에 쓴다. */
    AppProcesses processes();

    /** 호스트 · 디스크 · WSL 리소스 수집기(FR-MON-01 · 02, #187). 돌려주는 것만으로는 아무것도 재지 않는다. */
    ResourceProbe resources();

    /** 상태줄 항목을 누르면 여는 OS 도구(FR-MON-04, #187). */
    SystemTools systemTools();

    /** 환경 안에서 프로그램을 짧게 돌려 출력을 읽는 방법(#392 — AI 도구 버전). 기본은 아무것도 돌리지 않는다. */
    default ProgramRunner programs() {
        return ProgramRunner.none();
    }
}
