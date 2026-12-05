# Stops the application and Postgres. Docker Desktop is closed too, unless other containers still run in it.
Set-Location $PSScriptRoot
$pidFile = Join-Path $PSScriptRoot '.app.pid'

if (Test-Path $pidFile) {
    # /T also stops the Java process that Maven started
    taskkill /T /F /PID (Get-Content $pidFile) *> $null
    Remove-Item $pidFile
}
# the application may also have been started by hand
Get-NetTCPConnection -LocalPort 8090 -State Listen -ErrorAction SilentlyContinue |
    ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
Write-Host 'Застосунок зупинено'

docker info *> $null
if ($LASTEXITCODE -ne 0) {
    Write-Host 'Docker Desktop уже вимкнено'
    exit 0
}

# stop, not down: the container and the catalogue in it are kept
docker compose stop
Write-Host 'Базу зупинено, дані збережено'

$others = docker ps --format '{{.Names}}'
if ($others) {
    Write-Host "Docker Desktop залишено ввімкненим, у ньому працюють: $($others -join ', ')"
} else {
    docker desktop stop *> $null
    Write-Host 'Docker Desktop вимкнено'
}
