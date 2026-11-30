package tanager.ui.chrome;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellProfile;
import tanager.ui.i18n.Msg;

/**
 * 탭 줄 끝 ▾ 의 셸 목록 판정(#273, ADR-0006 개정 공통 규칙 "+ ▾ 셸 고르기"). 목록 순서는 탐지 순서(WSL 배포판들 → PowerShell → 명령 프롬프트),
 * 기본 셸에 "기본" 배지. 클릭은 그 셸로 새 탭, Alt+클릭은 포커스 창 오른쪽에 분할이다.
 */
public final class ShellChooser {
    /** 목록 한 줄. */
    public record Row(ShellProfile shell, boolean isDefault) {
        public Row {
            Objects.requireNonNull(shell, "shell");
        }
    }

    /** 고른 셸을 어디에 여는가. */
    public enum Target {
        /** 맨 뒤의 새 탭. */
        NEW_TAB,
        /** 포커스 창 오른쪽에 분할. */
        SPLIT_RIGHT
    }

    private ShellChooser() {}

    /** {@code shells}(탐지 순서)의 줄. 기본 셸은 {@code defaultProfile} 과 ID 가 같은 줄 하나다. */
    public static List<Row> rows(List<ShellProfile> shells, Optional<ProfileId> defaultProfile) {
        Objects.requireNonNull(shells, "shells");
        Objects.requireNonNull(defaultProfile, "defaultProfile");
        List<Row> rows = new ArrayList<>();
        for (ShellProfile shell : shells) {
            rows.add(new Row(shell, defaultProfile.equals(Optional.of(shell.id()))));
        }
        return List.copyOf(rows);
    }

    /** 누를 때 Alt 를 눌렀으면 분할, 아니면 새 탭. */
    public static Target target(boolean altDown) {
        return altDown ? Target.SPLIT_RIGHT : Target.NEW_TAB;
    }

    /** 목록 맨 아래 12px 안내. */
    public static String hint() {
        return Msg.TAB_SHELLS_HINT.text();
    }
}
