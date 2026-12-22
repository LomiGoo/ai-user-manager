@echo off
setlocal
call "%~dp0gradlew.bat" -p "%~dp0." run --console=plain
exit /b %ERRORLEVEL%
