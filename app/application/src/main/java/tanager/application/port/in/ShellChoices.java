package tanager.application.port.in;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellProfile;

/**
 * 고를 수 있는 셸과 기본 셸(#270, FR-SES-01 · 02). 화면과 상관없는 값이라 창 머리줄 메뉴 · 키 팝업 · 제목 표시줄 "+ ▾" 가 같이 쓴다. 할 수
 * 있는 일은 {@link ChooseShellUseCase} 와 {@link SplitPaneUseCase#split(tanager.domain.layout.Orientation, ShellProfile)} 다.
 *
 * @param shells 탐지한 셸(탐지 순서)
 * @param defaultProfile config 의 기본 셸. 탐지 목록에 없을 수 있다(지운 배포판)
 */
public record ShellChoices(List<ShellProfile> shells, Optional<ProfileId> defaultProfile) {
    public ShellChoices {
        shells = List.copyOf(shells);
        Objects.requireNonNull(defaultProfile, "defaultProfile");
    }

    /** 탐지 목록에 있는 기본 셸. 기억한 셸이 없거나 사라졌으면 empty. */
    public Optional<ShellProfile> defaultShell() {
        return shells.stream().filter(this::isDefault).findFirst();
    }

    /** {@code shell} 이 기본 셸이다. */
    public boolean isDefault(ShellProfile shell) {
        Objects.requireNonNull(shell, "shell");
        return defaultProfile.equals(Optional.of(shell.id()));
    }

    /** {@code current} 를 뺀 셸(탐지 순서). 모르면 전부. */
    public List<ShellProfile> others(Optional<ShellProfile> current) {
        Objects.requireNonNull(current, "current");
        return shells.stream()
                .filter(shell -> current.filter(shell::equals).isEmpty())
                .toList();
    }
}
