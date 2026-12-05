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
Write-Host 'Приложение остановлено'

docker info *> $null
if ($LASTEXITCODE -ne 0) {
    Write-Host 'Docker Desktop уже выключен'
    exit 0
}

# stop, not down: the container and the catalogue in it are kept
docker compose stop
Write-Host 'База остановлена, данные сохранены'

$others = docker ps --format '{{.Names}}'
if ($others) {
    Write-Host "Docker Desktop оставлен включённым, в нём работают: $($others -join ', ')"
} else {
    docker desktop stop *> $null
    Write-Host 'Docker Desktop выключен'
}
