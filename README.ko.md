# Tanager

<img src="docs/brand/tanager-logo.svg" width="96" height="96" alt="Tanager 로고">

[English](README.md) | **한국어**

[![CI](https://github.com/jjjuuuun/tanager/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/jjjuuuun/tanager/actions/workflows/ci.yml)
[![Release](https://img.shields.io/badge/release-v1.3.1-blue)](https://github.com/jjjuuuun/tanager/releases)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

Windows 용 데스크톱 터미널 관리 프로그램입니다. **WSL**, **Windows PowerShell 5.1**, **cmd**, **Git Bash** 터미널을 tmux 처럼 한 창에서 나눠 쓰고, 지금까지 작업한 모든 경로를 **폴더 트리**로 남겨 둡니다. 컴퓨터를 다시 켜도 어디서 무엇을 하고 있었는지 바로 알 수 있습니다.

> [!NOTE]
> **최신 릴리스: v1.3.1.** 모니터를 빼면 창을 남은 화면에 맞춥니다. 1.3.0 에서 바뀐 것: Claude Code 가 일하는 모습을 봅니다. 창이 Claude Code 가 입력을 기다리는지와 컨텍스트가 얼마나 찼는지 보이고, 돌던 대화는 다시 켜도 이어 열리며, 실행 중인 서브에이전트가 대화 아래에 보입니다. 대화 이름 바꾸기 · 보관, 대화마다 바뀐 줄 보기, 도구함의 자동 메모리 · 계정 스킬 · 플러그인. 선택하면 복사, 탐색기 파일을 경로로 붙여넣기, 레일의 알림. **Claude Code 2.1.275 이상이 필요하고**([Claude Code 버전](#claude-code-버전)), `state.json` 을 이전 버전이 읽기 전용으로만 여는 형식으로 저장하며, 상태줄 스크립트에 줄을 더해 Claude Code 사용률을 연결합니다(끌 수 있음). [로드맵](#로드맵)을 보세요.

## 왜 만들었나

WSL 에서 Claude Code 같은 작업을 오래 하다가 컴퓨터를 끄면, 어느 프로젝트의 어느 폴더에서 어떤 셸을 쓰고 있었는지 다시 찾아야 합니다. Tanager 는 환경별로 작업한 경로를 모두 기억해 왼쪽에 트리로 보여 주고, 다시 열면 나눠 둔 화면과 각 창의 마지막 경로를 그대로 되살립니다.

## 기능

| 기능 | 들어간 버전 |
|---|---|
| WSL 배포판 · Windows PowerShell 5.1 · cmd 를 한 창에서 (자동 탐지) | v0.2.0 |
| 눈이 편한 소프트 테마(둥근 모서리 · 짧은 전환 효과), 한글이 되는 터미널 글꼴(D2Coding) | v0.2.0 |
| 환경별 폴더 트리(방문한 모든 경로), 고정 · 별칭 · 검색 | v0.3.0 |
| tmux 식 분할 — 나누기 · 크기 조정 · 이동 · 교환 · 줌 · 닫기를 **키보드와 마우스 모두로** | v0.4.0 |
| 다시 시작해도 탭 · 분할 · 각 창의 마지막 경로 복원 | v0.5.0 |
| 탭, 키 바꾸기, tmux 식 prefix 모드 | v0.5.0 |
| 시스템 / 다크 / 라이트 테마, 상태줄의 CPU · 메모리 · 디스크(WSL VM 포함) | v0.5.0 |
| 도구함 패널: 고른 폴더에서 쓸 수 있는 Claude Code 스킬 · 서브에이전트 · `CLAUDE.md` · MCP 서버 · 훅 · 권한 | v1.0.0(v0.5.0 미리 보기) |
| 사이드바 폴더 아래 이전 Claude Code 대화, `claude --resume` 으로 이어서 하기 | v1.0.0(v0.5.0 미리 보기) |
| 메뉴 막대, 명령 팔레트, 설정 창, 터미널 색 구성표 | v1.0.0 |
| 셸을 골라 새 탭 · 분할 열기, 창을 다른 셸로 다시 열기, 기본 셸 지정 | v1.0.0 |
| 레일로 왼쪽 사이드바의 작업 폴더 · 도구함 화면 전환, 사이드바 폭 조절, 마지막 창을 닫아도 Tanager 유지, **설정** 메뉴와 레일의 테마 버튼 | v1.1.0 |
| `[Windows]` · `[WSL]` 태그가 붙은 한 줄 상태줄 · 실시간 그래프 · 4단계 색 · WSL CPU, **저장** · **적용**으로 반영하는 설정, 화면 언어 고르기 | v1.1.0 |
| Git Bash(Git for Windows 가 있으면 자동 탐지), **설정 › 셸**에서 셸마다 실행 파일 고르기 | v1.2.0 |
| 요청하는 프로그램에 확장 키 전달(예: Claude Code 의 <kbd>Shift</kbd>+<kbd>Enter</kbd>), 셸 키를 가리지 않는 기본 키 | v1.2.0 |
| 폴더 바로 아래의 대화와 실행 중 표시(초록 점), 도구함의 **Local** / **Global** 그룹, 탭 줄의 빈 곳에 창을 놓아 새 탭 만들기 | v1.2.0 |
| Claude Code 5시간 · 주간 사용률 아이콘, **산출물** 화면(Claude 가 폴더에서 만든 것), **Claude 데이터** 화면(차지하는 크기) | v1.2.0 |
| 창 머리줄에 Claude Code 입력 대기 · 컨텍스트 사용률, 돌던 대화를 다시 켤 때 이어 열기, 실행 중 대화 아래 서브에이전트 · 백그라운드 명령 | v1.3.0 |
| 대화 이름 바꾸기 · 보관, **산출물**에서 대화별 바뀐 줄 수와 바뀐 내용 나란히 보기 | v1.3.0 |
| 도구함의 자동 메모리 · claude.ai 계정 스킬 · 플러그인, 낮은 Claude Code 버전 안내, 저절로 연결되는 사용률 | v1.3.0 |
| 선택하면 복사, 탐색기 파일을 경로로 붙여넣기 · 끌어 놓기, 레일의 알림, 준비 중 표시 | v1.3.0 |
| macOS | v2.0.0(예정) |

PowerShell 7(`pwsh`), 사용자 정의 셸 프로파일, MSYS2 나 Cygwin 단독 설치는 일부러 지원 범위에서 뺐습니다.

## 설치

**필요한 것:** Windows 10 또는 11 (x64, Windows 11 에서 확인). Java 는 설치하지 않아도 됩니다 — 필요한 만큼 줄인 Java 런타임이 함께 들어 있습니다.

[최신 릴리스](https://github.com/jjjuuuun/tanager/releases)에서 둘 중 하나를 받습니다. 어느 쪽도 관리자 권한이 필요 없습니다.

- **설치 파일** `Tanager-<버전>-windows-x64.msi` — 실행하면 현재 사용자용으로 `%LOCALAPPDATA%\Tanager` 에 설치되고 시작 메뉴에 **Tanager** 가 생깁니다. 지우려면 **설정 → 앱** 에서 Tanager 를 제거합니다.
- **압축 파일** `Tanager-<버전>-windows-x64.zip` — 원하는 곳에 풀고 `Tanager\Tanager.exe` 를 실행합니다. 지우려면 폴더를 삭제합니다.

**코드 서명이 없습니다**([ADR-0022](docs/adr/0022-v1-code-signing-unsigned.md)). 처음 실행하면 Windows SmartScreen 이 **"Windows의 PC 보호"** 화면에 알 수 없는 게시자를 보일 수 있습니다. **추가 정보**를 누른 뒤 **실행**을 누르세요.

릴리스마다 파일들의 SHA-256 체크섬 `SHA256SUMS.txt` 도 함께 올립니다(v0.5.0 부터). 받은 파일이 릴리스와 같은지 보려면 PowerShell 에서 `Get-FileHash <파일> -Algorithm SHA256` 을 실행해 그 파일의 줄과 해시를 비교하거나(대소문자는 상관없음), 내려받은 폴더에서 `sha256sum -c --ignore-missing SHA256SUMS.txt` 를 실행합니다(WSL · Git Bash).

## 사용 방법

### 창 구성

- **제목 표시줄**: 로고, 메뉴 막대(**파일** · **편집** · **보기** · **터미널** · **설정** · **도움말**), 가운데 찾기 상자.
- 왼쪽 **레일**: **작업 폴더** · **도구함** · **산출물** · **Claude 데이터**로 사이드바에 보일 화면을 고릅니다. 이미 보이는 화면을 다시 누르면 사이드바가 접힙니다. 레일 아래쪽에는 알림 아이콘, Claude Code 사용률 아이콘, 테마 버튼(해 또는 달)이 있습니다. 테마 버튼으로 **다크** · **라이트** · **시스템**을 고릅니다.
- **사이드바**: 오른쪽 경계를 끌어 폭을 바꾸고(경계 더블클릭 = 기본 폭), **보기 › 사이드바 넓게 / 사이드바 좁게**도 씁니다. 머리의 **«** 로 접습니다.
- 터미널 위 **탭 줄**: **+** 는 기본 셸로 새 탭을, **▾** 는 셸을 골라 엽니다. 창 머리줄을 **+** 나 그 오른쪽 어디든 놓으면 창을 새 탭으로 옮깁니다.
- **창**: 머리줄에 환경과 지금 경로가 보이고, 그 창에서 Claude Code 가 돌면 컨텍스트 사용률(`ctx 45%`)과, 입력을 기다릴 때 **입력 대기**가 보입니다. 포커스 창과 마우스를 올린 창에는 ▥ ▤(분할) · □(줌) · **⋯**(창 메뉴) · ×(닫기)도 보입니다.
- **알림**(레일 아래쪽 아이콘): 쓸 수 없는 설정 같은 Tanager 의 알림을 상태줄 대신 여기 모읍니다. 새 알림이 오면 주의 색으로 깜빡이고 안 읽은 수가 붙습니다. 아이콘을 누르거나 **보기 › 알림 보기**를 고르면 최근 알림이 시각 · **경로 복사**와 함께 보입니다.
- **상태줄**: 지금 경로와, 한 줄에 `[Windows]` 묶음과 WSL 창이 열려 있으면 `[WSL <배포판>]` 묶음. 예: `[Windows] CPU ▁▃ 4%   메모리 ▂▃ 10.3/15.7 GB (66%)   디스크 C: 120/456 GB (26%)  │  [WSL Ubuntu-24.04] CPU ▁ 2%   메모리 ▁▂ 1.6/10.7 GB (15%)   디스크 121/1007 GB (12%)`. 항목은 명칭 → 그래프 → 값 순서입니다.
- **빈 화면**: 마지막 창을 닫아도 Tanager 는 켜져 있고, 찾은 셸마다 버튼을 보입니다(기본 셸 표시). 끝내려면 창 닫기 버튼, <kbd>Alt</kbd>+<kbd>F4</kbd>, **파일 › 끝내기**를 씁니다.

### 쓰는 법

1. `Tanager.exe` 를 실행합니다. 처음에는 이 PC 에서 찾은 셸 목록이 뜹니다 — WSL 배포판, Windows PowerShell 5.1, cmd, 그리고 Git for Windows 가 있으면 Git Bash. 화살표 키와 <kbd>Enter</kbd>(또는 <kbd>1</kbd>–<kbd>9</kbd>)로 고릅니다.
2. 그다음부터는 **마지막 작업 공간을 그대로 다시 엽니다**: 탭 · 분할 · 창마다의 셸과 마지막 경로 · 포커스 창 · 앱 창 위치. 각 창은 마지막 경로에서 새 셸로 뜹니다(실행 중이던 프로그램은 복원하지 않습니다). 창에서 Claude Code 가 돌고 있었으면 그 창은 `claude --resume <id>` 로 대화를 이어 엽니다(**설정 › 도구함**에서 끔). 사라진 경로는 홈에서 열고 창 머리줄에 알립니다.
3. 셸은 실제 터미널(ConPTY)에서 돕니다. 번들된 D2Coding 글꼴로 한글 표시와 입력이 됩니다.
4. `cd` 하면 창 머리줄 · 상태줄에 지금 경로가 보이고, 그 폴더가 **사이드바**의 환경("WSL · Ubuntu", "Windows". Git Bash 폴더는 "Windows") 아래에 나타납니다. 이전 Claude Code 대화는 그 폴더 바로 아래에 있고, 열린 셸은 트리에 보이지 않습니다. 더 이상 없는 폴더는 흐리게 보입니다.
5. 아래 키나 창 머리줄 버튼으로 창을 나눕니다. 경계선을 끌어 크기를 바꾸고, 머리줄(≡)을 잡아 다른 창 위로 끌면 옮기거나 바꿉니다.
6. **탭**: <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>T</kbd> 나 **+** 로 엽니다. 탭을 더블클릭하면 이름을 바꾸고, 끌면 순서를 바꿉니다. 창 머리줄을 탭 위로 끌면 창을 그 탭으로 옮깁니다. **+** 나 오른쪽 여백에 놓으면 새 탭이 됩니다(**터미널 › 이 창을 새 탭으로**도 같음). 탭에 하나뿐인 창은 그대로 있습니다.
7. **셸 고르기**: <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Space</kbd>, 탭 줄의 **▾**, 창 메뉴에서 셸을 골라 **새 탭에** · **오른쪽에** · **아래에** 엽니다(**▾** 목록에서 <kbd>Alt</kbd>+클릭 = 오른쪽에 분할). 창 메뉴의 **다른 셸로 다시 열기**는 폴더를 그대로 두고 WSL 과 Windows 경로를 바꿔 엽니다(`/mnt/c/work` → `C:\work`). **기본 셸로 지정**은 다음에 여는 창부터 씁니다.
8. **찾기 상자와 명령 팔레트**: <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>F</kbd> 로 사이드바의 폴더를 찾습니다. 먼저 `>` 를 치거나 <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>P</kbd> 를 누르면 메뉴의 모든 명령을 이름으로 찾아 <kbd>Enter</kbd> 로 실행합니다.
9. 사이드바에서 할 수 있는 것:
   - 폴더를 더블클릭하거나 <kbd>Enter</kbd> 를 누르거나 창 위로 끌어 놓으면 새 창으로 엽니다(창 가운데에 놓으면 새 탭). 오른쪽 클릭하면 **여기서 열기 ▸ 오른쪽 · 아래**와 **다른 셸로 열기 ▸** 가 있습니다 — WSL 과 Windows 경로는 알아서 바꿉니다.
   - 대화를 더블클릭하면 이어서 합니다. 지금 Tanager 창에서 실행 중인 대화에는 초록 점이, 입력을 기다리는 대화에는 주황 점이 붙고, 그 아래에 돌고 있는 서브에이전트와 백그라운드 명령이 보입니다.
   - 대화를 오른쪽 클릭하면 **이름 바꾸기…**(<kbd>F2</kbd>) · **보관**이 있습니다. 보관한 대화는 숨고, 폴더 메뉴의 **보관한 대화 보기**로 꺼냅니다.
   - 폴더 메뉴(오른쪽 클릭 · 메뉴 키 · <kbd>Shift</kbd>+<kbd>F10</kbd>)에서 경로 복사 · 고정 · 별칭 · 숨기기 · 기록 삭제도 할 수 있습니다.
10. **상태줄**은 CPU · 메모리에 최근 사용률 작은 그래프(0–100%)를 붙이고, CPU · 메모리 · 디스크를 단계별 색으로 보입니다: 낮음(50% 미만) · 보통 · 높음(75% 이상) · 위험(경고 기준 이상, CPU 는 10초 이어질 때). 툴팁에 단계와 각 단계가 시작하는 값이 보입니다. Windows 디스크는 포커스 창의 드라이브이고, 창이 WSL 자체 파일 시스템에 있으면 시스템 드라이브입니다. WSL 묶음은 WSL 안에서 쓰는 CPU · 메모리와 리눅스 디스크를 보이며, WSL 창이 열려 있을 때만 5초마다 재므로 멈춘 WSL VM 을 깨우지 않습니다. 항목을 누르면 작업 관리자나 디스크 정리를 열고, 오른쪽 클릭으로 항목을 끕니다. 상태줄이 좁으면 그래프, 그다음 괄호 퍼센트부터 숨깁니다. **보기 › 상태줄**로 상태줄 전체를 숨깁니다.
11. **보기** 메뉴에서 터미널 글자 크기(<kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>=</kbd> / <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>-</kbd> / <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>0</kbd>, 8–32pt)도 바꿉니다. 글자 크기는 잠시 바꾸는 것이라 설정의 글자 크기는 그대로입니다. 테마는 **설정** 메뉴와 레일에 있습니다.
12. 셸이 끝나면 그 창에 종료 코드가 보입니다. <kbd>Enter</kbd> 는 마지막으로 알린 경로에서 다시 시작하고, <kbd>Tab</kbd> 은 다른 셸을 고르고, <kbd>Esc</kbd> 는 창을 닫습니다. 마지막 창이나 탭을 닫으면 빈 화면이 보이고, 거기서 셸을 고르거나 사이드바에서 폴더를 열어 다시 시작합니다.

테마는 따로 고르지 않으면 Windows 의 라이트 / 다크 모드를 따릅니다. 화면 언어는 **설정 › 일반 › 언어**에서 고르지 않으면 Windows 표시 언어를 따릅니다(한국어면 한국어, 아니면 영어). 작업 기록과 작업 공간은 바뀔 때마다 1초 안에 `%APPDATA%\Tanager\state.json` 에 저장됩니다.

### Claude Code: 도구함 · 대화 · 산출물 · 사용률

모두 파일을 읽기만 하고 Claude Code 설정을 바꾸지 않습니다. **사용률**의 자동 연결만 예외입니다.

- **도구함**(왼쪽 사이드바의 한 화면: 레일의 **도구함** 또는 <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>K</kbd>, 보이는 동안 폴더 트리 대신 보임): 폴더나 대화를 고르거나 포커스 창에서 `cd` 하면, 그 경로에 적용되는 Claude Code 스킬 · 커맨드, 서브에이전트, 메모리(`CLAUDE.md` · rules), MCP 서버, 훅 · 권한을 보여 줍니다. 항목은 두 그룹으로 나뉩니다: **Local**(이 폴더에서만 쓰는 것 — 프로젝트 · 개인 설정 · 상위 폴더)과 **Global**(모든 폴더에서 쓰는 것 — 홈 폴더 · 조직 배포). 직접 둔 `.claude/` 파일 밖에 그 폴더의 Claude Code 자동 메모리(**자동**), claude.ai 계정에서 받은 스킬(**계정**), 설치한 플러그인의 스킬 · 커맨드 · 서브에이전트 · 훅 · MCP 서버(**플러그인**, 꺼진 플러그인의 항목은 흐리게 **꺼짐**)도 보입니다. 그룹 안의 로컬 · 상위 · 조직 항목에는 배지가 붙고, 가려진 항목은 흐리게 보입니다. 그 환경의 Claude Code 가 2.1.275 보다 낮으면 목록 위에 알립니다. WSL 창은 그 배포판의 `~/.claude` 를 읽습니다. 비밀값(MCP `env` · 헤더 · 토큰)은 `••••` 로 가립니다. `CLAUDE_CONFIG_DIR` 을 따릅니다. **찾기**(<kbd>Ctrl</kbd>+<kbd>F</kbd>)로 목록을 줄입니다. 항목을 펼치면 **/이름 입력**(포커스 창에 `/이름 ` 을 Enter 없이 보냄, 스킬 · 커맨드) · **파일 열기**(원본을 기본 편집기로) · **경로 복사**(잠시 ✓ 표시)가 있습니다.
- **이전 대화**: Claude Code 를 쓴 폴더에 말풍선 아이콘과 대화 수가 붙고, 폴더 바로 아래에 최근 대화 20개가 보입니다(**더 보기**로 20개씩 더). 대화를 더블클릭하거나 **이어서 하기**를 고르면 그 폴더에 새 창을 열고 `claude --resume <id>` 를 실행합니다. 폴더 메뉴에는 **여기서 claude --continue** 가 있습니다. 작업 경로 · 첫 메시지 앞부분 · 파일 시각만 읽고 메모리에만 둡니다. 지금 Tanager 창에서 실행 중인 대화에는 초록 점이 붙습니다. 5초마다 확인하며, Claude Code 가 프로세스마다 남기는 대화 ID · 프로세스 번호 · 시작 시각과 그 프로세스가 Tanager 창에서 시작됐는지만 봅니다. WSL 에서는 Tanager 창에서 띄운 tmux 서버나 편집기 안의 대화에도 점이 붙습니다.
  - **입력 대기**: 보고 있지 않은 창에서 Claude Code 가 일을 마치거나 권한을 물으면, 그 창에 포커스를 줄 때까지 창 머리줄 · 탭 · 대화에 주황 점이 붙습니다. Claude Code 가 터미널 제목에 내보내는 상태를 읽습니다.
  - **돌고 있는 일**: 실행 중인 대화 아래에 그 대화의 서브에이전트(이름 · 종류 · 경과 시간)와 백그라운드 명령이 읽기 전용으로 보이고, 끝나면 사라집니다.
  - **이름 바꾸기 · 보관**: 대화를 오른쪽 클릭해 **이름 바꾸기…**(<kbd>F2</kbd>, `/rename` 으로 붙인 이름이 기본값) · **보관**을 고릅니다. 보관한 대화는 트리와 폴더의 대화 수에서 빠지고, 폴더 메뉴의 **보관한 대화 보기**로 꺼냅니다. 이름과 보관 표시는 Tanager 의 `state.json` 에만 남고, **산출물** · **Claude 데이터** 화면도 같은 이름을 씁니다.
  - **다시 켤 때**: Tanager 를 닫을 때 대화가 돌던 창은 마지막 폴더에서 `claude --resume <id>` 를 다시 실행합니다. 기록이 없어졌거나 다른 곳에서 열려 있으면 셸만 엽니다. **설정 › 도구함 › 이전 Claude Code 대화 이어서 열기**로 끕니다.
- **산출물**(레일): 고른 폴더나 포커스 창의 폴더에서 Claude 가 만든 것입니다. **만들고 고친 파일**은 대화마다의 파일이고(대화 이름은 폴더 트리와 같음) 서브에이전트가 만든 것도 들어 있습니다. 명령으로 생긴 파일은 들어 있지 않습니다. **임시 파일**과 **서브에이전트 작업 폴더**는 남아 있는 것입니다. 파일 · 대화마다 더한 줄 · 뺀 줄(`+N −M`)이 보이고, 파일 오른쪽 클릭 › **바뀐 내용 보기**로 그 대화가 처음 고치기 전(Claude Code 되감기 스냅샷)과 지금 파일을 나란히 비교하는 읽기 전용 창을 엽니다(git 없어도 됨). 더블클릭하면 열고, 오른쪽 클릭하면 경로를 복사합니다. `.bat` · `.py` 처럼 열면 실행될 수 있는 파일은 담긴 폴더를 엽니다. 이 화면이 보이는 동안에만 대화를 읽고, 경로만 메모리에 둡니다. 폴더 트리에서 대화를 고르면 그 대화의 것만 보입니다.
- **Claude 데이터**(레일): Claude Code 데이터가 차지하는 크기를 보입니다. 대화는 큰 것부터 나옵니다. **Local** 은 고른 폴더(또는 대화)의 **대화 기록** · **되감기 스냅샷** · **세션 환경**이고, **Global** 은 어느 폴더와도 이을 수 없는 것입니다. 크기만 보이고, 여기서 지울 수는 없습니다. `~/.claude` 의 그 밖의 폴더는 세지 않습니다.
- **사용률**(레일 아래쪽 아이콘): 색은 Claude Code 5시간 · 주간 사용률 중 높은 쪽의 단계입니다. 누르면 퍼센트, 초기화 시각(`목 18:40 초기화` 꼴)과 값이 언제 것인지 보이고, 카드 밖을 누르면 닫힙니다. ↻ 는 값을 다시 읽습니다. 같은 스크립트로 창 머리줄의 컨텍스트 사용률(`ctx 45%`, 75 % 부터 경고 색)도 보입니다.
  - **저절로 연결됩니다**(기본 켬): Tanager 가 켜질 때, 그리고 WSL 배포판의 창을 처음 열 때 그 환경 `settings.json` 의 `statusLine` 이 실행하는 스크립트에서 입력을 읽는 줄 바로 아래에 한두 줄을 더합니다. `statusLine` 이 없으면 Claude Code 사용자 폴더에 `tanager-statusline.sh`(WSL) 또는 `tanager-statusline.ps1`(Windows)을 만들고 `settings.json` 에 `statusLine` 만 더합니다. 백업은 만들지 않고 다른 것은 바꾸지 않습니다. JSON 이 깨졌거나, 명령 한 줄이거나, 홈 밖에 있거나, 링크인 상태줄은 그대로 둡니다.
  - **직접 연결하려면**, 또는 자동 연결이 못 했으면: 아이콘을 누르고 ↻ 옆의 플러그 아이콘(**연결 방법**)을 누릅니다. 연결되지 않은 이유와 더할 줄 또는 저장할 스크립트가 보입니다.
  - **끄려면**: **설정 › 도구함 › Claude 사용률 자동 연결**(`toolkit.autoConnectUsage`). 이미 더한 줄은 직접 지울 때까지 남습니다.

  값은 Claude Code 가 다음 답을 한 뒤에 나타나고, Claude Code 가 일할 때만 바뀝니다. 스크립트는 사용률 값만 Claude Code 사용자 폴더(보통 `~/.claude`)의 `tanager-usage.json` 에, 대화마다의 컨텍스트 사용률은 그 옆의 대화별 작은 파일에 남깁니다. 사용률을 이미 다른 파일에 남기고 있으면 **설정 › Claude Code 위치 › 사용률 파일**에 그 파일을 적습니다. Tanager 는 로그인 정보를 읽지 않습니다.

### Claude Code 버전

Tanager 는 Claude Code 가 남기는 파일과 설정을 읽습니다. 모든 기능에 **Claude Code 2.1.275 이상**이 필요합니다. 더 낮으면 도구함 위에 "Claude Code 2.1.275 이상이 필요합니다 — 지금 X.Y.Z" 가 보입니다. Tanager 는 그 환경의 창이 열려 있을 때 환경마다 한 번 `claude --version` 을 읽습니다(창이 없는 WSL 배포판은 깨우지 않습니다). `claude update` 로 올릴 수 있습니다.

| 기능 | Claude Code |
|---|---|
| 이전 대화 이어 하기(`claude --resume`, `--continue`) | 0.2.93 |
| `CLAUDE_CONFIG_DIR` | 1.0.6 |
| 도구함: 훅 · 서브에이전트 | 1.0.38 · 1.0.60 |
| 상태줄의 사용률 · 컨텍스트 | 1.0.71(상태줄), 2.1.6(`context_window.used_percentage`), 2.1.80(`rate_limits`) |
| 도구함: 플러그인 · 스킬 · `.claude/rules/` | 2.0.12 · 2.0.20 · 2.0.64 |
| 되감기 스냅샷(Claude 데이터 · 대화 diff) | 2.0.0 |
| 도구함: 자동 메모리 | 2.1.59 |
| 입력 대기 표시(탭 제목의 상태 — 2.1.333 부터 `/plugin` 에서 탭 제목 표시를 끄면 동작하지 않음) | 2.1.228 |
| 도구함: claude.ai 계정에서 받은 스킬 · 플러그인 | **2.1.275** |
| 대화 기록 · 실행 중 대화 · 서브에이전트 기록 · `session-env` | 공개 문서 없음 — 2.1.337 에서 확인 |

### 키 바인딩

기본 키 바인딩(Windows)입니다. Tanager 의 키는 셸에 포커스가 있어도 동작하고, 셸에는 가지 않습니다. 기본 키는 셸과 Claude Code 가 쓰는 키를 피합니다(<kbd>Ctrl</kbd>+<kbd>1</kbd>–<kbd>9</kbd> 는 예외). 모든 키는 **설정 › 키**(`config.json` 의 `keys.bindings`)에서 바꿀 수 있고, 셸이나 Claude Code 가 쓰는 키를 고르면 알려 줍니다.

**v1.2.0 에서 바뀐 키:** 포커스 이동은 <kbd>Alt</kbd>+화살표, 교환은 <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>←→</kbd>, 글자 크기는 <kbd>Ctrl</kbd>+<kbd>=</kbd> / <kbd>-</kbd> / <kbd>0</kbd> 이었습니다. 직접 정한 키는 그대로입니다. <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+화살표가 그래픽 드라이버 단축키와 겹치면 다른 키를 고르세요.

| 동작 | 키 | 마우스 |
|---|---|---|
| 오른쪽 / 아래로 분할 | <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>=</kbd> / <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>-</kbd> | 창 머리줄 ▥ / ▤, 또는 **⋯** ▸ 분할 |
| 포커스 이동 | <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>←↑→↓</kbd> | 창 클릭 |
| 크기 조정(5 %) | <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>←↑→↓</kbd> | 경계선 드래그(더블클릭 = 50:50) |
| 줌 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Z</kbd> | 머리줄 □ 또는 머리줄 더블클릭 |
| 창 닫기 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>W</kbd> | 머리줄 × |
| 창 이동 / 교환 | <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>←→</kbd>(교환) | 머리줄 ≡ 를 다른 창의 가장자리(이동) · 가운데(교환)로 끌기 |
| 새 탭(기본 셸) | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>T</kbd> | 탭 줄의 **+** |
| 셸 고르기(새 탭 · 오른쪽 · 아래 · 다시 열기 · 기본) | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Space</kbd> | 탭 줄의 **▾**, 또는 창 머리줄의 **⋯** |
| 다음 / 이전 탭 | <kbd>Ctrl</kbd>+<kbd>Tab</kbd> / <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Tab</kbd> | 탭 클릭, 또는 탭 줄에서 휠 |
| 탭 1–9 로 가기 | <kbd>Ctrl</kbd>+<kbd>1</kbd>–<kbd>9</kbd> | — |
| 탭 이름 바꾸기 / 순서 / 닫기 | — | 더블클릭 / 끌기 / 가운데 클릭 또는 × |
| 창을 다른 탭으로 옮기기 | — | 머리줄 ≡ 를 탭 위로 끌기 |
| 창을 새 탭으로 옮기기 | —(정할 수 있음) | 머리줄 ≡ 를 **+** 나 그 오른쪽 여백으로 끌기, 또는 **터미널 › 이 창을 새 탭으로** |
| 작업 기록의 폴더 열기 | 사이드바에서 <kbd>Enter</kbd> | 더블클릭, 또는 창 위로 끌어다 놓기 |
| 폴더 찾기 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>F</kbd> | 제목 표시줄 찾기 상자 |
| 폴더에서 열기… | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>O</kbd> | **파일** 메뉴 |
| 명령 팔레트 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>P</kbd> | 찾기 상자에 `>` 입력 |
| 사이드바에 작업 폴더 보이기 · 접기 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>E</kbd> | 레일의 **작업 폴더**, 또는 **보기 › 작업 폴더** |
| 사이드바에 도구함 보이기 · 접기 | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>K</kbd> | 레일의 **도구함**, 또는 **보기 › 도구함** |
| 사이드바에 산출물 · Claude 데이터 보이기 · 접기 | —(정할 수 있음) | 레일이나 **보기** 메뉴의 **산출물** · **Claude 데이터** |
| 사이드바 폭 | — | 사이드바 오른쪽 경계 끌기(더블클릭 = 기본 폭), 또는 **보기 › 사이드바 넓게 / 사이드바 좁게** |
| 터미널 글자 크게 / 작게 / 원래 크기 | <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>=</kbd> / <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>-</kbd> / <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>0</kbd> | **보기** 메뉴 |
| 설정 | <kbd>Ctrl</kbd>+<kbd>,</kbd> | **설정 › 설정…** |
| 테마 | — | 레일 맨 아래 테마 버튼, 또는 **설정 › 테마** |
| 메뉴 막대 | <kbd>Alt</kbd>(눌렀다 떼기) 다음 밑줄 글자 | 메뉴 클릭 |

<kbd>Alt</kbd>+<kbd>F</kbd> 처럼 다른 키와 함께 누른 <kbd>Alt</kbd> 는 메뉴 막대가 가져가지 않고 셸로 갑니다. 터미널의 복사 · 붙여넣기는 <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>C</kbd> / <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>V</kbd> 입니다(**편집** 메뉴에도 있음). **선택하면 복사**(기본 켬, **설정 › 터미널**)가 켜져 있으면 마우스로 고르기를 끝내는 순간 복사합니다. vim · tmux 처럼 마우스를 쓰는 프로그램에서는 <kbd>Shift</kbd> 를 누른 채 끕니다. 탐색기에서 복사한 파일은 그 창의 셸 형식 경로(WSL `/mnt/c/…`, Git Bash `/c/…`, PowerShell · cmd `C:\…`)로, 필요하면 따옴표로 감싸 Enter 없이 붙여넣습니다. 파일을 창에 끌어 놓아도 같습니다.

Claude Code 처럼 확장 키(kitty 키보드 프로토콜)를 요청하는 프로그램에는 <kbd>Shift</kbd>+<kbd>Enter</kbd> · <kbd>Ctrl</kbd>+<kbd>Enter</kbd> 같은 키를 따로 구분해 보냅니다.

**prefix 모드(tmux 식, 기본 꺼짐).** **설정 › 키**에서 <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>A</kbd> 같은 prefix 키를 정합니다(또는 `"keys": { "prefix": "ctrl shift A" }`). tmux 의 <kbd>Ctrl</kbd>+<kbd>B</kbd> 도 쓸 수 있지만, Claude Code 가 백그라운드 실행에 쓰는 키라 거기서는 두 번 눌러야 합니다. prefix 를 누르고 1.5초 안에 누른 키 하나를 명령으로 읽고, 기다리는 동안 상태줄에 `PREFIX` 가 보입니다.

| prefix 다음 | 동작 |
|---|---|
| <kbd>%</kbd> / <kbd>"</kbd> | 오른쪽 / 아래로 분할 |
| <kbd>←↑→↓</kbd> | 포커스 이동 |
| <kbd>Ctrl</kbd>+<kbd>←↑→↓</kbd> | 크기 조정 |
| <kbd>z</kbd> / <kbd>x</kbd> | 줌 / 창 닫기 |
| <kbd>{</kbd> / <kbd>}</kbd> | 왼쪽 / 오른쪽과 교환 |
| <kbd>c</kbd> / <kbd>n</kbd> / <kbd>p</kbd> | 새 탭 / 다음 탭 / 이전 탭 |
| <kbd>1</kbd>–<kbd>9</kbd>, <kbd>0</kbd> | 탭 1–9, 탭 10 으로 가기 |

Tanager 는 셸 통합 스크립트가 프롬프트마다 알려 주는 현재 경로(WSL 의 bash 는 OSC 7, PowerShell · cmd · Git Bash 는 OSC 9;9)로 각 셸의 위치를 압니다. 입력한 명령이나 출력은 기록하지 않고 **경로만** 남깁니다.

### 설정

<kbd>Ctrl</kbd>+<kbd>,</kbd> 나 **설정 › 설정…** 이 **설정 창**을 엽니다: 일반 · 모양 · 터미널 · 셸 · 키 · 도구함 · 이력 · 상태줄 · Claude Code 위치. **설정 › 터미널 색 구성표…** · **설정 › 키보드 단축키…** 는 그 섹션을 보이며 엽니다. **설정 찾기**(<kbd>Ctrl</kbd>+<kbd>F</kbd>)는 이름 · 설명 · JSON 키를 찾습니다.

바꾼 값은 **저장**(반영하고 `%APPDATA%\Tanager\config.json` 에 저장한 뒤 닫기)이나 **적용**(반영 · 저장, 창은 열어 둠)을 눌러야 반영됩니다 — 테마와 실행 중인 터미널의 글꼴 · 색까지. 바뀐 항목에는 점이 붙고 창 아래에 **저장하지 않은 변경** 수가 보입니다. **취소** · <kbd>Esc</kbd> · 창 닫기 버튼은 **저장**할지 **버리기**할지 묻습니다. **↺ 변경됨**은 그 항목만, **기본값으로 되돌리기**는 분류 전체를 기본값으로 되돌리고, 둘 다 함께 저장됩니다. 한글 글리프가 없는 글꼴이나 이미 쓰는 키처럼 쓸 수 없는 값은 표시하고, 고칠 때까지 **저장** · **적용**이 꺼집니다.

**언어**(**일반 › 언어**): **시스템**(Windows 표시 언어) · **English** · **한국어**. Tanager 를 다시 시작하면 적용됩니다.

**셸 실행 파일**(**셸**): **WSL 실행 파일** · **Windows PowerShell 실행 파일** · **명령 프롬프트 실행 파일** · **Git Bash 실행 파일** 칸에 지금 쓰는 파일이 보이고, 연결됐으면 ✓ 가 붙습니다. 포터블 Git 의 `bin\bash.exe` 처럼 다른 위치에 있으면 **찾아보기…** 로 고릅니다. 위치만 바꿀 수 있습니다: 로컬 드라이브에 있는 `wsl.exe` · `powershell.exe` · `cmd.exe` · `bash.exe` 여야 합니다. 그 파일을 쓸 수 없게 되면 Tanager 가 스스로 찾은 파일을 쓰고 상태줄에 알립니다. 새로 여는 창부터 적용됩니다.

**터미널 색 구성표**: Soft Midnight · Soft Paper 가 들어 있습니다. 다크 테마와 라이트 테마에 하나씩 고르거나, **구성표 가져오기…**로 `.json` 구성표를 더합니다(먼저 확인한 뒤 `%APPDATA%\Tanager\schemes\` 에 복사).

설정 파일을 여는 메뉴는 없지만 `%APPDATA%\Tanager\config.json` 을 직접 고쳐도 되고, 파일을 저장하면 바로 반영됩니다. 모든 키는 선택 항목이고, 틀린 값은 상태줄에 알리고 기본값을 씁니다. Tanager 가 설정을 쓸 때는 그 값만 제자리에서 고치므로, 주석 · 키 순서 · 모르는 키가 적은 그대로 남습니다.

```jsonc
{
  "openPlacement": "RIGHT",                                  // RIGHT | DOWN | NEW_TAB
  "appearance": { "theme": "SYSTEM", "animations": "AUTO",   // SYSTEM | DARK | LIGHT · AUTO | ON | OFF
                  "language": "SYSTEM" },                    // SYSTEM | EN | KO (다시 시작하면 적용)
  "terminal": { "font": "D2Coding", "size": 14, "lineHeight": 1.2, "scrollback": 10000,
                "colorScheme": { "dark": "soft-midnight", "light": "soft-paper" },
                "copyOnSelect": true },                      // false = Ctrl+Shift+C / Ctrl+Insert 로만 복사
  "history": { "maxEntries": 2000, "exclude": ["/tmp/**", "**/node_modules/**"] },
  "monitor": { "enabled": true, "intervalSec": 2, "items": ["CPU", "MEMORY", "DISK", "WSL"],
               "thresholds": { "cpu": 0.90, "cpuSustainSec": 10, "memory": 0.85, "disk": 0.90 } },
  "keys": { "prefix": null, "bindings": { "pane.splitRight": "alt shift EQUALS" } },
  "toolkit": { "importClaudeProjects": true,                 // false = 이전 Claude Code 대화를 읽지 않음
               "resumeOnRestore": true,                      // false = 다시 켤 때 대화를 이어 열지 않음
               "autoConnectUsage": true }                    // false = 상태줄 스크립트에 사용률 줄을 더하지 않음
}
```

위 값이 기본값입니다. 단 `keys.bindings` 의 기본은 비어 있고, 위 줄은 바꾸는 예시입니다. `keys.bindings` 의 동작 id, `toolkit.paths`(Claude Code 위치 바꾸기), `shells.executables`(셸마다의 실행 파일)는 [설계 기술서](docs/plans/02-SDD.html) §8.2 · §9.3 에 있습니다.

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
│   ├── windows/           WSL · PowerShell 5.1 · cmd · Git Bash 처리
│   └── macos/             macOS 처리 (v2.0.0)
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
| v1.0.0 | 도구함 패널과 Claude Code 대화, 메뉴 막대 · 설정 창 · 명령 팔레트 · 셸 고르기, 안정화 ✅ |
| v1.1.0 | 사용성 다듬기 — 사이드바의 도구함, 사이드바 폭 조절, 한 줄 상태줄, 빈 화면, 저장 · 적용으로 반영하는 설정, 언어 설정 ✅ |
| v1.2.0 | 셸과 Claude Code 화면 늘리기 — Git Bash, 셸 실행 파일 설정, Claude Code 에 표준 키, 단순한 폴더 트리, Local / Global 도구함, 사용률 아이콘, 산출물 · Claude 데이터 ✅ |
| v1.2.2 | 한글 입력 · 사용률 다듬기 — 화면 캡처 뒤 전각 입력 없음, 눌러서 여는 사용률 카드 ✅ |
| **v1.3.0** | Claude Code 작업 보기 — 창의 입력 대기 · 컨텍스트 사용률, 다시 켤 때 대화 이어 열기, 이름 바꾸기 · 보관, 실행 중 서브에이전트, 대화별 바뀐 내용, 자동 메모리, 계정 스킬 · 플러그인, 사용률 자동 연결, 선택하면 복사, 파일을 경로로 붙여넣기, 레일 알림 ✅ |
| v2.0.0 | macOS (다음, 예정) |

## 라이선스

Tanager 는 [MIT 라이선스](LICENSE)로 배포합니다. 함께 쓰는 외부 구성 요소(JediTerm, pty4j, JNA, FlatLaf, Jackson 등)는 각자의 라이선스를 따릅니다.
