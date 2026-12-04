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
- Windows 에서 `\\wsl.localhost` 의 파일을 임시 파일로 바꿔치기하면 실행 권한이 사라진다(755 → 644). 같은 파일에 다시 쓰면 권한이 남는다. WSL 의 심볼릭 링크는 Windows 에서 보통 파일이 아닌 재분석 지점으로 보인다.

## 선택지
1. **안내만**(지금) — 안전하지만 사용자가 파일을 고쳐야 한다. 사용자가 바라지 않는다.
2. **백업 파일을 남기고 고친다** — 되돌리기 쉽지만 사용자 폴더에 파일이 쌓이고, 사용자가 원하지 않았다.
3. **좁게 고치고 안전장치를 둔다(선택)** — `statusLine` 키 하나 또는 스크립트 한 줄만, 그것도 확실히 읽을 수 있는 모양일 때만.
4. 인라인 명령을 감싸는 스크립트를 만들어 `command` 를 바꾼다 — 사용자가 쓴 값을 바꾸게 된다. 하지 않는다(이슈의 권장안).

## 결정
3 을 택한다.
- **누가 쓰나**: `app/adapter/toolkit/claude` 의 `UsageLinkWriter` 하나만. ArchUnit `toolkitAdaptersDoNotWriteFiles` 가 이 클래스만 뺀다. 판정 · 글 고치기는 순수 함수(`UsageLinks`, `StatusLineCommand`)다. 다른 도구함 항목은 계속 읽기 전용이다.
- **언제**: 설정 `toolkit.autoConnectUsage`(기본 켬)일 때, `UsageWatcher` 가 읽기 전에 환경마다 앱 실행당 한 번(`UsageSource.connect`). 읽어도 되는 환경만이라 WSL 배포판은 그 배포판의 창이 처음 열릴 때다(VM 을 깨우지 않는다). 사용자 폴더(`CLAUDE_CONFIG_DIR` 포함)가 없는 환경은 건드리지 않는다.
- **무엇을**:
  - `statusLine` 이 없으면(파일이 없거나 비었어도) 사용자 폴더에 `tanager-statusline.sh`(Windows 는 `.ps1`, UTF-8 BOM)를 만들고 `statusLine` 키 하나를 맨 위 객체 끝에 더한다. 다른 키 · 순서 · 들여쓰기 · 줄바꿈은 그대로다. 우리 스크립트가 이미 있으면 덮지 않는다.
  - `statusLine.command` 가 스크립트 파일 하나를 부르면(bash · sh · zsh · PowerShell `-File` · 바로 실행) 그 스크립트에서 입력을 읽는 줄 바로 다음에 사용률 한 줄을 넣는다. `settings.json` 은 고치지 않는다.
  - 이미 그 사용률 파일로 남기는 줄이 있으면 아무것도 쓰지 않는다(멱등).
  - 인라인 명령 · 없는 스크립트 · 모르는 언어 · 입력 줄을 못 찾음 → 쓰지 않고 연결 방법 창에 이유를 보인다.
- **안전장치**: 깨진 JSON(엄격한 JSON 이 아님 — 도구함의 `SettingsJson` 과 같은 기준)이면 쓰지 않고 상태줄에 한 번 알린다. 링크 등 보통 파일이 아니면 쓰지 않는다. 고치기 직전에 다시 읽어 처음 읽은 바이트와 다르면(Claude Code 가 같은 순간 썼다) 쓰지 않고 다음 주기에 다시 한다. `settings.json` 은 같은 폴더의 임시 파일 → 원자적 바꿔치기(지원하지 않는 파일 시스템이면 바꿔치기). 이미 있는 스크립트는 실행 권한 · 소유자를 지키려 같은 파일에 다시 쓴다(수 KB 한 번). 새 파일은 임시 파일 → 옮기기(그사이 생겼으면 덮지 않음). 스크립트를 먼저, 설정을 나중에 쓴다. 파일 내용은 로그에 남기지 않는다. 백업 파일은 만들지 않는다.
- **알림**: 방금 연결함 · 깨진 설정 · 쓰기 실패는 기존 상태줄 알림(`MainWindow.notify`)으로 한 번. 연결 방법 창은 남기고 환경마다 "연결됨 / 연결 안 됨(이유)"를 맨 위에 보인다. 끄면 지금처럼 연결 방법 창만.

## 결과
- 쉬워지는 것: 대부분의 사용자는 아무것도 하지 않아도 사용률이 보인다. 인라인 명령을 쓰는 사용자도 창에서 이유와 넣을 한 줄을 본다.
- 감수하는 것: Tanager 가 사용자 Claude 설정 · 스크립트를 고친다(키 하나 · 줄 하나). 다시 읽고 비교한 뒤 바꾸기까지의 아주 짧은 사이에 Claude Code 가 쓰면 그 쓰기가 사라질 수 있다. 스크립트는 같은 파일에 다시 쓰므로 쓰는 도중 앱이 죽으면 그 스크립트가 잘릴 수 있다(수 KB 한 번의 쓰기). 끄더라도 이미 넣은 줄 · 키를 지우지는 않는다.
- 후속(#376 창 머리줄 컨텍스트 %): 연결 경로(입력 줄 찾기 · 줄 넣기 · 멱등 판정 · 안전한 쓰기)는 넣을 줄과 무관하다 — 넣을 줄은 `UsageScripts` 한 곳, 연결됨 판정은 `UsageLinks.hasLine`(사용률 파일 경로가 든 줄) 한 곳이다. 컨텍스트 값을 더할 때는 (가) 같은 줄이 남기는 객체에 키를 더하거나(`UsageJson` 은 `rate_limits` 밖의 키를 건너뛰므로 읽는 쪽이 깨지지 않는다) (나) 대화별 파일을 남기는 둘째 줄을 더하고 `hasLine` 을 줄마다 보게 넓힌다. 이미 연결된 스크립트에는 빠진 줄만 더한다(같은 멱등 규칙).
