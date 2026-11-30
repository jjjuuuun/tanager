# SHA-256 체크섬 파일 쓰기(#253, ADR-0022 — v1.0 은 코드 서명 없이 배포하고 체크섬으로 무결성을 보인다).
# release 와 CI package-smoke 가 같이 쓴다.
#   -Path     체크섬을 낼 파일들. 체크섬 파일에는 경로 없이 파일 이름만 쓴다(Release 에서 내려받은 이름과 같게)
#   -OutFile  쓸 파일(기본 SHA256SUMS.txt)
# 형식은 `sha256sum -c` 와 같다: 한 줄에 `<소문자 16진 64자>  <파일 이름>`, LF 줄바꿈, BOM 없음.
# PowerShell 은 Get-FileHash <파일> -Algorithm SHA256 으로 확인한다(대문자로 나오지만 값은 같다).
# 저장소 루트에서 실행한다. PowerShell 5.1 · 7 둘 다 동작한다.
param(
    [Parameter(Mandatory = $true)][string[]]$Path,
    [string]$OutFile = 'SHA256SUMS.txt'
)
$ErrorActionPreference = 'Stop'

$lines = @()
$names = @{}
foreach ($p in $Path) {
    if (-not (Test-Path -LiteralPath $p -PathType Leaf)) { Write-Error "파일이 없음: $p"; exit 1 }
    $name = Split-Path -Leaf $p
    # sha256sum 은 줄바꿈 · 역슬래시가 든 이름을 다른 형식으로 쓴다 → 그런 이름은 받지 않는다
    if ($name -match '[\\\r\n]') { Write-Error "체크섬 파일에 쓸 수 없는 이름: $name"; exit 1 }
    if ($names.ContainsKey($name)) { Write-Error "같은 이름이 두 번: $name"; exit 1 }
    $names[$name] = $true
    $hash = (Get-FileHash -LiteralPath $p -Algorithm SHA256).Hash.ToLowerInvariant()
    $lines += "$hash  $name"
}
if ($lines.Count -eq 0) { Write-Error "체크섬을 낼 파일이 없음"; exit 1 }

# 이름 순으로 써서 실행마다 같은 파일이 나오게 한다. Out-File · Set-Content 는 5.1 에서 BOM · CRLF 를 붙이므로 .NET 으로 쓴다
$text = (($lines | Sort-Object { $_.Substring(66) }) -join "`n") + "`n"
$target = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutFile)
[System.IO.File]::WriteAllText($target, $text, (New-Object System.Text.UTF8Encoding $false))
Write-Host $text.TrimEnd()
