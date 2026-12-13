# PC(윈도우)에서 Oracle VM으로 파일을 올린다. PowerShell에서 실행:
#   처음:     .\deploy\upload.ps1 -Ip 1.2.3.4 -Key C:\keys\oracle.key -Full -Keys
#   다시 배포: .\deploy\upload.ps1 -Ip 1.2.3.4 -Key C:\keys\oracle.key
# -Full: 식약처 참조 사진(약 3GB)·모델·DB까지 올린다 (처음 한 번, 또는 모델을 바꿨을 때)
# -Keys: 키 파일(.mfds_service_key, .clova_ocr)을 올린다. 값은 화면에 출력하지 않는다
# 올린 뒤 VM에서 처음이면 setup.sh, 다시 배포면 restart.sh를 실행한다.
param(
    [Parameter(Mandatory = $true)][string]$Ip,
    [Parameter(Mandatory = $true)][string]$Key,
    [switch]$Full,
    [switch]$Keys,
    [switch]$SkipBuild
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$target = "ubuntu@$Ip"
$sshOpts = @("-i", $Key, "-o", "StrictHostKeyChecking=accept-new")

function Invoke-Remote([string]$command) {
    & ssh @sshOpts $target $command
    if ($LASTEXITCODE -ne 0) { throw "원격 명령 실패: $command" }
}

function Send-File([string]$local, [string]$remote) {
    & scp @sshOpts $local "${target}:$remote"
    if ($LASTEXITCODE -ne 0) { throw "올리기 실패: $local" }
}

# 1. 백엔드 jar 만들기 (웹앱 /app/ 포함)
if (-not $SkipBuild) {
    Push-Location (Join-Path $root "backend")
    .\gradlew.bat -q bootJar
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "백엔드 빌드 실패" }
    Pop-Location
}

# 2. 폴더 준비
Invoke-Remote "sudo mkdir -p /opt/medimate && sudo chown ubuntu:ubuntu /opt/medimate && mkdir -p /opt/medimate/backend /opt/medimate/deploy /opt/medimate/pill-classifier/models /opt/medimate/pill-classifier/data"

# 3. 배포 스크립트·백엔드
Get-ChildItem (Join-Path $root "deploy") -File | Where-Object { $_.Name -ne "upload.ps1" } | ForEach-Object {
    Send-File $_.FullName "/opt/medimate/deploy/$($_.Name)"
}
Send-File (Join-Path $root "backend\build\libs\medimate-backend-1.0.0.jar") "/opt/medimate/backend/medimate-backend.jar"

# 4. 추론 서버 코드 (학습·평가 파일은 올리지 않는다)
$pc = Join-Path $root "pill-classifier"
$codeTar = Join-Path $env:TEMP "medimate-pill-code.tar.gz"
tar -czf $codeTar -C $pc --exclude="__pycache__" pillid server requirements-server.txt
Send-File $codeTar "/opt/medimate/pill-classifier/code.tar.gz"
Invoke-Remote "cd /opt/medimate/pill-classifier && tar -xzf code.tar.gz && rm code.tar.gz"
Remove-Item $codeTar

# 5. 모델·DB·참조 사진 (처음 한 번)
if ($Full) {
    Send-File (Join-Path $pc "models\embedder.onnx") "/opt/medimate/pill-classifier/models/embedder.onnx"
    Send-File (Join-Path $pc "models\trained_items.txt") "/opt/medimate/pill-classifier/models/trained_items.txt"
    $ocrTar = Join-Path $env:TEMP "medimate-ocr.tar.gz"
    tar -czf $ocrTar -C (Join-Path $pc "models") ocr
    Send-File $ocrTar "/opt/medimate/pill-classifier/models/ocr.tar.gz"
    Invoke-Remote "cd /opt/medimate/pill-classifier/models && tar -xzf ocr.tar.gz && rm ocr.tar.gz"
    Remove-Item $ocrTar
    Send-File (Join-Path $pc "data\pills.db") "/opt/medimate/pill-classifier/data/pills.db"
    Send-File (Join-Path $pc "data\index.npz") "/opt/medimate/pill-classifier/data/index.npz"
    Write-Host "식약처 참조 사진(약 3GB)을 묶어서 올립니다. 오래 걸립니다..."
    $imgTar = Join-Path $env:TEMP "medimate-images.tar"
    tar -cf $imgTar -C (Join-Path $pc "data") images
    Send-File $imgTar "/opt/medimate/pill-classifier/data/images.tar"
    Invoke-Remote "cd /opt/medimate/pill-classifier/data && tar -xf images.tar && rm images.tar"
    Remove-Item $imgTar
}

# 6. 키 파일 (값은 출력하지 않는다)
if ($Keys) {
    foreach ($name in @(".mfds_service_key", ".clova_ocr")) {
        $path = Join-Path $pc $name
        if (Test-Path $path) {
            Send-File $path "/opt/medimate/pill-classifier/$name"
            Invoke-Remote "chmod 600 /opt/medimate/pill-classifier/$name"
        } else {
            Write-Host "$name 파일이 없어 건너뜁니다."
        }
    }
}

Write-Host "올리기 끝. VM에서: 처음이면 'bash /opt/medimate/deploy/setup.sh 도메인', 다시 배포면 'bash /opt/medimate/deploy/restart.sh'"
