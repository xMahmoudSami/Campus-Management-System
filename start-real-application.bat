@echo off
setlocal
cd /d "%~dp0"
set "JAVA_EXE="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
if not defined JAVA_EXE for /f "delims=" %%J in ('where java.exe 2^>nul') do if not defined JAVA_EXE set "JAVA_EXE=%%~fJ"
if not defined JAVA_EXE (
  echo Java was not found. Set JAVA_HOME or add java.exe to PATH.
  pause
  exit /b 1
)
"%JAVA_EXE%" -version >nul 2>&1
if errorlevel 1 (
  echo Java could not be started from "%JAVA_EXE%".
  pause
  exit /b 1
)
for %%I in ("%JAVA_EXE%") do set "JAVA_BIN=%%~dpI"
for %%I in ("%JAVA_BIN%..") do set "JAVA_HOME=%%~fI"
set "PATH=%JAVA_HOME%\bin;%PATH%"
echo Starting the real Campus Management System.
echo MySQL password input is entered below and will not be echoed.
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-real-application.ps1"
set "STARTUP_EXIT_CODE=%ERRORLEVEL%"
if not "%STARTUP_EXIT_CODE%"=="0" echo Startup failed with exit code %STARTUP_EXIT_CODE%. Read the PowerShell error above.
echo Keep this window open while using the application.
pause
exit /b %STARTUP_EXIT_CODE%
