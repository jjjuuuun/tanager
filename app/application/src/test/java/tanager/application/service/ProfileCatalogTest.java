package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.FakePlatformModule;
import tanager.application.port.out.InMemoryConfigRepository;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.ShellTool;
import tanager.application.port.out.ShellsConfig;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.Result;

class ProfileCatalogTest {
    private static final ShellProfile CMD = new ShellProfile(
            new ProfileId("cmd"),
            "cmd",
            ShellKind.CMD,
            new ShellEnvironment.Windows(),
            new LaunchTemplate("cmd.exe", List.of()),
            IntegrationMode.NONE);

    @Test
    @DisplayName("list 는 플랫폼이 찾은 셸을 돌려준다")
    void listReturnsPlatformShells() {
        // given
        FakePlatformModule platform = new FakePlatformModule(List.of(CMD));

        // when
        List<ShellProfile> shells = new ProfileCatalog(platform).list();

        // then
        assertThat(shells).containsExactly(CMD);
    }

    @Test
    @DisplayName("list 를 여러 번 불러도 셸 탐지는 한 번만 한다")
    void detectsOnlyOnce() {
        // given
        FakePlatformModule platform = new FakePlatformModule(List.of(CMD));
        ProfileCatalog catalog = new ProfileCatalog(platform);

        // when
        catalog.list();
        catalog.list();

        // then
        assertThat(platform.shellsCalls()).isEqualTo(1);
    }

    @Test
    @DisplayName("두 스레드가 동시에 list 를 불러도 셸 탐지는 한 번만 한다")
    void concurrentCallsDetectOnlyOnce() throws Exception {
        // given
        CountDownLatch release = new CountDownLatch(1);
        FakePlatformModule platform = new FakePlatformModule(List.of(CMD)).blockShellsUntil(release);
        ProfileCatalog catalog = new ProfileCatalog(platform);
        CompletableFuture<List<ShellProfile>> first = new CompletableFuture<>();
        CompletableFuture<List<ShellProfile>> second = new CompletableFuture<>();
        Thread detecting = Thread.ofPlatform().start(() -> first.complete(catalog.list()));
        await().atMost(Duration.ofSeconds(10)).until(() -> platform.shellsCalls() >= 1);

        // when — 두 번째 호출이 탐지를 기다리는 상태가 된 뒤에 탐지를 끝낸다
        Thread waiting = Thread.ofPlatform().start(() -> second.complete(catalog.list()));
        await().atMost(Duration.ofSeconds(10)).until(() -> isParked(waiting));
        release.countDown();
        detecting.join(Duration.ofSeconds(10));
        waiting.join(Duration.ofSeconds(10));

        // then
        assertThat(first).isCompletedWithValue(List.of(CMD));
        assertThat(second).isCompletedWithValue(List.of(CMD));
        assertThat(platform.shellsCalls()).isEqualTo(1);
    }

    @Test
    @DisplayName("셸 탐지가 예외로 끝나면 그 뒤의 list 도 다시 탐지하지 않고 IllegalStateException 이다")
    void detectionFailureIsCached() {
        // given
        FakePlatformModule platform =
                new FakePlatformModule(List.of(CMD)).failShellsWith(new IllegalArgumentException("탐지 실패"));
        ProfileCatalog catalog = new ProfileCatalog(platform);

        // when / then
        assertThatThrownBy(catalog::list).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(catalog::list).isInstanceOf(IllegalStateException.class);
        assertThat(platform.shellsCalls()).isEqualTo(1);
    }

    @Test
    @DisplayName("탐지를 기다리던 스레드가 인터럽트되어도 결과를 받고 인터럽트 표시는 남는다")
    void interruptedWaiterStillGetsResultAndKeepsFlag() throws Exception {
        // given
        CountDownLatch release = new CountDownLatch(1);
        FakePlatformModule platform = new FakePlatformModule(List.of(CMD)).blockShellsUntil(release);
        ProfileCatalog catalog = new ProfileCatalog(platform);
        Thread detecting = Thread.ofPlatform().start(catalog::list);
        await().atMost(Duration.ofSeconds(10)).until(() -> platform.shellsCalls() >= 1);
        CompletableFuture<List<ShellProfile>> result = new CompletableFuture<>();
        AtomicBoolean interruptedAfter = new AtomicBoolean();
        Thread waiting = Thread.ofPlatform().start(() -> {
            result.complete(catalog.list());
            interruptedAfter.set(Thread.currentThread().isInterrupted());
        });
        await().atMost(Duration.ofSeconds(10)).until(() -> isParked(waiting));

        // when
        waiting.interrupt();
        release.countDown();
        waiting.join(Duration.ofSeconds(10));
        detecting.join(Duration.ofSeconds(10));

        // then
        assertThat(result).isCompletedWithValue(List.of(CMD));
        assertThat(interruptedAfter).isTrue();
    }

    @Test
    @DisplayName("이미 인터럽트된 스레드가 불러도 결과를 받고 인터럽트 표시는 남는다")
    void alreadyInterruptedCallerKeepsFlag() {
        // given
        ProfileCatalog catalog = new ProfileCatalog(new FakePlatformModule(List.of(CMD)));
        Thread.currentThread().interrupt();
        try {
            // when
            List<ShellProfile> shells = catalog.list();

            // then
            assertThat(shells).containsExactly(CMD);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    private static boolean isParked(Thread thread) {
        Thread.State state = thread.getState();
        return state == Thread.State.WAITING || state == Thread.State.BLOCKED;
    }

    private static InMemoryConfigRepository configWith(Map<ShellTool, String> executables) {
        InMemoryConfigRepository config = new InMemoryConfigRepository();
        choose(config, executables);
        return config;
    }

    private static void choose(InMemoryConfigRepository config, Map<ShellTool, String> executables) {
        config.willLoad(
                Result.ok(new LoadedConfig(AppConfig.defaults().withShells(new ShellsConfig(executables)), List.of())));
    }

    @Test
    @DisplayName("설정의 셸 실행 파일 위치로 탐지하고, 위치가 바뀌었을 때만 다음 list 가 다시 탐지한다(#328)")
    void detectsAgainWhenExecutablesChange() {
        // given
        FakePlatformModule platform = new FakePlatformModule(List.of(CMD));
        Map<ShellTool, String> first = Map.of(ShellTool.CMD, "D:\\a\\cmd.exe");
        Map<ShellTool, String> second = Map.of(ShellTool.CMD, "D:\\b\\cmd.exe");
        InMemoryConfigRepository config = configWith(first);
        ProfileCatalog catalog = new ProfileCatalog(platform, config);

        // when
        catalog.list();
        catalog.list();
        choose(config, second);
        catalog.list();
        catalog.list();

        // then
        assertThat(platform.chosenExecutables()).containsExactly(first, second);
    }

    @Test
    @DisplayName("설정을 읽지 못하면 마지막 탐지를 그대로 쓰고, 처음부터 읽지 못하면 자동으로 찾는다(#328)")
    void keepsDetectionWhenConfigIsUnreadable() {
        // given
        FakePlatformModule platform = new FakePlatformModule(List.of(CMD));
        Map<ShellTool, String> chosen = Map.of(ShellTool.CMD, "D:\\a\\cmd.exe");
        InMemoryConfigRepository config = configWith(chosen);
        ProfileCatalog catalog = new ProfileCatalog(platform, config);
        catalog.list();

        // when
        config.willLoad(Result.err(new ConfigError.Unreadable("깨짐")));
        catalog.list();
        new ProfileCatalog(platform, config).list();

        // then
        assertThat(platform.chosenExecutables()).containsExactly(chosen, Map.of());
    }
}
