package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import tanager.domain.history.OsFamily;

/**
 * 공급자 리소스의 위치 표(#251) — {@code <이름>[.<OS 계열>] = 후보 | 후보 …}. 형식은 리소스 머리말에 있다. 불변이다.
 */
final class LocationTable {
    private static final String ENV_PREFIX = "env:";

    private final Map<String, List<String>> entries;

    private LocationTable(Map<String, List<String>> entries) {
        this.entries = Map.copyOf(entries);
    }

    /** {@link LocationTable} 옆의 리소스. 없거나 못 읽으면 버그다(번들한 파일). */
    static LocationTable load(String resource) {
        try (InputStream in = LocationTable.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("위치 표가 없다: " + resource);
            }
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                Properties properties = new Properties();
                properties.load(reader);
                Map<String, List<String>> entries = new TreeMap<>();
                for (String key : properties.stringPropertyNames()) {
                    entries.put(key, candidates(properties.getProperty(key)));
                }
                return new LocationTable(entries);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> candidates(String value) {
        List<String> out = new ArrayList<>();
        for (String candidate : value.split("\\|", -1)) {
            String trimmed = candidate.strip();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return List.copyOf(out);
    }

    /** 그 계열의 후보 — {@code key.<계열>} 이 있으면 그것, 없으면 {@code key}. */
    Optional<List<String>> candidates(String key, OsFamily family) {
        List<String> own = entries.get(key + "." + family.id());
        return Optional.ofNullable(own != null ? own : entries.get(key));
    }

    /** 표가 쓰는 환경 변수 이름({@code ${env:<이름>}}), 이름 순. */
    Set<String> environmentVariables() {
        Set<String> names = new TreeSet<>();
        for (List<String> candidates : entries.values()) {
            for (String candidate : candidates) {
                for (Template.Part part : Template.parse(candidate).orElse(List.of())) {
                    if (part instanceof Template.Part.Variable(String name) && name.startsWith(ENV_PREFIX)) {
                        names.add(name.substring(ENV_PREFIX.length()));
                    }
                }
            }
        }
        return Set.copyOf(names);
    }

    /** {@code ${이름}} 이 든 글자. */
    static final class Template {
        private Template() {}

        /** 글자 조각 또는 변수. */
        sealed interface Part {
            record Text(String text) implements Part {}

            record Variable(String name) implements Part {}
        }

        /** 조각들. 닫히지 않은 {@code ${} · 빈 이름이면 empty. */
        static Optional<List<Part>> parse(String template) {
            List<Part> parts = new ArrayList<>();
            int at = 0;
            while (at < template.length()) {
                int open = template.indexOf("${", at);
                if (open < 0) {
                    parts.add(new Part.Text(template.substring(at)));
                    break;
                }
                if (open > at) {
                    parts.add(new Part.Text(template.substring(at, open)));
                }
                int close = template.indexOf('}', open + 2);
                if (close < 0 || close == open + 2) {
                    return Optional.empty();
                }
                parts.add(new Part.Variable(template.substring(open + 2, close)));
                at = close + 1;
            }
            return Optional.of(List.copyOf(parts));
        }
    }
}
