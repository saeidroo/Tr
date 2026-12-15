@echo off
setlocal
chcp 65001 >nul 2>&1
cd /d "%~dp0"
title Trading Signal AI Pro V25.0 - Server

where node >nul 2>&1
if errorlevel 1 (
  set "PATH=%ProgramFiles%\nodejs;%LocalAppData%\Programs\nodejs;%PATH%"
)

where node >nul 2>&1
if errorlevel 1 (
  echo [ERROR] Node.js not found. Please run install.bat first.
  pause
  exit /b 1
)

if not exist "server.js" (
  echo [ERROR] server.js not found. Extract the full ZIP into a dedicated folder.
  pause
  exit /b 1
)

echo ====================================================================
echo   Starting Trading Signal AI Pro V25.0 - Tri-Brain 35%% / 35%% / 30%%
echo   URL: http://127.0.0.1:3000
echo   Keep this window open while using the dashboard.
echo ====================================================================
echo.

:: Open browser automatically after 2 seconds
start "" /b cmd /c "timeout /t 2 /nobreak >nul && start http://127.0.0.1:3000"

node server.js
if errorlevel 1 (
  echo.
  echo [!] Server exited with an error. Check if port 3000 is already in use.
  pause
)

endlocal