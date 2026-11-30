package tanager.ui.i18n;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 화면 문구에 개발자 용어가 없다(#269). 사용자가 v0.5.0 에서 "거르기" · "schemaVersion" · "상태 파일" 을 알아보지 못했다. */
class PlainWordingTest {
    private static final String DIR = "/tanager/ui/i18n/";

    // 두 언어 모두에 적용한다 — 영어 번들에 한국어 용어가, 한국어 번들에 영어 용어가 섞여도 잡게
    private static final List<Pattern> JARGON = List.of(
            // 저장 · 내부 구조
            Pattern.compile("schemaVersion", Pattern.CASE_INSENSITIVE),
            Pattern.compile("상태 파일"),
            Pattern.compile("\\bstate file\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("잠금 파일"),
            Pattern.compile("\\block file\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("저장소"),
            Pattern.compile("\\bthe store\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("지문"),
            Pattern.compile("\\bfingerprint", Pattern.CASE_INSENSITIVE),
            Pattern.compile("스탬프"),
            Pattern.compile("\\bstamp", Pattern.CASE_INSENSITIVE),
            Pattern.compile("스트림"),
            Pattern.compile("\\bstream\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("모듈"),
            Pattern.compile("\\bmodule\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("번들"),
            Pattern.compile("\\bbundled?\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("Monospaced"),
            Pattern.compile("Exception"),
            // 도구함
            Pattern.compile("공급자"),
            Pattern.compile("\\bprovider", Pattern.CASE_INSENSITIVE),
            Pattern.compile("거르기"),
            Pattern.compile("\\bfilter", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bshadowed\\b", Pattern.CASE_INSENSITIVE),
            // 셸 · 터미널 · 상태줄
            Pattern.compile("프로파일"),
            Pattern.compile("\\bprofile", Pattern.CASE_INSENSITIVE),
            Pattern.compile("글리프"),
            Pattern.compile("\\bglyph", Pattern.CASE_INSENSITIVE),
            Pattern.compile("지표"),
            Pattern.compile("\\bmetrics?\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("임계값"),
            Pattern.compile("\\bthreshold", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bVM\\b"),
            Pattern.compile("\\bglob\\b", Pattern.CASE_INSENSITIVE));

    private static Properties load(String file) throws IOException {
        try (InputStream in = PlainWordingTest.class.getResourceAsStream(DIR + file)) {
            assertThat(in).as(file).isNotNull();
            Properties properties = new Properties();
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return properties;
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {"messages.properties", "messages_ko.properties", "settings.properties", "settings_ko.properties"
            })
    @DisplayName("화면 문구(설정 창 글자 포함, #274)에 개발자 용어(schemaVersion · 상태 파일 · 거르기 · 공급자 등)가 없다")
    void bundleValuesHaveNoJargon(String file) throws IOException {
        // given
        Properties bundle = load(file);

        // when
        List<String> found = new ArrayList<>();
        for (String key : bundle.stringPropertyNames()) {
            String value = bundle.getProperty(key);
            for (Pattern jargon : JARGON) {
                if (jargon.matcher(value).find()) {
                    found.add(key + " = " + value + "  ← " + jargon.pattern());
                }
            }
        }

        // then
        assertThat(found).as(file).isEmpty();
    }

    @Test
    @DisplayName("도구함 찾기 칸의 자리표시 글자는 '찾기 (Ctrl+F)' · 'Find (Ctrl+F)' 다")
    void toolkitSearchPlaceholderSaysFind() {
        // when
        String ko = Messages.of(Locale.KOREAN).text(Msg.TOOLKIT_FILTER_PLACEHOLDER);
        String en = Messages.of(Locale.ENGLISH).text(Msg.TOOLKIT_FILTER_PLACEHOLDER);

        // then
        assertThat(ko).isEqualTo("찾기 (Ctrl+F)");
        assertThat(en).isEqualTo("Find (Ctrl+F)");
    }
}
