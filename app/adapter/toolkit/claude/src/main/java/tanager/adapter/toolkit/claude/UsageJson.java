package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.io.InputStream;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.UsageLimit;
import tools.jackson.core.JsonParser;

/**
 * 상태줄 입력 JSON 에서 {@code rate_limits} 의 5시간 · 주간 한도만 읽는다(#326). 나머지 값(대화 id · 경로 …)은 건너뛰어 문자열로 만들지 않는다. 모르는
 * 모양의 한도는 없는 것으로 본다.
 */
final class UsageJson {
    /** 상태줄 입력은 수 KB 다. 이보다 크면 다른 파일이다. */
    private static final long MAX_BYTES = 1024 * 1024;

    private UsageJson() {}

    /** 한도들(기간 순, 없으면 빈 목록). 형식이 틀리면 err. 스트림을 닫는다. */
    static Result<List<UsageLimit>, FormatError> read(InputStream raw) throws IOException {
        try (InputStream in = new BoundedInputStream(raw, MAX_BYTES)) {
            return StreamingJson.object(in, UsageJson::limits);
        }
    }

    private static List<UsageLimit> limits(JsonParser p) {
        Map<UsageLimit.Window, UsageLimit> found = new EnumMap<>(UsageLimit.Window.class);
        for (String key = p.nextName(); key != null; key = p.nextName()) {
            p.nextToken();
            if (key.equals("rate_limits") && StreamingJson.enterObject(p)) {
                for (String name = p.nextName(); name != null; name = p.nextName()) {
                    p.nextToken();
                    Optional<UsageLimit.Window> window = window(name);
                    if (window.isEmpty()) {
                        p.skipChildren();
                    } else {
                        limit(window.get(), p).ifPresent(limit -> found.put(limit.window(), limit));
                    }
                }
            } else if (!key.equals("rate_limits")) {
                p.skipChildren();
            }
        }
        return new ArrayList<>(found.values());
    }

    private static Optional<UsageLimit.Window> window(String name) {
        return switch (name) {
            case "five_hour" -> Optional.of(UsageLimit.Window.FIVE_HOUR);
            case "seven_day" -> Optional.of(UsageLimit.Window.SEVEN_DAY);
            default -> Optional.empty();
        };
    }

    private static Optional<UsageLimit> limit(UsageLimit.Window window, JsonParser p) {
        if (!StreamingJson.enterObject(p)) {
            return Optional.empty();
        }
        Optional<Double> percent = Optional.empty();
        Optional<Instant> resets = Optional.empty();
        for (String key = p.nextName(); key != null; key = p.nextName()) {
            p.nextToken();
            switch (key) {
                case "used_percentage" -> percent = StreamingJson.number(p).map(Double::valueOf);
                case "resets_at" -> resets = StreamingJson.number(p).flatMap(UsageJson::instant);
                default -> p.skipChildren();
            }
        }
        Optional<Instant> resetsAt = resets;
        return percent.filter(Double::isFinite)
                .map(value -> new UsageLimit(window, Math.clamp(value / 100, 0.0, 1.0), resetsAt));
    }

    private static Optional<Instant> instant(String epochSeconds) {
        try {
            return Optional.of(Instant.ofEpochSecond((long) Double.parseDouble(epochSeconds)));
        } catch (DateTimeException e) {
            return Optional.empty();
        }
    }
}
