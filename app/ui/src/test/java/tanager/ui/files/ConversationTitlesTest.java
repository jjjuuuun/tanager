package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationLabels;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkspacePath;

/** 사이드바가 이미 가진 대화 제목 찾기(#330) · Tanager 대화 이름 · 보관(#408). */
class ConversationTitlesTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ConversationId ID = new ConversationId("c1");

    static PastConversation conversation(
            ShellEnvironment env, ConversationId id, Optional<String> title, Optional<String> renamed) {
        return new PastConversation(
                VisitSource.CLAUDE_CODE,
                id,
                WorkspacePath.of(env, "/w").value().orElseThrow(),
                title,
                Instant.EPOCH,
                renamed);
    }

    static Map<ImportOrigin, List<PastConversation>> listed(PastConversation... conversations) {
        return Map.of(
                new ImportOrigin(VisitSource.CLAUDE_CODE, conversations[0].cwd().env()), List.of(conversations));
    }

    static ConversationTitles titles(ShellEnvironment env, ConversationId id, Optional<String> title) {
        return ConversationTitles.of(
                listed(conversation(env, id, title, Optional.empty())), ConversationLabels.empty());
    }

    @Test
    @DisplayName("환경과 대화 ID 가 모두 같은 대화의 제목을 준다 — 제목이 없거나 목록에 없으면 비어 있다")
    void findsByEnvironmentAndId() {
        // given
        ConversationTitles titles = titles(UBUNTU, ID, Optional.of("로그인 고치기"));

        // when · then
        assertThat(titles.of(UBUNTU, ID)).contains("로그인 고치기");
        assertThat(titles.of(new ShellEnvironment.Wsl("Debian"), ID)).isEmpty();
        assertThat(titles.of(UBUNTU, new ConversationId("c2"))).isEmpty();
        assertThat(titles(UBUNTU, ID, Optional.empty()).of(UBUNTU, ID)).isEmpty();
        assertThat(ConversationTitles.NONE.of(UBUNTU, ID)).isEmpty();
    }

    @Test
    @DisplayName("Tanager 에서 바꾼 이름이 /rename 이름 · 요약보다 먼저고, 이름을 지우면 /rename 이름 · 요약으로 돌아간다(#408)")
    void tanagerNameFirst() {
        // given
        PastConversation renamed = conversation(UBUNTU, ID, Optional.of("요약"), Optional.of("도구 이름"));
        PastConversation summarized =
                conversation(UBUNTU, new ConversationId("c2"), Optional.of("요약 2"), Optional.empty());
        ConversationLabels named = ConversationLabels.empty()
                .rename(renamed.key(), Optional.of("로그인 버그"))
                .value()
                .orElseThrow()
                .rename(summarized.key(), Optional.of("배포 정리"))
                .value()
                .orElseThrow();
        ConversationLabels cleared = named.rename(renamed.key(), Optional.empty())
                .value()
                .orElseThrow()
                .rename(summarized.key(), Optional.empty())
                .value()
                .orElseThrow();

        // when
        ConversationTitles shown = ConversationTitles.of(listed(renamed, summarized), named);
        ConversationTitles back = ConversationTitles.of(listed(renamed, summarized), cleared);

        // then
        assertThat(shown.of(UBUNTU, ID)).contains("로그인 버그");
        assertThat(shown.of(UBUNTU, new ConversationId("c2"))).contains("배포 정리");
        assertThat(back.of(UBUNTU, ID)).contains("도구 이름");
        assertThat(back.of(UBUNTU, new ConversationId("c2"))).contains("요약 2");
    }

    @Test
    @DisplayName("보관한 대화인지 안다 — 이름이 없어도 알고, 목록에 없거나 보관하지 않았으면 아니다(#408)")
    void knowsArchived() {
        // given
        PastConversation untitled = conversation(UBUNTU, ID, Optional.empty(), Optional.empty());
        PastConversation kept = conversation(UBUNTU, new ConversationId("c2"), Optional.of("요약"), Optional.empty());
        ConversationLabels labels = ConversationLabels.empty().archive(untitled.key(), true);

        // when
        ConversationTitles titles = ConversationTitles.of(listed(untitled, kept), labels);

        // then
        assertThat(titles.archived(UBUNTU, ID)).isTrue();
        assertThat(titles.of(UBUNTU, ID)).isEmpty();
        assertThat(titles.archived(UBUNTU, new ConversationId("c2"))).isFalse();
        assertThat(titles.archived(new ShellEnvironment.Wsl("Debian"), ID)).isFalse();
        assertThat(ConversationTitles.NONE.archived(UBUNTU, ID)).isFalse();
    }

    @Test
    @DisplayName("Windows 와 WSL 에 같은 대화 ID 가 있으면 따로다 — 한쪽만 이름을 바꾸고 보관해도 다른 쪽은 /rename 이름 · 요약이고 보관이 아니다(#408)")
    void sameIdInOtherEnvironmentIsSeparate() {
        // given
        ShellEnvironment windows = new ShellEnvironment.Windows();
        PastConversation onWindows = new PastConversation(
                VisitSource.CLAUDE_CODE,
                ID,
                WorkspacePath.of(windows, "C:\\w").value().orElseThrow(),
                Optional.of("윈도 요약"),
                Instant.EPOCH,
                Optional.of("윈도 도구 이름"));
        PastConversation onUbuntu = conversation(UBUNTU, ID, Optional.of("우분투 요약"), Optional.empty());
        ConversationLabels labels = ConversationLabels.empty()
                .rename(onUbuntu.key(), Optional.of("로그인 버그"))
                .value()
                .orElseThrow()
                .archive(onUbuntu.key(), true);

        // when
        ConversationTitles titles = ConversationTitles.of(
                Map.of(
                        new ImportOrigin(VisitSource.CLAUDE_CODE, windows),
                        List.of(onWindows),
                        new ImportOrigin(VisitSource.CLAUDE_CODE, UBUNTU),
                        List.of(onUbuntu)),
                labels);

        // then
        assertThat(titles.of(UBUNTU, ID)).contains("로그인 버그");
        assertThat(titles.archived(UBUNTU, ID)).isTrue();
        assertThat(titles.of(windows, ID)).contains("윈도 도구 이름");
        assertThat(titles.archived(windows, ID)).isFalse();
    }

    @Test
    @DisplayName("보이는 이름 · 보관이 같으면 같은 값이다 — 같으면 화면을 다시 그리지 않는다(#408)")
    void equalWhenShownTheSame() {
        // given
        PastConversation c = conversation(UBUNTU, ID, Optional.of("요약"), Optional.empty());
        ConversationLabels named = ConversationLabels.empty()
                .rename(c.key(), Optional.of("이름"))
                .value()
                .orElseThrow();

        // when · then
        assertThat(ConversationTitles.of(listed(c), named)).isEqualTo(ConversationTitles.of(listed(c), named));
        assertThat(ConversationTitles.of(listed(c), named).hashCode())
                .isEqualTo(ConversationTitles.of(listed(c), named).hashCode());
        assertThat(ConversationTitles.of(listed(c), named))
                .isNotEqualTo(ConversationTitles.of(listed(c), ConversationLabels.empty()));
        assertThat(ConversationTitles.of(listed(c), ConversationLabels.empty().archive(c.key(), true)))
                .isNotEqualTo(ConversationTitles.of(listed(c), ConversationLabels.empty()));
    }

    @Test
    @DisplayName("문자열로 바꿔도 제목이 나오지 않는다 — 실수로 로그에 남지 않게")
    void toStringHidesTitles() {
        assertThat(titles(UBUNTU, ID, Optional.of("로그인 고치기")).toString()).doesNotContain("로그인");
    }
}
