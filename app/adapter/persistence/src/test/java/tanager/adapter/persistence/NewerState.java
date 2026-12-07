package tanager.adapter.persistence;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * 상위 버전(지금 버전 + 1) state.json 픽스처. 파일({@code /state/newer*.json})의 {@code schemaVersion} 값은 자리만 차지하고, 읽을 때 {@link
 * Migrations#CURRENT} + 1 로 바꾼다 — 버전을 올릴 때마다 픽스처 이름 · 값을 고치지 않게(#377).
 */
final class NewerState {

    /** 상위 버전. */
    static final long VERSION = Migrations.CURRENT + 1;

    private NewerState() {}

    /** {@code /state/<name>} 의 첫 {@code schemaVersion} 값을 {@link #VERSION} 으로 바꾼 글자. */
    static String fixture(String name) {
        try (InputStream in = NewerState.class.getResourceAsStream("/state/" + name)) {
            if (in == null) {
                throw new IllegalStateException("픽스처가 없다: " + name);
            }
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            String replaced = text.replaceFirst("\"schemaVersion\"\\s*:\\s*\\d+", "\"schemaVersion\": " + VERSION);
            if (replaced.equals(text) && !text.contains("\"schemaVersion\": " + VERSION)) {
                throw new IllegalStateException("schemaVersion 이 없다: " + name);
            }
            return replaced;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** {@link #fixture} 의 UTF-8 바이트. */
    static byte[] bytes(String name) {
        return fixture(name).getBytes(StandardCharsets.UTF_8);
    }
}
