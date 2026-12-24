@echo off
setlocal
rem Installs the Loopivy APK in this folder on a TV over the network with ADB.
cd /d "%~dp0"

set "APK="
for %%F in (loopivy-*.apk) do set "APK=%%F"
if not defined APK (
  echo No loopivy-*.apk file in this folder.
  goto :failed
)

where adb >nul 2>nul
if errorlevel 1 (
  echo ADB is not installed, or Windows cannot find it.
  echo Get it from https://developer.android.com/tools/releases/platform-tools
  echo Unzip it, and put this file and the APK in the same folder as adb.exe.
  goto :failed
)

rem Started here, not by "adb connect", so that it does not keep the log file open.
adb start-server
set "LOG=%TEMP%\loopivy-adb-connect.txt"

:ask
echo.
set "TV="
set /p "TV=IP address of the TV, for example 192.168.1.50 (Enter to quit): "
if not defined TV goto :failed
set "PORT="
set /p "PORT=Port shown under Wireless debugging (Enter for 5555): "
if not defined PORT set "PORT=5555"

adb connect %TV%:%PORT% >"%LOG%" 2>&1
type "%LOG%"
findstr /c:"cannot " /c:"failed to connect" /c:"failed to resolve" /c:"bad port" "%LOG%" >nul
if not errorlevel 1 (
  echo.
  echo Could not connect. On the TV, open Developer options, then Wireless debugging:
  echo   - Check the IP address and port on that screen. The port changes, for example after a restart.
  echo   - If they are right, choose "Pair device with pairing code", then run "adb pair IP:PORT"
  echo     in this folder with the address on the pairing screen.
  goto :ask
)
echo.
echo If the TV asks to allow debugging, choose Allow, then
pause
adb -s %TV%:%PORT% install -r "%APK%"
if errorlevel 1 goto :failed

echo.
echo Installed %APK%. Now open "What to try.txt".
pause
exit /b 0

:failed
echo.
echo Nothing was installed.
pause
exit /b 1
