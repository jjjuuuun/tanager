package tanager.ui.tabs;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 탭 글자(#181, 시안 A): 자동 이름 = 포커스 창의 "셸 · 폴더", 사용자 이름 = 한 톤 굵게. */
class TabTitleTest {
    private static final TabTitle.Auto BASH_API = new TabTitle.Auto("bash", Optional.of("api"));

    @Test
    @DisplayName("자동 이름은 '셸 · 폴더' 이고 셸 부분(보조색)의 길이를 안다. 폴더를 모르면 셸만")
    void autoText() {
        // then
        assertThat(BASH_API.text()).isEqualTo("bash · api");
        assertThat(BASH_API.mutedLength()).isEqualTo("bash · ".length());
        assertThat(BASH_API.strong()).isFalse();
        assertThat(new TabTitle.Auto("Tanager", Optional.empty()).text()).isEqualTo("Tanager");
        assertThat(new TabTitle.Auto("Tanager", Optional.empty()).mutedLength()).isZero();
    }

    @Test
    @DisplayName("사용자 이름은 그 이름만 굵게 보이고 보조색 부분이 없다")
    void namedText() {
        // given
        TabTitle named = new TabTitle.Named("배포 확인", BASH_API);

        // then
        assertThat(named.text()).isEqualTo("배포 확인");
        assertThat(named.strong()).isTrue();
        assertThat(named.mutedLength()).isZero();
    }

    @Test
    @DisplayName("툴팁: 자동 이름은 잘렸을 때만 전체 이름, 사용자 이름은 늘 자동 이름(잘렸으면 이름 — 자동 이름)")
    void tooltip() {
        // given
        TabTitle named = new TabTitle.Named("배포 확인", BASH_API);

        // then
        assertThat(BASH_API.tooltip(false)).isEmpty();
        assertThat(BASH_API.tooltip(true)).contains("bash · api");
        assertThat(named.tooltip(false)).contains("bash · api");
        assertThat(named.tooltip(true)).contains("배포 확인 — bash · api");
    }
}
