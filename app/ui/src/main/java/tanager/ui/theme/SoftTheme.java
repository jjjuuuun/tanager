package tanager.ui.theme;

import com.formdev.flatlaf.FlatLaf;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import tanager.application.port.out.Theme;

/** 번들된 소프트 테마 두 개. 색은 각 리소스 파일에만 있다. */
public enum SoftTheme {
    DARK("themes/soft-dark.properties", true),
    LIGHT("themes/soft-light.properties", false);

    private final String resource;
    private final boolean dark;

    SoftTheme(String resource, boolean dark) {
        this.resource = resource;
        this.dark = dark;
    }

    /** 화면에 쓸 테마(설정 + OS, #184)의 소프트 테마(#185). */
    public static SoftTheme of(Theme theme) {
        return switch (theme) {
            case DARK -> DARK;
            case LIGHT -> LIGHT;
        };
    }

    /** 이 테마를 까는 새 LaF. */
    public FlatLaf lookAndFeel() {
        return switch (this) {
            case DARK -> new SoftDarkLaf();
            case LIGHT -> new SoftLightLaf();
        };
    }

    /** 클래스패스 리소스 경로. */
    public String resource() {
        return resource;
    }

    public boolean dark() {
        return dark;
    }

    /** 테마 파일의 색 변수(대비 검사용). */
    ThemeFile load() {
        try (InputStream in = open()) {
            return ThemeFile.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(resource, e);
        }
    }

    /** FlatLaf 에 넘길 전체 속성: 여백 기준(두 테마 공통, #306) 위에 이 테마 파일. 파일은 UTF-8(주석에 한글). */
    Properties properties() {
        Properties properties = load(Spacing.RESOURCE);
        properties.putAll(load(resource));
        return properties;
    }

    /** 클래스패스의 속성 파일 하나(UTF-8). */
    static Properties load(String path) {
        try (Reader reader = new InputStreamReader(open(path), StandardCharsets.UTF_8)) {
            Properties properties = new Properties();
            properties.load(reader);
            return properties;
        } catch (IOException e) {
            throw new UncheckedIOException(path, e);
        }
    }

    private InputStream open() throws IOException {
        return open(resource);
    }

    private static InputStream open(String path) throws IOException {
        InputStream in = SoftTheme.class.getClassLoader().getResourceAsStream(path);
        if (in == null) {
            throw new IOException("테마 리소스 없음: " + path);
        }
        return in;
    }
}
