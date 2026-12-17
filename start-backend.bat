@echo off
setlocal
cd /d "%~dp0"

set "JAVA_EXE="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
if not defined JAVA_EXE for /f "delims=" %%J in ('where java.exe 2^>nul') do if not defined JAVA_EXE set "JAVA_EXE=%%~fJ"
if not defined JAVA_EXE (
  echo Java was not found. Set JAVA_HOME or add java.exe to PATH.
  exit /b 1
)
"%JAVA_EXE%" -version
if errorlevel 1 (
  echo Java could not be started from "%JAVA_EXE%".
  exit /b 1
)
for %%I in ("%JAVA_EXE%") do set "JAVA_BIN=%%~dpI"
for %%I in ("%JAVA_BIN%..") do set "JAVA_HOME=%%~fI"
set "PATH=%JAVA_HOME%\bin;%PATH%"

where mvn.cmd >nul 2>&1
if errorlevel 1 (
  echo Maven was not found on PATH. Install Maven or add mvn.cmd to PATH.
  exit /b 1
)

echo Building the backend and shared module. JavaFX will not be started.
call mvn -pl server -am install
if errorlevel 1 exit /b %ERRORLEVEL%

echo Starting the TCP backend. Keep this window open while using the application.
call mvn -f server\pom.xml org.codehaus.mojo:exec-maven-plugin:3.3.0:java
exit /b %ERRORLEVEL%
