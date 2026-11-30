# 0022. v1.0 코드 서명 — 서명 없이 배포

- 상태: 채택
- 날짜: 2026-11-30
- 관련: #224, SDD §11 배포 설계 · §14 R6, NFR-09

## 맥락
릴리스 산출물(zip 안의 `Tanager.exe`, MSI)은 코드 서명이 없다. 인터넷에서 받은 서명 없는 실행 파일 · 설치 파일을 처음 열면 Windows SmartScreen 이 "Windows의 PC 보호" 화면을 띄우고 게시자를 "알 수 없는 게시자"로 보인다. 사용자가 "추가 정보 → 실행"을 눌러야 실행된다.

SDD §14 리스크 R6 의 대응은 "v1.0 전 코드 서명 결정"이었다. v1.0.0 은 M6 이므로 지금 정해야 한다. 고른 안에 따라 `release.yml` · MSI 빌드 · README 설치 안내가 달라진다.

비용 · 신원 확인 · 계정이 걸린 결정이라 사용자가 고른다. 사용자는 지금 코드 서명 인증서가 없다("인증서는 따로 아직 없어", 2026-11-30).

README · Release 노트에는 v0.2.0 부터 SmartScreen 안내 한 줄("More info → Run anyway" / "추가 정보 → 실행")이 있다.

## 선택지
각 안의 가격 · 자격 조건은 공식 문서로 확인하지 않았다. 아래에서 **확인 필요** 로 적은 것은 사실로 쓰지 않는다. 확인할 곳: Azure Trusted Signing <https://learn.microsoft.com/azure/trusted-signing/>, SignPath Foundation <https://signpath.org/>.

1. **서명 안 함**
   - 장점: 비용 · 신원 확인 · 비밀값이 없다. `release.yml` · MSI 빌드를 바꾸지 않는다.
   - 단점: 첫 실행 때 SmartScreen 경고가 남는다. 게시자를 확인할 수 없으니 무결성을 따로(체크섬) 보여야 한다.
2. **Azure Trusted Signing**(Microsoft 관리형 서명, GitHub Actions 에서 서명)
   - 장점: 인증서 · 개인 키를 직접 관리하지 않는다. CI 에 서명 단계 하나를 더하면 된다.
   - 단점: Azure 구독과 월 사용료(금액 확인 필요). 개인 · 조직 신원 확인과 자격 조건(개인 개발자 · 국가 제한 여부 확인 필요). `release.yml` 에 비밀값이 들어간다.
3. **SignPath Foundation**(오픈 소스 무료 서명)
   - 장점: 오픈 소스 프로젝트는 비용이 들지 않는다(확인 필요).
   - 단점: 신청 · 심사가 있고 저장소 · 빌드 조건이 있다(확인 필요 — CI 에서 재현되는 빌드, 게시자 표시 이름 등). 서명 흐름이 SignPath 를 거친다.
4. **OV · EV 인증서 구매**
   - 장점: 게시자 이름이 본인 · 조직으로 보인다.
   - 단점: 연간 비용(금액 확인 필요). 개인 키를 하드웨어 토큰 · HSM 에 두어야 해서 CI 서명이 번거롭다(세부 확인 필요). EV 가 SmartScreen 평판을 바로 얻는지는 지금 정책 확인 필요.

## 결정
**1. 서명 없이 배포한다**(사용자 결정 2026-11-30, "추천안 대로 진행").
- 인증서가 없고, 2 · 4 는 비용과 신원 확인이, 3 은 신청 · 심사가 먼저 필요하다. v1.0.0 일정에 서명을 묶지 않는다.
- 대신 경고 화면에서 무엇을 누르면 되는지와, 받은 파일이 릴리스와 같은지 확인하는 방법(SHA-256 체크섬)을 문서로 준다.

## 결과
- 첫 실행 때 SmartScreen "알 수 없는 게시자" 경고가 뜬다. zip 의 `Tanager.exe` 와 MSI 모두 해당한다. 서명 비용 · 비밀값 · 서명 단계가 없어 `release.yml` · MSI 빌드는 그대로다.
- **안내**: README.md · README.ko.md 설치 절과 Release 노트(영어 본문 + 접힌 한국어)에 "More info → Run anyway" / "추가 정보 → 실행" 안내를 계속 둔다.
  - 지금 문구("not code-signed yet" / "아직 코드 서명이 없어")는 v1.0.0 `/release` 의 README 갱신 단계에서 이 결정에 맞게 다듬는다. README 는 main(마지막 릴리스) 기준이라 이 PR 에서 바꾸지 않는다.
- **체크섬**: 서명 대신 Release 에 산출물마다 SHA-256 체크섬을 올리고, README · Release 노트에 확인 방법(PowerShell `Get-FileHash <파일> -Algorithm SHA256`)을 적는다.
  - 지금 `release.yml` 은 체크섬을 만들지 않는다. v1.0.0 전에 후속 작업(`ci(ci)` 이슈)으로 더한다.
- **다시 볼 조건** — 아래 중 하나가 생기면 새 ADR 로 이 결정을 대체하고 `release.yml` 에 서명 단계를 더한다.
  - SignPath Foundation 오픈 소스 서명을 신청해 승인받았다.
  - 사용자가 코드 서명 인증서(OV · EV)나 Azure Trusted Signing 계정을 마련했다.
  - SmartScreen 경고 때문에 설치를 그만뒀다는 보고가 거듭 들어온다.
- SDD §11 · §14 R6 · §14.1 을 이 결정으로 고쳤다.
