@echo off
rem Paperloom: start/stop the example business app on Windows. See scripts\dev.ps1.
setlocal
set "PS=powershell.exe"
where pwsh.exe >nul 2>nul && set "PS=pwsh.exe"
"%PS%" -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\dev.ps1" start %*
if errorlevel 1 pause
exit /b %errorlevel%
