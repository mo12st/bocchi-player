#!/bin/bash
# Launch the app N times and record, per cycle, when (if ever) the process
# disappears and why: exit reason from the system, native crash lines, low
# memory kills, and how much memory the phone had left.
mkdir -p shots
P=com.bocchi.player
adb wait-for-device
adb shell settings put global hide_error_dialogs 1 || true
adb shell input keyevent 82 || true
APK=$(ls app/build/outputs/apk/prod/debug/*x86_64*.apk | head -1)
adb install -r "$APK"
adb shell pm grant $P android.permission.READ_MEDIA_AUDIO || true
adb shell pm grant $P android.permission.POST_NOTIFICATIONS || true
adb shell mkdir -p /sdcard/Music
for f in music/*.mp3; do adb push "$f" /sdcard/Music/ >/dev/null; done
adb shell content call --uri content://media/ --method scan_volume --arg external_primary || true
sleep 10
cat > /tmp/onboarding.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="onboarding_complete" value="true" />
</map>
XML
{
  echo "=== device ==="
  adb shell getprop ro.product.model
  adb shell getprop ro.build.version.release
  adb shell cat /proc/meminfo | head -5
  adb shell nproc
} > shots/stress_device.txt 2>&1
: > shots/stress_timeline.txt
for cycle in 1 2 3 4 5 6; do
  adb shell am force-stop $P
  adb push /tmp/onboarding.xml /data/local/tmp/onboarding.xml >/dev/null 2>&1
  adb shell "run-as $P mkdir -p shared_prefs" >/dev/null 2>&1
  adb shell "run-as $P sh -c 'cat /data/local/tmp/onboarding.xml > shared_prefs/bitchord_settings.xml'" >/dev/null 2>&1
  adb logcat -c
  adb shell am start -n $P/com.music.bitchord.MainActivity >/dev/null
  echo "--- cycle $cycle ---" >> shots/stress_timeline.txt
  died=0
  for t in $(seq 1 18); do
    sleep 5
    pid=$(adb shell pidof $P | tr -d '\r')
    free=$(adb shell cat /proc/meminfo | awk '/MemAvailable/{print $2}' | tr -d '\r')
    echo "cycle=$cycle t=$((t*5))s pid=${pid:-NONE} memAvailableKB=$free" >> shots/stress_timeline.txt
    if [ -z "$pid" ]; then died=1; break; fi
  done
  echo "cycle=$cycle died=$died" >> shots/stress_timeline.txt
  adb logcat -d | grep -E "FATAL|Process $P|has died|lowmemorykiller|lmkd|Killing|killed|ANR in|Fatal signal|DEBUG|tombstone|am_proc_died|am_kill|SIGKILL|crash" | tail -40 > shots/stress_cycle${cycle}_log.txt
  adb shell dumpsys activity exit-info $P > shots/stress_cycle${cycle}_exit.txt 2>&1
  adb exec-out screencap -p > shots/stress_cycle${cycle}.png
done
adb shell ls -la /data/tombstones 2>&1 | head -20 > shots/stress_tombstones.txt
adb logcat -d -b crash > shots/stress_crash_buffer.txt 2>&1
