@echo off
set P=%~dp0..\target\release\try-pen.exe
if not exist "%P%" (echo The test is not built yet. Tell Claude. & pause & exit /b 1)
start "" "%P%" "%~dp0."
