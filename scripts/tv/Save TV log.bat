@echo off
setlocal
rem Saves what the TV writes in its log while you try something, for a bug report. It holds lines from other apps too.
cd /d "%~dp0"
set "LOG=%~dp0..\tv-log.txt"

where adb >nul 2>nul
if errorlevel 1 (
  echo ADB is not here. Put this file in the same folder as adb.exe.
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
if defined TV goto :log
set /a TRIES+=1
if %TRIES% geq 15 goto :notfound
ping -n 3 127.0.0.1 >nul
goto :find

:take
rem A phone can be connected to this PC too. A TV cannot make calls.
adb -s "%~1" shell pm list features | findstr /c:"android.hardware.telephony" >nul || set "TV=%~1"
exit /b 0

:log
adb -s "%TV%" logcat -G 16M
adb -s "%TV%" logcat -c
echo.
echo Now try on the TV what went wrong. Come back here when you have seen it, and
pause
echo Saving...
adb -s "%TV%" shell getprop ro.product.model > "%LOG%"
adb -s "%TV%" shell getprop ro.build.fingerprint >> "%LOG%"
adb -s "%TV%" shell cat /proc/meminfo >> "%LOG%"
adb -s "%TV%" shell dumpsys media.player >> "%LOG%"
adb -s "%TV%" shell "cat /vendor/etc/media_codecs*.xml" >> "%LOG%"
adb -s "%TV%" logcat -d -v threadtime >> "%LOG%"
echo.
echo Saved as tv-log.txt in the folder above this one.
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
echo Nothing was saved.
pause
exit /b 1
