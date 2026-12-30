@echo off
setlocal
rem Installs the Loopivy APK in this folder on a TV that is already paired with this PC.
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

rem ADB finds a paired TV by itself, but needs a few seconds after it starts.
adb start-server
echo Looking for the TV...
set "TRIES=0"

:find
rem The same TV can be listed twice, and its name can hold spaces: a tab ends the name, and the first one will do.
set "TV="
for /f "skip=1 tokens=1,2 delims=	" %%A in ('adb devices') do if not defined TV if "%%B"=="device" call :take "%%A"
if defined TV goto :install
set /a TRIES+=1
if %TRIES% geq 15 goto :notfound
ping -n 3 127.0.0.1 >nul
goto :find

:take
rem A phone can be connected to this PC too. A TV cannot make calls.
adb -s "%~1" shell pm list features | findstr /c:"android.hardware.telephony" >nul || set "TV=%~1"
exit /b 0

:install
echo Installing %APK%...
rem Both kinds of test build come with a part for YouTube links, which a plain install would remove.
set "PART="
echo %APK%| findstr /i "debug" >nul && set "PART=youtube-part.apk"
echo %APK%| findstr /i "rehearsal" >nul && set "PART=youtube-part-rehearsal.apk"
if defined PART if not exist "%PART%" set "PART="
if not defined PART goto :alone
adb -s "%TV%" install-multiple -r "%APK%" "%PART%"
if not errorlevel 1 goto :installed
rem Android takes both or none, and refuses a part from another version.
echo That did not work together with %PART%. Trying without it. YouTube links do not work then.

:alone
adb -s "%TV%" install -r "%APK%"
if errorlevel 1 goto :failed

:installed
echo.
echo Installed %APK%. Now open "What to try.txt".
pause
exit /b 0

:notfound
echo.
echo ADB cannot see the TV. This is what it lists:
adb devices
echo - Turn the TV on, and turn on Wireless debugging in its Developer options.
echo - "unauthorized" in the list: choose Allow on the TV.
echo - A VPN on this PC can hide the TV.
echo - Not paired yet: choose "Pair device with pairing code" on the TV, then run "adb pair IP:PORT" in this folder.
echo - No Wireless debugging on the TV: run "adb connect IP:5555" in this folder.
echo Then run this file again.

:failed
echo.
echo Nothing was installed.
pause
exit /b 1
