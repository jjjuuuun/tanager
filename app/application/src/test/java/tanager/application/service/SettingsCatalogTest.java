package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.SettingsRegistry;
import tanager.application.port.in.SettingsRegistry.FieldMatch;
import tanager.application.port.in.SettingsRegistry.SectionMatch;
import tanager.application.port.in.SettingsRegistry.TextRange;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsContributor;
import tanager.application.port.out.SettingsSection;

/** 설정 레지스트리(#274): 기여한 섹션을 순서대로 모으고, 이름 · 설명 · JSON 키 · 별칭으로 찾는다. */
class SettingsCatalogTest {
    private static final Map<String, String> TEXTS = Map.ofEntries(
            Map.entry("s.appearance", "모양"),
            Map.entry("s.terminal", "터미널"),
            Map.entry("s.notify", "알림"),
            Map.entry("f.theme", "테마"),
            Map.entry("f.theme.help", "화면 색을 고릅니다"),
            Map.entry("f.font", "글꼴"),
            Map.entry("f.font.help", "터미널 글자 모양"),
            Map.entry("f.size", "글자 크기"),
            Map.entry("f.size.help", "포인트 단위"),
            Map.entry("f.sound", "소리"),
            Map.entry("f.sound.help", "알림이 오면 소리를 냅니다"));

    private static final SettingsRegistry.SettingsTexts TEXT = (section, key) -> TEXTS.getOrDefault(key, key);

    private static SettingField field(String key, String label, String... aliases) {
        return new SettingField(
                new ConfigPath(List.of(key.split("\\."))),
                new FieldType.Text(),
                Optional.empty(),
                label,
                label + ".help",
                List.of(aliases));
    }

    private static SettingsSection section(String id, int order, SettingField... fields) {
        return new SettingsSection(id, "s." + id, id, order, "test", Optional.empty(), List.of(fields));
    }

    private static final SettingsSection APPEARANCE =
            section("appearance", 20, field("appearance.theme", "f.theme", "theme", "dark mode"));
    private static final SettingsSection TERMINAL = section(
            "terminal", 30, field("terminal.font", "f.font", "font"), field("terminal.size", "f.size", "font size"));

    private static SettingsContributor contributing(SettingsSection... sections) {
        return () -> List.of(sections);
    }

    @Test
    @DisplayName("기여한 섹션들을 order 순서로, 같으면 id 순서로 돌려준다")
    void sectionsInOrder() {
        // given
        SettingsSection notify = section("notify", 25, field("notify.sound", "f.sound"));
        SettingsCatalog catalog =
                new SettingsCatalog(List.of(contributing(TERMINAL), contributing(notify, APPEARANCE)));

        // when
        List<String> ids = catalog.sections().stream().map(SettingsSection::id).toList();

        // then
        assertThat(ids).containsExactly("appearance", "notify", "terminal");
    }

    @Test
    @DisplayName("같은 id 의 섹션 · 같은 키의 항목이 또 오면 먼저 온 것만 남긴다")
    void duplicatesKeepFirst() {
        // given
        SettingsSection again = section("appearance", 1, field("appearance.other", "f.theme"));
        SettingsSection stealing = section("stealer", 90, field("terminal.font", "f.font"), field("x.y", "f.size"));
        SettingsCatalog catalog = new SettingsCatalog(
                List.of(contributing(APPEARANCE, TERMINAL), contributing(again), contributing(stealing)));

        // when
        List<SettingsSection> sections = catalog.sections();

        // then
        assertThat(sections).extracting(SettingsSection::id).containsExactly("appearance", "terminal", "stealer");
        assertThat(sections.get(0).fields()).extracting(SettingField::id).containsExactly("appearance.theme");
        assertThat(sections.get(2).fields()).extracting(SettingField::id).containsExactly("x.y");
    }

    @Test
    @DisplayName("예외를 던지는 기여자는 빼고 나머지 섹션을 모은다")
    void failingContributorIsSkipped() {
        // given
        SettingsContributor broken = () -> {
            throw new IllegalStateException("고장");
        };

        // when
        SettingsCatalog catalog = new SettingsCatalog(List.of(broken, contributing(TERMINAL)));

        // then
        assertThat(catalog.sections()).extracting(SettingsSection::id).containsExactly("terminal");
    }

    @Test
    @DisplayName("키 경로로 항목을 찾는다")
    void fieldByKey() {
        // given
        SettingsCatalog catalog = new SettingsCatalog(List.of(contributing(APPEARANCE, TERMINAL)));

        // when · then
        assertThat(catalog.field(ConfigPath.of("terminal", "size")))
                .map(SettingField::labelKey)
                .contains("f.size");
        assertThat(catalog.field(ConfigPath.of("terminal", "nothing"))).isEmpty();
    }

    @Test
    @DisplayName("빈 찾기는 모든 섹션 · 항목을 강조 없이 돌려준다")
    void blankQueryReturnsEverything() {
        // given
        SettingsCatalog catalog = new SettingsCatalog(List.of(contributing(APPEARANCE, TERMINAL)));

        // when
        List<SectionMatch> matches = catalog.search("  ", TEXT);

        // then
        assertThat(matches).extracting(m -> m.section().id()).containsExactly("appearance", "terminal");
        assertThat(matches.get(1).fields()).hasSize(2);
        assertThat(matches.get(1).fields())
                .allSatisfy(f -> assertThat(f.labelHits()).isEmpty());
    }

    @Test
    @DisplayName("'글꼴' 을 찾으면 터미널 섹션만 남고 걸린 항목 이름의 글자 범위를 알려 준다")
    void searchByLabel() {
        // given
        SettingsCatalog catalog = new SettingsCatalog(List.of(contributing(APPEARANCE, TERMINAL)));

        // when
        List<SectionMatch> matches = catalog.search("글꼴", TEXT);

        // then
        assertThat(matches).extracting(m -> m.section().id()).containsExactly("terminal");
        assertThat(matches.get(0).fields())
                .extracting(FieldMatch::field)
                .extracting(SettingField::id)
                .containsExactly("terminal.font");
        assertThat(matches.get(0).fields().get(0).labelHits()).containsExactly(new TextRange(0, 2));
    }

    @Test
    @DisplayName("설명 · JSON 키 · 별칭으로도 찾고 대소문자를 가리지 않는다")
    void searchByHelpKeyAndAlias() {
        // given
        SettingsCatalog catalog = new SettingsCatalog(List.of(contributing(APPEARANCE, TERMINAL)));

        // when · then
        assertThat(catalog.search("화면 색", TEXT))
                .extracting(m -> m.section().id())
                .containsExactly("appearance");
        assertThat(catalog.search("TERMINAL.SIZE", TEXT))
                .singleElement()
                .satisfies(m ->
                        assertThat(m.fields()).extracting(f -> f.field().id()).containsExactly("terminal.size"));
        assertThat(catalog.search("Dark Mode", TEXT))
                .extracting(m -> m.section().id())
                .containsExactly("appearance");
        // 별칭 font 는 두 항목에 걸린다
        assertThat(catalog.search("font", TEXT).get(0).fields()).hasSize(2);
    }

    @Test
    @DisplayName("섹션 제목이 걸리면 그 섹션의 항목을 모두 보이고 제목의 글자 범위를 알려 준다")
    void searchBySectionTitle() {
        // given
        SettingsCatalog catalog = new SettingsCatalog(List.of(contributing(APPEARANCE, TERMINAL)));

        // when
        List<SectionMatch> matches = catalog.search("터미널", TEXT);

        // then — '터미널 글자 모양'(글꼴 설명)도 걸리지만 섹션은 한 번만
        assertThat(matches).singleElement().satisfies(m -> {
            assertThat(m.section().id()).isEqualTo("terminal");
            assertThat(m.titleHits()).containsExactly(new TextRange(0, 3));
            assertThat(m.fields()).hasSize(2);
        });
    }

    @Test
    @DisplayName("이름 안에 같은 글자가 여러 번 있으면 범위도 여러 개다")
    void repeatedHits() {
        // given
        SettingField echo = field("echo.word", "f.echo");
        SettingsCatalog catalog = new SettingsCatalog(List.of(contributing(section("echo", 1, echo))));
        SettingsRegistry.SettingsTexts texts = (section, key) -> key.equals("f.echo") ? "소리 소리" : key;

        // when
        List<SectionMatch> matches = catalog.search("소리", texts);

        // then
        assertThat(matches.get(0).fields().get(0).labelHits())
                .containsExactly(new TextRange(0, 2), new TextRange(3, 5));
    }

    @Test
    @DisplayName("걸린 것이 없으면 빈 목록이다")
    void noMatch() {
        // given
        SettingsCatalog catalog = new SettingsCatalog(List.of(contributing(APPEARANCE, TERMINAL)));

        // when · then
        assertThat(catalog.search("없는말", TEXT)).isEmpty();
    }
}
