$ErrorActionPreference = 'Stop'
$markerDir = Join-Path $env:TEMP 'CampusManagementSystem'
foreach ($name in @('client', 'backend')) {
    $marker = Join-Path $markerDir ($name + '.json')
    if (-not (Test-Path -LiteralPath $marker)) { continue }
    try {
        $record = Get-Content -LiteralPath $marker -Raw | ConvertFrom-Json
        $process = Get-Process -Id ([int]$record.pid) -ErrorAction SilentlyContinue
        if ($process -and [string]$process.StartTime.ToUniversalTime().Ticks -eq [string]$record.startTicks -and $process.MainWindowTitle -eq [string]$record.title) {
            Write-Host "Stopping this application's $name console (PID $($record.pid))."
            & taskkill.exe /PID ([string]$record.pid) /T /F | Out-Host
        } else {
            Write-Host "Skipping stale or mismatched $name process marker."
        }
    } catch {
        Write-Warning "Could not safely stop $name using its marker: $($_.Exception.Message)"
    }
    Remove-Item -LiteralPath $marker -Force -ErrorAction SilentlyContinue
}
Write-Host 'Campus application stop requested. MySQL was not stopped.'
