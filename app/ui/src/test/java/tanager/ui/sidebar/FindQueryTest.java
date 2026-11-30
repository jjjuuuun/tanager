package tanager.ui.sidebar;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 가운데 찾기 상자 한 곳의 글자 읽기(#273, ADR-0006 개정 창 구성 A "찾기 상자"): 보통 글자는 폴더 찾기, {@code >} 로 시작하면 명령 팔레트. */
class FindQueryTest {

    @Test
    @DisplayName("보통 글자는 그대로 폴더 찾기다")
    void plainTextFindsFolders() {
        assertThat(FindQuery.of("api")).isEqualTo(new FindQuery.Folders("api"));
        assertThat(FindQuery.of("")).isEqualTo(new FindQuery.Folders(""));
    }

    @Test
    @DisplayName("> 로 시작하면 명령 — 뒤 글자의 앞 공백은 뺀다")
    void greaterThanIsCommand() {
        assertThat(FindQuery.of(">")).isEqualTo(new FindQuery.Command(""));
        assertThat(FindQuery.of("> split")).isEqualTo(new FindQuery.Command("split"));
    }

    @Test
    @DisplayName("명령일 때 폴더 트리는 거르지 않는다(빈 찾기)")
    void commandDoesNotFilterFolders() {
        assertThat(FindQuery.of(">split").folderText()).isEmpty();
        assertThat(FindQuery.of("api").folderText()).isEqualTo("api");
    }
}
