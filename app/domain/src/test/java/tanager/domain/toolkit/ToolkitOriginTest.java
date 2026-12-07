package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static tanager.domain.toolkit.ToolkitFixtures.item;
import static tanager.domain.toolkit.ToolkitScope.PROJECT;
import static tanager.domain.toolkit.ToolkitScope.USER;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 항목의 출처 — 구성 파일 · 계정 · 플러그인(#389). */
class ToolkitOriginTest {

    private static final ToolkitOrigin OFF = new ToolkitOrigin.Plugin("formatter@acme", false);
    private static final ToolkitOrigin ON = new ToolkitOrigin.Plugin("formatter@acme", true);

    @Test
    @DisplayName("출처를 주지 않고 만든 항목은 구성 파일 출처이고 쓸 수 있다")
    void defaultOriginIsConfig() {
        // when
        ToolkitItem item = item(ToolkitKind.SKILL, "tdd", USER);

        // then
        assertThat(item.origin()).isEqualTo(new ToolkitOrigin.Config());
        assertThat(item.origin().available()).isTrue();
    }

    @Test
    @DisplayName("계정 출처 · 켜진 플러그인은 쓸 수 있고 꺼진 플러그인은 쓸 수 없다")
    void availability() {
        assertThat(new ToolkitOrigin.Account().available()).isTrue();
        assertThat(ON.available()).isTrue();
        assertThat(OFF.available()).isFalse();
    }

    @Test
    @DisplayName("플러그인 식별자는 비거나 제어 문자가 있거나 200 코드 포인트를 넘으면 안 된다")
    void pluginIdInvariant() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ToolkitOrigin.Plugin(" ", true));
        assertThatIllegalArgumentException().isThrownBy(() -> new ToolkitOrigin.Plugin("a\nb@m", true));
        assertThatIllegalArgumentException().isThrownBy(() -> new ToolkitOrigin.Plugin("p".repeat(201), true));
        assertThat(new ToolkitOrigin.Plugin(" formatter@acme ", true).id()).isEqualTo("formatter@acme");
    }

    @Test
    @DisplayName("withOrigin 은 출처만 바꾸고 withShadowed 는 출처를 그대로 둔다")
    void withersKeepOrigin() {
        // given
        ToolkitItem item = item(ToolkitKind.SKILL, "formatter:fmt", USER).withOrigin(ON);

        // when
        ToolkitItem shadowed = item.withShadowed(true);

        // then
        assertThat(item.origin()).isEqualTo(ON);
        assertThat(item.name()).isEqualTo("formatter:fmt");
        assertThat(shadowed.origin()).isEqualTo(ON);
        assertThat(shadowed.shadowed()).isTrue();
    }

    @Test
    @DisplayName("꺼진 플러그인의 항목은 같은 이름의 다른 항목을 가리지도, 가려지지도 않는다")
    void unavailableItemsTakeNoPartInShadowing() {
        // given — 꺼진 쪽이 우선순위가 더 높은 범위에 있어도
        ScopePrecedence precedence = new ScopePrecedence(Map.of(ToolkitKind.SKILL, List.of(USER, PROJECT)));
        ToolkitItem off = item(ToolkitKind.SKILL, "fmt", USER).withOrigin(OFF);
        ToolkitItem project = item(ToolkitKind.SKILL, "fmt", PROJECT);

        // when
        List<ToolkitItem> marked = Shadowing.mark(List.of(off, project), precedence);

        // then
        assertThat(marked).containsExactly(off, project);
        assertThat(Shadowing.winnerOf(marked, off, precedence)).isEmpty();
    }

    @Test
    @DisplayName("같은 이름의 켜진 플러그인 항목 둘은 같은 범위에서 먼저 나온 쪽이 이긴다")
    void firstAvailablePluginWins() {
        // given
        ScopePrecedence precedence = new ScopePrecedence(Map.of(ToolkitKind.SKILL, List.of(USER, PROJECT)));
        ToolkitItem first =
                item(ToolkitKind.SKILL, "anthropic-skills:pdf", USER).withOrigin(new ToolkitOrigin.Account());
        ToolkitItem second = item(ToolkitKind.SKILL, "anthropic-skills:pdf", USER)
                .withOrigin(new ToolkitOrigin.Plugin("anthropic-skills@acme", true));

        // when
        List<ToolkitItem> marked = Shadowing.mark(List.of(first, second), precedence);

        // then
        assertThat(marked).containsExactly(first, second.withShadowed(true));
    }

    @Test
    @DisplayName("가려진 항목의 가린 항목은 목록 앞의 꺼진 같은 이름 항목이 아니라 켜진 항목이다")
    void winnerSkipsUnavailableItems() {
        // given
        ScopePrecedence precedence = new ScopePrecedence(Map.of(ToolkitKind.SKILL, List.of(USER, PROJECT)));
        ToolkitItem off = item(ToolkitKind.SKILL, "fmt:x", USER).withOrigin(OFF);
        ToolkitItem on = item(ToolkitKind.SKILL, "fmt:x", USER).withOrigin(ON);
        ToolkitItem project = item(ToolkitKind.SKILL, "fmt:x", PROJECT);
        List<ToolkitItem> marked = Shadowing.mark(List.of(off, on, project), precedence);

        // when
        ToolkitItem shadowed = marked.get(2);

        // then
        assertThat(shadowed.shadowed()).isTrue();
        assertThat(Shadowing.winnerOf(marked, shadowed, precedence)).contains(on);
    }
}
