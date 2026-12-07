package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.ConversationId;
import tanager.domain.toolkit.ContextUsage;
import tools.jackson.core.JsonParser;

/**
 * 사용자의 상태줄 스크립트가 대화마다 남긴 컨텍스트 파일({@code <폴더>/<세션 ID>.json}, #376 — {@link UsageScripts} 의 컨텍스트 줄)을 읽는다. 그
 * 대화의 파일 하나만 연다 — 로그인 정보 · Claude 설정은 읽지 않는다. {@code session_id} 가 그 대화와 같고 {@code context_window.used_percentage}
 * 가 수일 때만 값이 있다(이른 때의 null · 깨진 파일 · 쓰는 중이면 없음). 나머지 값은 건너뛰어 문자열로 만들지 않는다.
 */
final class ContextFiles {
    // 실제 파일은 300 바이트 안팎이다
    private static final long MAX_BYTES = 64 * 1024;

    private final FileOpener opener;

    ContextFiles(FileOpener opener) {
        this.opener = Objects.requireNonNull(opener, "opener");
    }

    /** {@code dir} 의 그 대화 값. 없거나 읽지 못하면 empty — 예외를 던지지 않는다. */
    Optional<ContextUsage> read(Path dir, ConversationId id) {
        // ID 는 [A-Za-z0-9_-] 라 파일 이름으로 써도 폴더를 벗어나지 않는다
        Path file = dir.resolve(id.value() + ".json");
        try (InputStream in = new BoundedInputStream(opener.open(file), MAX_BYTES)) {
            return StreamingJson.object(in, p -> usage(p, id)).value().flatMap(found -> found);
        } catch (IOException | RuntimeException e) {
            // 파일 없음(값을 아직 남기지 않음) · 쓰는 중 · 깨짐 · 너무 큼 — 내용이 들 수 있어 남기지 않는다
            return Optional.empty();
        }
    }

    private static Optional<ContextUsage> usage(JsonParser p, ConversationId id) {
        Optional<String> session = Optional.empty();
        Optional<Double> percent = Optional.empty();
        for (String key = p.nextName(); key != null; key = p.nextName()) {
            p.nextToken();
            switch (key) {
                case "session_id" -> session = StreamingJson.string(p);
                case "context_window" -> percent = percent(p);
                default -> p.skipChildren();
            }
        }
        if (!session.equals(Optional.of(id.value()))) {
            return Optional.empty();
        }
        return percent.filter(Double::isFinite).map(ContextUsage::ofPercent);
    }

    private static Optional<Double> percent(JsonParser p) {
        if (!StreamingJson.enterObject(p)) {
            return Optional.empty();
        }
        Optional<Double> percent = Optional.empty();
        for (String key = p.nextName(); key != null; key = p.nextName()) {
            p.nextToken();
            if (key.equals("used_percentage")) {
                percent = StreamingJson.number(p).map(Double::valueOf);
            } else {
                p.skipChildren();
            }
        }
        return percent;
    }
}
