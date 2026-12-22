@echo off
cd /d "%~dp0"
call "%~dp0gradlew.bat" run --console=plain
exit
