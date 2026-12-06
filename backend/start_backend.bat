@echo off
setlocal
cd /d "%~dp0"

if not exist ".venv\Scripts\python.exe" (
    echo [AutoCare AI] Virtual environment .venv was not found.
    echo Run: python -m venv .venv ^&^& .venv\Scripts\pip install -r requirements.txt
    pause
    exit /b 1
)

set "ADB_EXE=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if exist "%ADB_EXE%" (
    "%ADB_EXE%" reverse tcp:8000 tcp:8000 >nul 2>&1
    if %errorlevel%==0 (
        echo [AutoCare AI] ADB tunnel tcp:8000 -^> tcp:8000 is active.
    ) else (
        echo [AutoCare AI] No Android device connected, skipping adb reverse.
    )
)

echo [AutoCare AI] Starting FastAPI backend...
echo Swagger UI: http://127.0.0.1:8000/docs
echo Press Ctrl+C or close this window to stop.
echo.

".venv\Scripts\python.exe" -m uvicorn app.main:app --host 0.0.0.0 --port 8000
if %errorlevel% neq 0 (
    echo.
    echo [AutoCare AI] Server stopped with an error.
    pause
)
