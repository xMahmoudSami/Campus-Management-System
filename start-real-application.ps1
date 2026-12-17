$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$javaExe = $null
if ($env:JAVA_HOME) {
    $javaHomeCandidate = Join-Path $env:JAVA_HOME 'bin\java.exe'
    if (Test-Path -LiteralPath $javaHomeCandidate -PathType Leaf) { $javaExe = (Resolve-Path -LiteralPath $javaHomeCandidate).Path }
}
if (-not $javaExe) {
    $javaCommand = Get-Command java.exe -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($javaCommand) { $javaExe = $javaCommand.Source }
}
if (-not $javaExe) { throw 'Java was not found. Set JAVA_HOME or add java.exe to PATH.' }
& $javaExe -version
if ($LASTEXITCODE -ne 0) { throw "Java could not be started from '$javaExe'." }
$env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent $javaExe)
$javaBin = Split-Path -Parent $javaExe
if (($env:PATH -split ';') -notcontains $javaBin) { $env:PATH = $javaBin + ';' + $env:PATH }
Write-Host "Using Java: `"$javaExe`""
$mysql = 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe'
$mysqld = 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysqld.exe'
$mysqlBase = 'C:\Program Files\MySQL\MySQL Server 8.4'
$mysqlData = 'C:\MySQLData'
$statusPath = Join-Path $env:TEMP 'campus-real-integration-status.txt'
$runtimeDir = Join-Path $env:TEMP 'campus-real-runtime'
$markerDir = Join-Path $env:TEMP 'CampusManagementSystem'
New-Item -ItemType Directory -Force -Path $runtimeDir | Out-Null
New-Item -ItemType Directory -Force -Path $markerDir | Out-Null

function Write-Status([string]$text) {
    [IO.File]::AppendAllText($statusPath, $text + [Environment]::NewLine)
    Write-Host $text
}

[IO.File]::WriteAllText($statusPath, '')

function Write-ProcessMarker([string]$name, [System.Diagnostics.Process]$process, [string]$expectedTitle) {
    $process.Refresh()
    $record = [ordered]@{ pid = $process.Id; startTicks = [string]$process.StartTime.ToUniversalTime().Ticks; title = $expectedTitle }
    [IO.File]::WriteAllText((Join-Path $markerDir ($name + '.json')), ($record | ConvertTo-Json -Compress))
}

function Test-TcpPort([string]$hostName, [int]$port) {
    $socket = [System.Net.Sockets.TcpClient]::new()
    try {
        $connect = $socket.BeginConnect($hostName, $port, $null, $null)
        if (-not $connect.AsyncWaitHandle.WaitOne(700)) { return $false }
        $socket.EndConnect($connect)
        return $true
    } catch { return $false }
    finally { $socket.Close() }
}

function Invoke-MySql([string]$sql) {
    # Keep SQL completely out of the Windows command line. Write it to mysql's
    # standard input so PowerShell and cmd.exe cannot split or reinterpret it.
    $startInfo = New-Object System.Diagnostics.ProcessStartInfo
    $startInfo.FileName = $mysql
    $startInfo.Arguments = '--protocol=TCP --host=127.0.0.1 --port=3306 --user=root --batch --raw --skip-column-names'
    $startInfo.UseShellExecute = $false
    $startInfo.CreateNoWindow = $true
    $startInfo.RedirectStandardInput = $true
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true
    $process = New-Object System.Diagnostics.Process
    $process.StartInfo = $startInfo
    try {
        if (-not $process.Start()) { throw 'Could not start mysql.exe.' }
        $stdoutTask = $process.StandardOutput.ReadToEndAsync()
        $stderrTask = $process.StandardError.ReadToEndAsync()
        $process.StandardInput.WriteLine($sql)
        $process.StandardInput.Close()
        $process.WaitForExit()
        $output = $stdoutTask.Result
        $errors = $stderrTask.Result
        if ($process.ExitCode -ne 0) {
            $details = ($errors + $output).Trim()
            throw "MySQL command failed (exit $($process.ExitCode)): $details"
        }
        return @($output -split "`r?`n" | Where-Object { $_ -ne '' })
    } finally {
        $process.Dispose()
    }
}

function Import-SqlFile([string]$path) {
    $sql = Get-Content -LiteralPath $path -Raw
    $null = Invoke-MySql $sql
}

if (-not (Test-Path -LiteralPath $mysql)) { throw "mysql.exe not found at the configured MySQL 8.4 path: $mysql" }
if (-not (Test-TcpPort '127.0.0.1' 3306)) {
    if (-not (Test-Path -LiteralPath $mysqld)) { throw "mysqld.exe not found at the configured MySQL 8.4 path: $mysqld" }
    if (-not (Test-Path -LiteralPath $mysqlData -PathType Container)) { throw "MySQL data directory not found: $mysqlData" }
    $mysqlCommand = '"' + $mysqld + '" --basedir="' + $mysqlBase + '" --datadir="' + $mysqlData + '" --port=3306 --console'
    $mysqlConsole = Start-Process -FilePath $env:ComSpec -ArgumentList @('/k', $mysqlCommand) -WorkingDirectory $projectRoot -WindowStyle Normal -PassThru
    Write-Status "MYSQL_STARTING_VISIBLE_CONSOLE_PID=$($mysqlConsole.Id)"
    $mysqlDeadline = (Get-Date).AddSeconds(45)
    while ((Get-Date) -lt $mysqlDeadline -and -not (Test-TcpPort '127.0.0.1' 3306)) { Start-Sleep -Milliseconds 500 }
    if (-not (Test-TcpPort '127.0.0.1' 3306)) { throw 'MySQL did not begin accepting connections; inspect the visible MySQL console.' }
}

Write-Status 'WAITING_FOR_SECURE_MYSQL_PASSWORD_PROMPT'
Write-Host 'Enter the configured MySQL root password below. Secure input is enabled; typed characters will not be shown.'
$securePassword = Read-Host -Prompt 'MySQL root password' -AsSecureString
$passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
$password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer)
$env:MYSQL_PWD = $password

try {
    $version = (Invoke-MySql 'SELECT VERSION();' | Select-Object -First 1).Trim()
    Write-Status "MYSQL_AUTHENTICATED_VERSION=$version"

    $databaseExists = [int]((Invoke-MySql "SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='university_db';" | Select-Object -First 1).Trim()) -gt 0
    $objects = @()
    if ($databaseExists) {
        $objects = @(Invoke-MySql "SELECT CONCAT(TABLE_NAME, CHAR(9), TABLE_TYPE) FROM information_schema.TABLES WHERE TABLE_SCHEMA='university_db' ORDER BY TABLE_NAME;")
    }
    $expected = @('Courses','Enrollments','Grades','Instructors','Students','Users')
    $objectNames = @($objects | ForEach-Object { ($_ -split "`t")[0] })
    $schemaEmpty = (-not $databaseExists) -or ($objects.Count -eq 0)
    $schemaMatches = $objects.Count -eq $expected.Count -and @($objects | Where-Object { ($_ -split "`t")[1] -ne 'BASE TABLE' }).Count -eq 0 -and @($objectNames | Where-Object { $_ -notin $expected }).Count -eq 0 -and @($expected | Where-Object { $_ -notin $objectNames }).Count -eq 0

    if (-not $schemaEmpty -and -not $schemaMatches) {
        throw "Database contains existing objects that do not exactly match the six supplied tables; import skipped to avoid collisions. Objects found: $($objects -join ', ')."
    }

    if ($schemaEmpty) {
        Write-Status 'DATABASE_SCHEMA=empty; importing the unchanged schema.sql'
        Import-SqlFile (Join-Path $projectRoot 'database\schema.sql')
        $databaseExists = $true
        $schemaMatches = $true
    } else {
        Write-Status 'DATABASE_SCHEMA=existing six-table schema; schema.sql import skipped'
    }

    $rowCounts = [ordered]@{}
    foreach ($table in $expected) {
        $rowCounts[$table] = [int]((Invoke-MySql "SELECT COUNT(*) FROM university_db.$table;" | Select-Object -First 1).Trim())
    }
    $allTablesEmpty = @($rowCounts.Values | Where-Object { $_ -ne 0 }).Count -eq 0
    $seedUsers = [int]((Invoke-MySql "SELECT COUNT(*) FROM university_db.Users WHERE username IN ('admin1','admin2','instructor1','instructor2','instructor3','student1','student2','student3','student4','student5');" | Select-Object -First 1).Trim())
    $seedInstructors = [int]((Invoke-MySql "SELECT COUNT(*) FROM university_db.Instructors i JOIN university_db.Users u ON u.user_id=i.user_id WHERE u.username IN ('instructor1','instructor2','instructor3');" | Select-Object -First 1).Trim())
    $seedStudents = [int]((Invoke-MySql "SELECT COUNT(*) FROM university_db.Students s JOIN university_db.Users u ON u.user_id=s.user_id WHERE u.username IN ('student1','student2','student3','student4','student5');" | Select-Object -First 1).Trim())
    $seedCourses = [int]((Invoke-MySql "SELECT COUNT(*) FROM university_db.Courses WHERE course_name IN ('Data Structures & Algorithms','Database Systems','Linear Algebra','Classical Mechanics');" | Select-Object -First 1).Trim())
    $seedEnrollments = [int]((Invoke-MySql "SELECT COUNT(*) FROM university_db.Enrollments e JOIN university_db.Students s ON s.student_id=e.student_id JOIN university_db.Users u ON u.user_id=s.user_id JOIN university_db.Courses c ON c.course_id=e.course_id WHERE (u.username='student1' AND c.course_name='Data Structures & Algorithms') OR (u.username='student2' AND c.course_name='Data Structures & Algorithms') OR (u.username='student1' AND c.course_name='Database Systems') OR (u.username='student3' AND c.course_name='Linear Algebra') OR (u.username='student4' AND c.course_name='Classical Mechanics') OR (u.username='student5' AND c.course_name='Database Systems') OR (u.username='student5' AND c.course_name='Linear Algebra');" | Select-Object -First 1).Trim())
    $seedGrades = [int]((Invoke-MySql "SELECT COUNT(*) FROM university_db.Grades g JOIN university_db.Enrollments e ON e.enrollment_id=g.enrollment_id JOIN university_db.Students s ON s.student_id=e.student_id JOIN university_db.Users u ON u.user_id=s.user_id JOIN university_db.Courses c ON c.course_id=e.course_id WHERE (u.username='student1' AND c.course_name='Data Structures & Algorithms') OR (u.username='student3' AND c.course_name='Linear Algebra');" | Select-Object -First 1).Trim())
    $seedComplete = $seedUsers -eq 10 -and $seedInstructors -eq 3 -and $seedStudents -eq 5 -and $seedCourses -eq 4 -and $seedEnrollments -eq 7 -and $seedGrades -eq 2

    if ($allTablesEmpty) {
        Write-Status 'DATABASE_SEED=empty tables; importing the unchanged seed.sql once'
        Import-SqlFile (Join-Path $projectRoot 'database\seed.sql')
    } elseif ($seedComplete) {
        Write-Status 'DATABASE_SEED=original sample rows already present; seed.sql import skipped'
    } else {
        throw "Database tables contain data but the complete original seed signature is absent; seed import skipped to avoid duplicates. Counts: $($rowCounts | ConvertTo-Json -Compress)"
    }

    $verified = [ordered]@{}
    foreach ($table in $expected) {
        $verified[$table] = [int]((Invoke-MySql "SELECT COUNT(*) FROM university_db.$table;" | Select-Object -First 1).Trim())
    }
    if ($verified.Users -lt 10 -or $verified.Instructors -lt 3 -or $verified.Students -lt 5 -or $verified.Courses -lt 4 -or $verified.Enrollments -lt 7 -or $verified.Grades -lt 2) {
        throw "Post-import row-count verification failed: $($verified | ConvertTo-Json -Compress)"
    }
    $placeholderHashes = [int]((Invoke-MySql "SELECT COUNT(*) FROM university_db.Users WHERE password_hash LIKE '%examplehashplaceholder%';" | Select-Object -First 1).Trim())
    Write-Status "DATABASE_READ_VERIFIED=$($verified | ConvertTo-Json -Compress)"
    Write-Status "SEED_PLACEHOLDER_PASSWORD_HASH_COUNT=$placeholderHashes"

    $clientTarget = Join-Path $projectRoot 'client\target\classes'
    $sharedTarget = Join-Path $projectRoot 'shared\target\classes'
    $serverTarget = Join-Path $projectRoot 'server\target\classes'
    foreach ($path in @($clientTarget,$sharedTarget,$serverTarget)) { if (-not (Test-Path $path)) { throw "Build output is missing: $path. Run mvn clean verify first." } }
    $m2 = Join-Path $env:USERPROFILE '.m2\repository'
    if (Test-TcpPort '127.0.0.1' 5050) { throw 'Port 5050 is already in use. Close the previous Campus backend or inspect the listener before starting; refusing to connect the GUI to an unknown or preview server.' }

    $env:UNIVERSITY_DB_URL = 'jdbc:mysql://127.0.0.1:3306/university_db?useSSL=false&serverTimezone=UTC'
    $env:UNIVERSITY_DB_USER = 'root'
    $env:UNIVERSITY_DB_PASSWORD = $password
    $env:UNIVERSITY_PORT = '5050'
    $env:MAVEN_OPTS = '-Dmaven.repo.local=' + $m2
    $backendTitle = 'Campus Management Backend'
    $backendArgs = @('/k', "title $backendTitle`& mvn -o -f server\pom.xml org.codehaus.mojo:exec-maven-plugin:3.3.0:java")
    $backend = Start-Process -FilePath $env:ComSpec -ArgumentList $backendArgs -WorkingDirectory $projectRoot -WindowStyle Normal -PassThru
    Write-ProcessMarker 'backend' $backend $backendTitle
    $ready = $false
    $deadline = (Get-Date).AddSeconds(20)
    while ((Get-Date) -lt $deadline) {
        $backend.Refresh()
        if ($backend.HasExited) { break }
        if (Test-TcpPort '127.0.0.1' 5050) { $ready = $true; break }
        Start-Sleep -Milliseconds 300
    }
    $backend.Refresh()
    if (-not $ready) {
        Write-Status 'BACKEND_NOT_READY; inspect the visible Campus backend CMD window for its complete output.'
        throw 'Real Java backend did not become ready on port 5050.'
    }

    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
    Remove-Item Env:UNIVERSITY_DB_PASSWORD -ErrorAction SilentlyContinue
    $password = $null
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer)
    $passwordPointer = [IntPtr]::Zero
    Write-Status "REAL_BACKEND_READY_CONSOLE_PID=$($backend.Id); PORT=5050; MYSQL=$version"
    if ($placeholderHashes -gt 0) { Write-Status 'LOGIN_NOTE=seed contains placeholder password hashes; those seeded accounts cannot authenticate.' }

    $env:UNIVERSITY_HOST = '127.0.0.1'
    $env:UNIVERSITY_PORT = '5050'
    $clientTitle = 'Campus Management Client'
    Write-Status 'REAL_JAVAFX_CLIENT_LAUNCHING; target=127.0.0.1:5050'
    $clientArgs = @('/k', "title $clientTitle`& mvn -o -f client\pom.xml javafx:run")
    $client = Start-Process -FilePath $env:ComSpec -ArgumentList $clientArgs -WorkingDirectory $projectRoot -WindowStyle Normal -PassThru
    Write-ProcessMarker 'client' $client $clientTitle
    $windowReady = $false
    $guiDeadline = (Get-Date).AddSeconds(35)
    while ((Get-Date) -lt $guiDeadline) {
        $client.Refresh()
        if ($client.HasExited) { break }
        $window = Get-Process -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowTitle -eq 'Campus - Smart University' -and $_.MainWindowHandle -ne 0 } | Select-Object -First 1
        if ($window) { $windowReady = $true; break }
        Start-Sleep -Milliseconds 500
    }
    if ($windowReady) { Write-Status "JAVAFX_WINDOW_OPEN=YES; WINDOW_PID=$($window.Id)" }
    else { Write-Status 'JAVAFX_WINDOW_OPEN=NOT_VERIFIED; inspect the visible Campus client CMD window for startup errors.'; throw 'JavaFX window did not appear within 35 seconds.' }
} finally {
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
    if ($passwordPointer -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer) }
    $password = $null
    $securePassword = $null
}
