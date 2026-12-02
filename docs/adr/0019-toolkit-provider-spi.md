# 0019. 도구함 공급자 SPI: 읽기 전용 · 비밀값 마스킹 · 경고로 실패 허용 · 지문 캐시

- 상태: 채택(#209, 2026-11-28)
- 날짜: 2026-11-28
- 관련: #209 · #204 · #205 · #206 · #208 · #220 · #247, FR-TK-01 · FR-TK-04 · FR-TK-07 · FR-TK-08 · FR-TK-10 · NFR-06 · NFR-07, SDD §7.4 · §8.1, ADR-0002 · 0013 · 0020

## 맥락
도구함(FR-TK-01)은 폴더 · 세션을 고르면 그 경로에서 쓸 수 있는 AI 도구 구성을 보여 준다. 지금 읽을 도구는 Claude Code 하나지만 Codex · Gemini CLI 같은 도구를 어댑터만 더해 붙일 수 있어야 한다(FR-TK-10). 도메인 카탈로그(`ToolkitItem` · `ToolkitView` · `ToolkitWarning`, #204), 환경의 홈과 앱이 읽을 경로(`HostFiles`, #205), 설정 `toolkit.providers`(#206)는 이미 있다.

제약:
- 사용자 설정 파일을 **쓰면 안 된다**. MCP `env` · 헤더 · 토큰 같은 비밀값은 화면 · 로그 · 저장에 남으면 안 된다(FR-TK-07, NFR-06).
- 형식이 공개 사양이 아니고 도구 판마다 바뀐다. 파일 하나가 틀렸다고 패널 전체가 비면 안 된다.
- WSL 경로는 `\\wsl.localhost` 로 읽어 느리고 VM 을 깨운다. Windows 200ms · WSL 1초(NFR-07) 안에 보여야 하고 EDT · `StateActor` 를 막으면 안 된다.
- 선택 · 창 포커스 때마다 다시 읽는다(FR-TK-08). 바뀌지 않은 경로를 매번 다 읽으면 느리다.
- 대화 기록(FR-TK-09)은 따로 `ConversationSource`(ADR-0020)로 읽는다. 입력(환경의 홈 전체)과 결과(이력 · 대화)가 달라 합치지 않는다.

## 선택지
**확장 방법**
1. application 에 도구별 분기를 둔다 — 도구가 늘 때마다 application 을 고친다(ADR-0002 위반).
2. **port.out SPI `ToolkitProvider` + `ServiceLoader`** — 새 도구 = `app/adapter/toolkit/<도구>` 모듈 + 서비스 등록. `PlatformModule` 과 같은 방식이다.

**실패 표현**
1. 예외 — 공급자 하나의 버그가 조회 전체를 깬다.
2. **값으로** — 파일 하나는 그 항목 대신 `ToolkitWarning`(`Unreadable` · `Malformed`), 공급자 전체는 `Result.err(ToolkitError)` → 서비스가 `ProviderFailed` 경고로 바꾼다.

**다시 읽기**
1. 매번 다 읽는다 — 단순하나 WSL 경로에서 1초를 넘기 쉽다.
2. 파일 감시(WatchService) — `\\wsl.localhost` 에서는 알림이 오지 않는다.
3. **지문(stamp)** — 공급자가 지난 scan 에서 본 파일 · 디렉터리와 수정 시각(`ScanStamp`)을 돌려주고, 다음 조회 때 `stamp()` 로 시각만 다시 재어 같으면 지난 결과를 쓴다. 시각 읽기는 내용 읽기보다 훨씬 싸다.

## 결정
- **SPI**(port.out): `ToolkitProvider` — `id()` · `supports(env)` · `scan(ToolkitQuery)` → `Result<ToolkitScan, ToolkitError>` · `stamp(ToolkitQuery)`(기본 empty = 캐시하지 않음). `ToolkitQuery(path, home, host)` 의 `path` · `home` 은 그 환경의 경로, `host` 는 앱이 `java.nio` 로 읽을 경로로 바꾸는 함수(`HostFiles::hostPath`)다. 공급자는 OS 를 모른다.
- **읽기 전용**: 공급자는 파일을 쓰지 않는다. "파일 열기"는 `QueryToolkitUseCase.hostFile(source)` 가 준 경로를 UI 가 OS 편집기에 넘길 뿐이다.
- **비밀값**: 공급자가 읽는 즉시 `AttributeValue.Masked` 로 바꾼다. 원래 값은 도메인 · 경고 · 로그로 넘기지 않는다(`ToolkitWarning` 에는 파서 메시지도 담지 않는다, #204). `ToolkitError` 도 경로 · 내용 없이 종류만 갖는다.
- **실패 허용**: `scan` 은 블로킹이고 예외를 던지지 않는다. 서비스는 그래도 던진 예외 · 10초 시간 초과 · err 를 모두 그 공급자의 `ProviderFailed` 하나로 바꾸고 다른 공급자의 항목은 그대로 둔다. 홈을 모르면 `HomeUnknown` + 프로젝트 범위만(`home` empty).
- **SPI 오용 방지**: 공급자가 다른 공급자 id 의 항목을 돌려주면 서비스가 버리고 로그한다. ArchUnit 이 `ToolkitProvider` 구현을 `tanager.adapter.toolkit..` 안으로 가둔다.
- **유스케이스**(port.in) `QueryToolkitUseCase` — `query(path, Freshness)` → `CompletionStage<ToolkitView>` · `providers(env)`(칩) · `hostFile(source)`. 구현 `ToolkitQueryService`:
  - 설정 `toolkit.providers`(비면 모두) 중 `supports(path.env)` 인 공급자를 **등록 순**으로 부른다. 부를 공급자가 없으면 홈도 묻지 않는다(WSL 을 깨우지 않는다).
  - 홈 묻기 · 공급자마다의 scan 은 I/O 실행기(가상 스레드)에서 나란히 돈다. 시간 제한은 `Scheduler` 로 건다 — 테스트는 가짜 실행기 · 가짜 시계로 결정적이다.
  - 도구함은 저장 상태가 아니므로 `StateActor` 를 거치지 않는다. 캐시 · 진행 중 조회는 출력 포트 조율용 가변 상태라 `HistorySaver` 와 같이 단일 monitor 로 지켜 application.service 에 둔다(java-style 8, ADR-0013).
  - 캐시: (경로, 공급자) → scan. `REUSE_IF_UNCHANGED` 면 `stamp()` 가 지난 지문과 같을 때 재사용, `FORCE` 면 늘 다시 읽는다. 지문 없는 scan · 실패는 캐시하지 않는다. 64 경로 LRU.
  - 같은 경로의 조회가 진행 중이면 새로 읽지 않고 그 결과를 같이 받는다(`FORCE` 여도).
- **가려짐 규칙(#247)**: 어느 항목이 쓰이는지는 도구마다 다르므로 공급자가 도메인 `ScopePrecedence` 표로 넘기고, 판정은 도메인 `Shadowing` 순수 함수가 한다(공급자가 `shadowed` 를 직접 정하지 않는다 — 규칙이 한 곳에 있고 jqwik 속성으로 검사된다). 표는 세 가지를 담는다.
  - `order` — 종류마다 이기는 범위 순서(이전과 같음).
  - `nameSpaces` — 이름을 같이 쓰는 종류 묶음(앞 종류가 범위와 상관없이 이김)과 이름 비교 방식 `NameMatch`(`EXACT` · `LOOSE` — 대소문자 · 공백 · 서식 문자 무시, NFKC · 대시 변형을 기본형으로. 다른 문자 체계의 닮은 글자는 다름). 묶음에 없는 종류는 그 종류만의 `EXACT`.
  - `exclusive` — 그 공급자 · 종류의 항목이 독점 범위에 하나라도 있으면 다른 범위의 같은 종류는 이름과 상관없이 가려진다.
  - `Shadowing.mark` 는 여전히 입력의 `shadowed` 를 보지 않아 멱등이다. 가린 쪽은 `Shadowing.winnerOf(items, item, 표)` — 같은 이름 묶음의 승자, 없으면 독점 범위의 첫 항목. `ToolkitView.winnerOf(item)` 은 규칙 없는 표(같은 공급자 · 종류 · 이름, 대소문자 구분)로 찾는다 — 뷰는 여러 공급자를 담아 공급자의 표를 모른다.
  - Claude(2026-11-28 문서 확인): 스킬 · 커맨드는 한 `LOOSE` 이름 공간에서 스킬 우선(skills "Resolve skills that share a name" · "When it compares names, Claude Code ignores case, spacing, and invisible characters…"), MCP 서버는 `MANAGED` 독점(managed-mcp "Exclusive control with managed-mcp.json"). 서버가 빈 `managed-mcp.json`(MCP 끄기)은 독점 범위에 항목이 없어 도메인 규칙이 걸리지 않으므로 어댑터(`McpReader` → `Collector.exclusive`)가 다른 범위의 MCP 서버를 가린다 — 이때 가린 항목은 없다(`winnerOf` empty). 관리형 설정의 `managedMcpServers`(독점 아님)는 아직 읽지 않는다 — 읽게 되면 `MANAGED` 범위라도 독점을 발동하지 않도록 범위나 출처로 구분해야 한다.
- **조립**: `app/bootstrap` 이 `ServiceLoader.load(ToolkitProvider.class)` 로 모두 찾는다. 등록이 없으면 빈 view.

## 결과
- 새 도구는 모듈 하나 + `META-INF/services/tanager.application.port.out.ToolkitProvider` + 픽스처 테스트로 붙는다. application · ui 는 바뀌지 않는다.
- 바뀌지 않은 경로는 시각 확인만으로 끝나 포커스 때마다 다시 읽어도 싸다. 대가로 수정 시각을 바꾸지 않는 변경(같은 초 안의 두 번 저장 등)은 놓칠 수 있다 — 수동 새로고침(`FORCE`)이 있다.
- 시간을 넘긴 공급자의 읽기는 멈추지 않고 결과만 버린다(블로킹 I/O 를 끊을 방법이 없다). 가상 스레드 하나가 그동안 남는다.
- 진행 중 조회를 같이 받으므로 `FORCE` 가 진행 중 `REUSE_IF_UNCHANGED` 에 묻힐 수 있다 — 같은 순간의 결과라 문제 삼지 않는다.
- 후속: Claude 공급자(`ClaudeToolkitProvider`), 도구함 패널 · 진행 표시 · 새로고침(UI).
- **ArchUnit 으로 고정(#220)**: `toolkitAdaptersDoNotWriteFiles`(`adapter.toolkit..` 은 `Files` 의 쓰기 · 생성 · 삭제 · 이동 · 복사 · 속성 변경, `File` 의 변경 메서드, `FileOutputStream` · `FileWriter` · `RandomAccessFile` · `FileChannel` · `AsynchronousFileChannel` · `FileSystemProvider`, 파일 이름을 받는 `PrintWriter` · `PrintStream` · `Formatter`, Jackson 의 `File` · `Path` 쓰기를 쓰지 않는다 — `FileChannel.open` · `newByteChannel` 은 여는 옵션을 정적으로 가릴 수 없어 통째로 막는다), `noNetworkAccess`(제품 코드 전체에서 `java.net.http` · `javax.net` · 소켓 · `URLConnection` · 소켓 채널 · `URL.openConnection`/`openStream`/`getContent` 금지, `java.net.URI` 허용 — NFR-06), `domainToolkitKnowsOnlyHistoryAndShared`, `ToolkitProvider` · `ConversationSource` 구현 위치. 리플렉션 · 동적 로딩으로 우회하는 코드는 잡지 못한다 — 리뷰 몫이다.
- **제3자 라이브러리 네트워크 확인(#220, 2026-11-28)**: 규칙은 `tanager..` 만 본다. 런타임 jar(FlatLaf 3.8 · JediTerm core/ui 3.76 · pty4j 0.14.0 · JNA 5.19.1 · Jackson 3.3.0 core/databind/yaml · SnakeYAML Engine 3.0.1 · slf4j 2.0.19 · kotlin-stdlib)의 클래스 상수에서 `java/net/Socket` · `ServerSocket` · `DatagramSocket` · `URLConnection` · `HttpURLConnection` · `java/net/http` · `javax/net` · `openConnection` 참조는 없다. `URL.openStream` 은 FlatLaf(`UIDefaultsLoader` 등 — 클래스패스의 테마 · 네이티브 리소스) · pty4j(`ExtractedNative` — 번들 네이티브 라이브러리) · Jackson(`createParser(URL)` API, 앱은 부르지 않음)에만 있고 모두 로컬 리소스다. JediTerm 은 사용자가 터미널의 링크를 누르면 `Desktop.browse` 로 OS 브라우저에 넘길 뿐 스스로 통신하지 않는다. 라이브러리를 올릴 때 같은 확인을 다시 한다.

## 개정 (2026-11-30, #251) — 도구 위치는 OS 별 데이터, 사용자가 바꿀 수 있다
**배경**: Claude 공급자의 `ClaudeLayout.managed()` 가 `ShellEnvironment` 를 `switch` 해 `/etc/claude-code` · `C:\Program Files\ClaudeCode` 를 코드로 골랐다. macOS 를 더하려면 어댑터 코드를 고쳐야 했고, OS 분기가 bootstrap 밖에 있었다. 사용자 범위는 `<홈>/.claude` 고정이라 Claude Code 의 `CLAUDE_CONFIG_DIR` 도, 사용자가 다른 위치를 쓰는 경우도 못 따랐다(사용자 요청 2026-11-30, v1.0.0 범위).

**결정**
- **OS 별 잘 알려진 위치는 공급자 리소스의 데이터**다 — `app/adapter/toolkit/claude` 의 `claude-locations.properties`(`<이름>[.<windows|linux|macos>] = 후보 | 후보`). 변수는 `${home}`(플랫폼이 준 홈) · `${env:NAME}`(그 환경의 환경 변수, 절대 경로일 때만) · `${config:키}`(사용자 설정) · `${다른 이름}`. 순수 해석기 `ClaudePaths.resolve(osFamily, vars, overrides)` 가 푼다. **코드 분기 없음** — ArchUnit `toolkitAdaptersDoNotBranchOnEnvironmentKind` 와 소스 검사 `ToolkitEnvironmentSourceTest` 가 `tanager.adapter.toolkit..` 의 `ShellEnvironment.Wsl` · `Windows` 사용을 막는다(패턴 `case` 는 `invokedynamic` 상수라 ArchUnit 이 못 봐 소스로 본다).
- **OS 계열은 환경에서**: `ShellEnvironment.family()`(domain, 대응은 이 한 곳 — Windows → `WINDOWS`, Wsl → `LINUX`). M7 의 Posix 환경은 `MACOS` · `LINUX` 를 돌려주기만 하면 된다.
- **변수 값은 플랫폼이**: `HostFiles.home(env, variables)` → `ShellHome(home, variables)`. 공급자가 원하는 이름은 `ToolkitProvider.variables()` · `ConversationSource.variables()`(Claude 는 표에서 뽑은 `CLAUDE_CONFIG_DIR`)이고, 서비스가 모아 **홈과 같은 한 번의 물음**으로 읽는다. Windows 구현은 WSL 에 `wsl.exe -d <배포판> --exec printenv` 한 번(이름을 넘기면 설정되지 않은 이름의 줄이 빠져 어느 줄이 어느 이름인지 모른다 — 전체 `NAME=값` 을 받아 물은 이름만 남기고 나머지는 버린다, 두 번 나온 이름은 믿지 않는다, 출력은 로그에 남기지 않는다), Windows 쪽은 이 프로세스의 환경 변수다.
- **사용자 지정**: config `toolkit.paths.<공급자 id>` — 모든 환경 값 + 환경별(`windows` · `wsl:<배포판>`) 값, 환경별이 이긴다. 코어는 `ToolkitConfig.paths: Map<ProviderId, ProviderPaths>` 로만 들고 `ToolkitQuery.paths` · `ConversationQuery.paths` 로 그 환경의 것을 합쳐 넘긴다 — 키의 뜻은 공급자가 정하고(`ToolkitProvider.pathKeys()`), 저장소는 그 키 목록으로 모르는 키 · 모양을 `IgnoredValue` 로 알린다.
- **우선순위**: 설정 > 그 환경의 `CLAUDE_CONFIG_DIR`(사용자 폴더 계열만) > OS 기본값. Claude Code 문서(2026-11-30 확인 — https://code.claude.com/docs/en/env-vars · https://code.claude.com/docs/en/claude-directory · https://code.claude.com/docs/en/settings)대로 `CLAUDE_CONFIG_DIR`(또는 설정 `userDir`)이면 `~/.claude` 아래 전부(settings · skills · agents · commands · rules · `CLAUDE.md` · `projects/`)와 `.claude.json` 이 그 폴더 아래로 간다. 관리형 위치는 https://code.claude.com/docs/en/managed-settings 그대로다(macOS `/Library/Application Support/ClaudeCode`).
- **기본값은 그대로**: 설정 · `CLAUDE_CONFIG_DIR` 이 없으면 위치 · 앱 경로(홈 아래는 홈의 앱 경로에 이름을 잇는다) · 지문 입력이 개정 전과 같다(사용자 확인 2026-11-30 "경로의 기본값은 기존대로"). `ClaudePathsTest` 가 windows · linux 기본값을 글자 그대로 고정하고, 기존 공급자 · 대화 시험은 고치지 않고 통과한다.
- **쓰지 못한 설정**: 그 환경의 절대 경로가 아니거나 풀 수 없는 변수(`INVALID`), 그 키 자신의 설정이 가리키는 곳이 없음(`MISSING`)이면 도구함 경고 `ToolkitWarning.PathIgnored(provider, key, env, reason)` 하나를 싣고 그 설정을 뺀 다음 후보로 읽는다. 설정한 위치의 존재 여부는 지문 입력이라 나중에 생기면 다시 읽는다.
- **캐시**: `ToolkitQueryService` 는 (홈 · 변수 · 위치 설정)이 지난 scan 과 같을 때만 지문으로 재사용한다. `ConversationImporter` 는 위치 설정이 바뀐 출처를 곧 다시 읽는다.

**결과**
- macOS 지원 때 Claude 공급자 코드는 바뀌지 않는다 — 표에 `*.macos` 가 이미 있다. macOS 플랫폼 모듈이 할 일: Posix 환경의 `family()`(MACOS), `HostFiles.home(env, variables)` 에서 `user.home` 과 `System.getenv(name)`, `hostPath` 는 그대로(이미 있음).
- 새 AI 도구 공급자도 같은 틀(리소스 표 + `pathKeys()` + `variables()`)을 쓰면 된다.
- 바뀐 SPI: `ConversationSource.scan(ConversationQuery)`(이전 `scan(env, hostHome)`), `HostFiles.home(env, variables)`(이전 `home(env)` 는 default 로 남김), `ToolkitQuery` 에 `variables` · `paths`.
- 남은 것: 설정 파일의 `env` 블록(사용자 · 관리형 settings 의 `CLAUDE_CONFIG_DIR`)은 따르지 않는다 — 그 파일 자체가 옮겨질 폴더 안에 있어 순환이고, 문서도 셸 환경 변수를 기본으로 든다. Windows 쪽 값은 앱 시작 때의 프로세스 환경이라 그 뒤 바꾼 사용자 환경 변수는 다시 시작해야 보인다.

## 개정 (2026-12-02, #325) — 프런트매터 판정 기준은 Claude Code
**배경**: 따옴표 없는 `description` 안의 `: ` 때문에 Claude Code 에서 잘 쓰이는 `SKILL.md` 가 도구함에는 "읽지 못한 파일"로 보였다. 사용자 결정 2026-12-02 "Claude Code 가 인식하는 것처럼만 하면 된다".

**확인한 것**(2026-12-02)
- 문서 [skills](https://code.claude.com/docs/en/skills): 여는 `---` 는 첫 줄이어야 하고, YAML 을 못 읽으면 스킬은 필드 없이 실린다. [sub-agents](https://code.claude.com/docs/en/sub-agents): YAML 을 못 읽으면 그 파일을 건너뛴다.
- 문서에 없는 경우는 문서가 권하는 검사 명령 `claude plugin validate`(2.1.334)를 합성 파일에 돌려 되는지만 보았다. 됨: 맨 위 값 안의 `: ` · 기호로 시작하는 값 · 탭 들여쓰기 · BOM · CRLF. 안 됨: `: ` 값의 이어지는 줄, 들여쓴 줄의 `: ` 값, 콜론으로 끝나는 값, 짝이 안 맞는 따옴표, `키: 값` 이 아닌 줄. 닫는 `---` 가 없으면 "프런트매터 없음"으로 본다.

**결정**
- `Frontmatter`: 엄격한 YAML → 실패하면 맨 위 `키: 값` 줄을 첫 `: ` 에서만 나눠 값을 따옴표로 감싸고(들여쓴 탭은 공백으로) 한 번 더 → 그래도 안 되면 형식 오류. 그 이상 흉내 내지 않는다.
- 깨진 스킬 · 커맨드는 경고와 함께 폴더 · 파일 이름으로 보인다(규칙은 이미 그랬다). 깨진 서브에이전트는 전처럼 항목 없이 경고만 싣는다.
- `ToolkitWarning.Malformed` 에 무엇이 틀렸는지(`Problem`)를 더한다. 파서 메시지는 여전히 담지 않는다.

**남은 것**: Claude Code 는 줄 가운데의 `---` 도 닫는 표시로 보는 것 같으나(`"a --- b"` 가 실패) 문서에 없는 동작이라 따르지 않는다.

## 개정 (2026-12-02, #326) — 사용률 공급자 `UsageSource`
**배경**: Claude Code 의 5시간 · 주간 사용률을 앱에서 보고 싶다. 구독 사용률을 제3 앱이 읽는 공개 API 는 없다. 로그인 토큰(`.credentials.json`)을 가져다 비공개 엔드포인트를 부르는 방식은 비밀값을 다루고 예고 없이 깨진다.

**결정**
- 값은 Claude Code 가 `statusLine` 명령에 넘기는 `rate_limits` 를 **사용자의 스크립트가 파일로 남긴 것만** 읽는다. 로그인 정보 · `~/.claude.json` · 설정 파일은 읽지 않고, 어떤 파일도 쓰지 않는다. 연결은 안내와 복사할 조각으로만 한다.
- `ToolkitProvider` 에 넣지 않고 따로 `UsageSource` SPI 를 둔다. 도구함은 경로마다 묻고 지문으로 캐시하는데 사용률은 환경마다 주기로 읽는다 — 둘을 한 인터페이스에 두면 구현이 관계없는 메서드를 떠안는다. id 는 같은 도구의 `ToolkitProvider.id()` 와 같아 `toolkit.providers` · `toolkit.paths` 를 같이 쓴다. 입력은 `ProviderQuery`(환경 · 홈 · 변수 · 위치 지정 · 경로 변환).
- 기본 파일은 `<사용자 폴더>/tanager-usage.json`(위치 표 `usageFile`). Claude Code 를 쓰면 늘 있는 폴더라 만들 것이 없고, `CLAUDE_CONFIG_DIR` 로 계정을 나눠 쓰면 파일도 같이 나뉜다. 다른 도구가 이미 남기는 파일이 있으면 `toolkit.paths.claude-code.usageFile` 로 가리킨다.
- 여러 환경이면 가장 최근에 남긴 값 하나를 보인다 — 사용률은 계정에 걸리고 같은 계정을 여러 환경에서 쓰는 것이 보통이다. 화면은 어느 환경의 언제 값인지 같이 보인다.

**결과**
- 환경마다 다른 계정을 쓰면 마지막에 일한 계정의 값만 보인다.
- Claude Code 가 쉬면 값이 오래된다 — 기준 시각으로 알린다.
