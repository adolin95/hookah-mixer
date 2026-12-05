# Starts Docker Desktop if needed, Postgres and the application, then opens the browser.
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$url = 'http://localhost:8090'
$pidFile = Join-Path $PSScriptRoot '.app.pid'
$log = Join-Path $PSScriptRoot 'run.log'

function Test-AppUp {
    [bool](Get-NetTCPConnection -LocalPort 8090 -State Listen -ErrorAction SilentlyContinue)
}

if (Test-AppUp) {
    Write-Host "Застосунок уже працює: $url"
    Start-Process $url
    exit 0
}

docker info *> $null
if ($LASTEXITCODE -ne 0) {
    Write-Host 'Запускаю Docker Desktop...'
    docker desktop start *> $null
    $deadline = (Get-Date).AddMinutes(3)
    do {
        Start-Sleep -Seconds 3
        docker info *> $null
    } until ($LASTEXITCODE -eq 0 -or (Get-Date) -gt $deadline)
    if ($LASTEXITCODE -ne 0) { throw 'Docker Desktop не запустився за 3 хвилини' }
}

Write-Host 'Запускаю базу...'
docker compose up -d --wait
if ($LASTEXITCODE -ne 0) { throw 'Не вдалося запустити Postgres' }

Write-Host 'Запускаю застосунок...'
$app = Start-Process mvn.cmd -ArgumentList '-B', 'spring-boot:run' -WorkingDirectory $PSScriptRoot `
    -WindowStyle Hidden -RedirectStandardOutput $log -RedirectStandardError "$log.err" -PassThru
Set-Content $pidFile $app.Id

$deadline = (Get-Date).AddMinutes(3)
while (-not (Test-AppUp)) {
    if ($app.HasExited -or (Get-Date) -gt $deadline) {
        Get-Content $log -Tail 30
        throw "Застосунок не запустився, подробиці в $log"
    }
    Start-Sleep -Seconds 2
}

Write-Host "Готово: $url"
Start-Process $url
