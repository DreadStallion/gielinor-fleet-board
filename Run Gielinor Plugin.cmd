@echo off
cd /d "%~dp0"
call "%~dp0gradlew.bat" run
if errorlevel 1 pause
