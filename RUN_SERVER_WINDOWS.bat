@echo off
cd /d "%~dp0"
echo.
echo MelaReady v0.4 - Shared Events Server
 echo Open from another device: http://YOUR-PC-IP:8080
 echo For emulator: http://10.0.2.2:8080
 echo.
python server\server.py --host 0.0.0.0 --port 8080
if errorlevel 1 (
 echo.
 echo Check that Python 3 is installed and port 8080 is free.
 pause
)
