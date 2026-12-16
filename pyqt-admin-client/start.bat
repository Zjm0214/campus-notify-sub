@echo off
setlocal
cd /d "%~dp0"

set "PY="
python --version >nul 2>nul
if not errorlevel 1 set "PY=python"
if not defined PY (
    py -3 --version >nul 2>nul
    if not errorlevel 1 set "PY=py -3"
)
if not defined PY (
    echo [ERROR] Python not found. Install Python 3.10+ and add it to PATH.
    pause
    exit /b 1
)

echo [INFO] Python:
%PY% --version

%PY% -c "import PyQt5, requests" >nul 2>nul
if errorlevel 1 (
    echo [INFO] Installing dependencies, please wait...
    %PY% -m pip install -r requirements.txt -i https://pypi.tuna.tsinghua.edu.cn/simple
    if errorlevel 1 (
        echo [ERROR] Dependency installation failed.
        pause
        exit /b 1
    )
)

echo [INFO] Starting PyQt client...
%PY% main.py
echo.
echo [INFO] Client exited.
pause
