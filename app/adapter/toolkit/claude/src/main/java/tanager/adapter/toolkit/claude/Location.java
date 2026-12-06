package tanager.adapter.toolkit.claude;

import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.WorkspacePath;

/** 같은 파일 · 폴더의 두 이름 — 그 환경의 경로({@code env}, 항목 원본으로 보인다)와 앱이 읽을 경로({@code host}). */
record Location(WorkspacePath env, Path host) {
    Location {
        Objects.requireNonNull(env, "env");
        Objects.requireNonNull(host, "host");
    }

    /**
     * 아래 이름 하나. 그 환경의 경로로 만들 수 없는 이름(큰따옴표 등)이면 empty. {@code /} 로 잇는다 — Windows 경로는 {@link WorkspacePath} 가
     * {@code \} 로 바꾸고, 겹친 구분자(루트 아래)는 정규화가 지운다. 환경 종류로 분기하지 않는다(#251).
     */
    Optional<Location> child(String name) {
        return WorkspacePath.of(env.env(), env.path() + "/" + name)
                .value()
                .map(child -> new Location(child, host.resolve(name)));
    }

    /** 같은 폴더의 다른 이름 하나. 폴더가 없거나(루트) 그 이름을 그 환경의 경로로 만들 수 없으면 empty. */
    Optional<Location> sibling(String name) {
        Path parent = host.getParent();
        if (parent == null) {
            return Optional.empty();
        }
        return env.parent().flatMap(dir -> new Location(dir, parent).child(name));
    }

    /** 마지막 이름(앱이 읽는 쪽). */
    String name() {
        Path last = host.getFileName();
        return last == null ? host.toString() : last.toString();
    }
}
