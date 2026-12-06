# 0025. Claude Code 사용률은 자동으로 연결한다 — "toolkit 어댑터는 설정 파일을 쓰지 않는다"의 유일한 예외

- 상태: 채택
- 날짜: 2026-12-04
- 관련: #390(이 결정), #326 · #366(사용률), SDD §7.5 · FR-TK-11 · FR-TK-07, ADR-0019(도구함 공급자 · 위치 표)

## 맥락
사용률(FR-TK-11)은 Claude Code 가 `statusLine` 명령의 표준 입력으로 넘기는 `rate_limits` 를 사용자의 상태줄 스크립트가 파일(`tanager-usage.json`)로 남겨야 보인다. 지금까지는 연결 방법 창의 조각을 사용자가 직접 붙였다 — 도구함 원칙 "toolkit 어댑터는 사용자 설정 파일을 절대 쓰지 않는다"(FR-TK-07) 때문이다.

사용자 결정(2026-12-04, #390): "사용량은 자동 연결해 줬으면 좋겠어 … 그냥 있으면 추가하면 되고 없으면 새로 만들면 되는데?" — 이 부분만 예외로 하고, 백업 파일은 만들지 않는다.

확인한 것(2026-12-04):
- 공식 문서 statusline(https://code.claude.com/docs/en/statusline): `statusLine` 은 사용자 설정 `~/.claude/settings.json` 의 `{type: "command", command, padding?, refreshInterval?}`. `command` 는 스크립트 경로이거나 인라인 셸 명령. 스크립트 예는 bash `input=$(cat)`, PowerShell `$input_json = $input | Out-String | ConvertFrom-Json`. Windows 는 Git Bash 가 있으면 Git Bash, 없으면 PowerShell 로 명령을 돌리고, `powershell -NoProfile -File C:/…/x.ps1` 은 어느 쪽이든 돈다. 경로는 슬래시로 쓴다(Git Bash 가 역슬래시를 먹는다). `~` 는 Windows 홈으로 펼쳐진다.
- 공식 문서 settings(https://code.claude.com/docs/en/settings): Claude Code 도 `~/.claude/settings.json` 을 쓴다(테마 · `/model` · `/config` 저장 때). `CLAUDE_CONFIG_DIR` 이면 사용자 폴더 전체가 그리로 간다. 다른 도구가 만들거나 읽기 전용 사본으로 링크한 `settings.json` 도 있다.
- Windows 에서 `\\wsl.localhost` 의 파일을 임시 파일로 바꿔치기하면 실행 권한이 사라진다(755 → 644, `settings.json` 의 600 도 644 가 될 수 있다). 같은 파일에 다시 쓰면 권한이 남지만 원자적이지 않다. Windows 의 Java 는 그 파일의 POSIX 권한을 다룰 수 없다. WSL 의 심볼릭 링크는 Windows 에서 보통 파일이 아닌 재분석 지점으로 보인다.

## 선택지
1. **안내만**(지금) — 안전하지만 사용자가 파일을 고쳐야 한다. 사용자가 바라지 않는다.
2. **백업 파일을 남기고 고친다** — 되돌리기 쉽지만 사용자 폴더에 파일이 쌓이고, 사용자가 원하지 않았다.
3. **좁게 고치고 안전장치를 둔다(선택)** — `statusLine` 키 하나 또는 스크립트 한 줄만, 그것도 확실히 읽을 수 있는 모양일 때만.
4. 인라인 명령을 감싸는 스크립트를 만들어 `command` 를 바꾼다 — 사용자가 쓴 값을 바꾸게 된다. 하지 않는다(이슈의 권장안).

## 결정
3 을 택한다.
- **누가 쓰나**: `app/adapter/toolkit/claude` 의 `UsageLinkWriter` 하나만. ArchUnit `toolkitAdaptersDoNotWriteFiles` 가 이 클래스만 뺀다. 판정 · 글 고치기는 순수 함수(`UsageLinks`, `StatusLineCommand`)다. 다른 도구함 항목은 계속 읽기 전용이다.
- **언제**: 설정 `toolkit.autoConnectUsage`(기본 켬, 값이 true · false 가 아니면 **끔** + 경고 — 사용자 파일을 쓰는 스위치라 안전 쪽)일 때, `UsageWatcher` 가 읽기 전에 환경마다(`UsageSource.connect`). 읽어도 되는 환경만이라 WSL 배포판은 그 배포판의 창이 열려 있을 때다(VM 을 깨우지 않는다). 연결됨 · 쓰기 실패는 앱 실행 동안 다시 하지 않는다. 안내만 한 상태(깨진 설정 · 인라인 명령 등)는 5분(`LINK_RETRY`)마다, 그리고 연결 방법 창을 열 때 다시 본다 — 사용자가 고쳤으면 그때 연결한다. 사용자 폴더(`CLAUDE_CONFIG_DIR` 포함)가 없는 환경은 건드리지 않는다.
- **무엇을**:
  - `statusLine` 이 없으면(파일이 없거나 비었어도) 사용자 폴더에 `tanager-statusline.sh`(Windows 는 `.ps1`, UTF-8 BOM)를 만들고 `statusLine` 키 하나를 맨 위 객체 끝에 더한다. 다른 키 · 순서 · 들여쓰기 · 줄바꿈은 그대로다. 우리 스크립트가 이미 있으면 덮지 않는다.
  - `statusLine.command` 가 스크립트 파일 하나를 부르면(bash · sh · zsh · PowerShell `-File` · 바로 실행) 그 스크립트에서 입력을 읽는 줄 바로 다음에 사용률 한 줄을 넣는다. `settings.json` 은 고치지 않는다. 그 스크립트가 홈 · 사용자 폴더 밖(`/usr/local/bin` 등 — 다른 사용자도 쓴다)이면 고치지 않는다.
  - 넣는 한 줄은 실패해도 상태줄을 멈추지 않는다: bash 는 `{ printf … >| '<파일>'; } 2>/dev/null || true`(`set -e` · `set -u` · `set -C` 에서도 계속), PowerShell 은 `try { … } catch {}`(StrictMode · `$ErrorActionPreference = 'Stop'` 에서도 계속).
  - 새 Windows 명령은 `powershell -NoProfile -ExecutionPolicy RemoteSigned -File '<경로>'` — 작은따옴표는 Git Bash · PowerShell 어느 쪽에서도 한 낱말이다. 경로에 작은따옴표가 있으면 두 셸에 맞게 쓸 수 없어 안내만 한다. `Bypass` 대신 `RemoteSigned` 인 것은 이 컴퓨터에서 만든 파일(인터넷 표시 없음)이면 충분하고 더 좁기 때문이다.
  - BOM 없는 기존 PowerShell 스크립트에 ASCII 밖 경로를 넣을 때는 원래 ASCII 뿐이면 BOM 을 붙이고(뜻이 그대로다), 다른 글자가 있으면 안내만 한다 — Windows PowerShell 5.1 은 BOM 없는 파일을 시스템 코드 페이지로 읽는다.
  - 이미 그 사용률 파일로 남기는 줄이 있으면 아무것도 쓰지 않는다(멱등).
  - 인라인 명령 · 없는 스크립트 · 모르는 언어 · 입력 줄을 못 찾음 · 홈 밖 스크립트 · 인코딩 · 경로의 작은따옴표 · 권한을 지킬 수 없는 실행 스크립트 → 쓰지 않고 연결 방법 창에 이유를 보인다.
- **안전장치**: 깨진 JSON(엄격한 JSON 이 아님 — 도구함의 `SettingsJson` 과 같은 기준)이면 쓰지 않고 상태줄에 한 번 알린다. 링크 등 보통 파일이 아니면(가리키는 곳이 없는 링크 · Windows 에서 본 WSL 링크 포함) 읽지도 쓰지도 않는다. 고치기 직전에 다시 읽어 처음 읽은 바이트와 다르면(Claude Code 가 같은 순간 썼다) 쓰지 않고 다음 주기에 다시 한다. 새 파일은 임시 파일 → 옮기기(그사이 생겼으면 덮지 않음). 스크립트를 먼저, 설정을 나중에 쓴다. 파일 내용은 로그에 남기지 않는다. 백업 파일은 만들지 않는다.
- **있던 파일은 모두 임시 파일 → 원자적 바꿔치기**(#399 리뷰 B1 — 처음 안은 스크립트를 같은 파일에 잘라 다시 썼는데, 중간 실패 시 잘린 스크립트가 남고 도는 bash 가 바뀐 파일을 이어 읽을 수 있었다). 임시 파일은 같은 폴더의 `.<이름>.<uuid>.tanager.tmp` 이고 실패하면 지운다. 원래 권한은 이렇게 지킨다:
  1. 앱이 그 파일시스템의 권한을 다룰 수 없을 때(Windows 앱이 `\\wsl.localhost` 의 파일을 바꿀 때): 새 내용과 **처음 읽은 바이트**를 같은 폴더의 임시 파일 둘에 쓰고, 그 배포판 안에서 `wsl.exe -d <배포판> --exec sh -c '<스크립트>' tanager <원본> <새 내용> <처음 읽은 내용>` 을 한 번 부른다. 스크립트는 `cmp -s -- $3 $1 || exit 3; m=$(stat -c %a -- $1) && chmod $m -- $2 || exit 5; mv -f -- $2 $1 || exit 7`(앞에 `command -v cmp` · `stat` 확인 → 없으면 5) — **비교 · 권한 복사 · 같은 폴더 rename(2)(원자적)을 배포판 안에서 잇달아** 한다(#399 재리뷰 N1: 앱 쪽에서 비교하면 비교와 `mv` 사이에 `wsl.exe` 기동 시간(수 초)이 끼어 그사이 Claude Code 가 쓴 내용(`/model` · `/config`)을 잃을 수 있었다). `chmod --reference` 대신 `stat -c %a` + `chmod` 인 것은 busybox(Alpine)에도 있는 명령이라서다(S-e). 종료 코드로 가른다: 3 = 처음 읽은 것과 달라짐 → BUSY(다음 주기에 다시), 5 = `cmp` · `stat` 이 없거나 권한 복사 실패 → `REPLACE_UNSUPPORTED`(안내만), 그 밖 → FAILED. 어느 쪽이든 원본은 그대로이고 임시 파일 둘은 지운다. 포트 `ModeKeepingReplace`(`HostFiles.modeKeepingReplace()`, `ProviderQuery.replace`)로 넘기고 OS 분기는 `platform/windows` 의 `WslModeKeepingReplace` 에 있다. 배포판 창이 열린 때만 연결하므로 VM 을 깨우지 않는다. 스크립트에 큰따옴표를 넣지 않으려고(#107) 경로에 공백 · 따옴표 · `$` · 글롭 글자가 있으면 다루지 않는다(아래 3).
  2. 앱이 POSIX 권한을 다룰 수 있을 때(리눅스 · macOS 의 앱): 임시 파일에 원래 권한을 입히고 `ATOMIC_MOVE`.
  3. 둘 다 아닐 때: Windows 파일(실행 권한이 없다) · 해석기(`bash x.sh` · `sh` · `zsh` · `powershell -File`)로 부르는 스크립트 · `settings.json` 은 그냥 `ATOMIC_MOVE`. 리눅스에서 바로 실행하는 스크립트(`~/.claude/statusline.sh`)는 권한을 잃으면 상태줄이 멈추므로 **안내만**(`EXECUTABLE_SCRIPT`).
- **알림**: 방금 연결함 · 깨진 설정 · 쓰기 실패는 기존 상태줄 알림(`MainWindow.notify`)으로 한 번. 연결 방법 창은 남기고 환경마다 "연결됨 / 연결 안 됨(이유)"를 맨 위에 보인다. 끄면 지금처럼 연결 방법 창만.

## 결과
- 쉬워지는 것: 대부분의 사용자는 아무것도 하지 않아도 사용률이 보인다. 인라인 명령을 쓰는 사용자도 창에서 이유와 넣을 한 줄을 본다.
- 감수하는 것(알려진 한계):
  - Tanager 가 사용자 Claude 설정 · 스크립트를 고친다(키 하나 · 줄 하나). 끄더라도 이미 넣은 줄 · 키를 지우지는 않는다. `usageFile` 위치를 바꾸면 새 경로의 줄을 한 번 더 넣는다(옛 줄은 남는다).
  - 비교한 뒤 바꿔치기까지의 아주 짧은 사이(앱 안이면 같은 스레드의 `move` 직전, WSL 이면 배포판 안 `cmp` 와 `mv` 사이 — 프로세스 기동 없이 수 밀리초)에 Claude Code 가 쓰면 그 쓰기가 사라질 수 있다. 같은 순간이 아니면 바뀐 것을 보고 다음 주기에 다시 한다.
  - 바꿔치기한 파일은 새 파일(새 inode)이다 — 하드 링크는 끊기고, 소유자는 쓴 사용자(보통 같은 사람)가 된다. 확장 속성 · ACL 은 따라오지 않는다(Windows 는 폴더에서 물려받는다).
  - 권한을 지킬 방법이 없는 곳(배포판 안에서 바꾸기를 쓸 수 없는 경로)의 `settings.json` 은 바꿔치기 후 기본 권한(보통 644)이 된다. Windows 앱에서 보통 경로의 WSL `settings.json` 은 1 로 600 이 그대로다.
  - WSL 안에서 바꾸기는 `wsl.exe` 를 한 번 띄운다(배포판이 이미 돌고 있을 때만). 배포판에 `cmp` · `stat` 이 없으면(최소 이미지) 쓰지 않고 연결 방법 창에 이유를 보인다.
  - 입력 줄(`input=$(cat)` 등)은 줄 단위로 찾는다 — 히어독 · 문자열 · 줄 잇기(`\`) 안에 같은 글자가 있으면 그 줄을 입력 줄로 고를 수 있다(#399 리뷰 S4).
  - `~/.claude` 폴더 자체가 링크(dotfile 도구 등)면 파일 하나하나는 보통 파일로 보여 그대로 고친다 — 링크로 거르는 것은 고칠 파일 자신뿐이다(S6).
  - WSL 과 Windows 가 같은 `settings.json` 을 쓰도록 사용자가 엮어 두었으면 두 환경이 같은 파일을 고칠 수 있고, 한 환경에서 넣은 명령이 다른 환경에서는 돌지 않을 수 있다(S9).
  - `RemoteSigned` 는 인터넷 표시(Zone.Identifier)가 붙은 스크립트와, 신뢰하지 않는 영역으로 보이는 네트워크 경로(UNC)의 스크립트를 막는다 — 사용자 폴더를 그런 곳으로 옮겼으면 상태줄이 돌지 않을 수 있다. 그룹 정책이 실행 정책을 정했으면 명령줄 값은 무시된다.
- 후속(#376 창 머리줄 컨텍스트 %): 연결 경로(입력 줄 찾기 · 줄 넣기 · 멱등 판정 · 안전한 쓰기)는 넣을 줄과 무관하다 — 넣을 줄은 `UsageScripts` 한 곳, 연결됨 판정은 `UsageLinks.hasLine`(사용률 파일 경로가 든 줄) 한 곳이다. 컨텍스트 값을 더할 때는 (가) 같은 줄이 남기는 객체에 키를 더하거나(`UsageJson` 은 `rate_limits` 밖의 키를 건너뛰므로 읽는 쪽이 깨지지 않는다) (나) 대화별 파일을 남기는 둘째 줄을 더하고 `hasLine` 을 줄마다 보게 넓힌다. 이미 연결된 스크립트에는 빠진 줄만 더한다(같은 멱등 규칙).
