# 0024. 키는 표준 터미널처럼 보낸다 — kitty 키보드 프로토콜(disambiguate)과 "Tanager 키는 셸 키를 가리지 않는다"

- 상태: 채택
- 날짜: 2026-12-02
- 관련: #329, SDD §8.2, FR-LAY · FR-CFG-01, ADR-0003 · 0007 · 0011

## 맥락
Claude Code 의 줄바꿈(Shift+Enter) 같은 단축키가 Windows Terminal 과 다르게 동작했다. JediTerm 3.76 은 Enter 와 Shift+Enter 를 같은 CR 로 보내고, 확장 키를 켜는 시퀀스(`CSI > … u`, `CSI > 4 ; n m`, `CSI ? 9001 h`)를 모두 무시한다. 또 Tanager 기본 단축키 몇 개(Alt+화살표 · Ctrl+Shift+←/→ · Ctrl+=/-/0)가 셸 · Claude Code 가 쓰는 키를 먼저 가로챘다.

실측한 것(2026-12-02):
- Claude Code 2.1.334(Linux) · 2.1.314(Windows)는 시작할 때 `CSI ? u` 를 묻는다. 답(`CSI ? 0 u`)을 받으면 `CSI > 5 u` 와 `CSI > 4 ; 2 m` 을 켜고, 답이 없으면 아무것도 켜지 않는다. 이 판단에 터미널 이름(TERM_PROGRAM)은 필요 없었다.
- pty4j 0.14.0 이 번들한 ConPTY(OpenConsole 1.24.2607)는 안쪽 프로그램의 `CSI ? u` · `CSI > 5 u` 를 밖으로, 밖에서 준 `CSI ? 1 u` · `CSI 13;2u` 를 안으로 그대로 넘긴다. WSL 의 프로그램과 VT 입력을 켠 Windows 프로그램 모두 같다.
- Windows 의 claude.exe 를 이 ConPTY 로 띄우고 `CSI 13;2u` · `CSI 9;2u` · `CSI 112;3u` 를 넣으면 줄바꿈 · 권한 모드 순환 · 모델 고르기가 된다(플래그 1 의 바이트만으로 충분하다).
- 키 이벤트를 읽는 Windows 프로그램(PSReadLine 등)에는 ConPTY 가 VT 를 키 이벤트로 바꿔 준다: `0x7F` → Backspace, `0x08` → Ctrl+Backspace, `0x1F` → Ctrl+Shift+-, `CSI Z` → Shift+Tab, `ESC p` → Alt+P. Enter 의 Shift 는 VT 로 나타낼 수 없고 win32-input-mode 로만 간다.

## 선택지
1. Shift+Enter 를 ESC CR 로 바꿔 보낸다(JediTerm `shiftEnterSendsEscCR`) — 간단하지만 키를 다른 키로 바꾸는 것이고 Ctrl+Enter 등은 풀리지 않는다.
2. TERM_PROGRAM 등으로 지원 터미널인 척한다 — 다른 기능까지 그 터미널로 오해한다. 하지 않는다.
3. **kitty 키보드 프로토콜을 묻는 만큼 답하고 켠 만큼만 따른다** — disambiguate(1)만 구현한다.
4. win32-input-mode 로 모든 키를 보낸다 — 스캔 코드 · 글자 이벤트 · IME 를 다시 맞춰야 하고, kitty 를 켠 프로그램에는 1.24 의 ConPTY 가 예전 바이트로 바꿔 넘겨 도움이 안 된다.

## 결정
- 3 을 택한다. 상태는 순수 값 `KeyProtocol`, 출력에서 시퀀스를 찾는 것은 `KeyProtocolTracker`(에뮬레이터가 한 글자씩 읽는 순간 같이 본다 — 답의 차례가 DA1 과 맞는다), 바이트는 순수 함수 `ExtendedKeys` 다. JediTerm 은 `getCodeForKey` 재정의로만 잇는다: 단축키(복사 · 붙여넣기)와 IME 조합 중 판단은 JediTerm 것을 그대로 쓴다.
- 구현한 플래그만 받고 답한다. 끄지 않고 죽은 프로그램 뒤를 위해 셸 프롬프트의 cwd 알림(OSC 7 · 9;9, ADR-0003)에서 끈다.
- win32-input-mode 는 Shift+Enter 하나에만 쓴다. 누름 · 뗌을 함께 보낸다. WSL 쪽에는 지금과 같은 CR 로 간다.
- 켜지 않은 프로그램에 보내는 바이트는 바꾸지 않는다. 예외는 예전에 Tanager 가 가로채 셸에 간 적이 없는 Alt+화살표다 — JediTerm 의 `ESC ESC [ A` 대신 xterm · Windows Terminal 과 같은 `CSI 1;3 A` 로 보낸다.
- **원칙: Tanager 기본 키는 셸 키를 가리지 않는다.** 포커스 Ctrl+Alt+화살표, 교환 Ctrl+Alt+Shift+←/→, 글자 크기 Ctrl+Alt+= / - / 0 으로 옮긴다. 탭 고르기 Ctrl+1…9 는 남긴다(사용자 결정). 동작 id 와 사용자가 지정한 키는 그대로다. 설정 창은 셸 · Claude Code 키를 고르면 받되 알린다.

## 결과
- 쉬워지는 것: Claude Code · fish · neovim 처럼 프로토콜을 묻는 프로그램이 설정 없이 확장 키를 쓴다.
- 남는 한계
  - xterm modifyOtherKeys 와 kitty 플래그 2 · 4 · 8 · 16 은 구현하지 않았다. modifyOtherKeys 만 쓰는 프로그램(vim 기본값, tmux)은 예전 바이트를 받는다.
  - 프로토콜을 켜지 않은 프로그램의 Ctrl+Enter 는 CR(Windows Terminal 은 LF), Ctrl+- 는 아무것도 가지 않는다(Windows Terminal 은 `-`). 되돌리기는 Ctrl+Shift+- 다.
  - ConPTY 판이 바뀌면(pty4j 올릴 때) `Pty4jKeyProtocolWindowsTest` · `Pty4jLauncherWslTest` 로 다시 확인한다. 1.25 부터 ConPTY 가 kitty 를 직접 다루면 이 길이 달라질 수 있다.
- JediTerm 이 같은 프로토콜을 지원하게 되면 `KeyProtocolTracker` 를 지우고 그것을 쓴다.
