@echo off
setlocal
cd /d "%~dp0"
call "%~dp0start-real-application.bat"
exit /b %ERRORLEVEL%
