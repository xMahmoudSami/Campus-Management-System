$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$stateDir = Join-Path $env:TEMP 'CampusManagementSystem'
$serverMarker = Join-Path $stateDir 'server.json'
$serverOutLog = Join-Path $stateDir 'server.out.log'
$serverErrLog = Join-Path $stateDir 'server.err.log'
$clientOutLog = Join-Path $stateDir 'client.out.log'
$clientErrLog = Join-Path $stateDir 'client.err.log'
$serverPort = if ($env:UNIVERSITY_PORT) { [int]$env:UNIVERSITY_PORT } else { 5050 }

New-Item -ItemType Directory -Force -Path $stateDir | Out-Null

function Resolve-JavaExe {
    if ($env:JAVA_HOME) {
        $candidate = Join-Path $env:JAVA_HOME 'bin\java.exe'
        if (Test-Path -LiteralPath $candidate -PathType Leaf) { return (Resolve-Path -LiteralPath $candidate).Path }
    }
    $cmd = Get-Command java.exe -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cmd) { return $cmd.Source }
    throw 'Java (java.exe) was not found. Install JDK 17+ and set JAVA_HOME or add java.exe to PATH.'
}

function Resolve-MavenCmd {
    $cmd = Get-Command mvn.cmd -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cmd) { return $cmd.Source }
    $wrapper = Get-ChildItem (Join-Path $env:USERPROFILE '.m2\wrapper\dists') -Recurse -Filter 'mvn.cmd' -ErrorAction SilentlyContinue |
        Select-Object -First 1
    if ($wrapper) { return $wrapper.FullName }
    throw 'Maven (mvn.cmd) was not found on PATH or in ~/.m2/wrapper/dists.'
}

function Test-TcpPort([string]$hostName, [int]$port) {
    $client = [System.Net.Sockets.TcpClient]::new()
    try {
        $async = $client.BeginConnect($hostName, $port, $null, $null)
        if (-not $async.AsyncWaitHandle.WaitOne(700)) { return $false }
        $client.EndConnect($async)
        return $true
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

function Get-ManagedServerProcess {
    if (-not (Test-Path -LiteralPath $serverMarker)) { return $null }
    try {
        $record = Get-Content -LiteralPath $serverMarker -Raw | ConvertFrom-Json
        $proc = Get-Process -Id ([int]$record.pid) -ErrorAction SilentlyContinue
        if ($proc -and -not $proc.HasExited -and
            $proc.ProcessName -eq 'java' -and
            [string]$proc.StartTime.ToUniversalTime().Ticks -eq [string]$record.startTicks) {
            return $proc
        }
    } catch {
        return $null
    }
    return $null
}

Push-Location $projectRoot
try {
    Write-Host '[1/6] Checking Java and Maven...'
    $javaExe = Resolve-JavaExe
    $prevEap = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        & $javaExe -version *> $null
        $javaExit = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevEap
    }
    if ($javaExit -ne 0) { throw "Java could not be executed from '$javaExe'." }
    $mvnCmd = Resolve-MavenCmd

    Write-Host '[2/6] Checking Docker and MySQL container (uni-db)...'
    $dockerCmd = Get-Command docker -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $dockerCmd) { throw 'Docker CLI was not found on PATH. Start Docker Desktop and try again.' }
    $containerState = (& $dockerCmd.Source inspect uni-db --format '{{.State.Status}}' 2>$null)
    if ($LASTEXITCODE -ne 0) {
        throw "Docker container 'uni-db' was not found. Ensure Docker Desktop is running and 'uni-db' exists."
    }
    if ($containerState.Trim() -ne 'running') {
        Write-Host 'Starting existing uni-db container...'
        & $dockerCmd.Source start uni-db | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'Failed to start Docker container uni-db.' }
    }

    $dbDeadline = (Get-Date).AddSeconds(30)
    while ((Get-Date) -lt $dbDeadline -and -not (Test-TcpPort '127.0.0.1' 3306)) {
        Start-Sleep -Milliseconds 500
    }
    if (-not (Test-TcpPort '127.0.0.1' 3306)) {
        throw 'MySQL on 127.0.0.1:3306 did not become reachable within 30 seconds.'
    }
    Write-Host 'MySQL (uni-db) is reachable on 127.0.0.1:3306.'

    Write-Host '[3/6] Validating local database configuration...'
    $dbPropPath = @(
        (Join-Path $projectRoot 'db.properties'),
        (Join-Path $projectRoot 'server\db.properties')
    ) | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1

    if ($dbPropPath) {
        $props = @{}
        foreach ($line in (Get-Content -LiteralPath $dbPropPath)) {
            $trimmed = $line.Trim()
            if (-not $trimmed -or $trimmed.StartsWith('#')) { continue }
            $idx = $trimmed.IndexOf('=')
            if ($idx -gt 0) {
                $props[$trimmed.Substring(0, $idx).Trim()] = $trimmed.Substring($idx + 1).Trim()
            }
        }
        if ([string]::IsNullOrWhiteSpace($props['db.url']) -or
            [string]::IsNullOrWhiteSpace($props['db.user']) -or
            [string]::IsNullOrWhiteSpace($props['db.password'])) {
            throw "Incomplete database settings in '$dbPropPath'. Ensure db.url, db.user, and db.password are set."
        }
    } elseif ([string]::IsNullOrWhiteSpace($env:UNIVERSITY_DB_PASSWORD)) {
        throw 'No db.properties file found and UNIVERSITY_DB_PASSWORD is not set. Copy db.properties.example to db.properties.'
    }

    $tlsPropPath = Join-Path $projectRoot 'tls.properties'
    if (Test-Path -LiteralPath $tlsPropPath -PathType Leaf) {
        $tlsProps = @{}
        foreach ($line in (Get-Content -LiteralPath $tlsPropPath)) {
            $trimmed = $line.Trim()
            if (-not $trimmed -or $trimmed.StartsWith('#')) { continue }
            $idx = $trimmed.IndexOf('=')
            if ($idx -gt 0) {
                $tlsProps[$trimmed.Substring(0, $idx).Trim()] = $trimmed.Substring($idx + 1).Trim()
            }
        }
        if ([string]::IsNullOrWhiteSpace($tlsProps['tls.keystore']) -or
            [string]::IsNullOrWhiteSpace($tlsProps['tls.keystore.password']) -or
            [string]::IsNullOrWhiteSpace($tlsProps['tls.truststore']) -or
            [string]::IsNullOrWhiteSpace($tlsProps['tls.truststore.password'])) {
            throw "Incomplete TLS settings in '$tlsPropPath'. Ensure tls.keystore, tls.keystore.password, tls.truststore, and tls.truststore.password are set."
        }
    } elseif ([string]::IsNullOrWhiteSpace($env:UNIVERSITY_TLS_KEYSTORE_PASSWORD) -or
              [string]::IsNullOrWhiteSpace($env:UNIVERSITY_TLS_TRUSTSTORE_PASSWORD)) {
        throw 'No tls.properties file found and TLS environment variables are not set. Generate certificates and copy tls.properties.example to tls.properties.'
    }

    Write-Host '[4/6] Building and installing Maven modules...'
    & $mvnCmd -o install -DskipTests
    if ($LASTEXITCODE -ne 0) {
        & $mvnCmd install -DskipTests
        if ($LASTEXITCODE -ne 0) { throw "Maven build failed with exit code $LASTEXITCODE." }
    }

    $m2 = Join-Path $env:USERPROFILE '.m2\repository'
    $sharedClasses = Join-Path $projectRoot 'shared\target\classes'
    $serverClasses = Join-Path $projectRoot 'server\target\classes'
    $clientClasses = Join-Path $projectRoot 'client\target\classes'
    $mysqlJar = Join-Path $m2 'com\mysql\mysql-connector-j\8.4.0\mysql-connector-j-8.4.0.jar'
    $bcryptJar = Join-Path $m2 'org\mindrot\jbcrypt\0.4\jbcrypt-0.4.jar'
    $jfxRoot = Join-Path $m2 'org\openjfx'
    $jfxJars = @(
        (Join-Path $jfxRoot 'javafx-base\21.0.6\javafx-base-21.0.6-win.jar'),
        (Join-Path $jfxRoot 'javafx-graphics\21.0.6\javafx-graphics-21.0.6-win.jar'),
        (Join-Path $jfxRoot 'javafx-controls\21.0.6\javafx-controls-21.0.6-win.jar'),
        (Join-Path $jfxRoot 'javafx-fxml\21.0.6\javafx-fxml-21.0.6-win.jar')
    )
    foreach ($required in @($sharedClasses, $serverClasses, $clientClasses, $mysqlJar, $bcryptJar) + $jfxJars) {
        if (-not (Test-Path -LiteralPath $required)) {
            throw "Required build artifact or dependency missing: $required"
        }
    }

    Write-Host "[5/6] Checking TCP server on port $serverPort..."
    $existingServer = Get-ManagedServerProcess
    $portInUse = Test-TcpPort '127.0.0.1' $serverPort

    if ($portInUse -and $existingServer) {
        Write-Host "Reusing existing Campus TCP server (PID $($existingServer.Id)) on port $serverPort."
    } elseif ($portInUse) {
        $listener = Get-NetTCPConnection -LocalPort $serverPort -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
        $ownerInfo = if ($listener) { " (PID $($listener.OwningProcess))" } else { '' }
        throw "Port $serverPort is already in use by another process$ownerInfo. Stop that process or run .\stop.ps1 if it is a previous server, then retry."
    } else {
        $serverCp = @($serverClasses, $sharedClasses, $mysqlJar, $bcryptJar) -join ';'
        $serverArgs = @('-cp', "`"$serverCp`"", 'com.university.server.ServerMain')
        $serverProc = Start-Process -FilePath $javaExe -ArgumentList $serverArgs -WorkingDirectory $projectRoot `
            -WindowStyle Hidden -RedirectStandardOutput $serverOutLog -RedirectStandardError $serverErrLog -PassThru
        $serverProc.Refresh()
        $markerData = [ordered]@{
            pid        = $serverProc.Id
            startTicks = [string]$serverProc.StartTime.ToUniversalTime().Ticks
        }
        [IO.File]::WriteAllText($serverMarker, ($markerData | ConvertTo-Json -Compress))

        $serverDeadline = (Get-Date).AddSeconds(20)
        $ready = $false
        while ((Get-Date) -lt $serverDeadline) {
            $serverProc.Refresh()
            if ($serverProc.HasExited) { break }
            if (Test-TcpPort '127.0.0.1' $serverPort) {
                $ready = $true
                break
            }
            Start-Sleep -Milliseconds 250
        }
        if (-not $ready) {
            $errText = if (Test-Path -LiteralPath $serverErrLog) { (Get-Content -LiteralPath $serverErrLog -Raw).Trim() } else { '' }
            $outText = if (Test-Path -LiteralPath $serverOutLog) { (Get-Content -LiteralPath $serverOutLog -Raw).Trim() } else { '' }
            Remove-Item -LiteralPath $serverMarker -Force -ErrorAction SilentlyContinue
            throw "TCP server failed to listen on port $serverPort.`n$errText`n$outText"
        }
        Write-Host "Campus TCP server started (PID $($serverProc.Id)) on port $serverPort."
    }

    Write-Host '[6/6] Launching JavaFX client...'
    $jfxPath = $jfxJars -join ';'
    $clientCp = @($clientClasses, $sharedClasses) -join ';'
    $clientArgs = @(
        '--module-path', "`"$jfxPath`"",
        '--add-modules', 'javafx.controls,javafx.fxml',
        '-cp', "`"$clientCp`"",
        'com.university.client.ClientApp'
    )
    $clientProc = Start-Process -FilePath $javaExe -ArgumentList $clientArgs -WorkingDirectory $projectRoot `
        -RedirectStandardOutput $clientOutLog -RedirectStandardError $clientErrLog -PassThru

    $guiDeadline = (Get-Date).AddSeconds(20)
    $windowReady = $false
    while ((Get-Date) -lt $guiDeadline) {
        $clientProc.Refresh()
        if ($clientProc.HasExited) { break }
        if ($clientProc.MainWindowHandle -ne 0 -and $clientProc.MainWindowTitle -eq 'Campus - Smart University') {
            $windowReady = $true
            break
        }
        Start-Sleep -Milliseconds 300
    }
    if (-not $windowReady) {
        $clientErr = if (Test-Path -LiteralPath $clientErrLog) { (Get-Content -LiteralPath $clientErrLog -Raw).Trim() } else { '' }
        throw "JavaFX client did not open its main window within 20 seconds.`n$clientErr"
    }
    Write-Host "Campus JavaFX client launched (PID $($clientProc.Id))."
    Write-Host 'Ready! Run .\run.ps1 again to open another client, or .\stop.ps1 to stop the server.'
} finally {
    Pop-Location
}
