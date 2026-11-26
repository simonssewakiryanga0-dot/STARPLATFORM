@echo off
setlocal
set "JAVA_HOME=C:\Users\user\.jdks\ms-21.0.12.1"
set "PATH=%JAVA_HOME%\bin;%PATH%"
cd /d "%~dp0"

set "MVN_CMD=mvn"
where mvn >nul 2>nul
if errorlevel 1 (
    set "MVN_CMD=C:\Program Files\JetBrains\IntelliJ IDEA Community Edition 2025.2.6.2\plugins\maven\lib\maven3\bin\mvn.cmd"
)

echo Starting STAR PLATFORM Desktop Application...
call "%MVN_CMD%" javafx:run
endlocal
