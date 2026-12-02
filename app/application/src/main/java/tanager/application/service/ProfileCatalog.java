package tanager.application.service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import tanager.application.port.in.ListProfilesUseCase;
import tanager.application.port.out.ConfigRepository;
import tanager.application.port.out.PlatformModule;
import tanager.application.port.out.ShellTool;
import tanager.domain.session.ShellProfile;

/**
 * 플랫폼이 탐지한 셸 프로파일을 한 번만 탐지해 기억한다. 탐지는 외부 명령을 띄우므로 수 초가 걸릴 수 있다. 설정의 셸 실행 파일 위치(#328)가 바뀌었으면
 * 다음 {@link #list} 가 새 위치로 다시 탐지한다.
 *
 * <p>StateActor 가 없는 M2 의 메모이제이션이다(ADR-0009). 공유 상태는 마지막 탐지 하나뿐이고 이 객체의 monitor 가 지킨다.
 */
public final class ProfileCatalog implements ListProfilesUseCase {
    private final PlatformModule platform;
    private final Supplier<Optional<Map<ShellTool, String>>> chosen;
    private Optional<Detection> latest = Optional.empty();

    private record Detection(Map<ShellTool, String> chosen, Once<List<ShellProfile>> shells) {}

    /** 실행 파일을 모두 자동으로 찾는다. */
    public ProfileCatalog(PlatformModule platform) {
        this(platform, () -> Optional.of(Map.of()));
    }

    /** {@code config} 의 실행 파일 위치로 찾는다. 설정을 읽지 못하면 마지막 탐지를 그대로 쓴다(처음이면 자동). */
    public ProfileCatalog(PlatformModule platform, ConfigRepository config) {
        this(
                platform,
                () -> config.load()
                        .value()
                        .map(loaded -> loaded.config().shells().executables()));
    }

    private ProfileCatalog(PlatformModule platform, Supplier<Optional<Map<ShellTool, String>>> chosen) {
        this.platform = Objects.requireNonNull(platform, "platform");
        this.chosen = chosen;
    }

    @Override
    public List<ShellProfile> list() {
        return detection(chosen.get()).shells().get();
    }

    // 탐지 자체(수 초)는 monitor 밖에서 돈다 — 여기서는 어느 탐지를 쓸지만 정한다
    private synchronized Detection detection(Optional<Map<ShellTool, String>> wanted) {
        if (latest.isPresent() && wanted.map(latest.get().chosen()::equals).orElse(true)) {
            return latest.get();
        }
        Map<ShellTool, String> executables = wanted.orElse(Map.of());
        Detection next = new Detection(
                executables,
                new Once<>(
                        () -> List.copyOf(platform.shells(executables)), "셸 탐지가 예외로 끝났다(PlatformModule.shells 계약 위반)"));
        latest = Optional.of(next);
        return next;
    }
}
