# Tanager

<img src="docs/brand/tanager-logo.svg" width="96" height="96" alt="Tanager 로고">

[English](README.md) | **한국어**

[![CI](https://github.com/jjjuuuun/tanager/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/jjjuuuun/tanager/actions/workflows/ci.yml)
[![Release](https://img.shields.io/badge/release-v1.0.0-blue)](https://github.com/jjjuuuun/tanager/releases)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

Windows 용 데스크톱 터미널 관리 프로그램입니다. **WSL**, **Windows PowerShell 5.1**, **cmd** 터미널을 tmux 처럼 한 창에서 나눠 쓰고, 지금까지 작업한 모든 경로를 **폴더 트리**로 남겨 둡니다. 컴퓨터를 다시 켜도 어디서 무엇을 하고 있었는지 바로 알 수 있습니다.

> [!NOTE]
> **최신 릴리스: v1.0.0.** 지금까지의 분할 · 탭 · 폴더 트리 · 복원에 메뉴 막대, 바꾸는 즉시 반영되는 설정 창, 명령 팔레트, 셸 고르기가 더해졌습니다. 도구함 패널과 사이드바의 이전 Claude Code 대화는 이제 미리 보기가 아닌 정식 기능입니다. [로드맵](#로드맵)을 보세요.

## 왜 만들었나

WSL 에서 Claude Code 같은 작업을 오래 하다가 컴퓨터를 끄면, 어느 프로젝트의 어느 폴더에서 어떤 셸을 쓰고 있었는지 다시 찾아야 합니다. Tanager 는 환경별로 작업한 경로를 모두 기억해 왼쪽에 트리로 보여 주고, 다시 열면 나눠 둔 화면과 각 창의 마지막 경로를 그대로 되살립니다.

## 기능

| 기능 | 들어간 버전 |
|---|---|
| WSL 배포판 · Windows PowerShell 5.1 · cmd 를 한 창에서 (자동 탐지) | v0.2.0 |
| 눈이 편한 소프트 테마(둥근 모서리 · 짧은 전환 효과), 한글이 되는 터미널 글꼴(D2Coding) | v0.2.0 |
| 환경별 폴더 → 세션 트리(방문한 모든 경로), 고정 · 별칭 · 검색 | v0.3.0 |
| tmux 식 분할 — 나누기 · 크기 조정 · 이동 · 교환 · 줌 · 닫기를 **키보드와 마우스 모두로** | v0.4.0 |
| 다시 시작해도 탭 · 분할 · 각 창의 마지막 경로 복원 | v0.5.0 |
| 탭, 키 바꾸기, tmux 식 prefix 모드 | v0.5.0 |
| 시스템 / 다크 / 라이트 테마, 상태줄의 CPU · 메모리 · 디스크(WSL VM 포함) | v0.5.0 |
| 도구함 패널: 고른 폴더에서 쓸 수 있는 Claude Code 스킬 · 서브에이전트 · `CLAUDE.md` · MCP 서버 · 훅 · 권한 | v1.0.0(v0.5.0 미리 보기) |
| 사이드바 폴더 아래 이전 Claude Code 대화, `claude --resume` 으로 이어서 하기 | v1.0.0(v0.5.0 미리 보기) |
| 메뉴 막대, 명령 팔레트, 바꾸는 즉시 반영되는 설정 창, 터미널 색 구성표 | v1.0.0 |
| 셸을 골라 새 탭 · 분할 열기, 창을 다른 셸로 다시 열기, 기본 셸 지정 | v1.0.0 |
| macOS | v1.1.0(예정) |

PowerShell 7(`pwsh`)과 사용자 정의 셸 프로파일은 일부러 지원 범위에서 뺐습니다.

## 설치

**필요한 것:** Windows 10 또는 11 (x64, Windows 11 에서 확인). Java 는 설치하지 않아도 됩니다 — 필요한 만큼 줄인 Java 런타임이 함께 들어 있습니다.

[최신 릴리스](https://github.com/jjjuuuun/tanager/releases)에서 둘 중 하나를 받습니다. 어느 쪽도 관리자 권한이 필요 없습니다.

- **설치 파일** `Tanager-<버전>-windows-x64.msi` — 실행하면 현재 사용자용으로 `%LOCALAPPDATA%\Tanager` 에 설치되고 시작 메뉴에 **Tanager** 가 생깁니다. 지우려면 **설정 → 앱** 에서 Tanager 를 제거합니다.
- **압축 파일** `Tanager-<버전>-windows-x64.zip` — 원하는 곳에 풀고 `Tanager\Tanager.exe` 를 실행합니다. 지우려면 폴더를 삭제합니다.

**코드 서명이 없습니다**([ADR-0022](docs/adr/0022-v1-code-signing-unsigned.md)). 처음 실행하면 Windows SmartScreen 이 **"Windows의 PC 보호"** 화면에 알 수 없는 게시자를 보일 수 있습니다. **추가 정보**를 누른 뒤 **실행**을 누르세요.

릴리스마다 파일들의 SHA-256 체크섬 `SHA256SUMS.txt` 도 함께 올립니다(v0.5.0 부터). 받은 파일이 릴리스와 같은지 보려면 PowerShell 에서 `Get-FileHash <파일> -Algorithm SHA256` 을 실행해 그 파일의 줄과 해시를 비교하거나(대소문자는 상관없음), 내려받은 폴더에서 `sha256sum -c --ignore-missing SHA256SUMS.txt` 를 실행합니다(WSL · Git Bash).

## 사용 방법

### 창 구성

- **제목 표시줄**: 로고, 메뉴 막대(**파일** · **편집** · **보기** · **터미널** · **도움말**), 가운데 찾기 상자, 사이드바 · 도구함을 켜고 끄는 패널 토글 ◧ ◨.
- 왼쪽 **레일**: **작업 폴더** · **도구함**은 그 패널을 보이거나 숨기고, **⚙** 는 설정 · 설정 파일 · 키 바로 가기 · 색 구성표가 있는 작은 메뉴를 엽니다.
- 터미널 위 **탭 줄**: **+** 는 기본 셸로 새 탭을, **▾** 는 셸을 골라 엽니다.
- **창**: 머리줄에 환경과 지금 경로가 보입니다. 포커스 창과 마우스를 올린 창에는 ▥ ▤(분할) · □(줌) · **⋯**(창 메뉴) · ×(닫기)도 보입니다.
- **상태줄**: 지금 경로와 이름표가 붙은 리소스 항목. 예: `CPU 23%` · `메모리 9.1/31.8 GB` · `디스크 C: 44%` · `WSL Ubuntu · 메모리 3.2/16.0 GB`.

### 쓰는 법

1. `Tanager.exe` 를 실행합니다. 처음에는 이 PC 에서 찾은 셸 목록이 뜹니다 — WSL 배포판, Windows PowerShell 5.1, cmd. 화살표 키와 <kbd>Enter</kbd>(또는 <kbd>1</kbd>–<kbd>9</kbd>)로 고릅니다.
2. 그다음부터는 **마지막 작업 공간을 그대로 다시 엽니다**: 탭 · 분할 · 창마다의 셸과 마지막 경로 · 포커스 창 · 앱 창 위치. 각 창은 마지막 경로에서 새 셸로 뜹니다(실행 중이던 프로그램은 복원하지 않습니다). 사라진 경로는 홈에서 열고 창 머리줄에 알립니다.
3. 셸은 실제 터미널(ConPTY)에서 돕니다. 번들된 D2Coding 글꼴로 한글 표시와 입력이 됩니다.
4. `cd` 하면 창 머리줄 · 상태줄에 지금 경로가 보이고, 그 폴더가 **사이드바**의 환경("WSL · Ubuntu", "Windows") 아래에 나타납니다. 실행 중인 세션은 그 폴더 아래에 매달립니다. 더 이상 없는 폴더는 흐리게 보입니다.
5. 아래 키나 창 머리줄 버튼으로 창을 나눕니다. 경계선을 끌어 크기를 바꾸고, 머리줄(≡)을 잡아 다른 창 위로 끌면 옮기거나 바꿉니다.
6. **탭**: <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>T</kbd> 나 **+** 로 엽니다. 탭을 더블클릭하면 이름을 바꾸고, 끌면 순서를 바꿉니다. 창 머리줄을 탭(또는 **+**) 위로 끌면 창을 그 탭으로 옮깁니다.
7. **셸 고르기**: <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Space</kbd>, 탭 줄의 **▾**, 창 메뉴에서 셸을 골라 **새 탭에** · **오른쪽에** · **아래에** 엽니다(**▾** 목록에서 <kbd>Alt</kbd>+클릭 = 오른쪽에 분할). 창 메뉴의 **다른 셸로 다시 열기**는 폴더를 그대로 두고 WSL 과 Windows 경로를 바꿔 엽니다(`/mnt/c/work` → `C:\work`). **기본 셸로 지정**은 다음에 여는 창부터 씁니다.
8. **찾기 상자와 명령 팔레트**: <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>F</kbd> 로 사이드바의 폴더를 찾습니다. 먼저 `>` 를 치거나 <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>P</kbd> 를 누르면 메뉴의 모든 명령을 이름으로 찾아 <kbd>Enter</kbd> 로 실행합니다.
9. 사이드바에서 할 수 있는 것:
   - 폴더를 더블클릭하거나 <kbd>Enter</kbd> 를 누르거나 창 위로 끌어 놓으면 새 창으로 엽니다(창 가운데에 놓으면 새 탭). 오른쪽 클릭하면 **여기서 열기 ▸ 오른쪽 · 아래**와 **다른 셸로 열기 ▸** 가 있습니다 — WSL 과 Windows 경로는 알아서 바꿉니다.
   - 세션을 누르면 그 창으로 갑니다. 세션 메뉴로 재시작하거나 닫을 수도 있습니다.
   - 폴더 메뉴(오른쪽 클릭 · 메뉴 키 · <kbd>Shift</kbd>+<kbd>F10</kbd>)에서 경로 복사 · 고정 · 별칭 · 숨기기 · 기록 삭제도 할 수 있습니다.
10. **상태줄** 항목은 경고 수준을 넘으면 경고색이 됩니다. 누르면 작업 관리자나 디스크 정리를 열고, 오른쪽 클릭으로 항목을 끕니다. WSL 값은 그 배포판이 실행 중일 때만 읽어 멈춘 WSL VM 을 깨우지 않습니다. **보기 › 상태줄**로 상태줄 전체를 숨깁니다.
11. **보기** 메뉴에서 테마와 터미널 글자 크기(<kbd>Ctrl</kbd>+<kbd>=</kbd> / <kbd>Ctrl</kbd>+<kbd>-</kbd> / <kbd>Ctrl</kbd>+<kbd>0</kbd>, 8–32pt)도 바꿉니다. 글자 크기는 잠시 바꾸는 것이라 설정의 글자 크기는 그대로입니다.
12. 셸이 끝나면 그 창에 종료 코드가 보입니다. <kbd>Enter</kbd> 는 마지막으로 알린 경로에서 다시 시작하고, <kbd>Tab</kbd> 은 다른 셸을 고르고, <kbd>Esc</kbd> 는 창을 닫습니다.

테마는 따로 고르지 않으면 Windows 의 라이트 / 다크 모드를 따릅니다. 화면은 영어이고, Windows 표시 언어가 한국어면 한국어입니다. 작업 기록과 작업 공간은 바뀔 때마다 1초 안에 `%APPDATA%\Tanager\state.json` 에 저장됩니다.

### 도구함과 Claude Code 대화

둘 다 파일을 읽기만 하고 Claude Code 설정을 바꾸지 않습니다.

- **도구함 패널**(오른쪽, <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>K</kbd>): 폴더나 세션을 고르거나 포커스 창에서 `cd` 하면, 그 경로에 적용되는 Claude Code 스킬 · 커맨드, 서브에이전트, 메모리(`CLAUDE.md` · rules), MCP 서버, 훅 · 권한을 보여 줍니다. 프로젝트와 상위 폴더 · 사용자 설정 · 관리형 설정에서 온 항목에 배지가 붙고, 가려진 항목은 흐리게 보입니다. WSL 창은 그 배포판의 `~/.claude` 를 읽습니다. 비밀값(MCP `env` · 헤더 · 토큰)은 `••••` 로 가립니다. `CLAUDE_CONFIG_DIR` 을 따릅니다. **찾기**(<kbd>Ctrl</kbd>+<kbd>F</kbd>)로 목록을 줄입니다. 항목을 펼치면 **/이름 입력**(포커스 창에 `/이름 ` 을 Enter 없이 보냄, 스킬 · 커맨드) · **파일 열기**(원본을 기본 편집기로) · **경로 복사**가 있습니다.
- **이전 대화**: Claude Code 를 쓴 폴더에 말풍선 아이콘과 접힌 **대화 N** 묶음이 붙고, 펴면 최근 대화가 보입니다. 대화를 더블클릭하거나 **이어서 하기**를 고르면 그 폴더에 새 창을 열고 `claude --resume <id>` 를 실행합니다. 폴더 메뉴에는 **여기서 claude --continue** 가 있습니다. 작업 경로 · 첫 메시지 앞부분 · 파일 시각만 읽고 메모리에만 둡니다.

### 키 바인딩

기본 키 바인딩(Windows)입니다. Tanager 의 키는 셸에 포커스가 있어도 동작하고, bash 의 <kbd>Alt</kbd>+<kbd>←</kbd> 같은 셸 키보다 먼저입니다. 모든 키는 **설정 › 키**(`config.json` 의 `keys.bindings`)에서 바꿀 수 있습니다.

| 동작 | 키 | 마우스 |
|---|---|---|
| 오른쪽 / 아래로 분할 | <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>=</kbd> / <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>-</kbd> | 창 머리줄 ▥ / ▤, 또는 **⋯** ▸ 분할 |
| 포커스 이동 | <kbd>Alt</kbd>+<kbd>←↑→↓</kbd> | 창 클릭 |
| 크기 조정(5 %) | <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>←↑→↓</kbd> | 경계선 드래그(더블클릭 = 50:50) |
| 줌 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Z</kbd> | 머리줄 □ 또는 머리줄 더블클릭 |
| 창 닫기 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>W</kbd> | 머리줄 × |
| 창 이동 / 교환 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>←→</kbd>(교환) | 머리줄 ≡ 를 다른 창의 가장자리(이동) · 가운데(교환)로 끌기 |
| 새 탭(기본 셸) | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>T</kbd> | 탭 줄의 **+** |
| 셸 고르기(새 탭 · 오른쪽 · 아래 · 다시 열기 · 기본) | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Space</kbd> | 탭 줄의 **▾**, 또는 창 머리줄의 **⋯** |
| 다음 / 이전 탭 | <kbd>Ctrl</kbd>+<kbd>Tab</kbd> / <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Tab</kbd> | 탭 클릭, 또는 탭 줄에서 휠 |
| 탭 1–9 로 가기 | <kbd>Ctrl</kbd>+<kbd>1</kbd>–<kbd>9</kbd> | — |
| 탭 이름 바꾸기 / 순서 / 닫기 | — | 더블클릭 / 끌기 / 가운데 클릭 또는 × |
| 창을 다른 탭으로 옮기기 | — | 머리줄 ≡ 를 탭 위로, 새 탭이면 **+** 위로 끌기 |
| 작업 기록의 폴더 열기 | 사이드바에서 <kbd>Enter</kbd> | 더블클릭, 또는 창 위로 끌어다 놓기 |
| 폴더 찾기 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>F</kbd> | 제목 표시줄 찾기 상자 |
| 폴더에서 열기… | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>O</kbd> | **파일** 메뉴 |
| 명령 팔레트 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>P</kbd> | 찾기 상자에 `>` 입력 |
| 사이드바 보이기 / 숨기기 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>E</kbd> | 제목 표시줄 ◧, 또는 레일의 **작업 폴더** |
| 도구함 보이기 / 숨기기 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>K</kbd> | 제목 표시줄 ◨, 또는 레일의 **도구함**. 왼쪽 경계를 끌어 폭 조정 |
| 터미널 글자 크게 / 작게 / 원래 크기 | <kbd>Ctrl</kbd>+<kbd>=</kbd> / <kbd>Ctrl</kbd>+<kbd>-</kbd> / <kbd>Ctrl</kbd>+<kbd>0</kbd> | **보기** 메뉴 |
| 설정 | <kbd>Ctrl</kbd>+<kbd>,</kbd> | 레일의 **⚙**, 또는 **파일 › 설정** |
| 메뉴 막대 | <kbd>Alt</kbd>(눌렀다 떼기) 다음 밑줄 글자 | 메뉴 클릭 |

<kbd>Alt</kbd>+<kbd>F</kbd> 처럼 다른 키와 함께 누른 <kbd>Alt</kbd> 는 메뉴 막대가 가져가지 않고 셸로 갑니다. 터미널의 복사 · 붙여넣기는 <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>C</kbd> / <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>V</kbd> 입니다(**편집** 메뉴에도 있음).

**prefix 모드(tmux 식, 기본 꺼짐).** **설정 › 키**에서 `ctrl B` 같은 prefix 키를 정합니다(또는 `"keys": { "prefix": "ctrl B" }`). prefix 를 누르고 1.5초 안에 누른 키 하나를 명령으로 읽고, 기다리는 동안 상태줄에 `PREFIX` 가 보입니다.

| prefix 다음 | 동작 |
|---|---|
| <kbd>%</kbd> / <kbd>"</kbd> | 오른쪽 / 아래로 분할 |
| <kbd>←↑→↓</kbd> | 포커스 이동 |
| <kbd>Ctrl</kbd>+<kbd>←↑→↓</kbd> | 크기 조정 |
| <kbd>z</kbd> / <kbd>x</kbd> | 줌 / 창 닫기 |
| <kbd>{</kbd> / <kbd>}</kbd> | 왼쪽 / 오른쪽과 교환 |
| <kbd>c</kbd> / <kbd>n</kbd> / <kbd>p</kbd> | 새 탭 / 다음 탭 / 이전 탭 |
| <kbd>1</kbd>–<kbd>9</kbd>, <kbd>0</kbd> | 탭 1–9, 탭 10 으로 가기 |

Tanager 는 셸 통합 스크립트가 프롬프트마다 알려 주는 현재 경로(bash 는 OSC 7, PowerShell · cmd 는 OSC 9;9)로 각 셸의 위치를 압니다. 입력한 명령이나 출력은 기록하지 않고 **경로만** 남깁니다.

### 설정

<kbd>Ctrl</kbd>+<kbd>,</kbd> 가 **설정 창**을 엽니다: 일반 · 모양 · 터미널 · 셸 · 키 · 도구함 · 이력 · 상태줄 · Claude Code 위치. 바꾸면 바로 반영되고 — 테마와 실행 중인 터미널의 글꼴 · 색까지 — `%APPDATA%\Tanager\config.json` 에 저장됩니다. **설정 찾기**(<kbd>Ctrl</kbd>+<kbd>F</kbd>)는 이름 · 설명 · JSON 키를 찾습니다. **↺ 변경됨**은 그 항목만, **기본값으로 되돌리기**는 분류 전체를 기본값으로 되돌립니다. 한글 글리프가 없는 글꼴이나 이미 쓰는 키처럼 쓸 수 없는 값은 표시하고 저장하지 않습니다.

**터미널 색 구성표**: Soft Midnight · Soft Paper 가 들어 있습니다. 다크 테마와 라이트 테마에 하나씩 고르거나, **구성표 가져오기…**로 `.json` 구성표를 더합니다(먼저 확인한 뒤 `%APPDATA%\Tanager\schemes\` 에 복사).

파일을 직접 고쳐도 됩니다: **설정 파일 열기 (JSON)**(설정 창 · **파일** 메뉴 · **⚙** 메뉴)가 `config.json` 을 기본 편집기로 열고, 저장하면 바로 반영됩니다. 모든 키는 선택 항목이고, 틀린 값은 상태줄에 알리고 기본값을 씁니다. Tanager 가 설정을 쓸 때는 그 값만 제자리에서 고치므로, 주석 · 키 순서 · 모르는 키가 적은 그대로 남습니다.

```jsonc
{
  "openPlacement": "RIGHT",                                  // RIGHT | DOWN | NEW_TAB
  "appearance": { "theme": "SYSTEM", "animations": "AUTO" },  // SYSTEM | DARK | LIGHT · AUTO | ON | OFF
  "terminal": { "font": "D2Coding", "size": 14, "lineHeight": 1.2, "scrollback": 10000,
                "colorScheme": { "dark": "soft-midnight", "light": "soft-paper" } },
  "history": { "maxEntries": 2000, "exclude": ["/tmp/**", "**/node_modules/**"] },
  "monitor": { "enabled": true, "intervalSec": 2, "items": ["CPU", "MEMORY", "DISK", "WSL"],
               "thresholds": { "cpu": 0.90, "cpuSustainSec": 10, "memory": 0.85, "disk": 0.90 } },
  "keys": { "prefix": null, "bindings": { "pane.splitRight": "alt shift EQUALS" } },
  "toolkit": { "importClaudeProjects": true }                // false = 이전 Claude Code 대화를 읽지 않음
}
```

위 값이 기본값입니다. 단 `keys.bindings` 의 기본은 비어 있고, 위 줄은 바꾸는 예시입니다. `keys.bindings` 의 동작 id 와 `toolkit.paths`(Claude Code 위치 바꾸기)는 [설계 기술서](docs/plans/02-SDD.html) §8.2 · §9.3 에 있습니다.

## 소스에서 빌드

**필요한 것**

- Git
- Gradle 을 띄울 JDK 17 이상(아무 배포판이나, `PATH` 에). 프로젝트 자체는 **Java 25** 로 빌드하며, 없으면 Gradle 이 자동으로 내려받습니다.
- 앱 실행과 패키지 빌드는 Windows. 핵심 모듈과 테스트는 Linux / WSL 에서도 됩니다.

```bash
git clone https://github.com/jjjuuuun/tanager.git
cd tanager
./gradlew check                      # 포맷 검사 + 전체 테스트 + 아키텍처 규칙 + 커버리지
./gradlew :bootstrap:run             # 앱 실행
./gradlew :bootstrap:jpackageImage   # Windows: app/bootstrap/build/jpackage/Tanager/Tanager.exe
```

Windows 에서는 `./gradlew` 대신 `gradlew.bat` 을 씁니다. 같은 작업 트리를 WSL 과 Windows 에서 번갈아 빌드해도, WSL 쪽은 `build/wsl/` 에 쓰므로 섞이지 않습니다.

## 프로젝트 구조

Gradle 모듈로 나눈 헥사고날 아키텍처입니다([ADR-0002](docs/adr/0002-hexagonal-multimodule.md)). 의존은 안쪽으로만 향하고 ArchUnit 이 검사합니다.

```
app/
├── domain/                순수 Java 규칙 (I/O · UI · 스레드 없음)
├── application/           유스케이스와 포트
├── adapter/
│   ├── pty/               pty4j / ConPTY 로 터미널 실행
│   ├── persistence/       상태 · 설정 저장 (JSON)
│   └── toolkit/claude/    Claude Code 설정 읽기 (읽기 전용)
├── platform/
│   ├── windows/           WSL · PowerShell 5.1 · cmd 처리
│   └── macos/             macOS 처리 (v1.1.0)
├── ui/                    Swing + FlatLaf + JediTerm 화면
├── bootstrap/             조립 루트와 패키징
└── architecture/          ArchUnit 규칙
build-logic/               Gradle 공통 설정(convention plugin)
docs/                      계획서(HTML) · ADR
```

기술 스택: Java 25 · Gradle 9.9 · Swing + FlatLaf · JediTerm · pty4j · Jackson · JUnit 6 · jqwik · ArchUnit · jpackage.

## 기여 · 개발 방식

- **브랜치:** `dev` 가 통합 브랜치입니다. 모든 변경은 `dev` 로 가는 PR 로 들어가고 squash 병합됩니다. `main` 은 릴리스만 받습니다(`dev → main` merge commit 후 `vX.Y.Z` 태그).
- **커밋:** 모듈 scope 가 필수인 [Conventional Commits](https://www.conventionalcommits.org/) — 예 `feat(ui): 사이드바 폴더 트리 추가`.
- **테스트 먼저:** RED → GREEN → REFACTOR. 커버리지 domain 90 % · application 80 % 이상.
- **클론 직후 한 번:**

  ```bash
  git config core.hooksPath .githooks     # 커밋 메시지 · 브랜치 이름 검사
  git config commit.template .gitmessage
  git config core.autocrlf false          # 줄바꿈은 .gitattributes 가 정함
  ```

자세한 규칙은 [`.claude/rules/git.md`](.claude/rules/git.md) 에 있습니다.

## 문서

- [프로젝트 구성 및 설계 계획서](docs/plans/01-프로젝트-구성-설계.html) — 스택 · 구조 · 방법론 · Git 전략 · CI (HTML)
- [소프트웨어 설계 기술서(SDD)](docs/plans/02-SDD.html) — 요구사항 · 설계 · 로드맵 (HTML)
- [아키텍처 결정 기록(ADR)](docs/adr/)

## 로드맵

| 버전 | 마일스톤 |
|---|---|
| v0.1.0 | 골격 — 모듈, 아키텍처 규칙, 플랫폼 선택, 패키징 ✅ |
| v0.2.0 | 단일 터미널 — 셸 탐지, 터미널 창 하나, 종료 후 재시작, 소프트 테마 ✅ |
| v0.3.0 | 이력과 폴더 트리 — 경로 추적, 폴더 → 세션 트리, 고정 · 검색 ✅ |
| v0.4.0 | 분할 — 나누기 · 크기 · 줌 · 교환 · 이동을 키보드와 마우스로, 트리에서 열기 ✅ |
| v0.5.0 | 복원 · 탭 · 설정 · 테마 · 리소스 표시 — 도구함 · Claude Code 대화 미리 보기 포함 ✅ |
| **v1.0.0** | 도구함 패널과 Claude Code 대화, 메뉴 막대 · 설정 창 · 명령 팔레트 · 셸 고르기, 안정화 ✅ |
| v1.1.0 | macOS (다음, 예정) |

## 라이선스

Tanager 는 [MIT 라이선스](LICENSE)로 배포합니다. 함께 쓰는 외부 구성 요소(JediTerm, pty4j, JNA, FlatLaf, Jackson 등)는 각자의 라이선스를 따릅니다.
