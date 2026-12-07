package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 계정에서 받은 것이 든 버킷 폴더 고르기(#389). Claude Code 는 {@code skills/synced/} · {@code plugins/synced/} 아래에 로그인한
 * 계정마다 폴더 하나를 두고(이 PC 에서 확인한 이름은 {@code <조직 ID>_<계정 ID>}), 동기화를 마칠 때마다 그 안의 {@value #ROUND} 를 새로 쓴다.
 * 여럿이면 가장 최근에 동기화를 마친 폴더가 지금 계정이다 — {@code ~/.claude.json} 의 계정 정보는 읽지 않는다(개인 정보 · 수십 MB).
 */
final class SyncedBuckets {

    static final String ROUND = ".last-complete-round";

    private SyncedBuckets() {}

    /** {@code synced} 아래의 지금 버킷. 없으면 empty. 같은 시각이면 이름순 앞의 것. */
    static Optional<Location> current(Collector out, Location synced) {
        List<Location> buckets = new ArrayList<>();
        for (Location dir : out.list(synced)) {
            if (!dir.name().startsWith(".") && Files.isDirectory(dir.host())) {
                buckets.add(dir);
            }
        }
        if (buckets.size() <= 1) {
            return buckets.stream().findFirst();
        }
        Location best = buckets.getFirst();
        Instant bestAt = finished(out, best);
        for (Location bucket : buckets.subList(1, buckets.size())) {
            Instant at = finished(out, bucket);
            if (at.isAfter(bestAt)) {
                best = bucket;
                bestAt = at;
            }
        }
        return Optional.of(best);
    }

    // 동기화를 마친 시각. 표시 파일이 없으면 가장 이른 시각
    private static Instant finished(Collector out, Location bucket) {
        Optional<Path> round = bucket.child(ROUND).map(Location::host).filter(out::exists);
        if (round.isEmpty()) {
            return Instant.MIN;
        }
        try {
            return Files.getLastModifiedTime(round.get()).toInstant();
        } catch (IOException e) {
            return Instant.MIN;
        }
    }
}
