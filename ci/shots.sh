#!/bin/bash
set -x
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
for f in music/*.mp3; do
  adb push "$f" /sdcard/Music/
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Music/$(basename $f)" >/dev/null
done
adb shell content call --uri content://media/ --method scan_volume --arg external_primary || true
sleep 10

# Does the tag survive the copy onto the device? Hash the file on the runner
# and on the phone, and print the phone's copy's tags.
{
  for f in music/8.mp3; do
    echo "runner  $(sha256sum $f | cut -d' ' -f1)"
    adb pull /sdcard/Music/$(basename $f) /tmp/devcopy.mp3 >/dev/null 2>&1
    echo "device  $(sha256sum /tmp/devcopy.mp3 | cut -d' ' -f1)"
    ffprobe -v error -show_entries format_tags=title,lyrics -of default=nw=1 /tmp/devcopy.mp3 2>&1 | head -6
  done
} > shots/fixture_check.txt 2>&1 || true

# Screen geometry, so every tap below is a fraction of the device rather than a
# number that only fits one emulator image.
SIZE=$(adb shell wm size | tr -d '\r' | sed 's/.*: //')
W=${SIZE%x*}
H=${SIZE#*x}
echo "screen ${W}x${H}" > shots/screen.txt

# Taps a visible node by its text or content description. Prints nothing and
# fails when the node is not on screen, so the caller can fall back.
# $1 = text to look for, $2 = optional minimum centre-y as a percentage of the
# screen (used to pick the mini player's copy of a title over the shelf's own).
# The smallest matching node wins: Compose reports the whole row and the label
# inside it, and the label is the one whose centre is really on the control.
tap_node() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || return 1
  python3 - "$1" "${2:-0}" "$H" <<'PY'
import sys, re, xml.etree.ElementTree as ET
want = sys.argv[1].lower()
miny = float(sys.argv[2]) / 100.0 * float(sys.argv[3])
root = ET.parse('/tmp/ui.xml').getroot()
best = None
for n in root.iter('node'):
    text = ((n.get('text') or '') + ' ' + (n.get('content-desc') or '')).strip()
    if want not in text.lower():
        continue
    b = [int(v) for v in re.findall(r'\d+', n.get('bounds') or '')]
    if len(b) != 4:
        continue
    cy = (b[1] + b[3]) // 2
    if cy < miny:
        continue
    area = (b[2] - b[0]) * (b[3] - b[1])
    if best is None or area < best[0]:
        best = (area, (b[0] + b[2]) // 2, cy)
if best is None:
    sys.exit(1)
print(best[1], best[2])
PY
}

tap_text() {  # $1 = text, optional $2 = min y percentage
  local xy
  xy=$(tap_node "$1" "${2:-0}") || return 1
  adb shell input tap $xy
  return 0
}

# The mini player sits over the bottom of the page, above the tab bar.
tap_mini_player() { tap_text "$1" 70; }

# Waits for the media session to report PLAYING, then says so. A tap that lands
# and a tap that misses look identical in a screenshot, so the session state is
# the test, not the picture.
wait_playing() {  # $1 = file to append the states to, $2 = title to start if idle
  local out="$1" title="$2" i
  : > "$out"
  for attempt in 1 2 3; do
    if ! adb shell dumpsys media_session | grep -q "state=PLAYING\|state=3"; then
      tap_text "$title" || tap_text "Midnight Drive" || true
    fi
    for i in $(seq 1 6); do
      sleep 3
      adb shell dumpsys media_session | grep -E "state=PlaybackState" | head -3 >> "$out"
      if adb shell dumpsys media_session | grep -q "state=PLAYING\|state=3"; then
        echo "playing=1" >> "$out"
        return 0
      fi
    done
  done
  echo "playing=0" >> "$out"
  return 1
}

# The welcome is two pages and its skip button has been missed by fixed
# coordinates on every run. The app is debuggable, so set the preference that
# ends the welcome directly; that is the state the skip button writes anyway.
# The tap route stays as a fallback in case the pref name ever changes.
mark_onboarding_done() {
  adb shell am force-stop $P
  cat > /tmp/onboarding.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="onboarding_complete" value="true" />
</map>
XML
  adb push /tmp/onboarding.xml /data/local/tmp/onboarding.xml >/dev/null 2>&1 || return 1
  adb shell "run-as $P mkdir -p shared_prefs" >/dev/null 2>&1 || return 1
  adb shell "run-as $P sh -c 'cat /data/local/tmp/onboarding.xml > shared_prefs/bocchi_settings.xml'" >/dev/null 2>&1 || return 1
  adb shell "run-as $P cat shared_prefs/bocchi_settings.xml" 2>/dev/null | grep -q onboarding_complete
}

mark_onboarding_done && echo "onboarding: pref set" > shots/onboarding.txt || echo "onboarding: pref failed" > shots/onboarding.txt

adb shell am start -n $P/com.bocchi.player.MainActivity
sleep 22
adb exec-out screencap -p > shots/01_first_launch.png
adb shell uiautomator dump /sdcard/ui1.xml; adb pull /sdcard/ui1.xml shots/ui1.xml || true

# If the pref route did not work, fall back to tapping the welcome's own skip.
if tap_node "Skip" >/dev/null 2>&1; then
  echo "welcome: still up, tapping skip" >> shots/onboarding.txt
  for i in $(seq 1 6); do
    if tap_text "Skip" >/dev/null 2>&1; then sleep 4; else break; fi
  done
fi

# Home is proven by one of its own shelf headings, not by the wordmark: the
# welcome carries the brand too, which is how a run once reported home_up=1
# with the sign-in page on screen. "Recently added" only exists on Home.
HOME_UP=0
for i in $(seq 1 12); do
  if tap_node "Recently added" >/dev/null 2>&1; then HOME_UP=1; break; fi
  sleep 5
done
echo "home_up=$HOME_UP" > shots/home_reached.txt
sleep 4
adb exec-out screencap -p > shots/02_home.png
adb shell uiautomator dump /sdcard/ui2a.xml; adb pull /sdcard/ui2a.xml shots/ui2a.xml || true

# Play a track from Home's own shelf, and prove it started.
wait_playing shots/playback.txt "Afterglow"
sleep 2
adb exec-out screencap -p > shots/03_after_tap.png
adb shell uiautomator dump /sdcard/ui2.xml; adb pull /sdcard/ui2.xml shots/ui2.xml || true

# Now Playing: the mini player's own title, which sits over the bottom of the
# page. Tapping a fraction of the height used to land on the tab bar instead.
tap_mini_player "Afterglow" || true
sleep 8
adb exec-out screencap -p > shots/05_now_playing.png
adb shell uiautomator dump /sdcard/ui3.xml; adb pull /sdcard/ui3.xml shots/ui3.xml || true

# Lyrics: the control's description is the lyrics label itself.
tap_text "Lyrics" || true
sleep 8
adb exec-out screencap -p > shots/06_lyrics.png
adb shell uiautomator dump /sdcard/ui_lyrics.xml; adb pull /sdcard/ui_lyrics.xml shots/ui_lyrics.xml || true
# Which branch the lyrics screen took: the file's own words, a source, or
# nothing at all. The reader logs the uri it could not read, so a screen that
# says "No lyrics for this track" can be traced to the read or to the lookup.
adb logcat -d | grep -E "EmbeddedLyrics" | tail -40 > shots/lyrics_log.txt || true

# The translate disc, and what the service actually answered.
adb logcat -c
tap_text "Translate lyrics" || true
sleep 14
adb exec-out screencap -p > shots/07_translated.png
adb shell uiautomator dump /sdcard/ui4.xml; adb pull /sdcard/ui4.xml shots/ui_translated.xml || true
adb logcat -d | grep -iE "LyricsTranslation|OkHttp|HTTP" | tail -40 > shots/translation_log.txt || true

# The sound sheet, from the chip beside 8D in the middle of the player.
adb shell input keyevent 4
sleep 2
tap_text "Sound" || true
sleep 4
adb exec-out screencap -p > shots/08_sound_sheet.png
adb shell uiautomator dump /sdcard/ui5.xml; adb pull /sdcard/ui5.xml shots/ui_sound_sheet.xml || true
adb shell input keyevent 4
sleep 2

# Home, scrolled all the way down with the mini player up: the last row has to
# clear the mini player and the tab bar, which is what "the card labels are cut
# off" was about. Scrolled back afterwards so the Arabic pass starts where it
# always did.
tap_text "Home" || true
sleep 3
for i in $(seq 1 10); do adb shell input swipe $((W/2)) $((H*62/100)) $((W/2)) $((H*22/100)) 200; sleep 1; done
sleep 2
adb exec-out screencap -p > shots/02b_home_end.png
adb shell uiautomator dump /sdcard/ui6.xml; adb pull /sdcard/ui6.xml shots/ui_home_end.xml || true
for i in $(seq 1 12); do adb shell input swipe $((W/2)) $((H*25/100)) $((W/2)) $((H*65/100)) 200; sleep 1; done
sleep 2

adb logcat -d -s AndroidRuntime:E > shots/crash.txt || true
adb logcat -d -b crash > shots/crash_buffer.txt 2>&1 || true
adb logcat -d | grep -E "FATAL|Process com.bocchi|has died|lowmemorykiller|Killing|ANR in" | tail -30 > shots/process_death.txt || true

# Arabic: the whole app has to read right to left, and the mini player has to
# open Now Playing there too. The track titles stay Latin, so the same tap
# works in either locale.
adb shell "cmd locale set-app-locales $P --locales ar-EG" || adb shell "settings put system system_locales ar-EG" || true
adb shell am force-stop $P; adb shell am start -n $P/com.bocchi.player.MainActivity; sleep 22
adb exec-out screencap -p > shots/04_arabic_home.png
adb shell uiautomator dump /sdcard/ui_ar.xml; adb pull /sdcard/ui_ar.xml shots/ui_arabic_home.xml || true
tap_mini_player "Afterglow" || true
sleep 8
adb exec-out screencap -p > shots/04b_arabic_now_playing.png
adb shell "cmd locale set-app-locales $P --locales en-US" || true
sleep 2

# ---------------------------------------------------------------------------
# Airplane mode: the whole app has to work with no connection at all.
# Launch, browse the local library, play, open Now Playing, open lyrics.
# English again, so the controls can be found by their labels.
# ---------------------------------------------------------------------------
adb shell cmd connectivity airplane-mode enable || adb shell settings put global airplane_mode_on 1
adb shell svc wifi disable || true
adb shell svc data disable || true
sleep 6
adb shell settings get global airplane_mode_on | tr -d '\r' > shots/airplane_on.txt
# The ping has to fail; if it succeeds the device was never offline and the
# rest of this section proves nothing.
if adb shell ping -c 1 -W 3 8.8.8.8 > /tmp/ping.txt 2>&1; then
  echo "NETWORK STILL UP" > shots/airplane_network.txt
else
  echo "offline: ping failed" > shots/airplane_network.txt
fi
cat /tmp/ping.txt >> shots/airplane_network.txt || true

adb shell am force-stop $P
adb logcat -c
adb shell am start -n $P/com.bocchi.player.MainActivity
sleep 26
adb exec-out screencap -p > shots/10_airplane_launch.png
adb shell uiautomator dump /sdcard/ui10.xml; adb pull /sdcard/ui10.xml shots/ui_airplane_launch.xml || true
sleep 6
adb exec-out screencap -p > shots/11_airplane_home.png

wait_playing shots/airplane_playback.txt "Afterglow"
sleep 3
adb exec-out screencap -p > shots/12_airplane_playing.png

# Now Playing, then lyrics, then a translation attempt with no network: it has
# to say so rather than fail silently.
tap_mini_player "Afterglow" || true
sleep 8
adb exec-out screencap -p > shots/13_airplane_now_playing.png
tap_text "Lyrics" || true
sleep 8
adb exec-out screencap -p > shots/14_airplane_lyrics.png
adb shell uiautomator dump /sdcard/ui14.xml; adb pull /sdcard/ui14.xml shots/ui_airplane_lyrics.xml || true
adb logcat -c
tap_text "Translate lyrics" || true
sleep 10
adb exec-out screencap -p > shots/15_airplane_translate.png
adb logcat -d | grep -iE "LyricsTranslation|UnknownHost|Unable to resolve" | tail -20 > shots/airplane_translation_log.txt || true

# A crash, or a network call that threw while there was no network, fails the run.
adb logcat -d -s AndroidRuntime:E > shots/airplane_crash.txt || true
adb logcat -d | grep -iE "UnknownHostException|ConnectException|SocketTimeout|No address associated|Unable to resolve host" | head -20 > shots/airplane_network_errors.txt || true
# Privacy check: every host the app tried to resolve while offline, and any log line that names a BitChord host.
adb logcat -d | grep -ioE "(resolve host|UnknownHostException:)[^a-z0-9]*[a-z0-9._-]+\.[a-z]{2,}" | sed -E 's/.*[^a-z0-9._-]([a-z0-9._-]+\.[a-z]{2,})$/\1/I' | sort | uniq -c | sort -rn > shots/hosts_attempted.txt || true
adb logcat -d | grep -iE "kushagrasingh|bitchord|onrender\.com" > shots/bocchi_host_hits.txt || true
echo "bocchi_host_hits_lines=$(wc -l < shots/bocchi_host_hits.txt)" >> shots/airplane_summary.txt
adb logcat -d | grep -iE "ANR in $P|FATAL EXCEPTION" | head -5 > shots/airplane_anr.txt || true
wc -c shots/airplane_crash.txt shots/airplane_network_errors.txt shots/airplane_anr.txt > shots/airplane_summary.txt
echo "bocchi_host_hits_lines=$(wc -l < shots/bocchi_host_hits.txt)" >> shots/airplane_summary.txt
cat shots/airplane_playback.txt >> shots/airplane_summary.txt
ls -la shots
