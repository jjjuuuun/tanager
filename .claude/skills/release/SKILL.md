---
name: release
description: "마일스톤이 끝났을 때 dev → main 릴리스 PR(chore(release): vX.Y.Z)을 열고, 그 마일스톤의 PR·리뷰를 모아 사용자가 한 번에 확인하게 한다. 사용자가 병합하면 main 에 태그를 붙이고 release 워크플로와 마일스톤 닫기까지 마무리한다."
argument-hint: "[vX.Y.Z]"
---
# /release $ARGUMENTS

역할: PR 준비 · 리뷰 · 태그 · Release · hotfix · 역병합, 그리고 **v1.0.0 미만 릴리스 PR 병합**은 Claude(묻지 않는다). **사용자는 v1.0.0 이상 릴리스 PR(dev → main) 병합만** 한다(2026-11-27 개정, #145).
릴리스 PR 본문은 마일스톤 전체를 모은 기록이다. 사용자가 나중에 이것만 읽고도 판단할 수 있게 쓴다.

## A. 준비 확인 (하나라도 실패하면 멈추고 보고)
1. 버전: 인자가 있으면 그것, 없으면 `.github/milestones.json` 에서 열린 마일스톤의 `release`. 형식 `vX.Y.Z[-pre]`. 이미 있는 태그면 중단(`git tag -l`).
2. 마일스톤의 열린 이슈 0개: `gh api "repos/{owner}/{repo}/milestones?state=open" --jq '.[] | {title, open_issues}'`. 남아 있으면 목록을 보여 주고 멈춘다.
3. `git fetch origin` 후 dev 최신 커밋의 CI 가 green: `gh run list --branch dev --workflow ci --limit 1`.
3-1. 프로젝트 지침 확인: dev 의 `.claude/CLAUDE.md` 상태 줄이 **이번 버전의 릴리스**(`**<버전> 릴리스**(<날짜>, …)`)로 되어 있어야 한다(`git show origin/dev:.claude/CLAUDE.md | grep '상태:'`). "준비 중" 이거나 이전 버전이면 7-2 문서 PR 에서 고치기 전에는 릴리스 PR 을 열지 않는다(#385).
4. hotfix 역병합 누락 확인: `git rev-list --no-merges origin/dev..origin/main` 이 비어 있어야 한다(릴리스 merge commit 은 dev 에 없는 게 정상이라 `--no-merges` 로 뺀다). 커밋이 나오면 역병합 PR 을 먼저 연다(`/pr` D).

## B. 변경 내역
5. `git cliff origin/main..origin/dev --tag <버전> --strip all` (없으면 `git log --oneline --no-merges origin/main..origin/dev`).
6. 버전이 맞는지 SemVer 로 검사: `!`/`BREAKING CHANGE` → MAJOR(1.0 전에는 MINOR), `feat` → MINOR, `fix`/`perf` → PATCH. 다르면 사용자에게 알리고 제안 버전을 같이 적는다.
7. WSL 통합 테스트(CI 에서 안 도는 `@Tag("wsl")`): `cmd.exe /c gradlew.bat :platform:windows:test` 결과를 기록한다(M1 이후).
7-1. 포함된 PR 모으기: `gh pr list --base dev --state merged --search 'milestone:"<마일스톤>"' --json number,title,url,mergedAt` → PR 마다 `gh api repos/{owner}/{repo}/pulls/<n>/reviews` 에서 `## Claude 리뷰` 로 시작하는 마지막 코멘트의 **권고 줄**과 **남은 지적** 항목을 뽑는다. 사용자가 손으로 확인해야 하는 항목(UI · 한글 입력 · 설치 등)은 따로 모은다.
7-2. **배포 문서(영어) PR** — 배포 문서는 영어로 쓰고, README 는 dev 가 아니라 **main(이번 릴리스) 기준**으로 쓴다(사용자 결정 2026-11-27, #115). 릴리스 PR 을 열기 전에 작업 PR 하나로 dev 에 넣는다(`/issue` → `docs/<n>-release-vX-Y-Z`(브랜치 이름에는 점을 쓸 수 없다 — 버전의 `.` 은 `-` 로) → `/pr`).
   - `docs/releases/<버전>.md`: 영어 Release 노트 + 맨 아래 `<details><summary><b>한국어</b></summary>` 로 접히는 한국어 번역(사용자 요청 2026-11-27). release 워크플로가 이 파일을 Release 본문으로 쓴다(없으면 git-cliff 로 대신). 구성: 제목(`## Tanager X.Y.Z — <영어 마일스톤 이름> (날짜)`) · 한 줄 요약 · Highlights · Under the hood · Documentation · Known limitations · Downloads. 커밋 제목을 옮기지 말고 사용자가 얻는 것으로 쓴다. PR 번호는 남긴다.
     - Downloads(한국어 절 `내려받기`)에는 MSI · zip 다음에 체크섬 파일과 확인 방법을 넣는다. 코드 서명 대신 체크섬으로 무결성을 보이기 때문이다(ADR-0022, #253). release 워크플로가 `SHA256SUMS.txt` 를 함께 올린다. 프리릴리스는 MSI 가 없으므로 zip 만 적는다.
       ```
       - `SHA256SUMS.txt`: SHA-256 checksums of the files above. To check a download, run `Get-FileHash <file> -Algorithm SHA256` in PowerShell and compare it with the line for that file (letter case does not matter), or run `sha256sum -c SHA256SUMS.txt` in the download folder (WSL · Git Bash).
       ```
       ```
       - `SHA256SUMS.txt`: 위 파일들의 SHA-256 체크섬. PowerShell 에서 `Get-FileHash <파일> -Algorithm SHA256` 을 실행해 그 파일의 줄과 비교하거나(대소문자는 상관없음), 내려받은 폴더에서 `sha256sum -c SHA256SUMS.txt` 를 실행합니다(WSL · Git Bash).
       ```
   - `.claude/CLAUDE.md` 상태 줄: **"<버전> 릴리스(<날짜>, <마일스톤>)"** 로 쓴다 — "준비 중"으로 쓰지 않는다. 이 PR 은 릴리스 PR 바로 전에 dev 에 들어가 그대로 main 에 실리므로, 릴리스 시점에 맞는 문장이어야 한다(#385). 날짜는 태그를 붙일 날, 바로 앞 릴리스는 "이전:" 목록으로 옮기고, 다음 마일스톤은 "다음은 …". 묻지 않고 고친다. 같은 PR 에서 `.claude/rules/*.md` · `.claude/agents/*.md` 의 사실 문구(지원 셸 · 모듈 · 상태)가 이번 릴리스와 맞는지 본다.
   - `README.md`(영어) · `README.ko.md`: 이번 릴리스 기준으로 갱신 — 맨 위 최신 릴리스 안내, Release 배지 버전(정적 배지 `badge/release-<버전>-blue`), "What works in <버전>", 로드맵 ✅. 설치 절의 체크섬 안내(`SHA256SUMS.txt` · `Get-FileHash`)가 이번 릴리스에 맞는지 본다 — 체크섬이 없는 이전 릴리스를 가리키는 단서(영어 "Releases after v0.4.0" · 한국어 "v0.4.0 다음 릴리스부터는")는 지운다. 다음 릴리스 내용은 "예정"으로만 쓴다. 빌드 안내에 dev 로 전환하라는 줄을 넣지 않는다.

## C. 릴리스 PR (dev → main)
8. `gh pr create --base main --head dev --title "chore(release): <버전>" --label release --milestone "<마일스톤>" --body-file <파일>` — 본문:
   ```
   > 병합 방법: **Create a merge commit** (squash 금지 — dev 와 main 의 이력을 이어 두기 위해)

   ## 릴리스 <버전> — <마일스톤 제목>
   ### 포함된 PR            | PR | 제목 | Claude 권고 | 남은 지적 | — 7-1 결과, 링크 포함
   ### 변경 내역            (B-5 결과, 그룹별)
   ### 호환성               BREAKING 여부 · schemaVersion 변경 · 키 바인딩 변경
   ### 검사                 CI 링크 · WSL 통합 테스트 결과 · 패키지 스모크
   ### 사용자가 직접 확인할 것   7-1 에서 모은 수동 확인 항목 + 설치 파일 실행 · 주요 시나리오 (체크박스로)
   ### 병합 후 (Claude 가 진행)  태그 → release 워크플로 → 마일스톤 닫기
   🤖 Generated with [Claude Code](https://claude.com/claude-code)
   ```
9. CI 대기(`.claude/scripts/pr-wait.sh <번호>`) → `gh pr review <번호> --comment` 로 릴리스 리뷰(권고: 릴리스 권장/보류 권장, 근거).
9-1. **v1.0.0 미만**이고 CI green · "릴리스 권장"이면 `gh pr merge <번호> --merge` 로 병합하고 D 로 간다. 보류 권장이면 멈추고 보고한다.
9-2. **v1.0.0 이상**이면 사용자에게 메일로 알리고(PR 링크 · 확인할 체크박스 · "Create a merge commit") 병합될 때까지 상태를 감시한 뒤 D 로 간다.

## D. 병합한 뒤
10. `git fetch origin && git switch main && git pull --ff-only`
11. `git tag -a <버전> -m "<버전> — <마일스톤 제목>"` → `git push origin <버전>`
    - GitHub 이 이벤트를 늦게 처리하면 release 실행이 몇 분 뒤에야 생긴다. 실행이 안 보여도 **태그를 지우고 다시 올리지 않는다** — 두 번 돌아 중복 실행이 생긴다(v1.2.2, 2026-12-04). `gh api "repos/{owner}/{repo}/actions/runs?created=>…"` 로 10분 이상 기다린 뒤 판단한다.
12. `gh run watch` 로 release 워크플로를 본다. 끝나면 Release 에 MSI · zip · `SHA256SUMS.txt` 가 다 있는지 본다(`gh release view <버전> --json assets --jq '.assets[].name'`, 프리릴리스는 MSI 없음). 실패하면 아래대로 고치고 결과를 보고한다.
    - 일시적 실패(네트워크 등)면 `gh run rerun <id> --failed`.
    - 워크플로 자체가 틀렸으면 `hotfix/<n>-<slug>`(main 에서 분기) PR 로 고치고 merge commit 으로 병합한다(`/pr`).
    - 병합 후 태그를 정한다. Release 가 없으면 A, 이미 있으면 B.
      - A: 태그 옮기기. Release 가 아직 없을 때만 고를 수 있다. `git push origin :refs/tags/<버전>`(승인 창) → `git tag -d <버전>` → `git tag -a <버전> -m "…" <hotfix 병합 커밋>` → `git push origin <버전>`. v0.1.0 은 A 로 했다(2026-11-25).
      - B: 다음 패치 버전으로 릴리스.
    - 어느 쪽이든 끝나면 역병합 PR 을 연다(`/pr` D).
13. 마일스톤 닫기: `gh api -X PATCH "repos/{owner}/{repo}/milestones/<번호>" -f state=closed`
14. `git switch dev && git pull --ff-only` 로 돌아와 다음 마일스톤을 알린다.

## E. hotfix 패치 릴리스
hotfix PR 에는 영어 노트 `docs/releases/<패치 버전>.md` 와 README 배지 · 안내 갱신, **`.claude/CLAUDE.md` 상태 줄("<패치 버전> 릴리스(<날짜>, …)")** 을 함께 넣는다(태그가 main 에 붙으므로, #385). hotfix PR 이 main 에 병합됐으면 C 를 건너뛰고 D 의 10~13 을 패치 버전으로 한 뒤, `/pr` D 의 역병합 PR 을 연다.
