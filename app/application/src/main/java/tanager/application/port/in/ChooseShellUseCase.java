package tanager.application.port.in;

import java.util.concurrent.CompletionStage;
import tanager.application.port.out.ConfigError;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.domain.workspace.TabError;
import tanager.domain.workspace.Workspace;

/**
 * 셸 골라 열기 · 지금 창의 셸 바꾸기 · 기본 셸 지정(#270, FR-SES-01 · 02 · FR-CFG). 셸을 골라 오른쪽 · 아래에 여는 일은 {@link
 * SplitPaneUseCase#split(tanager.domain.layout.Orientation, ShellProfile)} 다.
 */
public interface ChooseShellUseCase {

    /** 고를 수 있는 셸과 기본 셸. 셸 탐지 · 설정 읽기로 블로킹될 수 있어 EDT 에서 부르지 않는다. 설정을 읽지 못하면 기본 셸이 없다. */
    ShellChoices choices();

    /** 맨 뒤에 새 탭을 만들어 {@code shell} 을 그 셸의 시작 경로(→ 홈)에서 띄운다. {@code LayoutChanged} 가 한 번 나간다. 상태 실행기에 넣기만 한다. */
    CompletionStage<Result<Workspace, TabError>> openTab(ShellProfile shell);

    /**
     * 창 {@code pane} 을 {@code shell} 로 다시 연다. 창 ID · 배치는 그대로이고 명세만 바뀐다({@code LayoutChanged} 한 번). 경로는 그 창의 셸이 있는
     * 경로(세션이 없으면 명세의 경로)를 새 셸의 환경으로 바꾼 것이다 — 바꿀 수 없으면 비우고 {@link Reopened#unreachable()} 로 알린다. 옛 셸을
     * 닫고 새 셸을 띄우는 일은 UI 몫이다. 없는 창이면 {@link OpenError.UnknownPane}. 상태 실행기에 넣기만 한다.
     */
    CompletionStage<Result<Reopened, OpenError>> reopen(PaneId pane, ShellProfile shell);

    /**
     * {@code shell} 을 기본 셸로 config.json 에 저장한다 — 다음에 여는 새 창(새 탭 등)부터 쓴다. 규칙은 {@link
     * RememberDefaultProfileUseCase#remember} 와 같다(읽지 못하면 쓰지 않음, 같은 값이면 파일을 건드리지 않음, 다르면 {@code defaultProfile}
     * 키 하나만 제자리에서 고쳐 주석 · 다른 키는 그대로 — ADR-0009 개정 #272).
     * 파일 I/O 로 블로킹되므로 EDT 에서 부르지 않는다.
     */
    Result<Remembered, ConfigError> makeDefault(ShellProfile shell);
}
