package tanager.domain.monitor;

import java.util.Objects;
import java.util.Optional;

/**
 * WSL 배포판 하나에서 본 VM CPU · 메모리와 그 배포판 {@code /} 의 디스크(FR-MON-02).
 *
 * @param vmMemory WSL VM 메모리(사용 / 한도 — {@code .wslconfig} 의 memory 가 반영된 {@code MemTotal})
 * @param rootDisk 배포판 {@code /} 의 디스크
 * @param cpuLoad VM 안에서 본 CPU 사용률(0~1, #295). 앞 표본과의 차이로 재므로 첫 표본에는 없다({@link CpuTicks})
 */
public record WslUsage(String distro, Usage vmMemory, Usage rootDisk, Optional<Double> cpuLoad) {

    public WslUsage {
        Objects.requireNonNull(distro, "distro");
        Objects.requireNonNull(vmMemory, "vmMemory");
        Objects.requireNonNull(rootDisk, "rootDisk");
        if (distro.isBlank()) {
            throw new IllegalArgumentException("배포판 이름이 비어 있다");
        }
        Objects.requireNonNull(cpuLoad, "cpuLoad");
        cpuLoad.ifPresent(CpuWindow::requireLoad);
    }

    /** CPU 사용률을 아직 모르는(첫 표본) 값. */
    public WslUsage(String distro, Usage vmMemory, Usage rootDisk) {
        this(distro, vmMemory, rootDisk, Optional.empty());
    }
}
