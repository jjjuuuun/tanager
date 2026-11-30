package tanager.application.port.out;

import java.util.ArrayList;
import java.util.List;
import tanager.domain.session.ProfileId;

/**
 * config.json 안의 키 경로 — 바깥 객체부터 차례로 연 키들(#272). 프로파일 id 처럼 마디에 점이 들어갈 수 있어 문자열 하나가 아니라 마디
 * 목록이다. 배열 안은 가리키지 않는다.
 */
public record ConfigPath(List<String> keys) implements Comparable<ConfigPath> {
    /** 기본 프로파일({@code defaultProfile}). */
    public static final ConfigPath DEFAULT_PROFILE = new ConfigPath(List.of("defaultProfile"));

    public ConfigPath {
        keys = List.copyOf(keys);
        if (keys.isEmpty()) {
            throw new IllegalArgumentException("키 경로가 비었다");
        }
    }

    public static ConfigPath of(String first, String... rest) {
        List<String> keys = new ArrayList<>(rest.length + 1);
        keys.add(first);
        keys.addAll(List.of(rest));
        return new ConfigPath(keys);
    }

    /** {@code profiles.<id>.startDir}. */
    public static ConfigPath startDir(ProfileId profile) {
        return of("profiles", profile.value(), "startDir");
    }

    // 사전순, 앞마디가 같으면 짧은 쪽이 먼저 — 바깥 키를 먼저 고치게 된다
    @Override
    public int compareTo(ConfigPath other) {
        int common = Math.min(keys.size(), other.keys.size());
        for (int i = 0; i < common; i++) {
            int order = keys.get(i).compareTo(other.keys.get(i));
            if (order != 0) {
                return order;
            }
        }
        return Integer.compare(keys.size(), other.keys.size());
    }

    @Override
    public String toString() {
        return String.join(".", keys);
    }
}
