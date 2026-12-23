@echo off
chcp 65001 >nul
cd /d "%~dp0"
if not exist ".venv\Scripts\python.exe" (
    echo [Error] .venv\Scripts\python.exe not found.
    pause
    exit /b 1
)
echo Starting Ledger Server... (Close this window to stop)
echo.
set PYTHONIOENCODING=utf-8
".venv\Scripts\python.exe" run.py
echo.
echo Server stopped.
pause
