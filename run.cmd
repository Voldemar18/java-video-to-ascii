@echo off
rem Builds the application and converts one video.
rem
rem Usage:  run.cmd <input.mp4> [output.mp4] [extra options...]
rem
rem Maven is taken from PATH, MAVEN_HOME, or the copy bundled with IntelliJ IDEA.
rem A JDK is taken from JAVA_HOME, the IDEA runtime, or %USERPROFILE%\.jdks.
rem JAVA_HOME is set for this process only; no system variable is changed.

setlocal enabledelayedexpansion
cd /d "%~dp0"

if "%~1"=="" (
    echo Usage: run.cmd ^<input.mp4^> [output.mp4] [options]
    echo Example: run.cmd input\video.mp4 output\video_ascii.mp4 --width 120
    exit /b 2
)

rem --- 1. find a JDK 17+ (the Oracle JRE 8 often present in PATH is not enough) ---
set "JAVA_EXE="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
if not defined JAVA_EXE (
    for /d %%D in ("%USERPROFILE%\.jdks\*") do (
        if not defined JAVA_EXE if exist "%%~fD\bin\java.exe" set "JAVA_EXE=%%~fD\bin\java.exe"
    )
)
if not defined JAVA_EXE (
    for %%R in ("%ProgramFiles%" "D:\Program Files" "C:\Program Files") do (
        for /d %%D in ("%%~R\JetBrains\IntelliJ IDEA*") do (
            if not defined JAVA_EXE if exist "%%~fD\jbr\bin\java.exe" set "JAVA_EXE=%%~fD\jbr\bin\java.exe"
        )
    )
)
if not defined JAVA_EXE (
    echo ERROR: no JDK found. Set JAVA_HOME to a JDK 17 or newer.
    exit /b 1
)
for %%I in ("!JAVA_EXE!") do set "JAVA_HOME=%%~dpI.."

rem --- 2. find Maven ---
set "MVN="
where mvn >nul 2>nul && set "MVN=mvn"
if not defined MVN if defined MAVEN_HOME if exist "%MAVEN_HOME%\bin\mvn.cmd" set "MVN=%MAVEN_HOME%\bin\mvn.cmd"
if not defined MVN call :findMaven "%ProgramFiles%" "D:\Program Files" "C:\Program Files" "%LOCALAPPDATA%\Programs"
if not defined MVN (
    echo ERROR: Maven not found.
    echo Open the project in IntelliJ IDEA and build it there, or set MAVEN_HOME.
    exit /b 1
)

set "OUT=%~2"
if "%OUT%"=="" set "OUT=output\ascii_%~n1.mp4"

if not exist "target\java-video-to-ascii.jar" (
    echo Building with: !MVN!
    call "!MVN!" -B -q package || exit /b 1
)

echo Running: "!JAVA_EXE!" -jar target\java-video-to-ascii.jar "%~1" "!OUT!"
"!JAVA_EXE!" -jar target\java-video-to-ascii.jar "%~1" "!OUT!" %3 %4 %5 %6 %7 %8 %9
exit /b %ERRORLEVEL%

:findMaven
for %%R in (%*) do (
    for /d %%D in ("%%~R\JetBrains\IntelliJ IDEA*") do (
        if not defined MVN if exist "%%~fD\plugins\maven\lib\maven3\bin\mvn.cmd" set "MVN=%%~fD\plugins\maven\lib\maven3\bin\mvn.cmd"
    )
)
exit /b 0
