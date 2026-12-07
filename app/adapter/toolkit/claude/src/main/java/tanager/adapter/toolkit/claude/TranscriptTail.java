package tanager.adapter.toolkit.claude;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 대화 기록(JSONL) 끝부분에서 Claude Code {@code /rename} 이름을 찾는다(#377). {@code /rename} 은 {@code {"type":"custom-title",
 * "customTitle":…}} 줄을 덧붙이고 마지막 줄이 이긴다. Claude Code 는 세션을 마칠 때 이 줄을 끝에 다시 쓰므로 끝부분만 본다 — 공개 사양이 아니라 Claude
 * Code 2.1.337 이 쓰는 모양을 본 규칙이다(ADR-0020 개정). 이름 말고는 문자열로 만들지 않는다 — {@code "custom-title"} 이 든 줄만 해석한다.
 */
final class TranscriptTail {

    /** 끝에서 읽는 최대 바이트. 창에 걸쳐 잘린 첫 줄은 버린다. */
    static final int MAX_BYTES = 64 * 1024;

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String MARK = "\"custom-title\"";

    private TranscriptTail() {}

    /**
     * 크기 {@code size} 인 기록의 끝 {@link #MAX_BYTES} 에서 마지막 {@code custom-title} 줄의 원문 이름. 없으면 empty, 빈 이름이면 빈 글자(지웠다). 스트림은
     * 닫는다.
     */
    static Optional<String> customTitle(InputStream raw, long size) throws IOException {
        // 창 바로 앞 1바이트도 읽어 창이 줄 시작에 딱 맞는지 본다
        long skip = Math.max(0, size - MAX_BYTES - 1);
        try (InputStream in = raw) {
            skipFully(in, skip);
            InputStream window = new BoundedInputStream(in, MAX_BYTES + 1L);
            boolean cut = size > MAX_BYTES;
            if (cut && window.read() == '\n') {
                cut = false;
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(window, StandardCharsets.UTF_8));
            if (cut) {
                // 창이 줄 가운데에서 시작한다 — 잘린 조각을 해석하지 않는다
                reader.readLine();
            }
            Optional<String> last = Optional.empty();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                Optional<String> title = customTitleOf(line);
                if (title.isPresent()) {
                    last = title;
                }
            }
            return last;
        }
    }

    /** 한 줄이 {@code custom-title} 줄이면 그 원문 이름(빈 글자일 수 있다). 다른 줄은 해석하지 않는다. */
    static Optional<String> customTitleOf(String line) {
        return line.contains(MARK) ? title(line) : Optional.empty();
    }

    // 파일 스트림의 skip 은 자리만 옮긴다. 덜 건너뛰면(파일이 줄었다) 남은 것을 읽는다
    private static void skipFully(InputStream in, long count) throws IOException {
        long left = count;
        while (left > 0) {
            long skipped = in.skip(left);
            if (skipped <= 0) {
                return;
            }
            left -= skipped;
        }
    }

    private static Optional<String> title(String line) {
        try {
            JsonNode node = JSON.readTree(line);
            if (node == null || !node.isObject()) {
                return Optional.empty();
            }
            JsonNode type = node.get("type");
            JsonNode value = node.get("customTitle");
            if (type == null || !type.isString() || !type.stringValue().equals("custom-title")) {
                return Optional.empty();
            }
            return value != null && value.isString() ? Optional.of(value.stringValue()) : Optional.empty();
        } catch (JacksonException e) {
            return Optional.empty();
        }
    }
}
