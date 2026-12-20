@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Launch.ps1" %*
if errorlevel 1 (
  echo Launch failed. Check the error above.
  pause
  exit /b 1
)
