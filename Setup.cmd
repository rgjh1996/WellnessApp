@echo off
setlocal
title WellnessCA - First run
if not exist "%~dp0setup\Setup.ps1" (
  echo Please extract ALL files from WellnessCA.zip first. Then double-click Setup.cmd.
  pause
  exit /b 1
)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0setup\Setup.ps1" -Interactive %*
set "code=%errorlevel%"
if "%~1"=="" pause
exit /b %code%
