@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-release.ps1"
set "RESULT=%ERRORLEVEL%"
echo.
if not "%RESULT%"=="0" (
    echo Release build failed with exit code %RESULT%.
) else (
    echo Release APK is signed and verified.
)
pause
exit /b %RESULT%
