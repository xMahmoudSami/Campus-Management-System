@echo off
setlocal
cd /d "%~dp0"
echo Starting the real Campus Management System.
echo MySQL password input is entered below and will not be echoed.
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-real-application.ps1"
set "STARTUP_EXIT_CODE=%ERRORLEVEL%"
if not "%STARTUP_EXIT_CODE%"=="0" echo Startup failed with exit code %STARTUP_EXIT_CODE%. Read the PowerShell error above.
echo Keep this window open while using the application.
pause
exit /b %STARTUP_EXIT_CODE%
