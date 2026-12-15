@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul 2>&1
cd /d "%~dp0"
title Trading Signal AI Pro V25.0 - Windows Installer

echo ====================================================================
echo   Trading Signal AI Pro V25.0 - Tri-Brain 35%% / 35%% / 30%%
echo   Zero-Dependency Node.js Setup for Windows 10 / 11
echo ====================================================================
echo.

:: 1. Check Node.js
where node >nul 2>&1
if errorlevel 1 (
  echo [!] Node.js not found. Attempting automatic installation via winget...
  where winget >nul 2>&1
  if not errorlevel 1 (
    winget install -e --id OpenJS.NodeJS.LTS --accept-package-agreements --accept-source-agreements
    echo.
    echo [i] Refreshing PATH and checking Node.js again...
    set "PATH=%ProgramFiles%\nodejs;%LocalAppData%\Programs\nodejs;%PATH%"
  )
)

where node >nul 2>&1
if errorlevel 1 (
  echo [ERROR] Node.js v18 or newer is required.
  echo Install Node.js LTS from https://nodejs.org/
  start "" "https://nodejs.org/"
  pause
  exit /b 1
)

for /f "tokens=*" %%v in ('node -v') do set "NODE_VER=%%v"
echo [OK] Node.js detected: !NODE_VER!
echo.

:: 2. Create .env from .env.example if needed
if not exist ".env" (
  if exist ".env.example" (
    copy /Y ".env.example" ".env" >nul
    echo [OK] Created .env from .env.example - default PORT=3000, live execution disabled.
  )
) else (
  echo [OK] Existing .env preserved.
)
echo.

:: 3. Verify pretrained models
if exist "models\historical\top200_2015_present.model.json" (
  echo [OK] Top-200 Historical Brain model 2015-Present verified.
) else (
  echo [WARN] Top-200 Historical model file missing. You can train it from the UI.
)

if exist "models\radar\radar_weights_v4.model.json" (
  echo [OK] Top-100 Early-Move Radar weights verified.
) else (
  echo [WARN] Radar weights file missing. You can train it from the UI.
)
echo.

:: 4. Verify server syntax
node --check server.js >nul 2>&1
if errorlevel 1 (
  echo [ERROR] server.js syntax check failed. Make sure the full ZIP was extracted.
  pause
  exit /b 1
)
echo [OK] Server integrity check passed - no npm packages required.
echo.

:: 5. Native EXE creation is optional; use run.bat to start the application
echo [i] Skipping optional EXE build. The application starts with run.bat.
echo.

:: 6. Create Desktop shortcut
powershell -NoProfile -Command ^
  "$ws = New-Object -ComObject WScript.Shell; " ^
  "$desk = [Environment]::GetFolderPath('Desktop'); " ^
  "$lnk = $ws.CreateShortcut((Join-Path $desk 'Trading Signal AI Pro V25.lnk')); " ^
  "$target = if (Test-Path '%~dp0TradingSignalAIPro.exe') { '%~dp0TradingSignalAIPro.exe' } else { '%~dp0run.bat' }; " ^
  "$lnk.TargetPath = $target; " ^
  "$lnk.WorkingDirectory = '%~dp0'; " ^
  "$lnk.Description = 'Trading Signal AI Pro V25.0 Tri-Brain'; " ^
  "$lnk.Save()" >nul 2>&1

if not errorlevel 1 (
  echo [OK] Desktop shortcut created: "Trading Signal AI Pro V25"
)

echo.
echo ====================================================================
echo   Installation completed.
echo   Start the application with run.bat.
echo   Address: http://127.0.0.1:3000
echo ====================================================================
echo.

set /p RUNNOW="Launch the application now? (Y/N): "
if /i "!RUNNOW!"=="Y" call run.bat

echo.
echo Installer finished.
pause
endlocal