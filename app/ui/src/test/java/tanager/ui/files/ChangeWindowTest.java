package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Dimension;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 바뀐 내용 창의 주인과 크기(#374). 창을 띄우지 않는다 — 주인 찾기는 컴포넌트 대신 이름 사슬로 본다. */
class ChangeWindowTest {
    // 이름 → 부모. "frame" 만 창이다
    private static final Map<String, String> PARENTS = Map.of("button", "panel", "panel", "frame");

    private static Optional<String> owner(String parent) {
        return ChangeWindow.owner(parent, name -> name.equals("frame"), PARENTS::get);
    }

    @Test
    @DisplayName("창 안의 컴포넌트를 넘기면 그 창이, 창 자신을 넘기면 그 창 그대로가 주인이다(560ac99 회귀)")
    void ownerIsTheWindowItself() {
        assertThat(owner("button")).contains("frame");
        assertThat(owner("frame")).contains("frame");
        assertThat(owner("loose")).isEmpty();
    }

    @Test
    @DisplayName("크기는 주인의 75% 이고 640×400 보다 작아지지 않는다. 주인이 없으면 최소 크기다")
    void sizeFollowsOwner() {
        assertThat(ChangeWindow.size(Optional.of(new Dimension(2000, 1200)))).isEqualTo(new Dimension(1500, 900));
        assertThat(ChangeWindow.size(Optional.of(new Dimension(700, 500)))).isEqualTo(new Dimension(640, 400));
        assertThat(ChangeWindow.size(Optional.empty())).isEqualTo(new Dimension(640, 400));
    }

    @ParameterizedTest
    @ValueSource(strings = {"messages.properties", "messages_ko.properties"})
    @DisplayName("창 제목은 파일 이름({0})으로 시작하지 않는다 — 제목 줄(FlatTitlePane)은 <html> 로 시작하는 제목을 HTML 로 그린다")
    void titleDoesNotStartWithFileName(String bundle) throws IOException {
        Properties messages = new Properties();
        try (InputStream in = ChangeWindowTest.class.getResourceAsStream("/tanager/ui/i18n/" + bundle)) {
            messages.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }

        assertThat(messages.getProperty("changes.title")).isNotBlank().doesNotStartWith("{0}");
    }
}
