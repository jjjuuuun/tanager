package tanager.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.Location;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 실제 제품 코드(테스트 클래스 제외)에 아키텍처 규칙을 건다. */
class ArchitectureTest {
    private static final String BASE = "tanager";
    private static JavaClasses production;

    @BeforeAll
    static void importProductionClasses() {
        production = new ClassFileImporter()
                .withImportOption(ArchitectureTest::isProductionCode)
                .importPackages(BASE);
    }

    /**
     * 제품 모듈의 jar(tanager-*.jar, ADR-0008)와 클래스 디렉터리는 넣고, 외부 라이브러리 jar 와 테스트 산출물은 뺀다.
     *
     * <p>Gradle 은 다른 프로젝트를 런타임 클래스패스에 jar 로 넣는다 — {@code DO_NOT_INCLUDE_JARS} 를 쓰면 제품 코드가 통째로
     * 빠진다. {@code DO_NOT_INCLUDE_TESTS} 는 {@code build/classes/...} 만 알아보고 WSL 의 {@code build/wsl/classes/...} 를
     * 놓쳐서, 테스트 산출물은 경로 조각으로 직접 거른다.
     */
    private static boolean isProductionCode(Location location) {
        boolean ours = !location.isJar() || location.contains("/tanager-");
        boolean testOutput = location.contains("/classes/java/test/")
                || location.contains("/classes/java/testFixtures/")
                || location.contains("test-fixtures")
                || location.contains("/archfixture/");
        return ours && !testOutput;
    }

    @Test
    @DisplayName("규칙이 공허하게 통과하지 않도록 실제 제품 클래스를 import 하고 테스트 클래스는 뺀다")
    void importsRealProductionClassesOnly() {
        assertThat(production.stream().map(JavaClass::getName))
                // 제품 모듈마다 대표 하나 — toolkit 쓰기 금지 규칙이 공허하지 않게 Collector(유일한 파일 읽기 경로)도 본다
                .contains(
                        "tanager.domain.shared.Result",
                        "tanager.application.port.out.PlatformModule",
                        "tanager.adapter.pty.Pty4jLauncher",
                        "tanager.adapter.persistence.JsonStateRepository",
                        "tanager.adapter.toolkit.claude.Collector",
                        "tanager.platform.windows.WindowsPlatformModule",
                        "tanager.platform.macos.MacPlatformModule",
                        "tanager.ui.SwingUi",
                        "tanager.bootstrap.TanagerApp")
                .noneMatch(name -> name.startsWith(BASE + ".archfixture."))
                .noneMatch(name -> name.startsWith(BASE + ".architecture."))
                .noneMatch(name -> name.endsWith("Test") || name.endsWith("Contract"));
    }

    @Test
    void domainIsPure() {
        ArchitectureRules.domainIsPure(BASE).allowEmptyShould(true).check(production);
    }

    @Test
    void layersRespectDirection() {
        ArchitectureRules.layersRespectDirection(BASE).check(production);
    }

    @Test
    void adaptersAreIndependent() {
        ArchitectureRules.adaptersAreIndependent(BASE).allowEmptyShould(true).check(production);
    }

    @Test
    @DisplayName("domain 패키지(컨텍스트) 사이에 순환 의존이 없다")
    void domainPackagesAreFreeOfCycles() {
        ArchitectureRules.domainPackagesAreFreeOfCycles(BASE).check(production);
    }

    @Test
    @DisplayName("application 패키지 사이에 순환 의존이 없다(이미 있는 port.out → platform 간선 제외)")
    void applicationPackagesAreFreeOfCycles() {
        ArchitectureRules.applicationPackagesAreFreeOfCycles(BASE).check(production);
    }

    @Test
    @DisplayName("ui 는 application.state 를 직접 쓰지 않고 포트만 쓴다")
    void uiUsesOnlyApplicationPorts() {
        ArchitectureRules.uiUsesOnlyApplicationPorts(BASE)
                .allowEmptyShould(true)
                .check(production);
    }

    @Test
    void platformsAreIndependent() {
        ArchitectureRules.platformsAreIndependent(BASE).allowEmptyShould(true).check(production);
    }

    @Test
    void onlyBootstrapDetectsOs() {
        ArchitectureRules.onlyBootstrapDetectsOs(BASE).allowEmptyShould(true).check(production);
    }

    @Test
    void onlyPtyAdapterUsesPty4j() {
        ArchitectureRules.onlyPtyAdapterUsesPty4j(BASE).allowEmptyShould(true).check(production);
    }

    @Test
    void colorsOnlyFromThemeTokens() {
        ArchitectureRules.colorsOnlyFromThemeTokens(BASE).allowEmptyShould(true).check(production);
    }

    @Test
    @DisplayName("도구함 공급자(ToolkitProvider) 구현은 tanager.adapter.toolkit.. 에만 있다")
    void toolkitProvidersLiveInToolkitAdapters() {
        ArchitectureRules.toolkitProvidersLiveInToolkitAdapters(BASE)
                .allowEmptyShould(true)
                .check(production);
    }

    @Test
    @DisplayName("대화 기록 공급자(ConversationSource) 구현은 tanager.adapter.toolkit.. 에만 있다")
    void conversationSourcesLiveInToolkitAdapters() {
        ArchitectureRules.conversationSourcesLiveInToolkitAdapters(BASE)
                .allowEmptyShould(true)
                .check(production);
    }

    @Test
    @DisplayName("사용률 공급자(UsageSource) 구현은 tanager.adapter.toolkit.. 에만 있다")
    void usageSourcesLiveInToolkitAdapters() {
        ArchitectureRules.usageSourcesLiveInToolkitAdapters(BASE)
                .allowEmptyShould(true)
                .check(production);
    }

    @Test
    @DisplayName("산출물 공급자(ArtifactSource) 구현은 tanager.adapter.toolkit.. 에만 있다")
    void artifactSourcesLiveInToolkitAdapters() {
        ArchitectureRules.artifactSourcesLiveInToolkitAdapters(BASE)
                .allowEmptyShould(true)
                .check(production);
    }

    @Test
    @DisplayName("데이터 공급자(ToolDataSource) 구현은 tanager.adapter.toolkit.. 에만 있다")
    void toolDataSourcesLiveInToolkitAdapters() {
        ArchitectureRules.toolDataSourcesLiveInToolkitAdapters(BASE)
                .allowEmptyShould(true)
                .check(production);
    }

    @Test
    @DisplayName("버전 공급자(ToolVersionSource) 구현은 tanager.adapter.toolkit.. 에만 있다")
    void toolVersionSourcesLiveInToolkitAdapters() {
        ArchitectureRules.toolVersionSourcesLiveInToolkitAdapters(BASE)
                .allowEmptyShould(true)
                .check(production);
    }

    @Test
    @DisplayName("제품 코드는 네트워크 API(HTTP · 소켓 · URL 연결)를 쓰지 않는다")
    void noNetworkAccess() {
        ArchitectureRules.noNetworkAccess(BASE).allowEmptyShould(true).check(production);
    }

    @Test
    @DisplayName("도구함 어댑터는 파일을 쓰거나 지우지 않는다")
    void toolkitAdaptersDoNotWriteFiles() {
        ArchitectureRules.toolkitAdaptersDoNotWriteFiles(BASE)
                .allowEmptyShould(true)
                .check(production);
    }

    @Test
    @DisplayName("도구함 어댑터는 환경 종류(WSL · Windows)로 분기하지 않는다 — OS 별 위치는 위치 표 데이터다")
    void toolkitAdaptersDoNotBranchOnEnvironmentKind() {
        ArchitectureRules.toolkitAdaptersDoNotBranchOnEnvironmentKind(BASE)
                .allowEmptyShould(true)
                .check(production);
    }

    @Test
    @DisplayName("domain.toolkit 은 domain 중 history · shared 만 안다")
    void domainToolkitKnowsOnlyHistoryAndShared() {
        ArchitectureRules.domainToolkitKnowsOnlyHistoryAndShared(BASE)
                .allowEmptyShould(true)
                .check(production);
    }
}
