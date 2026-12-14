@echo off
REM Double-click to start MarketBoard on your local network.
cd /d "%~dp0"
python server.py %*
pause
