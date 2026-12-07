# 아키텍처 규칙

전체 설계: `docs/plans/02-SDD.html`. 결정 기록: `docs/adr/`.

## 계층과 의존 방향 (ArchUnit 이 `app/architecture` 에서 강제)
```
app/domain           ← 순수 Java. 외부 라이브러리·I/O·Swing·스레드 금지. 단 `java.nio.charset.StandardCharsets` 는 허용(ADR-0015)
   ↑
app/application      ← 유스케이스(port.in) + 출력 포트(port.out). domain 만 의존
   ↑
app/adapter/{pty, persistence, toolkit/claude}   app/platform/{windows, macos}   app/ui
   ↑                       (서로 의존 금지. application 의 포트만 구현/사용)
app/bootstrap        ← 조립 루트(composition root). 유일하게 모든 모듈을 안다
```
모듈 폴더는 모두 `app/` 아래, 이름에 `-` 를 쓰지 않는다(ADR-0008). Gradle 경로는 `app/` 아래 폴더 경로와 같다(`app/adapter/pty` = `:adapter:pty`).
- UI 는 pty4j 를 직접 쓰지 않는다. `TerminalStream` 포트를 JediTerm `TtyConnector` 로 감싼다.
- OS 분기(`if windows`)는 `app/bootstrap` 의 플랫폼 선택(ServiceLoader) 한 곳에만 있다. 나머지 코드는 `PlatformModule` 포트만 본다(셸·경로·셸 통합·리소스 `resources()`·외관 `appearance()`·프로그램 직접 실행 `programs()`).
- UI 의 색·모서리·전환 시간은 테마 토큰(`themes/soft-*.properties`, `TerminalPalette`)으로만 쓴다. 코드에 색 리터럴 금지 — 대비는 `SoftThemeTokensTest` 가 검사.
- 대화 상자 · 팝업(메뉴 · 목록) · 툴팁의 안쪽 여백은 `themes/soft-spacing.properties`(두 테마 공통) 하나가 원본이다. 코드는 `tanager.ui.theme.Spacing`(`dialog()` · `row()` · `popupLine()`)으로 읽고, 같은 파일이 FlatLaf 키(`OptionPane.*` · `PopupMenu.borderInsets` · `@menuItemMargin` · `List.cellMargins` · `ToolTip.border`)도 정한다 — `SpacingTest` · `PaddingSweepTest` 가 검사(#306). 긴 대화 상자 문장 · 툴팁은 `Html.wrapped` · `Html.tooltip` 으로 낱말 사이에서만 줄을 바꾼다(Swing HTML 의 `width` 는 한글을 글자마다 끊는다).
- UI 의 화면 글자는 `tanager.ui.i18n.Msg` 키와 번들(`i18n/messages.properties` 영어 · `messages_ko.properties` 한국어)로만 쓴다. 코드에 화면용 문자열 리터럴 금지 — `UiTextSourceTest` · `MessageBundlesTest` 가 검사(ADR-0017). 로그 · 예외 메시지는 한국어 그대로. 하위 계층은 화면 문장을 만들지 않고 구조화된 값을 넘긴다(#137).
- 새 OS 지원 = `app/platform/<os>` 모듈 추가 + `META-INF/services` 등록. 다른 모듈은 바꾸지 않는다.
- 새 AI 도구 지원(Codex 등) = `app/adapter/toolkit/<도구>` 모듈 추가 + `ToolkitProvider` 등록. 같은 원칙.
- 도구의 OS 별 위치(관리형 폴더 · 사용자 폴더 등)는 공급자 리소스의 위치 표(`claude-locations.properties`, OS 계열 = `ShellEnvironment.family()`)에 데이터로 두고 변수 값(홈 · 환경 변수)은 `PlatformModule.hostFiles()` 가 준다 — toolkit 어댑터는 환경 종류로 분기하지 않는다(ArchUnit · 소스 검사, ADR-0019 개정 #251).
- toolkit 어댑터는 사용자 설정 파일을 **절대 쓰지 않는다**. 비밀값(MCP `env`, 헤더, 토큰)은 읽는 즉시 마스킹하고 도메인으로 넘기지 않는다.
  - **유일한 예외: 사용률 자동 연결**(#390, ADR-0025 — 사용자 결정 2026-12-04). `adapter/toolkit/claude` 의 `UsageLinkWriter` 한 클래스만, 설정 `toolkit.autoConnectUsage` 가 켜져 있을 때 그 환경의 사용자 폴더(있을 때만)에서 `settings.json` 에 `statusLine` 키 하나를 더하거나(없을 때만 — 다른 키 · 순서 · 들여쓰기 보존) 홈 · 사용자 폴더 안의 상태줄 스크립트에 빠진 줄(사용률 줄 · 대화별 컨텍스트 줄 #376 — 있던 줄은 건드리지 않는다)을 넣는다(입력 줄을 찾았을 때만). 있던 파일은 모두 같은 폴더의 임시 파일 → 원자적 바꿔치기이고 권한을 지킨다 — Windows 앱이 WSL 파일을 바꿀 때는 포트 `ModeKeepingReplace`(구현은 `platform/windows`)로 그 배포판 안에서 처음 읽은 내용과 `cmp` 로 비교한 뒤 `stat -c %a` · `chmod` + `mv`(비교부터 옮기기까지 배포판 안에서 한 번에), 지킬 방법이 없으면 바로 실행하는 리눅스 스크립트는 안내만. 깨진 JSON · 링크 · 인라인 명령 · 홈 밖 스크립트면 쓰지 않고, 고치기 직전에 다시 읽어 바뀌었으면 포기한다. 백업은 만들지 않는다. 판정은 순수 함수(`UsageLinks` · `StatusLineCommand`)에 둔다.
- 네트워크 통신 금지(NFR-06): 제품 코드는 `java.net.http` · `javax.net` · 소켓 · `URLConnection` · 소켓 채널과 `URL.openConnection`/`openStream` 을 쓰지 않는다. `java.net.URI` 는 허용(ArchUnit `noNetworkAccess`).
- toolkit 어댑터 쓰기 금지(FR-TK-07): `tanager.adapter.toolkit..` 은 `Files` 의 쓰기 · 생성 · 삭제 · 이동 · 복사 · 속성 변경, `FileOutputStream` · `FileWriter` · `RandomAccessFile` · `FileChannel` 을 쓰지 않는다(ArchUnit `toolkitAdaptersDoNotWriteFiles` — `adapter.toolkit.claude.UsageLinkWriter` 만 빠진다, ADR-0025).

## 바운디드 컨텍스트 (domain 패키지)
- `history` — 작업 경로 이력(핵심 도메인). 애그리거트 `WorkHistory`, 값 객체 `WorkspacePath`, `ShellEnvironment`
- `layout` — 분할 레이아웃. 불변 트리 `LayoutNode = Split | Leaf`, 순수 함수 연산
- `session` — 터미널 세션·셸 프로파일. 상태 `Starting → Running → Exited`
- `workspace` — 탭·창 스냅샷(복원 단위)
- `toolkit` — 경로별로 쓸 수 있는 AI 에이전트 구성(스킬·서브에이전트·메모리·MCP·훅·권한)의 **읽기 전용** 카탈로그. 공급자 SPI(`ToolkitProvider` · `ConversationSource`)는 application `port.out` 에 있고 구현은 `adapter.toolkit` 에만 — Claude Code 외 도구도 추가 가능. domain 중 `history` · `shared` 만 안다
- `monitor` — CPU·메모리·디스크 표본과 임계값 판정(저장하지 않는 일시 상태, StateActor 를 거치지 않는다)
- `shared` — `Result`, ID 타입, 도메인 이벤트

## 스레드 모델
- Swing 은 EDT 에서만 만진다. 다른 스레드에서는 `UiDispatcher` 포트를 통한다.
- PTY 읽기는 세션당 데몬 **플랫폼** 스레드 1개(Windows 의 JNA 블로킹 읽기가 가상 스레드를 고정시키므로 — ADR-0007).
- 애플리케이션 상태 변경은 단일 스레드 `StateActor` 에 직렬화 → 락 없이 도메인 객체를 다룬다.
- 저장은 디바운스(1초) + 원자적 쓰기(tmp → ATOMIC_MOVE).
