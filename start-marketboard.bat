@echo off
REM Double-click to start MarketBoard on your local network.
title MarketBoard
cd /d "%~dp0"
python server.py %*
pause
