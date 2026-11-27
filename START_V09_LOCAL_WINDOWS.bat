@echo off
cd /d "%~dp0"
echo MelaReady v0.9.1 local rehearsal - fictional data only
py -3 -m pip install "qrcode[pil]>=7.4,<9"
if errorlevel 1 goto fail
py -3 server\run_v09_demo.py
if errorlevel 1 goto fail
exit /b 0
:fail
echo Check Python 3 and port 8765; try the README commands.
pause
