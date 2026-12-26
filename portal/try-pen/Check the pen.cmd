@echo off
set P=%~dp0..\target\release\pen-proof.exe
if not exist "%P%" (echo The test is not built yet. Tell Claude. & pause & exit /b 1)
echo A white window covers the screen for about a minute. Hands off. Esc stops it.
"%P%"
pause
