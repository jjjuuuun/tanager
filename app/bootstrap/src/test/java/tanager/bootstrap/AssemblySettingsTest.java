package tanager.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.in.SettingsRegistry;
import tanager.application.port.out.DirectUiDispatcher;
import tanager.application.port.out.FakePlatformModule;
import tanager.application.port.out.ScriptedPtyLauncher;
import tanager.application.port.out.SettingsSection;
import tanager.application.port.out.TerminalScheme;

/**
 * 조립이 설정 레지스트리를 앱 섹션 + {@code ServiceLoader} 로 찾은 기여자들로 만든다(#274 확장 증명). 기여자는 화면(키 섹션) · Claude 어댑터(위치 섹션) ·
 * 테스트 리소스로 등록한 {@link EchoSettingsContributor}.
 */
class AssemblySettingsTest {
    private static final SettingsRegistry.SettingsTexts KEYS_AS_TEXT = (section, key) -> key;

    @TempDir
    Path appData;

    private final List<Assembly> assemblies = new ArrayList<>();

    @AfterEach
    void shutdownAssemblies() {
        assemblies.forEach(Assembly::shutdown);
    }

    private Assembly assemble() {
        FakePlatformModule platform = new FakePlatformModule(List.of()).withAppData(appData);
        Assembly assembly = Assembly.assemble(platform, new ScriptedPtyLauncher(), new DirectUiDispatcher());
        assemblies.add(assembly);
        return assembly;
    }

    @Test
    @DisplayName("앱 섹션 여덟 개 · Claude 위치 섹션 · 등록된 테스트 섹션이 순서대로 있다")
    void sectionsFromCoreAndContributors() {
        // when
        List<String> ids = assemble().settingsRegistry().sections().stream()
                .map(SettingsSection::id)
                .toList();

        // then
        assertThat(ids)
                .containsExactly(
                        "general",
                        "appearance",
                        "terminal",
                        "shell",
                        "keys",
                        "toolkit",
                        "toolkit.claude-code",
                        "history",
                        "status",
                        EchoSettingsContributor.SECTION);
    }

    @Test
    @DisplayName("등록된 테스트 섹션은 찾기에도 나온다 — 별칭으로 찾으면 그 섹션만 남는다")
    void contributedSectionIsSearchable() {
        // when
        List<SettingsRegistry.SectionMatch> matches =
                assemble().settingsRegistry().search(EchoSettingsContributor.ALIAS, KEYS_AS_TEXT);

        // then
        assertThat(matches).extracting(m -> m.section().id()).containsExactly(EchoSettingsContributor.SECTION);
    }

    @Test
    @DisplayName("사용자 색 구성표는 앱 폴더의 schemes/ 에서 읽는다")
    void userSchemesFromAppData() throws IOException {
        // given
        Files.createDirectories(appData.resolve("schemes"));
        String ansi = "[" + String.join(", ", java.util.Collections.nCopies(16, "\"#445566\"")) + "]";
        Files.writeString(
                appData.resolve("schemes").resolve("dusk.json"),
                "{\"name\": \"Dusk\", \"kind\": \"dark\", \"foreground\": \"#DDDDDD\", \"background\": \"#101010\","
                        + " \"selection\": \"#333333\", \"ansi\": " + ansi + "}",
                StandardCharsets.UTF_8);

        // when
        List<TerminalScheme> schemes = assemble().colorSchemes().userSchemes();

        // then
        assertThat(schemes).extracting(TerminalScheme::id).containsExactly("dusk");
    }
}
