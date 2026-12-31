@echo off
setlocal EnableDelayedExpansion
rem Runs the steps in "test\steps-*.txt" on a TV that is already paired with this PC, and saves what the TV shows next
rem to them. It knows only the steps below, for Loopivy and Overflight. Close it to stop.       
cd /d "%~dp0"
set "BOX=%~dp0..\test"
if not exist "%BOX%" mkdir "%BOX%"

adb start-server
call :find
echo Connected to %TV%. Waiting for tests. Close this window to stop.
echo %TV%> "%BOX%\ready.txt"

:watch
for %%F in ("%BOX%\steps-*.txt") do if not exist "%BOX%\%%~nF\done.txt" call :run "%%~nF"
ping -n 3 127.0.0.1 >nul
goto :watch

:run
set "OUT=%BOX%\%~1"
rem The debug app, unless the steps ask for the real one.
set "APP=io.github.valeng.loopivy.debug"
if not exist "%OUT%" mkdir "%OUT%"
echo %~1
rem It can have been off since the last test, and then come back under another name.
call :find
for /f "usebackq tokens=1,2" %%A in ("%BOX%\%~1.txt") do (
  set "STEP=%%A"
  set "ARG=%%B"
  call :check
)
echo done> "%OUT%\done.txt"
exit /b 0

:find
echo Looking for the TV...
set "TRIES=0"
:again
rem A tab ends the name, which can hold spaces.
set "TV="
set "OTHER="
for /f "skip=1 tokens=1,2 delims=	" %%A in ('adb devices') do if not defined TV if "%%B"=="device" call :take "%%A"
if defined TV exit /b 0
ping -n 4 127.0.0.1 >nul
rem After a long time, adb can miss a TV that comes back.
set /a TRIES+=1
if defined OTHER if %TRIES% geq 5 (
  rem Starting adb again would cut off whatever else is connected, so only connect to what it sees on the network.
  for /f "tokens=3 delims=	" %%A in ('adb mdns services ^| findstr _adb-tls-connect') do adb connect %%A
  set "TRIES=0"
)
if not defined OTHER if %TRIES% geq 5 (
  adb devices
  adb mdns services
  adb kill-server
  adb start-server
  set "TRIES=0"
)
goto :again

:take
rem A phone can be connected to this PC too, and nothing here may ever reach it.
adb -s "%~1" shell getprop ro.build.characteristics | findstr /i "tv" >nul && set "TV=%~1" || set "OTHER=1"
exit /b 0

:check
rem Letters, digits, _ and - only, so nothing in the file can become another command.
set "BAD="
for /f "delims=ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-" %%X in ("!STEP!!ARG!") do set "BAD=1"
if defined BAD (
  echo Refused a step.>> "%OUT%\steps.log"
  exit /b 1
)
echo %STEP% %ARG%
call :step >> "%OUT%\steps.log" 2>&1
exit /b 0

:step
echo [%TIME%] %STEP% %ARG%
if "%STEP%"=="install" for %%F in (loopivy-*debug.apk) do adb -s "%TV%" install -r "%%F"
rem With the part for YouTube links, which a plain install removes.
if "%STEP%"=="install-part" for %%F in (loopivy-*debug.apk) do adb -s "%TV%" install-multiple -r "%%F" youtube-part.apk
rem The app that a rehearsal of release.yml signed, with its part.
if "%STEP%"=="install-rehearsal" for %%F in (loopivy-*rehearsal.apk) do adb -s "%TV%" install-multiple -r "%%F" youtube-part-rehearsal.apk
if "%STEP%"=="app" if "%ARG%"=="real" set "APP=io.github.valeng.loopivy"
if "%STEP%"=="open" adb -s "%TV%" shell am start -n %APP%/io.github.valeng.loopivy.MainActivity
if "%STEP%"=="stop" adb -s "%TV%" shell am force-stop %APP%
if "%STEP%"=="key" adb -s "%TV%" shell input keyevent KEYCODE_%ARG%
if "%STEP%"=="wait" ping -n %ARG% 127.0.0.1 >nul
if "%STEP%"=="front" adb -s "%TV%" shell "dumpsys window | grep mCurrentFocus; dumpsys power | grep mWakefulness=; dumpsys media_session | grep state=PlaybackState"
if "%STEP%"=="log" adb -s "%TV%" logcat -d -v time -s Loopivy:V AndroidRuntime:E > "%OUT%\%ARG%.txt"
if "%STEP%"=="text" (
  adb -s "%TV%" shell uiautomator dump /data/local/tmp/loopivy.xml
  adb -s "%TV%" pull /data/local/tmp/loopivy.xml "%OUT%\%ARG%.xml"
)
if "%STEP%"=="picture" (
  adb -s "%TV%" shell screencap -p /data/local/tmp/loopivy.png
  adb -s "%TV%" pull /data/local/tmp/loopivy.png "%OUT%\%ARG%.png"
)
rem What the TV says about HDR: the screen, the layers on it now, and the last videos.
if "%STEP%"=="hdr" adb -s "%TV%" shell "dumpsys display; dumpsys SurfaceFlinger; dumpsys media.metrics; logcat -d -v time | grep -iE 'color-|dataspace|hdr|dolby' | tail -n 200" > "%OUT%\%ARG%.txt"
rem Overflight is another wallpaper plugin with HDR videos: "overflight store" is where to install it.
if "%STEP%"=="overflight" if "%ARG%"=="store" adb -s "%TV%" shell am start -a android.intent.action.VIEW -d "market://details?id=tv.projectivy.plugin.wallpaperprovider.overflight"
if "%STEP%"=="overflight" if "%ARG%"=="settings" adb -s "%TV%" shell am start -n tv.projectivy.plugin.wallpaperprovider.overflight/.SettingsActivity
rem Types the address of hdr.m3u over what is in the text field that is open.
if "%STEP%"=="overflight" if "%ARG%"=="source" adb -s "%TV%" shell "input keycombination 113 29; input keyevent 67; input text https://raw.githubusercontent.com/valeng/loopivy/main/scripts/tv/hdr.m3u"
rem What is plugged in, the drives that the TV sees, and how many videos Android has found on each. No names of files.
if "%STEP%"=="drives" adb -s "%TV%" shell "dumpsys usb; ls /sys/bus/usb/devices; grep . /sys/bus/usb/devices/*/product; cat /proc/filesystems; sm list-volumes all; dumpsys mount | grep -E 'DiskInfo|VolumeInfo|mountFlags|fsType|path='; ls -l /storage; content query --uri content://media/external/video/media --projection volume_name | awk '{print $3}' | sort | uniq -c" > "%OUT%\%ARG%.txt" 2>&1
rem A test drive inside the TV, for when there is no real one: "disk on" and "disk off". See disk.sh.
if "%STEP%"=="disk" (
  adb -s "%TV%" push disk.sh /data/local/tmp/disk.sh
  if "%ARG%"=="on" adb -s "%TV%" push test-drive /data/local/tmp/
  adb -s "%TV%" shell sh /data/local/tmp/disk.sh %ARG%
)
rem The band and the speeds of the TV's Wi-Fi. No name or address of the network.
if "%STEP%"=="wifi" adb -s "%TV%" shell "cmd wifi status | grep -oE 'Wi-Fi standard: [^,]+|RSSI: [-0-9]+|[A-Za-z ]*ink speed: [0-9]+Mbps|Frequency: [0-9]+MHz'" > "%OUT%\%ARG%.txt"
rem Why Android ended Loopivy, the newest end first, and how much memory the TV has.
if "%STEP%"=="ends" adb -s "%TV%" shell "dumpsys activity exit-info %APP%; cat /proc/meminfo" > "%OUT%\%ARG%.txt"
rem The look for a new version of Loopivy, which Android otherwise starts once a day.
if "%STEP%"=="look" adb -s "%TV%" shell cmd jobscheduler run -f %APP% 1
rem Only what Loopivy itself shows as a notification, whether it may, and when Android plans its look.
if "%STEP%"=="notices" adb -s "%TV%" shell "dumpsys notification --noredact | awk '/NotificationRecord[(]/{p=/pkg=%APP% /} /^ *$/{p=0} p'; dumpsys package %APP% | grep POST_NOTIFICATIONS; dumpsys jobscheduler %APP% | grep -E 'JOB #|PERIODIC|Minimum latency|Run time|Ready' | head -n 20" > "%OUT%\%ARG%.txt"
if "%STEP%"=="panel" adb -s "%TV%" shell cmd statusbar expand-notifications
exit /b 0
