package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.ui.toolkit.Items.CLAUDE;
import static tanager.ui.toolkit.Items.item;
import static tanager.ui.toolkit.Items.path;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tanager.domain.toolkit.Attribute;
import tanager.domain.toolkit.AttributeValue;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;

/** 줄을 눌러 펼치는 상세(#217, FR-TK-05 · FR-TK-07). 비밀값은 키만 보이고 값은 •••• 다. */
class ToolkitDetailTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = Instant.parse("2026-11-30T03:00:00Z");

    private static ToolkitDetail detail(ToolkitItem item, Optional<ToolkitItem> winner) {
        return ToolkitDetail.of(item, winner, Optional.empty(), NOW, SEOUL);
    }

    @Test
    @DisplayName("MCP 상세: 종류 · 명령은 그대로, env · headers 자리는 키만 보이고 값은 •••• 이며 가림 안내가 붙는다")
    void mcpSecretsAreMasked() {
        // given
        ToolkitItem server = new ToolkitItem(
                CLAUDE,
                ToolkitKind.MCP_SERVER,
                "github",
                ToolkitScope.PROJECT,
                Optional.empty(),
                new SourceRef(path("/home/me/work/.mcp.json")),
                List.of(
                        new Attribute("type", new AttributeValue.Plain("stdio")),
                        new Attribute("command", new AttributeValue.Plain("npx github-mcp")),
                        new Attribute("env.GITHUB_TOKEN", new AttributeValue.Masked())),
                false);

        // when
        ToolkitDetail detail = detail(server, Optional.empty());

        // then
        assertThat(detail.attributes())
                .containsExactly(
                        new ToolkitDetail.Line("종류", "stdio"),
                        new ToolkitDetail.Line("명령", "npx github-mcp"),
                        new ToolkitDetail.Line("환경 변수 GITHUB_TOKEN", "••••"));
        assertThat(detail.maskedNote()).contains("값은 가림 · 저장 안 함");
        assertThat(detail.title()).isEqualTo("github");
        assertThat(detail.typeable()).isFalse();
    }

    @Test
    @DisplayName("가린 값이 없으면 가림 안내도 없다")
    void noMaskedNoteWithoutSecrets() {
        // when
        ToolkitDetail detail = detail(item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT), Optional.empty());

        // then
        assertThat(detail.maskedNote()).isEmpty();
    }

    @Test
    @DisplayName("스킬 · 커맨드는 제목이 /이름 이고 터미널에 입력할 수 있다")
    void skillsAreTypeable() {
        // when
        ToolkitDetail skill = detail(item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT), Optional.empty());
        ToolkitDetail command = detail(item(ToolkitKind.COMMAND, "commit", ToolkitScope.USER), Optional.empty());
        ToolkitDetail agent = detail(item(ToolkitKind.SUBAGENT, "reviewer", ToolkitScope.USER), Optional.empty());

        // then
        assertThat(skill.title()).isEqualTo("/tdd");
        assertThat(skill.typeable()).isTrue();
        assertThat(command.title()).isEqualTo("/commit");
        assertThat(command.typeable()).isTrue();
        assertThat(agent.title()).isEqualTo("reviewer");
        assertThat(agent.typeable()).isFalse();
    }

    @Test
    @DisplayName("범위는 전체 이름으로, 원본은 그 환경의 경로로 보인다")
    void scopeAndSource() {
        // given
        ToolkitItem skill = item(ToolkitKind.SKILL, "tdd", ToolkitScope.USER);

        // when
        ToolkitDetail detail = detail(skill, Optional.empty());

        // then
        assertThat(detail.scope()).isEqualTo("전체 공통");
        assertThat(detail.source()).isEqualTo(skill.source().file().path());
    }

    @Test
    @DisplayName("가려진 항목이면 가려 준 항목의 범위 · 원본이 보인다")
    void shadowedShowsWinner() {
        // given
        ToolkitItem winner = item(ToolkitKind.SKILL, "deploy", ToolkitScope.USER);
        ToolkitItem shadowed =
                item(ToolkitKind.COMMAND, "deploy", ToolkitScope.PROJECT).withShadowed(true);

        // when
        ToolkitDetail detail = detail(shadowed, Optional.of(winner));

        // then
        assertThat(detail.shadowedBy())
                .hasValueSatisfying(text -> assertThat(text)
                        .contains("전체 공통")
                        .contains(winner.source().file().path()));
    }

    @Test
    @DisplayName("가려졌는데 가린 항목이 없으면(조직 배포 설정이 막음) 그 이유를 보인다")
    void shadowedByPolicy() {
        // given
        ToolkitItem shadowed =
                item(ToolkitKind.MCP_SERVER, "github", ToolkitScope.USER).withShadowed(true);

        // when
        ToolkitDetail detail = detail(shadowed, Optional.empty());

        // then
        assertThat(detail.shadowedBy()).contains("조직이 배포한 설정이 다른 설정보다 앞선다");
    }

    @Test
    @DisplayName("가려지지 않은 항목은 가려짐 줄이 없다. 수정 시각을 알면 날짜를 보인다")
    void modifiedWhenKnown() {
        // given
        ToolkitItem skill = item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT);

        // when
        ToolkitDetail detail = ToolkitDetail.of(
                skill, Optional.empty(), Optional.of(Instant.parse("2026-11-20T00:00:00Z")), NOW, SEOUL);

        // then
        assertThat(detail.shadowedBy()).isEmpty();
        assertThat(detail.modified()).contains("11.20");
        assertThat(detail(skill, Optional.empty()).modified()).isEmpty();
    }

    @Test
    @DisplayName("메모리 · 규칙 상세의 이름표는 화면 언어다 — lines · heading 이 그대로 남지 않는다(#324)")
    void memoryLabels() {
        // given
        ToolkitItem rule = new ToolkitItem(
                CLAUDE,
                ToolkitKind.RULE,
                "java.md",
                ToolkitScope.PROJECT,
                Optional.empty(),
                new SourceRef(path("/home/me/work/.claude/rules/java.md")),
                List.of(
                        new Attribute("load", new AttributeValue.Plain("paths")),
                        new Attribute("paths", new AttributeValue.Plain("**/*.java")),
                        new Attribute("lines", new AttributeValue.Plain("12")),
                        new Attribute("heading", new AttributeValue.Plain("lines"))),
                false);

        // when
        ToolkitDetail detail = detail(rule, Optional.empty());

        // then
        assertThat(detail.attributes())
                .containsExactly(
                        new ToolkitDetail.Line("읽는 때", "경로가 맞을 때"),
                        new ToolkitDetail.Line("적용 경로", "**/*.java"),
                        new ToolkitDetail.Line("줄 수", "12"),
                        new ToolkitDetail.Line("첫 제목", "lines"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "model",
                "tools",
                "argument-hint",
                "lines",
                "heading",
                "imports",
                "load",
                "paths",
                "type",
                "command",
                "url",
                "headersHelper",
                "env.TOKEN_1",
                "headers.TOKEN_1",
                "server",
                "tool",
                "timeout",
                "list",
                "defaultMode",
                "additionalDirectories",
            })
    @DisplayName("Claude 공급자가 싣는 속성 이름표에 영어가 남지 않는다(사용자가 정한 이름 · URL 은 빼고)")
    void koreanLabels(String key) {
        // when
        String label = ToolkitLabels.key(key).replace("TOKEN_1", "");

        // then
        assertThat(label).isNotBlank().doesNotContainPattern("[A-Za-z]");
    }

    @Test
    @DisplayName("모르는 속성(다른 공급자)은 원래 이름 · 값 그대로 보인다")
    void unknownAttributeStaysRaw() {
        // when / then
        assertThat(ToolkitLabels.key("sandbox")).isEqualTo("sandbox");
        assertThat(ToolkitLabels.value("sandbox", "always")).isEqualTo("always");
        assertThat(ToolkitLabels.value("list", "deny")).isEqualTo("거부");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"load=index", "load=onDemand", "type=user", "type=feedback", "type=project", "type=reference"})
    @DisplayName("자동 메모리의 읽는 때 · 종류 값은 화면 언어로 보인다(#379)")
    void autoMemoryValues(String pair) {
        // given
        String[] parts = pair.split("=", 2);

        // when
        String value = ToolkitLabels.value(parts[0], parts[1]);

        // then
        assertThat(value).isNotBlank().doesNotContainPattern("[A-Za-z]");
    }
}
