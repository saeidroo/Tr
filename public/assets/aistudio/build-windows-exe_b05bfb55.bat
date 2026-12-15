@echo off
setlocal
chcp 65001 >nul 2>&1
cd /d "%~dp0"

set "CSC=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
if not exist "%CSC%" set "CSC=%WINDIR%\Microsoft.NET\Framework\v4.0.30319\csc.exe"
if not exist "%CSC%" (
  echo [WARN] Built-in .NET C# compiler (csc.exe) not found. You can still launch via run.bat.
  if not "%1"=="--quiet" pause
  exit /b 1
)

set "CS_SRC=%TEMP%\tsap_launcher_%RANDOM%.cs"
> "%CS_SRC%" (
  echo using System;
  echo using System.Diagnostics;
  echo using System.IO;
  echo using System.Threading;
  echo class Program {
  echo   static void Main() {
  echo     string dir = AppDomain.CurrentDomain.BaseDirectory;
  echo     Environment.CurrentDirectory = dir;
  echo     Console.Title = "Trading Signal AI Pro V25.0";
  echo     Console.WriteLine("Starting Trading Signal AI Pro V25.0 on http://127.0.0.1:3000 ...");
  echo     var psi = new ProcessStartInfo("node", "server.js");
  echo     psi.WorkingDirectory = dir;
  echo     psi.UseShellExecute = false;
  echo     var proc = Process.Start(psi);
  echo     Thread.Sleep(1800);
  echo     try { Process.Start(new ProcessStartInfo("http://127.0.0.1:3000") { UseShellExecute = true }); } catch {}
  echo     proc.WaitForExit();
  echo   }
  echo }
)

"%CSC%" /nologo /optimize /out:"TradingSignalAIPro.exe" "%CS_SRC%" >nul 2>&1
del /q "%CS_SRC%" >nul 2>&1

if exist "TradingSignalAIPro.exe" (
  echo [OK] Compiled native Windows executable: TradingSignalAIPro.exe
) else (
  echo [WARN] Could not compile TradingSignalAIPro.exe; use run.bat instead.
)
if not "%1"=="--quiet" pause
endlocal
