@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0stop.ps1"
if not "%ERRORLEVEL%"=="0" echo Stop script returned exit code %ERRORLEVEL%.
pause
