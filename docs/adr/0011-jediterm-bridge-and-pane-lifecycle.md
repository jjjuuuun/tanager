# 0011. JediTerm 연결(TerminalStream 브리지 · 세션마다 새 위젯 · 번들 Font 객체)과 창 종료 흐름

- 상태: 채택(#46, 2026-11-26)
- 날짜: 2026-11-25
- 관련: #46, FR-SES-04 · FR-UI-03 · FR-UI-06 · NFR-02, ADR-0001 · 0006 · 0007 · 0009 · 0010(개정)

## 맥락
#46 에서 처음으로 실제 셸이 화면에 뜬다. 다음 네 가지는 이후 분할(M4) · 복원(M5) · 테마 전환(M5)이 모두 기대게 되어 나중에 바꾸기 어렵다.

1. push 포트(`TerminalStream`, ADR-0007)를 pull 인터페이스(JediTerm `TtyConnector.read(char[])`)로 바꾸는 위치와 UTF-8 디코딩 위치
2. 셸이 끝나고 다시 띄울 때 JediTerm 위젯을 재사용할지
3. 터미널 글꼴을 이름으로 찾을지, 번들에서 만든 `Font` 객체를 직접 쓸지(ADR-0010 이 #46 으로 미룸)
4. 종료 안내 · Esc · 창 닫기 · 앱 종료 순서

JediTerm 3.76 소스에서 확인한 사실:
- `JediEmulator` 는 CSI `c`(DA1)에 `ESC[?6c` 로 답한다(`JediEmulator.java:485`, `CharUtils.VT102_RESPONSE`). 응답과 키 입력 · 붙여넣기는 모두 `TerminalStarter.sendBytes` → 위젯의 단일 스레드 executor 에서 `TtyConnector.write` 로 간다. EDT 에서 쓰지 않는다.
- `JediTermWidget.start()` 는 시작할 때마다 `addCustomKeyListener(terminalKeyListener)` 를 다시 부른다(`JediTermWidget.java:395`). 끝난 위젯에 새 커넥터를 붙여 다시 `start()` 하면 키 리스너가 두 번 붙어 **글자가 두 번 입력된다**.
- 에뮬레이터 루프가 끝나면(read 가 -1) 위젯이 `TtyConnector.close()` 를 부른다. `JediTermWidget.close()` 는 executor 를 종료하므로 그 위젯은 다시 쓸 수 없다.
- `TerminalPanel` 은 `getTerminalFont()` 로 받은 `Font` 객체를 그대로 쓰고, IME 조합 중 글자도 그 객체(`myNormalFont`)로 그린다. 굵게는 `deriveFont(BOLD)` 로 만든다(합성 굵게). `getFontToDisplay` 는 protected 라 재정의할 수 있다.
- `useAntialiasing()=true` 는 `VALUE_TEXT_ANTIALIAS_ON`(그레이스케일)이다.
- ConPTY 는 크기 변경 직후 화면 전체를 다시 보낸다. JediTerm 은 이를 위해 `TtyConnectorResizeStrategy.POSTPONED`(500ms 합치기)를 둔다.

## 선택지
**브리지**: (a) 읽기 스레드 콜백에서 바로 디코딩해 char 큐에 넣는다. (b) **byte[] 조각을 그대로 큐에 넣고, JediTerm 읽기 스레드(`read`)가 디코딩한다.** (b) 는 콜백이 짧아 셸 출력이 덜 막히고, 디코더 상태를 한 스레드만 만진다.

**재시작**: (a) 위젯 재사용. 스크롤백이 남지만 위의 키 리스너 중복 때문에 JediTerm 내부를 우회해야 한다. (b) **세션마다 새 위젯**. 끝난 위젯은 `close()` 하고 버린다. 이전 출력은 사라진다.

**글꼴**: (a) `new Font("D2Coding", …)`. 시스템에 다른 버전의 D2Coding 이 설치돼 있으면 그쪽이 쓰인다(`registerFont` 가 false). (b) **`Font.createFont` 로 만든 Regular · Bold 객체를 `deriveFont(14f)` 해서 직접 쓴다.** 설치본과 섞이지 않는다.

## 결정
- **브리지 `StreamTtyConnector`(ui.terminal)**: 만들 때 `subscribe` 하고 `onExit` 에 EOF 표식을 건다. 그다음 위젯에 붙이고, 마지막에 `stream.start()` 를 부른다(ADR-0007 의 순서). 큐는 크기 제한이 있다(조각 1024개). 꽉 차면 읽기 스레드가 기다린다(배압). `close()` 는 구독을 끊고 큐를 비운 뒤 EOF 를 넣고 `stream.close()` 를 부른다. 디코딩은 `Utf8ChunkDecoder`(순수 함수)가 한다. 조각 경계에 걸친 멀티바이트는 다음 조각까지 들고 있고, 잘못된 바이트와 EOF 에 남은 조각은 U+FFFD 로 바꾼다.
- `write` 는 JediTerm executor 에서만 불린다. 우리 코드는 `TerminalStream.write` 를 EDT 에서 직접 부르지 않는다.
- 크기 변경은 `POSTPONED` 다. 0 이하 크기는 1 로 맞춘다(`TerminalSize` 불변식).
- **세션마다 새 `JediTermWidget`**. 재시작하면 이전 화면이 사라진다. 스크롤백 보존은 위젯 재사용 우회가 필요해 미룬다(JediTerm 을 올릴 때 다시 본다).
- **글꼴은 번들 `Font` 객체를 직접 쓴다(ADR-0010 개정)**. `TerminalFonts.registerBundled()` 는 `TerminalFontSet(regular, bold)` 을 돌려준다. 굵게는 `TerminalPanel.getFontToDisplay` 를 재정의해 번들 Bold 를 쓴다. JVM 등록(`registerFont`)은 이후 설정 화면에서 이름을 보여 주려고 남긴다. 등록에 실패하면 논리 글꼴 `Monospaced` 로 띄우고 상태줄에 알린다. 논리 글꼴은 한글 대체가 있어 조합 중 글자도 그려진다. 글꼴 하위 시스템의 `InternalError` 는 `VirtualMachineError` 의 하위이지만 삼켜서 `Err` 로 바꾼다.
- 설정: D2Coding 14pt, 줄 간격 1.2, 그레이스케일 AA, type-ahead 끔(ConPTY 의 다시 그리기와 다툰다), 종 소리 끔. 색은 `ui.theme` 의 `JediTermColors` 가 UIManager `Tanager.term.*` 에서 만든다(ArchUnit 색 규칙).
- **종료 흐름**
  - 셸이 끝나면 터미널 아래쪽에 띠를 띄운다: "종료 코드 N · Enter 다시 시작 · Esc 닫기". 마지막 출력은 가리지 않는다.
  - Enter 는 `restart` 다. Esc 는 창 닫기이고, 마지막 창이면 **확인 없이 앱을 끝낸다**. 셸이 이미 끝나 잃을 것이 없고, 레이아웃 복원은 M5 가 맡는다. 이슈 #46 본문의 "앱 종료 확인"을 이렇게 바꾼다.
  - 창 닫기(X)도 M2 에서는 확인하지 않는다. 여러 창이 생기는 M4 에서 "실행 중 N개" 확인을 다시 정한다.
  - 앱 종료 순서: 모든 창 `stream.close()`(기동 중이면 기동이 끝난 뒤 그 스트림) → 창 `dispose()`(바로 사라진다) → 비데몬 플랫폼 스레드에서 모든 `onExit` 를 최대 4초 기다림 → `System.exit(0)`. 기다리는 동안 pty 어댑터가 남은 자손을 정리한다.
- 창 상태 기계(`PaneState` · `PaneEvent` · `PaneEffect`)는 Swing 없는 순수 함수로 둔다. Swing 쪽(`PaneController`)은 효과만 실행한다.

## 결과
- JediTerm 의 DA1 응답으로 ConPTY 3초 지연(ADR-0007)이 없어진다. Windows 태그 통합 테스트로 확인한다: 첫 프롬프트 1.5초 이내, `exit` 뒤 종료 1초 이내.
- 재시작하면 이전 출력이 사라진다. 사용자가 불편해하면 위젯 재사용을 다시 검토한다.
- 시스템에 D2Coding 이 설치돼 있어도 번들 1.4.0 이 쓰인다.
- UI 는 계속 pty4j 를 모른다. Windows 통합 테스트는 모든 모듈을 아는 bootstrap 모듈에 둔다.
- 구현에서 확인한 것(#46, Windows 11)
  - DA1 지연이 사라졌다. 실제 PowerShell 을 띄워 프롬프트가 보이기까지 347~412ms, `exit 2` 뒤 종료까지 131~143ms(PowerShellSmokeTest, 4회 반복 통과).
  - 패키지된 Tanager.exe 가 첫 WSL 배포판의 bash 를 띄운다.
    - 제목 표시줄 탭, "bash · ~" 머리줄, 둥근 창 · 포커스 테두리, 상태줄 "WSL · Ubuntu-24.04 · bash" 를 캡처로 확인했다.
    - 창을 닫으면 0.3초 안에 프로세스가 남지 않는다.
  - JediTerm 3.76 에서 확인한 것
    - 커서 색 설정이 없다(반전으로 그린다). 그래서 `JediTermColors.cursor()` 는 아직 쓰지 않는다.
    - 기본 글자색은 사용 중단된 `getDefaultStyle()` 로 만들어진다. 재정의하지 않으면 ansi0(어두운 색)이 된다.
    - 번들 Bold 는 `TerminalPanel.getFontToDisplay` 재정의로 쓴다(`createTerminalPanel` 이 상위 생성자 안에서 불리므로 글꼴은 설정에서 꺼낸다).
  - `setTtyConnector` 가 초기 크기 동기화를 한 번 하므로, Connect 뒤 따로 resize 하지 않는다.
  - 백그라운드 `start` 가 계약을 어기고 예외를 던지면 ui 쪽 사건(`StartErrored`)으로 바꿔 "Enter 다시 시도" 화면을 띄운다(application 포트는 그대로).
  - 앱 종료 대기는 4초다. pty 어댑터의 close 유예(3초 뒤 남은 자손 강제 종료)보다 길게 잡아 강제 종료 경로까지 덮는다. 루트가 유예 안에 끝나면 어댑터의 자손 정리(가상 스레드)가 `System.exit` 와 경합할 수 있다 — 포트에 "정리 끝" 신호가 없어 남은 한계로 둔다.

## 개정 (#70, 2026-11-26) — 셸 선택 화면과 Tab

- 창 상태 기계에 `Picking(ShellPicker, PickerExit)` 를 더한다. 선택은 순수 값 `ShellPicker` 가 계산한다.
  - 입력: ↑↓ · 1~9 · Enter · 클릭 · Space(기억 토글)
  - 결과: `Attempt.Chosen(profile, remember)` 으로 Launching
  - Swing 쪽 `ShellPickerPanel` 은 그리기와 입력 전달만 한다.
- 사건 `TabPressed` · `PickerInput(PickerKey)` · `ShellsListed`, 효과 `ListShells` 를 더한다.
  셸 목록(`ListProfilesUseCase.list`)은 첫 호출이 블로킹이라 EDT 에서 부르지 않는다. 효과 → 백그라운드 → 사건으로 받는다.
- 종료 띠: "종료 코드 N · Enter 다시 시작 · **Tab 다른 셸** · Esc 닫기". 다시 시도할 수 있는 실패 화면(기동 실패 · 예외)에도 Tab 을 둔다.
  기억한 셸이 계속 실패해도 config 를 고치지 않고 빠져나올 수 있게 하려는 것이다. 셸이 없음 · 요청 거부 화면에는 Tab 이 없다.
- Esc
  - 시작 때 연 선택 화면: 창 닫기. 마지막 창이면 확인 없이 앱을 끝낸다(띄운 셸이 없어 잃을 것이 없다).
  - Tab 으로 연 선택 화면: 이전 상태(종료 띠 · 실패 화면)로 돌아간다. 끝난 위젯과 출력도 그대로 보인다.
- 고른 셸은 그 셸의 시작 경로에서 새 위젯으로 띄운다. 마지막 경로에서 다시 띄우는 것은 Enter(restart)뿐이다.
- 키 바인딩
  - 새 키(Tab, 선택 화면 키)는 포커스를 가진 안내 띠 · 선택 화면 컴포넌트에 WHEN_FOCUSED 로 묶는다. 실행 중 셸의 Tab · 숫자 · 화살표를 가로채지 않게 하려는 것이다.
  - 두 컴포넌트는 `setFocusTraversalKeysEnabled(false)` 로 Swing 포커스 이동이 Tab 을 먹지 않게 한다.
- 고른 뒤 `start` 가 config 를 다시 읽어 같은 설정 경고가 두 번 올 수 있다. 상태줄은 같은 문장을 한 번만 쌓는다.

## 개정 (#79, 2026-11-27) — 종료 때 이력 저장

- 앱 종료 순서에 이력 저장을 넣는다. 셸 종료 대기(4초) 안에서 한다.
  1. 모든 창 `stream.close()`(기동 중이면 기동이 끝난 뒤 그 스트림)
  2. 창 `dispose()`(바로 사라진다)
  3. 비데몬 플랫폼 스레드(`tanager-exit`)가 앱 종료 훅(bootstrap 의 `Assembly.shutdown`, ADR-0012)을 **따로 데몬 스레드에서** 돌리고, 창을 닫은 때부터의 기한(4초) 중 남은 만큼만 join 한다(`ExitSequence`). 훅이 저장 I/O 에서 멈춰도 종료가 기한을 넘기지 않는다.
     - 상태 실행기를 닫고 남은 명령을 처리한다(최대 1초).
     - `HistorySaver.flush` 로 미저장 이력을 1초 예약을 기다리지 않고 바로 저장한다(최대 2초). 저장할 것이 없거나 읽기 전용이면 쓰지 않는다.
     - flush 가 성공했으면 저장소를 닫아 `state.lock` 을 푼다. **flush 가 실패했으면(진행 중 저장이 시간을 넘김 · 저장 실패) 닫지 않는다.** `JsonStateRepository.close` 는 진행 중인 `save` 와 같은 monitor 를 기다려 종료를 붙잡을 수 있다. 프로세스가 끝나면 OS 가 잠금을 푼다.
  4. 모든 `onExit` 를 같은 기한의 남은 시간만큼 기다린다. 셸은 3 동안에도 끝나고 있으므로 pty 어댑터의 유예(3초)를 덮는 예산은 그대로다.
  5. `System.exit(0)` — `finally` 에서 부른다. 훅 · 대기 중 Error 가 나도 프로세스가 끝난다.
- ui 는 `application.state` 를 쓸 수 없다(ArchUnit). 그래서 bootstrap 이 `SwingUi.showMainWindow(…, AppEvents, Runnable onShutdown)` 로 종료 훅을 넘긴다. 훅이 던져도 로그만 남기고 종료를 계속한다.
- 상태 실행기를 셸보다 먼저 닫으므로, 그 뒤에 끝난 셸의 "세션 끝남" 명령은 거부된다(경고 로그 한 줄). 종료 중이라 화면에 반영할 곳이 없어 그대로 둔다.
- 같은 까닭으로 종료 중 `HistorySaver` 의 알림 명령(`flush` 의 저장 실패를 상태줄에 알리는 `StoreNotice`)도 거부돼 경고 로그만 남는다. 창이 이미 사라져 보일 곳이 없다.
- 저장소 알림(`StoreNotice` — 불러오기 복구 · 읽기 전용 · 저장 실패)은 `AppEvents.subscribeOnUi` 로 받아 상태줄 알림에 쌓는다. 같은 문장은 한 번만 쌓는다(`Notices`).

## 개정 (#89, 2026-11-27) — 여러 창

- 창이 여럿이 됐다. 레이아웃 상태 · 창 닫기 · 앱 닫기 확인은 ADR-0016 이 정한다.
- 바뀐 것
  - 끝난 창의 Esc 는 앱을 바로 끝내지 않는다. `ClosePaneUseCase` 를 부르고, 마지막 창일 때만 `LastPaneClosed` 로 앱을 끝낸다.
  - 앱 창 닫기(X)는 실행 중 셸이 2개 이상이면 확인한다.
  - 종료 순서의 "창"은 "모든 창"이다.

## 개정 (#291, 2026-12-01, 사용자 의견) — 마지막 창

- 끝난 창의 Esc · 시작 때 연 선택 화면의 닫기가 마지막 창이어도 앱을 끝내지 않는다. 빈 화면을 보인다(ADR-0016 #291 개정). 앱 종료는 앱 창 닫기(X) · Alt+F4 · 파일 › 끝내기로만 하고, 종료 순서는 그대로다.

## 개정 (#321, 2026-12-02) — 상자 그림 · 블록 문자는 직접 그린다

- 원인: D2Coding 의 블록 글리프는 글자 높이만큼이다. 14pt · 줄 간격 1.2 에서 칸은 7×21 px 인데 `█` 은 세로 13 px(위아래 1 px 은 반투명)만 칠해 줄마다 8 px 이 빈다. 줄 간격 1.0(칸 17 px)에서도 4 px 이 빈다. 폭은 맞고, 문자 폭 판정(Ambiguous = 1칸)도 맞다.
- U+2500–257F · U+2580–259F 는 글꼴 대신 칸에 맞춰 그린다(`BoxGlyphs`). 좌표를 화면 픽셀 정수로 바꿔 그리므로 글꼴 · 크기 · 줄 간격 · 화면 배율(125% 등)과 상관없이 이웃 칸과 이어진다.
- 가로채는 곳: JediTerm 3.76 의 그리기는 private 이지만 글자는 칸마다 `Graphics.drawChars` 로 온다. `paintComponent` 에 `Graphics2D` 를 감싼 `CellGraphics`(FlatLaf `Graphics2DProxy`)를 넘겨 그 문자만 가로챈다. 선택 · 찾기 · 커서 색은 JediTerm 이 정한 그대로다.
- `CellGraphics.dispose()` 는 아무것도 하지 않는다. `Graphics.finalize()` 가 `dispose()` 를 불러, 넘기면 GC 때 Swing 이 아직 쓰는 그래픽이 죽는다.
- JediTerm 은 그리는 동안 클립을 새로 걸고 `setClip(null)` 로 풀어 Swing 이 준 다시 그릴 영역을 잃는다. `CellGraphics` 는 모든 `setClip` 을 그 바깥 클립 안으로 묶는다. 일부만 다시 그릴 때 위에 겹친 팝업 · 손잡이 자리를 덧칠하지 않는다.

## 개정 (#320, 2026-12-02) — IME 조합 글자는 확정 뒤 자리에 그린다

- 원인: JediTerm 3.76 의 private `drawInputMethodUncommitedChars` 가 조합 글자를 "칸 아래에서 3px 위"를 기준선으로, 커서 **다음** 칸에 그린다. 확정 글자의 기준선은 줄 간격의 절반과 글꼴 descent 만큼 위다. D2Coding 14pt 에서 조합 글자가 줄 간격 1.0 · 1.2 · 2.0 일 때 1 · 3 · 9 px 낮고 한 칸 오른쪽이라, 확정하면 위 · 왼쪽으로 튄다. 셸과 상관없다. 배경도 3px 위에서부터 지워 윗줄 아래가 잘린다.
- 조합 글자는 `ImeComposition` 이 확정 글자와 같은 칸 · 같은 기준선에 그린다. 두 칸 글자의 가운데 맞춤도 같다. 구분은 아래 점선 밑줄이다. 줄 끝에서는 왼쪽으로 당겨 다 보이게 한다.
- JediTerm 이 그리는 동안만 조합이 없는 것으로 알리고(빈 `InputMethodEvent`) 바로 되돌린다. 조합 중에 키를 셸로 보내지 않는 판단은 그대로 JediTerm 이 한다.
- 조합이 바뀌면 바로 다시 그린다. JediTerm 은 조합 이벤트에서 다시 그리지 않아 커서 깜빡임(0.5초)이나 다음 출력 때에야 보였다.
- 한 이벤트에 확정과 조합이 같이 오면 확정은 JediTerm 이 셸로 보내고, 나머지는 조합 글자로 그린다(JediTerm 은 나머지를 버린다).
- 조합 글자는 여전히 기본 글꼴로만 그린다(ADR-0001).
