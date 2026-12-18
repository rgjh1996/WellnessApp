@echo off                                                                           & rem Author: ryan. Run from Explorer.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0Start-PhoneWifi.ps1"  & rem Use Windows PowerShell and this project folder.
if errorlevel 1 pause                                                               & rem Keep any setup error visible.
