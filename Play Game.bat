@echo off
rem One-click start: builds the jar when it is missing, then serves the game
rem at http://127.0.0.1:8080/ and opens the browser.
rem Uses %MVN%, Maven on PATH, or a private Maven in %LOCALAPPDATA%\DragonHoard-maven.
setlocal
cd /d "%~dp0"
set "JAR=target\dragons-hoard.jar"
set "MAVEN_HOME=%LOCALAPPDATA%\DragonHoard-maven\apache-maven-3.9.16"

if exist "%JAR%" goto serve

echo Building the game. This can take a minute...
if defined MVN goto build_env
where mvn.cmd >nul 2>&1
if not errorlevel 1 goto build_path
if exist "%MAVEN_HOME%\bin\mvn.cmd" goto build_local

echo The first run downloads Maven once. This needs the internet.
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $d=Join-Path $env:LOCALAPPDATA 'DragonHoard-maven'; New-Item -ItemType Directory -Force -Path $d | Out-Null; $zip=Join-Path $env:TEMP 'maven-3.9.16.zip'; Invoke-WebRequest -Uri 'https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.16/apache-maven-3.9.16-bin.zip' -OutFile $zip; Expand-Archive -Path $zip -DestinationPath $d -Force; Remove-Item $zip"
if errorlevel 1 (
  echo Could not download Maven.
  pause
  exit /b 1
)

:build_local
call "%MAVEN_HOME%\bin\mvn.cmd" -q -B package
goto built

:build_path
call mvn -q -B package
goto built

:build_env
call "%MVN%" -q -B package

:built
if errorlevel 1 (
  echo.
  echo The build failed. Check that Java 21 or newer is installed.
  pause
  exit /b 1
)

:serve
rem Give the server a few seconds, then open the game in the default browser.
start "" /min powershell -NoProfile -WindowStyle Hidden -Command "Start-Sleep -Seconds 4; Start-Process 'http://127.0.0.1:8080/'"

set "JAVA=java"
if defined JAVA_HOME set "JAVA=%JAVA_HOME%\bin\java.exe"

echo Dragon's Hoard: http://127.0.0.1:8080/
echo Close this window or press Ctrl+C to stop the server.
"%JAVA%" -jar "%JAR%" serve --port 8080 --host 127.0.0.1
echo The server stopped.
pause
