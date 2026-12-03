// 모든 Tanager 모듈 공통: Java 25 · UTF-8 · JUnit 6 · JaCoCo · Spotless(palantir)
plugins {
    `java-library`
    jacoco
    id("com.diffplug.spotless")
}

val libs = the<VersionCatalogsExtension>().named("libs")
fun lib(alias: String) = libs.findLibrary(alias).get()
fun ver(alias: String) = libs.findVersion(alias).get().requiredVersion

java {
    toolchain { languageVersion = JavaLanguageVersion.of(ver("java").toInt()) }
}

// 프로젝트 이름(pty · windows …)만으로는 jar 이름이 겹치거나 뜻이 흐려진다 → tanager-<경로>.jar (ADR-0008)
base { archivesName = "tanager-" + project.path.removePrefix(":").replace(':', '-') }

// 정보 창이 보이는 앱 버전(#319). -Pversion 없는 빌드는 버전을 넣지 않는다 — 정보 창이 버전 줄을 뺀다
tasks.named<Jar>("jar") {
    val version = project.version.toString()
    if (version != Project.DEFAULT_VERSION) {
        manifest { attributes("Implementation-Title" to "Tanager", "Implementation-Version" to version) }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-serial", "-Xlint:-processing"))
}

dependencies {
    testImplementation(platform(lib("junit-bom")))
    testImplementation(lib("junit-jupiter"))
    testImplementation(lib("assertj"))
    testImplementation(lib("jqwik"))
    testRuntimeOnly(lib("junit-platform-launcher"))
}

tasks.withType<Test>().configureEach {
    // -PexcludeTags=wsl,windows : 그 태그의 테스트를 뺀다(CI 러너엔 WSL 배포판이 없다)
    val excluded = (findProperty("excludeTags") as String?)?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)
    useJUnitPlatform {
        includeEngines("junit-jupiter", "jqwik")
        if (!excluded.isNullOrEmpty()) excludeTags(*excluded.toTypedArray())
    }
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dfile.encoding=UTF-8")
    finalizedBy(tasks.named("jacocoTestReport"))
}

tasks.named<JacocoReport>("jacocoTestReport") {
    reports { xml.required = true; html.required = true }
}

spotless {
    java {
        target("src/**/*.java")
        palantirJavaFormat(ver("palantir-java-format"))
        trimTrailingWhitespace()
        endWithNewline()
    }
}
