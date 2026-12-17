$ErrorActionPreference = 'Stop'
$stateDir = Join-Path $env:TEMP 'CampusManagementSystem'
$serverMarker = Join-Path $stateDir 'server.json'

if (-not (Test-Path -LiteralPath $serverMarker)) {
    Write-Host 'No managed Campus TCP server marker found. Nothing to stop.'
    exit 0
}

try {
    $record = Get-Content -LiteralPath $serverMarker -Raw | ConvertFrom-Json
    $proc = Get-Process -Id ([int]$record.pid) -ErrorAction SilentlyContinue
    if ($proc -and -not $proc.HasExited -and
        $proc.ProcessName -eq 'java' -and
        [string]$proc.StartTime.ToUniversalTime().Ticks -eq [string]$record.startTicks) {
        Stop-Process -Id $proc.Id -Force
        Write-Host "Stopped Campus TCP server (PID $($proc.Id))."
    } else {
        Write-Host 'Managed server process is already stopped or marker is stale.'
    }
} catch {
    Write-Warning "Could not stop managed server using marker: $($_.Exception.Message)"
} finally {
    Remove-Item -LiteralPath $serverMarker -Force -ErrorAction SilentlyContinue
}

Write-Host 'Docker container uni-db was left running with all data intact.'
