@echo off
setlocal
cd /d "%~dp0"

where npm >nul 2>nul
if errorlevel 1 (
    echo [ERROR] Node.js not found. Install Node.js 18+ first.
    pause
    exit /b 1
)

if not exist "node_modules" (
    echo [INFO] Installing frontend dependencies, please wait...
    call npm install --registry=https://registry.npmmirror.com --no-audit --no-fund
    if errorlevel 1 (
        echo [ERROR] npm install failed.
        pause
        exit /b 1
    )
)

echo ==================================================
echo  Frontend: http://localhost:5173
echo  API proxy: /api -^> http://localhost:8080 (see vite.config.js)
echo  Demo account hint on the login page shows in dev build only.
echo  If you change the dev port, add the origin to app.cors.allowed-origins.
echo ==================================================
call npm run dev
echo.
echo [INFO] Frontend stopped.
pause
