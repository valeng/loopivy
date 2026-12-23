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

set "TV="
set /p "TV=IP address of the TV, for example 192.168.1.50: "
if not defined TV goto :failed

adb connect %TV%:5555
echo.
echo If the TV asks to allow debugging, choose Allow, then
pause
adb -s %TV%:5555 install -r "%APK%"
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
