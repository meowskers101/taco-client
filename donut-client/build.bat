@echo off
setlocal
rem Build Taco Client. Requires JDK 21 on PATH or JAVA_HOME.
cd /d "%~dp0"

echo Building Taco Client...
call "%~dp0gradlew.bat" build
if errorlevel 1 (
    echo.
    echo Build failed. See the messages above.
    exit /b 1
)

echo.
echo Build complete: build\libs\taco-client-3.0.jar
exit /b 0
