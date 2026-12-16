@echo off
setlocal
cd /d "%~dp0"
echo This updates only password_hash for existing Users, selected by role.
echo Enter the MySQL root password and the three role passwords at hidden prompts.
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0reset-role-passwords.ps1"
set "RESET_EXIT_CODE=%ERRORLEVEL%"
if not "%RESET_EXIT_CODE%"=="0" echo Password reset failed with exit code %RESET_EXIT_CODE%. Read the error above.
pause
exit /b %RESET_EXIT_CODE%
