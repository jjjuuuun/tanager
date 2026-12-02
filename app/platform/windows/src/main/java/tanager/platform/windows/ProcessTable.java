package tanager.platform.windows;

import java.time.Instant;
import java.util.Optional;

/** 살아 있는 Windows 프로세스 조회. 블로킹, 예외를 던지지 않는다. */
interface ProcessTable {

    /** 살아 있는 프로세스 하나. 시작 시각 · 부모는 권한이 없으면 모른다. */
    record Entry(Optional<Instant> started, Optional<Long> parent) {}

    /** {@code pid} 의 프로세스. 없거나 끝났으면 empty. */
    Optional<Entry> find(long pid);

    /** {@link ProcessHandle} 로 본다. */
    static ProcessTable system() {
        return pid -> ProcessHandle.of(pid)
                .filter(ProcessHandle::isAlive)
                .map(handle ->
                        new Entry(handle.info().startInstant(), handle.parent().map(ProcessHandle::pid)));
    }
}
