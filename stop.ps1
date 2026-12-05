# Stops the application and Postgres. Docker Desktop is closed too, unless other containers still run in it.
Set-Location $PSScriptRoot
$pidFile = Join-Path $PSScriptRoot '.app.pid'

if (Test-Path $pidFile) {
    # /T also stops the Java process that Maven started
    taskkill /T /F /PID (Get-Content $pidFile) *> $null
    Remove-Item $pidFile
}
function Get-AppProcessIds {
    Get-NetTCPConnection -LocalPort 8090 -State Listen -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty OwningProcess -Unique
}

# the application may also have been started by hand, or its Java process outlived Maven
foreach ($id in Get-AppProcessIds) {
    try {
        Stop-Process -Id $id -Force -ErrorAction Stop
    } catch {
        Write-Host "Не вдалося зупинити процес ${id}: $($_.Exception.Message)" -ForegroundColor Red
    }
}

# only report success once the port is really free
$deadline = (Get-Date).AddSeconds(15)
while ((Get-AppProcessIds) -and (Get-Date) -lt $deadline) { Start-Sleep -Milliseconds 500 }
if (Get-AppProcessIds) {
    Write-Host 'Застосунок досі працює на http://localhost:8090.' -ForegroundColor Red
    Write-Host 'Найімовірніше, його запущено від імені адміністратора: запусти stop.cmd від імені адміністратора.' -ForegroundColor Red
    exit 1
}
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
