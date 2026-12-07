package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.ui.toolkit.Items.UBUNTU;
import static tanager.ui.toolkit.Items.item;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitOrigin;
import tanager.domain.toolkit.ToolkitScope;
import tanager.ui.toolkit.ToolkitTyping.Decision;
import tanager.ui.toolkit.ToolkitTyping.Reason;

/** 계정 · 플러그인 출처의 배지 · 상세 · 터미널 입력(#389). */
class ToolkitOriginDisplayTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = Instant.parse("2026-12-05T03:00:00Z");
    private static final ToolkitOrigin ACCOUNT = new ToolkitOrigin.Account();
    private static final ToolkitOrigin ON = new ToolkitOrigin.Plugin("formatter@acme", true);
    private static final ToolkitOrigin OFF = new ToolkitOrigin.Plugin("quiet@acme", false);

    private static ToolkitItem skill(String name, ToolkitOrigin origin) {
        return item(ToolkitKind.SKILL, name, ToolkitScope.USER).withOrigin(origin);
    }

    @Test
    @DisplayName("계정 스킬은 계정 배지, 켜진 플러그인 항목은 플러그인 배지, 꺼진 플러그인 항목은 꺼짐 배지다")
    void badges() {
        assertThat(Badge.of(skill("anthropic-skills:pdf", ACCOUNT))).isEqualTo(Badge.ACCOUNT);
        assertThat(Badge.of(skill("formatter:s", ON))).isEqualTo(Badge.PLUGIN);
        assertThat(Badge.of(skill("quiet:s", OFF))).isEqualTo(Badge.OFF);
        assertThat(Badge.ACCOUNT.label()).contains("계정");
        assertThat(Badge.PLUGIN.label()).contains("플러그인");
        assertThat(Badge.OFF.label()).contains("꺼짐");
    }

    @Test
    @DisplayName("가려진 플러그인 항목은 가려짐 배지가 앞선다")
    void shadowedWins() {
        assertThat(Badge.of(skill("formatter:s", ON).withShadowed(true))).isEqualTo(Badge.SHADOWED);
    }

    @Test
    @DisplayName("상세의 범위 줄에 출처가 붙는다 — 계정, 플러그인 식별자, 꺼짐이면 쓰이지 않는다는 말")
    void detailScopeShowsOrigin() {
        // when
        String account = ToolkitDetail.of(
                        skill("anthropic-skills:pdf", ACCOUNT), Optional.empty(), Optional.empty(), NOW, SEOUL)
                .scope();
        String on = ToolkitDetail.of(skill("formatter:s", ON), Optional.empty(), Optional.empty(), NOW, SEOUL)
                .scope();
        String off = ToolkitDetail.of(skill("quiet:s", OFF), Optional.empty(), Optional.empty(), NOW, SEOUL)
                .scope();
        String plain = ToolkitDetail.of(
                        item(ToolkitKind.SKILL, "tdd", ToolkitScope.USER),
                        Optional.empty(),
                        Optional.empty(),
                        NOW,
                        SEOUL)
                .scope();

        // then
        assertThat(plain).isEqualTo("전체 공통");
        assertThat(account).startsWith("전체 공통").contains("계정");
        assertThat(on).startsWith("전체 공통").contains("formatter@acme").doesNotContain("꺼져");
        assertThat(off).contains("quiet@acme").contains("꺼져");
    }

    @Test
    @DisplayName("꺼진 플러그인의 스킬은 터미널에 입력할 수 없다")
    void disabledPluginSkillIsNotTypeable() {
        // when
        Decision off = ToolkitTyping.decide(skill("quiet:s", OFF), UBUNTU, Optional.of(UBUNTU));
        Decision on = ToolkitTyping.decide(skill("formatter:s", ON), UBUNTU, Optional.of(UBUNTU));

        // then
        assertThat(off).isEqualTo(new Decision.Disabled(Reason.UNAVAILABLE));
        assertThat(on).isEqualTo(new Decision.Send("/formatter:s "));
    }

    @Test
    @DisplayName("상세의 원본 줄은 계정 버킷(조직_계정 UUID) 폴더 이름을 … 로 줄이고, 항목의 원본 경로는 그대로다")
    void accountBucketIsShortenedInDetailOnly() {
        // given — UUID 는 합성
        String bucket = "00000000-0000-4000-8000-00000000000a_00000000-0000-4000-8000-00000000000b";
        ToolkitItem account = new ToolkitItem(
                Items.CLAUDE,
                ToolkitKind.SKILL,
                "anthropic-skills:pdf",
                ToolkitScope.USER,
                Optional.empty(),
                new SourceRef(Items.path("/home/me/.claude/skills/synced/" + bucket + "/pdf/SKILL.md")),
                List.of(),
                false,
                ACCOUNT);

        // when
        ToolkitDetail detail = ToolkitDetail.of(account, Optional.empty(), Optional.empty(), NOW, SEOUL);

        // then
        assertThat(detail.source()).isEqualTo("/home/me/.claude/skills/synced/…/pdf/SKILL.md");
        assertThat(account.source().file().path()).contains(bucket);
        assertThat(ToolkitDetail.of(skill("tdd", ON), Optional.empty(), Optional.empty(), NOW, SEOUL)
                        .source())
                .isEqualTo(skill("tdd", ON).source().file().path());
    }
}
