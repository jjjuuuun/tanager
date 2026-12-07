# 0026. Claude Code 입력 기다림은 탭 제목 앞 상태 표시로 판정한다

- 상태: 채택
- 날짜: 2026-12-07
- 관련: #375, SDD FR-TK-14 · NFR-01, ADR-0003 · 0015

## 맥락
여러 창에서 Claude Code 를 돌리면 어느 창이 일을 마치거나 권한을 묻고 기다리는지 놓친다(#375). Tanager 는 Claude 설정 파일을 쓰지 않으므로(도구함 규칙), 판정은 창의 PTY 출력에서 해야 한다.

실측(Claude Code 2.1.336, 2026-12-04)과 문서(code.claude.com `terminal-config` · `settings-reference`)로 확인한 것:
- 알림 채널 `preferredNotifChannel` 의 기본값 `auto` 는 iTerm2 · Ghostty · Kitty 에만 데스크톱 알림(OSC 9 · 99 · 777)을, Terminal.app 에는 조건부로 BEL 을 보내고, **그 밖의 터미널(Tanager 포함)에는 아무것도 보내지 않는다.** `terminal_bell` 로 바꾼 사용자만 BEL 을 받는다.
- Claude Code 는 시작할 때 `OSC 7501;?`(Program Status Protocol)를 묻는다. 답이 없는 터미널에는 **탭 제목(OSC 0) 앞에 상태 표시**를 붙인다: 일하는 동안 `◐` · `◑` 가 번갈아, 쉬거나 입력을 기다리면 `✳`(ASCII 전용 터미널은 `>` · `*`). 끝날 때 제목을 비운다. 기본으로 켜져 있고 `CLAUDE_CODE_DISABLE_TERMINAL_TITLE=1` 이면 꺼진다.
- 글리프 자체는 문서에 없다. 바이너리의 제목 표시 설명("turning while Claude works, still while it rests or waits on you")과 출력 캡처로 확인했다.

## 선택지
1. **탭 제목 앞 표시가 일함 → 쉼으로 바뀌는 때를 기다림 시작으로 본다** — 기본 설정에서 오고, 일을 마침과 권한 확인을 함께 덮는다.
2. OSC 7501 질의에 답해 상태를 직접 받는다 — 프로토콜 문서가 공개돼 있지 않고, 질의에 PTY 로 제때 답해야 해 어댑터 · UI 를 바꿔야 한다.
3. BEL 만 본다 — 기본 설정에서 오지 않고, 셸 자동 완성 벨과 구별되지 않는다.
4. 사용자 설정에 Notification 훅을 넣는다 — Tanager 는 Claude 설정을 쓰지 않는다.

## 결정
- 1 을 주 신호로 택한다. 도메인 `SignalScanner`(OSC 0 · 2 제목과 홀로 온 BEL) → `ClaudeMark`(제목 앞 표시 분류) → `AwaitingWatch`(일함 → 쉼 = 시작, 쉼 → 일함 · 빈 제목 = 끝) 순서다. 표시가 없는 다른 제목(Windows ConPTY 가 내보내는 훅 · 상태 줄 명령의 콘솔 제목)은 마지막 표시를 지우지 않는다.
- 3 은 보조 신호로만 쓴다: Claude 제목을 보지 못한 창이고, 그 창에서 Claude 대화가 실행 중일 때만(#322 · #386 판정) 받는다.
- 판정기는 셸 통합과 상관없이 모든 창의 출력에 붙는다(cmd 포함). 처리량은 `AwaitingInputTrackerThroughputTest`(perf 태그)로 지킨다.
- 상태는 저장하지 않는다(창 세션의 일시 값). 2 는 프로토콜이 공개되면 다시 본다.

## 결과
- 쉬워지는 것: 설정 없이 기본 Claude Code 로 기다리는 창을 머리줄 · 탭 · 사이드바 대화 줄에 표시한다.
- 남는 한계
  - Claude Code 가 글리프나 위치를 바꾸면 판정이 멈춘다. 고칠 곳은 `ClaudeMark` 한 곳이고, 판을 올릴 때 제목 캡처로 다시 확인한다.
  - **tmux 안의 Claude 는 표시되지 않는다.** tmux 가 안쪽 프로그램의 제목을 바깥 터미널로 넘기지 않는다(`set-titles` 를 켜도 tmux 의 형식으로 바뀐다).
  - **`✳` · `*` 로 시작하는 다른 프로그램의 제목은 오탐할 수 있다.** 다만 시작으로 보려면 바로 앞이 일함(`◐` · `◑` · `>` · 점자)이어야 하므로 둘이 이어서 와야 한다.
  - 권한 확인 중 제목이 `✳` 인지는 설명 문자열에 근거하고 실측하지 못했다(수동 확인 항목).
  - 제목을 끈 사용자는 `terminal_bell` 과 대화 가져오기가 켜져 있어야 표시된다. 벨로 켜진 기다림은 끝 신호가 없어 포커스 · 셸 종료로만 풀린다.
