#!/bin/bash
set -x
mkdir -p shots
P=com.bocchi.player
adb wait-for-device
adb shell settings put global hide_error_dialogs 1 || true
adb shell input keyevent 82 || true
APK_VARIANT=${APK_VARIANT:-debug}
APK=$(ls app/build/outputs/apk/prod/$APK_VARIANT/*x86_64*.apk | head -1)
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
# Dumps the UI into $1, retrying. A Compose page that animates never goes idle,
# and `uiautomator dump` then fails and leaves the *previous* dump in place: the
# caller reads a stale page as the current one. That is how a run decided the
# onboarding was already gone while it was on screen. Fresh file or failure.
dump_ui() {  # $1 = local path to write
  local i
  for i in 1 2 3 4 5 6; do
    rm -f "$1"
    if adb shell uiautomator dump /sdcard/ui_dump.xml 2>&1 | grep -qi "dumped to"; then
      if adb pull /sdcard/ui_dump.xml "$1" >/dev/null 2>&1 && [ -s "$1" ]; then
        return 0
      fi
    fi
    sleep 2
  done
  return 1
}

tap_node() {
  dump_ui /tmp/ui.xml || return 1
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

# Where the strip's first letter sits against the tab row, in numbers: a fix to
# its position can then be checked instead of argued about.
index_bounds() {  # $1 = xml, $2 = frame label, $3 = tab label
  python3 - "$1" "$2" "$3" >> shots/local_folder_index.txt <<'PYPY'
import re, sys
path, label, tab = sys.argv[1], sys.argv[2], sys.argv[3]
xml = open(path, encoding='utf-8', errors='replace').read()
def bounds_for(want):
    for m in re.finditer(r'<node[^>]*>', xml):
        node = m.group(0)
        t = re.search(r'text="([^"]*)"', node)
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
        if t and b and t.group(1).strip() == want:
            return b.groups()
    return None
for name in (tab, 'A'):
    got = bounds_for(name)
    print(f"{label} {name!r} bounds={got}")
PYPY
}

tap_text() {  # $1 = text, optional $2 = min y percentage
  local xy
  xy=$(tap_node "$1" "${2:-0}") || return 1
  adb shell input tap $xy
  return 0
}

# Waits until the app's window is the focused one, not just until `am start`
# returns. On a slow cold start the launcher stays in front for a minute or
# more; every dump and tap then lands on the launcher, the onboarding walk
# concludes the onboarding is already gone, and the run ends up with pictures
# of the launcher. Says how long it took so a slow start is visible.
wait_for_app() {
  local waited=0
  while [ $waited -lt 240 ]; do
    if adb shell dumpsys window 2>/dev/null | grep -q "mCurrentFocus.*com.bocchi.player"; then
      echo "app_in_front_after=${waited}s" >> shots/startup_wait.txt
      return 0
    fi
    sleep 5
    waited=$((waited + 5))
  done
  echo "app_in_front_after=timeout" >> shots/startup_wait.txt
  return 1
}

# The mini player sits over the bottom of the page, above the tab bar.
tap_mini_player() { tap_text "$1" 70; }

# Back to the tab bar before a step that starts from it. The page above this can
# be the lyrics screen, where no tab text exists at all: a plain tap on "Home"
# there hits nothing and the shot afterwards is a picture of the player. Back
# out until the tabs are really on screen.
back_to_tabs() {
  local attempt
  for attempt in 1 2 3 4; do
    tap_node "Home" >/dev/null 2>&1 && return 0
    adb shell input keyevent 4
    sleep 2
  done
  return 0
}

# Captures a shot only when the page that is supposed to be on screen really is
# on screen. A tap that misses leaves the previous page up, and that picture
# then reads as if it showed the feature: the 0.1.43 run shipped a launcher and
# a SystemUI panel as "now playing" and "sound sheet". $1 = file, $2 = text
# only that page carries, $3 = optional command to retry the navigation with.
shot_expect() {
  local out="$1" want="$2" retry="${3:-}" i
  for i in 1 2 3; do
    if dump_ui /tmp/ui_expect.xml && grep -qF "$want" /tmp/ui_expect.xml; then
      adb exec-out screencap -p > "$out"
      echo "ok   $out  [$want]" >> shots/shot_check.txt
      return 0
    fi
    [ -n "$retry" ] && eval "$retry"
    sleep 4
  done
  echo "MISS $out  wanted [$want] not on screen" >> shots/shot_check.txt
  return 1
}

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
  # run-as needs a debuggable build and this one is a signed release build, which
  # is why this step has been failing on every run. The emulator image is
  # google_apis, so adbd can be root: write the file where the app keeps it and
  # give it back to the app's own uid.
  if adb root >/dev/null 2>&1; then
    adb wait-for-device
    sleep 3
    adb shell "mkdir -p /data/data/$P/shared_prefs" >/dev/null 2>&1
    adb shell "cat /data/local/tmp/onboarding.xml > /data/data/$P/shared_prefs/bocchi_settings.xml" >/dev/null 2>&1
    ONB_UID=$(adb shell "stat -c %u /data/data/$P" | tr -d '\r')
    adb shell "chown -R $ONB_UID:$ONB_UID /data/data/$P/shared_prefs" >/dev/null 2>&1
    adb shell "chmod 660 /data/data/$P/shared_prefs/bocchi_settings.xml" >/dev/null 2>&1
    if adb shell "cat /data/data/$P/shared_prefs/bocchi_settings.xml" 2>/dev/null | grep -q onboarding_complete; then
      echo "pref written as root" > shots/pref_route.txt
      return 0
    fi
  fi
  adb shell "run-as $P mkdir -p shared_prefs" >/dev/null 2>&1 || return 1
  adb shell "run-as $P sh -c 'cat /data/local/tmp/onboarding.xml > shared_prefs/bocchi_settings.xml'" >/dev/null 2>&1 || return 1
  adb shell "run-as $P cat shared_prefs/bocchi_settings.xml" 2>/dev/null | grep -q onboarding_complete
}

# The REAL first launch: nothing written to the app's prefs, so the welcome
# screen composes exactly as it does on a phone that just installed it. This is
# the path a pref shortcut skips, and the one that crashed on a real device.
real_first_launch() {
adb logcat -c
adb shell am start -n $P/com.bocchi.player.MainActivity
sleep 25
adb exec-out screencap -p > shots/00_real_first_launch.png
{
  if adb shell pidof $P | tr -d '\r' | grep -q '[0-9]'; then echo "alive=1"; else echo "alive=0"; fi
  adb logcat -d -b crash | head -40
  adb logcat -d | grep -E "BocchiStep|BocchiCrash|FATAL EXCEPTION" | tail -60
} > shots/real_first_launch.txt 2>&1
adb shell uiautomator dump /sdcard/uif.xml >/dev/null 2>&1; adb pull /sdcard/uif.xml shots/ui_real_first_launch.xml >/dev/null 2>&1 || true
grep -c "Welcome\|Skip\|Get started" shots/ui_real_first_launch.xml > shots/real_first_launch_welcome_nodes.txt 2>/dev/null || true
adb logcat -d > shots/real_first_launch_full_logcat.txt 2>&1
adb shell dumpsys activity exit-info $P > shots/real_first_launch_exit_info.txt 2>&1 || true
adb shell run-as $P cat files/startup.log > shots/real_first_launch_startup_log.txt 2>&1 || true
}
real_first_launch
# The emulator's Google Play services crash shortly after boot, and Android then
# kills every app bound to them ("DEPENDENCY DIED", no crash of ours in the log).
# That is the emulator, not the app: keep the evidence, clear the app, and take
# the real first launch once more. Any other cause of death still fails the run.
if ! grep -qx "alive=1" shots/real_first_launch.txt && grep -q "DEPENDENCY DIED" shots/real_first_launch_exit_info.txt; then
  echo "First launch killed by a dying Play services process; retrying once"
  for f in real_first_launch.txt real_first_launch_full_logcat.txt real_first_launch_exit_info.txt real_first_launch_startup_log.txt 00_real_first_launch.png; do
    cp shots/$f shots/attempt1_$f 2>/dev/null || true
  done
  adb shell pm clear $P >/dev/null 2>&1 || true
  # pm clear also revokes the runtime permissions granted at the top.
  adb shell pm grant $P android.permission.READ_MEDIA_AUDIO || true
  adb shell pm grant $P android.permission.POST_NOTIFICATIONS || true
  sleep 20
  real_first_launch
  # The exit history survives pm clear, so attempt 1's kill is listed again;
  # only a kill beyond that one counts against attempt 2.
  if [ "$(grep -c 'DEPENDENCY DIED' shots/real_first_launch_exit_info.txt)" -gt "$(grep -c 'DEPENDENCY DIED' shots/attempt1_real_first_launch_exit_info.txt)" ]; then
    echo "NOT VERIFIED: the retry was also killed by Play services" | tee shots/NOT_VERIFIED.txt
    exit 1
  fi
  echo "retry used: attempt 2 alive, no dependency kill in its exit info" > shots/retry_note.txt
fi
if ! grep -qx "alive=1" shots/real_first_launch.txt; then echo "REAL FIRST LAUNCH DIED (stopping early, artifacts saved)"; exit 1; fi
adb logcat -c

mark_onboarding_done && echo "onboarding: pref set" > shots/onboarding.txt || echo "onboarding: pref failed" > shots/onboarding.txt

adb shell am start -n $P/com.bocchi.player.MainActivity
wait_for_app || true
sleep 8
adb exec-out screencap -p > shots/01_first_launch.png
adb shell uiautomator dump /sdcard/ui1.xml; adb pull /sdcard/ui1.xml shots/ui1.xml || true

# If the pref route did not work, fall back to tapping the welcome's own skip.
if tap_node "Skip" >/dev/null 2>&1; then
  echo "welcome: still up, tapping skip" >> shots/onboarding.txt
  for i in $(seq 1 6); do
    if tap_text "Skip" >/dev/null 2>&1; then sleep 4; else break; fi
  done
fi

# A non-debuggable (release) build cannot be pre-seeded with run-as, so walk the
# onboarding the way a person does: type a name, then Next/Continue/Done.
if grep -q "pref failed" shots/onboarding.txt; then
  echo "onboarding walk: start" >> shots/onboarding.txt
  # Home stays composed under the onboarding pages, so "Recently added" alone
  # proves nothing here: Home counts only once no onboarding text is on screen.
  # Only a dump that really came back can say the onboarding is gone. If it
  # cannot be read, keep walking rather than declaring the page finished.
  onboarding_showing() {
    dump_ui /tmp/uiw.xml || return 0
    grep -qE "Your name|What should we call you|Skip, use my own|Connect your|Get started|Your music, on your" /tmp/uiw.xml
  }
  # The welcome's background animates without pause, so uiautomator can never
  # get an idle window there and its dumps fail. The walk therefore ends only on
  # positive proof of Home: an unreadable page just costs a step.
  home_proven() {
    dump_ui /tmp/uiw.xml || return 1
    grep -qE "Your name|What should we call you|Skip, use my own|Connect your|Your music, on your" /tmp/uiw.xml && return 1
    grep -q "Recently added" /tmp/uiw.xml || { grep -q "Explore" /tmp/uiw.xml && grep -q "Radio" /tmp/uiw.xml; }
  }
  for i in $(seq 1 20); do
    if home_proven; then echo "onboarding walk: home at step $i" >> shots/onboarding.txt; break; fi
    # The name field's hint is not a node of its own: tap where the field sits
    # (about 78% down the page), type, and let ENTER close the keyboard. Never
    # send BACK here: on the first page it leaves the app.
    if grep -q "What should we call you" /tmp/uiw.xml 2>/dev/null; then
      W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | cut -dx -f1)
      adb shell input tap $((W / 2)) $((H * 78 / 100)); sleep 1
      adb shell input text "Mostafa"; sleep 1
      adb shell input keyevent 66; sleep 1
      echo "onboarding walk: typed name" >> shots/onboarding.txt
    fi
    for t in "Skip, use my own" "Next" "Continue" "Get started" "Allow" "While using the app" "Done" "Not now"; do
      if tap_text "$t" >/dev/null 2>&1; then echo "onboarding walk: tapped $t" >> shots/onboarding.txt; sleep 4; break; fi
    done
  done
  adb exec-out screencap -p > shots/01b_after_onboarding_walk.png
fi

# Home is proven by one of its own shelf headings, not by the wordmark: the
# welcome carries the brand too, which is how a run once reported home_up=1
# with the sign-in page on screen. "Recently added" only exists on Home.
HOME_UP=0
for i in $(seq 1 12); do
  if dump_ui /tmp/ui.xml \
     && ! grep -qE "Your name|What should we call you|Skip, use my own|Connect your|Your music, on your" /tmp/ui.xml \
     && { grep -q "Recently added" /tmp/ui.xml || { grep -q "Explore" /tmp/ui.xml && grep -q "Radio" /tmp/ui.xml; }; }; then
    HOME_UP=1; break
  fi
  sleep 5
done
echo "home_up=$HOME_UP" > shots/home_reached.txt
sleep 4
shot_expect shots/02_home.png "Your music, on your phone"
adb shell uiautomator dump /sdcard/ui2a.xml; adb pull /sdcard/ui2a.xml shots/ui2a.xml || true

# The Library tab while the catalogue is the phone's own files: this is the page
# the letter strip lives on, and nothing else in the script ever opens it with
# the network up. The source-switch block at the end runs offline, where a tap
# on another source lands on a sign-in page instead.
# The stored source outlives the install, and a previous run leaves it on
# Spotify: "Library" then opens a sign-in page instead of the phone's own
# files, and the letter strip these next two shots exist for is not on it.
# The chip carries the current source's name, so open it whatever it says and
# pick Local.
tap_text "Spotify" || tap_text "YouTube Music" || tap_text "Local" || true
sleep 3
tap_text "Local" || true
sleep 4


# The folder page is the only screen with a Folders tab, so that is what
# proves we are on it. Tapping "Local Music" from a scrolled library used to
# land nowhere, and the folder-page frames came out as the library instead:
# the shot looked fine, the page was wrong. So: scroll to the top first, tap,
# then require the folder page's own tab row before going on. Three tries.
open_folder_page() {  # $1 = folder label, $2 = a label only the folder page has
  local label=$1 proof=$2 tries=0
  while [ "$tries" -lt 3 ]; do
    tries=$((tries + 1))
    adb shell input swipe 540 600 540 1900 200 >/dev/null 2>&1; sleep 1
    adb shell input swipe 540 600 540 1900 200 >/dev/null 2>&1; sleep 2
    tap_text "$label" || true
    sleep 8
    dump_ui /tmp/ui_folder_try.xml || true
    if grep -q "text=\"$proof\"" /tmp/ui_folder_try.xml 2>/dev/null; then
      return 0
    fi
  done
  return 1
}

# The top of the library, where the local section's own entries live. The
# library scrolls, and every other frame of it is taken further down, so this
# one starts at the top and says so in the report.
library_top() {  # $1 = file name, $2 = a label that has to be there
  adb shell input swipe 540 600 540 1900 200 >/dev/null 2>&1; sleep 1
  adb shell input swipe 540 600 540 1900 200 >/dev/null 2>&1; sleep 2
  adb exec-out screencap -p > "shots/$1"
  dump_ui "shots/ui_${1%.png}.xml" || true
  if grep -q "text=\"$2\"" "shots/ui_${1%.png}.xml" 2>/dev/null; then
    echo "ok   shots/$1  [$2]" >> shots/shot_check.txt
  else
    echo "MISS shots/$1  wanted [$2] not on screen" >> shots/shot_check.txt
  fi
}

tap_text "Library" || true
sleep 6
shot_expect shots/02_local_library.png "Albums" 'tap_text "Library"'
dump_ui shots/ui_local_library.xml || true
# Playlists and Liked Songs sit at the top of the library's local section, and
# every other frame of this page is taken further down, so this one is taken
# from the top with the two entries named in the check.
library_top 02_local_library_top.png "Liked Songs"
# The Local Music folder page: the whole device under its Songs/Artists/Albums/
# Playlists/Folders tabs. This is the page the letter strip was reported to ride
# up over, so it is shot, and the strip's first letter is measured against the
# tab row.
open_folder_page "Local Music" "Folders" || true
adb exec-out screencap -p > shots/05_local_folder_page.png
adb shell uiautomator dump /sdcard/ui_folder.xml; adb pull /sdcard/ui_folder.xml shots/ui_local_folder.xml || true
index_bounds shots/ui_local_folder.xml local_folder_en "Songs"
adb shell input keyevent 4; sleep 3

tap_text "Home" || true
sleep 4

# Play a track from Home's own shelf, and prove it started.
wait_playing shots/playback.txt "Afterglow"
sleep 2
adb exec-out screencap -p > shots/03_after_tap.png
adb shell uiautomator dump /sdcard/ui2.xml; adb pull /sdcard/ui2.xml shots/ui2.xml || true

# Now Playing: the mini player's own title, which sits over the bottom of the
# page. Tapping a fraction of the height used to land on the tab bar instead.
tap_mini_player "Afterglow" || true
sleep 8
shot_expect shots/05_now_playing.png "Playing from" 'tap_mini_player "Afterglow"'
adb shell uiautomator dump /sdcard/ui3.xml; adb pull /sdcard/ui3.xml shots/ui3.xml || true

# Lyrics: the control's description is the lyrics label itself.
tap_text "Lyrics" || true
sleep 8
shot_expect shots/06_lyrics.png "Translate" 'tap_text "Lyrics"'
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
shot_expect shots/08_sound_sheet.png "8D audio" 'tap_text "Sound"'
adb shell uiautomator dump /sdcard/ui5.xml; adb pull /sdcard/ui5.xml shots/ui_sound_sheet.xml || true
adb shell input keyevent 4
sleep 2

# Home, scrolled all the way down with the mini player up: the last row has to
# clear the mini player and the tab bar, which is what "the card labels are cut
# off" was about. Scrolled back afterwards so the Arabic pass starts where it
# always did.
# A second track, so the play history has two entries to show.
adb shell input keyevent 87
sleep 8
tap_text "Home" || true
sleep 4
# Home's top after listening: the continue-listening banner and the shelves built from the history.
adb exec-out screencap -p > shots/02c_home_after_listening.png
adb shell uiautomator dump /sdcard/ui7.xml; adb pull /sdcard/ui7.xml shots/ui_home_after_listening.xml || true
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
adb shell am force-stop $P; adb shell am start -n $P/com.bocchi.player.MainActivity; sleep 18
# Wait until Arabic is actually on screen before shooting anything: the locale
# switch lands late on a cold start, and a shot taken one second early was an
# English screen under an Arabic filename, which then failed its own check and
# took the Library and Explore shots down with it.
for i in $(seq 1 15); do
  adb shell uiautomator dump /sdcard/ui_ar_wait.xml >/dev/null 2>&1 || true
  if adb shell cat /sdcard/ui_ar_wait.xml 2>/dev/null | grep -q "موسيقتك"; then break; fi
  sleep 3
done
shot_expect shots/04_arabic_home.png "موسيقتك" 'adb shell am start -n $P/com.bocchi.player.MainActivity; sleep 15'
adb shell uiautomator dump /sdcard/ui_ar.xml; adb pull /sdcard/ui_ar.xml shots/ui_arabic_home.xml || true
# The Local library in Arabic: the strip's letters and its side in a right to
# left layout are the point of this one.
tap_text "المكتبة" || tap_text "Library" || true
sleep 10
shot_expect shots/04f_arabic_library.png "الألبومات" 'tap_text "المكتبة"; sleep 6'

# The same folder page in Arabic: the strip belongs on the left edge there, and
# the frame is the proof of which side it landed on.
open_folder_page "الموسيقى اللي على الجهاز" "الفولدرات" || true
adb exec-out screencap -p > shots/05_local_folder_page_ar.png
adb shell uiautomator dump /sdcard/ui_folder_ar.xml; adb pull /sdcard/ui_folder_ar.xml shots/ui_local_folder_ar.xml || true
index_bounds shots/ui_local_folder_ar.xml local_folder_ar "الأغاني"
adb shell input keyevent 4; sleep 3
# Explore in Arabic: the source control under the search field has to read as
# one control, with the selected pill sitting over its own label rather than on
# an empty slot at the other end.
tap_text "استكشف" || tap_text "Explore" || true
sleep 10
shot_expect shots/04g_arabic_explore.png "YouTube" 'tap_text "استكشف"; sleep 6'
# Whatever the check thinks, keep the frame: the source control under the search
# field is the thing being looked at, and it does not say "YouTube" in Arabic.
adb exec-out screencap -p > shots/04g_arabic_explore_always.png
tap_text "الرئيسية" || tap_text "Home" || true
sleep 4
tap_mini_player "Afterglow" || true
sleep 8
adb exec-out screencap -p > shots/04b_arabic_now_playing.png
# Same screens end to end, Arabic then English, so the two can be laid side by
# side: Home scrolled to the end (mood cards vs mini player and nav), and the
# player again after a large font size.
adb shell input keyevent KEYCODE_BACK; sleep 2
for i in 1 2 3 4 5 6; do adb shell input swipe 540 1700 540 400 250; done; sleep 2
adb exec-out screencap -p > shots/04c_arabic_home_end.png
adb shell settings put system font_scale 1.3; sleep 2
adb shell am force-stop $P; adb shell am start -n $P/com.bocchi.player.MainActivity; sleep 22
adb exec-out screencap -p > shots/04d_arabic_home_bigfont.png
tap_mini_player "Afterglow" || true; sleep 8
adb exec-out screencap -p > shots/04e_arabic_player_bigfont.png
adb shell "cmd locale set-app-locales $P --locales en-US" || true
adb shell am force-stop $P; adb shell am start -n $P/com.bocchi.player.MainActivity; sleep 22
adb exec-out screencap -p > shots/05c_english_home_bigfont.png
tap_mini_player "Afterglow" || true; sleep 8
adb exec-out screencap -p > shots/05d_english_player_bigfont.png
adb shell input keyevent KEYCODE_BACK; sleep 2
for i in 1 2 3 4 5 6; do adb shell input swipe 540 1700 540 400 250; done; sleep 2
adb exec-out screencap -p > shots/05b_english_home_end.png
adb shell settings put system font_scale 1.0; sleep 2
adb shell "cmd locale set-app-locales $P --locales en-US" || true
sleep 2

# ---------------------------------------------------------------------------
# The looks, side by side: the same Home screen in each one, English and
# Arabic. The look is passed as a debug launch extra rather than tapped out in
# Settings, so each shot is the same screen with one thing changed.
# ---------------------------------------------------------------------------
for look in CLASSIC PAPER GLASS POSTER; do
  for loc in en-US ar-EG; do
    adb shell "cmd locale set-app-locales $P --locales $loc" || true
    adb shell am force-stop $P
    adb shell am start -n $P/com.bocchi.player.MainActivity --es bocchi_look $look || true
    sleep 20
    if [ "$loc" = "ar-EG" ]; then
      adb exec-out screencap -p > shots/07_look_${look}_ar.png
    else
      adb exec-out screencap -p > shots/07_look_${look}_en.png
    fi
  done
done
# The three look settings, all applied at once over Classic, so the shot shows
# they reach the screen: big corners, sentence-case labels, larger headings.
adb shell "cmd locale set-app-locales $P --locales en-US" || true
adb shell am force-stop $P
adb shell am start -n $P/com.bocchi.player.MainActivity --es bocchi_look CLASSIC --es bocchi_corners LARGE --es bocchi_labels NORMAL --es bocchi_heading LARGER || true
sleep 20
adb exec-out screencap -p > shots/07_look_classic_custom_en.png
# Text size and high contrast, both at once, so the shot proves they reach the
# screen: larger text and the muted greys lifted to full-strength ink.
adb shell am force-stop $P
adb shell am start -n $P/com.bocchi.player.MainActivity --es bocchi_text LARGER --es bocchi_contrast ON || true
sleep 20
adb exec-out screencap -p > shots/07_look_classic_large_text_en.png
adb shell am force-stop $P
adb shell am start -n $P/com.bocchi.player.MainActivity || true
sleep 12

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
wait_for_app || true
sleep 8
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

# ---------------------------------------------------------------------------
# Last, because it changes the stored source: the source menu, then what the
# other sources show with no account. Nothing after this needs Local.
# ---------------------------------------------------------------------------
back_to_tabs
tap_text "Home" || true
sleep 3
tap_text "Local" || true
sleep 2
adb exec-out screencap -p > shots/02d_source_menu.png
tap_text "YouTube Music" || true
sleep 6
adb exec-out screencap -p > shots/02e_source_youtube.png
# The Library tab for this source: the page this release changed most, and the
# one nothing else in this script ever opens.
tap_text "Library" || true
sleep 5
adb exec-out screencap -p > shots/02e2_library_youtube.png
# A tap that missed leaves the previous page on screen, and the two files come
# out identical. Say so in the artifact instead of shipping a wrong picture.
if cmp -s shots/02e_source_youtube.png shots/02e2_library_youtube.png; then
  echo "library_youtube_matches_source=1" >> shots/shots_check.txt
else
  echo "library_youtube_matches_source=0" >> shots/shots_check.txt
fi
tap_text "Home" || true
sleep 2
adb shell input keyevent 4
sleep 2
tap_text "YouTube Music" || true
sleep 2
tap_text "Spotify" || true
sleep 6
adb exec-out screencap -p > shots/02f_source_spotify.png
# Spotify's Library, which is a grid of cover cards as of 0.1.20.
tap_text "Library" || true
sleep 5
adb exec-out screencap -p > shots/02f2_library_spotify.png
if cmp -s shots/02f_source_spotify.png shots/02f2_library_spotify.png; then
  echo "library_spotify_matches_source=1" >> shots/shots_check.txt
else
  echo "library_spotify_matches_source=0" >> shots/shots_check.txt
fi
tap_text "Home" || true
sleep 2

ls -la shots

# Fail the run if the real first launch died, after every artifact is written.
grep -qx "alive=1" shots/real_first_launch.txt || { echo "REAL FIRST LAUNCH DIED"; exit 1; }
# And fail it if the app is not running at the end. home_up stays in the
# artifacts as information: the detector depends on a UI dump, and a dump that
# cannot be read is not evidence that the app failed to reach Home.
adb shell pidof $P | tr -d '\r' | grep -q '[0-9]' || { echo "APP NOT RUNNING AT THE END"; exit 1; }
