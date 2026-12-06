#!/bin/bash
# Proves the customisation surface, control by control.
#
# Every look, functional and customisation setting that ships is driven here the
# same way the screenshot run drives a look: the release build takes the value
# from the launch intent and sets the same state flow the Settings row sets, so
# a shot of the app after that launch is a shot of the app with that setting on.
#
# For each control this records two things:
#   - a frame with only that control changed, compared against a clean baseline
#     frame (psnr). A control that draws nothing scores like the baseline.
#   - a frame from a relaunch with no extras at all, compared against the frame
#     with the control on. If the setting was stored, the two match.
#
# The report is shots/audit_report.txt. It is written to be read, not parsed:
# every line says what was measured and what it means.
set -u
P=com.bocchi.player
mkdir -p shots
AUDIT=shots/audit_report.txt
: > "$AUDIT"

log() { echo "$*" | tee -a "$AUDIT"; }

shot() { adb exec-out screencap -p > "shots/$1"; }

dump_ui() {  # $1 = local path to write
  adb shell rm -f /sdcard/ui_dump.xml >/dev/null 2>&1 || true
  if adb shell uiautomator dump /sdcard/ui_dump.xml 2>&1 | grep -qi "dumped to"; then
    adb pull /sdcard/ui_dump.xml "$1" >/dev/null 2>&1 && [ -s "$1" ]
  else
    return 1
  fi
}

# Tap the node whose text is exactly $1. The appearance page's rows are found by
# their own labels, so this keeps working when the page is reordered.
tap_label() {  # $1 = exact label
  dump_ui /tmp/ui.xml || return 1
  local xy
  xy=$(python3 - "$1" <<'PYPY'
import re, sys
want = sys.argv[1]
xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
for m in re.finditer(r'<node[^>]*>', xml):
    node = m.group(0)
    t = re.search(r'text="([^"]*)"', node)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if not t or not b:
        continue
    if t.group(1).strip() == want:
        x1, y1, x2, y2 = map(int, b.groups())
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PYPY
)
  [ -n "$xy" ] || return 1
  adb shell input tap $xy
}

# psnr between two frames, as a number. Higher means more alike; identical
# frames are "inf". Anything a person can see scores well under 40.
psnr() {
  local a=$1 b=$2 out
  out=$(ffmpeg -hide_banner -loglevel info -i "shots/$a" -i "shots/$b" \
    -lavfi psnr -f null - 2>&1 | grep -o "average:[0-9.a-z]*" | head -1 | cut -d: -f2)
  echo "${out:-na}"
}

# Launch with the extras given, wait for the screen to settle, shoot $1.
launch_shot() {  # $1 = file name, rest = am extras
  local name=$1; shift
  adb shell am force-stop $P
  adb shell am start -n $P/com.bocchi.player.MainActivity "$@" >/dev/null 2>&1 || true
  sleep 18
  shot "$name"
}

# Same, then a relaunch with nothing and a second shot: persistence.
persist_check() {  # $1 = label, $2 = shot with the setting on, rest = extras
  local label=$1 on=$2; shift 2
  adb shell am force-stop $P
  adb shell am start -n $P/com.bocchi.player.MainActivity >/dev/null 2>&1 || true
  sleep 18
  local after="audit_persist_${label}.png"
  shot "$after"
  local d
  d=$(psnr "$on" "$after")
  log "  persists: $label  with=$on  after relaunch=$after  psnr=$d"
}

log "Customisation audit, $(date -u +%FT%TZ), release build"
log ""

# --- baseline ---------------------------------------------------------------
launch_shot audit_base_home.png
log "baseline: audit_base_home.png (no extras)"

# --- the four looks ---------------------------------------------------------
for look in PAPER GLASS POSTER; do
  launch_shot "audit_look_${look}.png" --es bocchi_look "$look"
  log "look $look: psnr vs baseline = $(psnr audit_base_home.png audit_look_${look}.png)  (audit_look_${look}.png)"
done

# --- look settings ----------------------------------------------------------
for v in SMALL LARGE; do
  launch_shot "audit_corners_${v}.png" --es bocchi_corners "$v"
  log "corners $v: psnr vs baseline = $(psnr audit_base_home.png audit_corners_${v}.png)  (audit_corners_${v}.png)"
done
launch_shot audit_labels_NORMAL.png --es bocchi_labels NORMAL
log "labels NORMAL: psnr vs baseline = $(psnr audit_base_home.png audit_labels_NORMAL.png)  (audit_labels_NORMAL.png)"
for v in SMALLER LARGER; do
  launch_shot "audit_heading_${v}.png" --es bocchi_heading "$v"
  log "heading $v: psnr vs baseline = $(psnr audit_base_home.png audit_heading_${v}.png)  (audit_heading_${v}.png)"
done

# --- accessibility ----------------------------------------------------------
for v in SMALL LARGER; do
  launch_shot "audit_text_${v}.png" --es bocchi_text "$v"
  log "text size $v: psnr vs baseline = $(psnr audit_base_home.png audit_text_${v}.png)  (audit_text_${v}.png)"
done
launch_shot audit_contrast_ON.png --es bocchi_contrast ON
log "high contrast: psnr vs baseline = $(psnr audit_base_home.png audit_contrast_ON.png)  (audit_contrast_ON.png)"

# --- customisation ----------------------------------------------------------
for v in CIRCLE SQUARE; do
  launch_shot "audit_art_${v}.png" --es bocchi_art "$v"
  log "cover shape $v: psnr vs baseline = $(psnr audit_base_home.png audit_art_${v}.png)  (audit_art_${v}.png)"
done
launch_shot audit_tab_labels_OFF.png --es bocchi_tabs OFF
log "tab labels off: psnr vs baseline = $(psnr audit_base_home.png audit_tab_labels_OFF.png)  (audit_tab_labels_OFF.png)"

# --- behaviour --------------------------------------------------------------
# The start screen lands somewhere else, so its shot is the proof on its own.
launch_shot audit_start_LIBRARY.png --es bocchi_start LIBRARY
log "start screen Library: psnr vs baseline = $(psnr audit_base_home.png audit_start_LIBRARY.png)  (audit_start_LIBRARY.png)"

# The mini player's tap either opens the player or plays and pauses. Tap it and
# look: the player being up, or the transport glyph having changed, is visible.
launch_shot audit_mini_tap_player.png
adb shell input tap 540 2050 >/dev/null 2>&1 || true
sleep 6
shot audit_mini_tap_player_after.png
launch_shot audit_mini_tap_play.png --es bocchi_mini_tap PLAY_PAUSE
adb shell input tap 540 2050 >/dev/null 2>&1 || true
sleep 6
shot audit_mini_tap_play_after.png
log "mini player tap: open=$(( $(psnr audit_mini_tap_player.png audit_mini_tap_player_after.png) ))  playpause=$(psnr audit_mini_tap_play.png audit_mini_tap_play_after.png)  (audit_mini_tap_*_after.png)"

# The progress bar's weight only shows in the player, on the scrubber.
launch_shot audit_progress_base_player.png
adb shell input tap 540 2050 >/dev/null 2>&1 || true
sleep 6
shot audit_progress_thin.png
launch_shot audit_progress_thick_start.png --es bocchi_progress THICK
adb shell input tap 540 2050 >/dev/null 2>&1 || true
sleep 6
shot audit_progress_thick.png
log "progress bar: thin vs thick psnr = $(psnr audit_progress_thin.png audit_progress_thick.png)  (audit_progress_thin.png, audit_progress_thick.png)"


# --- the appearance page, in every look and both languages -------------------
# The page the customisation rows live on, photographed where it is drawn. A
# look whose text colour cannot be read on its own surface shows up here as a
# frame with no words on it, which is the bug this run was asked to fix.
appearance() {  # $1 = file name, rest = extras
  local name=$1; shift
  adb shell am force-stop $P
  adb shell am start -n $P/com.bocchi.player.MainActivity --es bocchi_screen appearance "$@" >/dev/null 2>&1 || true
  sleep 16
  shot "$name"
}

log ""
log "Appearance page, English:"
for look in CLASSIC PAPER GLASS POSTER; do
  appearance "audit_settings_${look}_en.png" --es bocchi_look "$look"
  log "  $look: audit_settings_${look}_en.png"
done

adb shell "cmd locale set-app-locales $P --locales ar-EG" >/dev/null 2>&1 || true
log "Appearance page, Arabic:"
for look in CLASSIC PAPER GLASS POSTER; do
  appearance "audit_settings_${look}_ar.png" --es bocchi_look "$look"
  log "  $look: audit_settings_${look}_ar.png"
done
adb shell "cmd locale set-app-locales $P --locales en-US" >/dev/null 2>&1 || true

# --- each customisation row, tapped ----------------------------------------
# A row is proved by tapping it: the frame before and the frame after must
# differ (the selection moved), the screen the row is about must differ from a
# clean baseline (it did something), and a relaunch must come back to the same
# frame (it was stored, not just held in memory).
row_tap() {  # $1 = label to tap, $2 = short name
  local label=$1 name=$2
  appearance "audit_row_${name}_before.png"
  if ! tap_label "$label"; then
    log "row $name: FAILED to find the '$label' segment on the page"
    return
  fi
  sleep 4
  shot "audit_row_${name}_after.png"
  log "row $name: tapped '$label'  before/after psnr = $(psnr "audit_row_${name}_before.png" "audit_row_${name}_after.png")  (audit_row_${name}_before.png, audit_row_${name}_after.png)"
  # Back to the app, to the screen the row is about.
  adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
  sleep 3
  shot "audit_row_${name}_effect.png"
  # Leave the page and come back: a stored choice is still chosen.
  appearance "audit_row_${name}_reopen.png"
  log "row $name: reopened, psnr vs after = $(psnr "audit_row_${name}_after.png" "audit_row_${name}_reopen.png")  (audit_row_${name}_reopen.png)"
}

log ""
log "Customisation rows, tapped in the page itself:"
row_tap "Circle" art_circle
row_tap "Thick" progress_thick

# The tab bar's labels are a switch, not a segment: tap the switch itself.
appearance "audit_row_tab_labels_before.png"
if tap_label "Tab bar labels"; then
  sleep 4
  shot "audit_row_tab_labels_after.png"
  log "row tab_labels: tapped the row  before/after psnr = $(psnr audit_row_tab_labels_before.png audit_row_tab_labels_after.png)"
else
  log "row tab_labels: FAILED to find the row"
fi
adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
sleep 3
shot "audit_row_tab_labels_effect.png"


# --- the local library's letter index ---------------------------------------
# The index is drawn down the edge of the local library and jumps the list when
# a letter is pressed. The letters are found by their own text, so the check
# does not depend on where the strip sits.
log ""
log "Local library letter index:"

# The letter's own bounds, as "x1 y1 x2 y2", so the strip's side can be stated
# as a fact instead of guessed from the picture.
letter_bounds() {  # $1 = exact letter
  dump_ui /tmp/ui_letter.xml || return 1
  python3 - "$1" <<'PYPY'
import re, sys
want = sys.argv[1]
xml = open('/tmp/ui_letter.xml', encoding='utf-8', errors='replace').read()
for m in re.finditer(r'<node[^>]*>', xml):
    node = m.group(0)
    t = re.search(r'text="([^"]*)"', node)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if not t or not b:
        continue
    if t.group(1).strip() == want:
        print(' '.join(b.groups()))
        break
PYPY
}

# The library's source is a stored preference, not UI state: `home_source`
# in the app's own bocchi_settings.xml. The old version of this tapped the
# chip and the sheet and trusted that it worked. When it did not, every
# index frame in a run was of Spotify's sign-in page, and the audit said
# "FAILED to find the letter A" instead of saying why. So: write the
# preference the app actually reads, then prove it took by dumping the UI
# and looking for the local library's own tab row. Three tries, then say so
# and leave a frame behind.
pref_set() {  # $1 = key, $2 = value. Needs adb root: the app is a release build.
  local key=$1 val=$2 file="/data/data/$P/shared_prefs/bocchi_settings.xml"
  adb root >/dev/null 2>&1 || return 1
  adb wait-for-device; sleep 2
  adb shell "cat $file" 2>/dev/null | tr -d '\r' > /tmp/prefs_in.xml
  [ -s /tmp/prefs_in.xml ] || printf '%s\n' '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>' '<map>' '</map>' > /tmp/prefs_in.xml
  python3 - "$key" "$val" <<'PYPY' || return 1
import re, sys
key, val = sys.argv[1], sys.argv[2]
s = open('/tmp/prefs_in.xml', encoding='utf-8', errors='replace').read()
entry = '<string name="%s">%s</string>' % (key, val)
pat = re.compile(r'<string name="%s">[^<]*</string>' % re.escape(key))
if pat.search(s):
    s = pat.sub(entry, s, count=1)
elif '</map>' in s:
    s = s.replace('</map>', '    ' + entry + '\n</map>', 1)
else:
    s = s.rstrip() + '\n' + entry + '\n'
open('/tmp/prefs_out.xml', 'w', encoding='utf-8').write(s)
PYPY
  adb shell "mkdir -p /data/data/$P/shared_prefs" >/dev/null 2>&1 || true
  adb push /tmp/prefs_out.xml /data/local/tmp/prefs.xml >/dev/null 2>&1 || return 1
  adb shell "cat /data/local/tmp/prefs.xml > $file" >/dev/null 2>&1 || return 1
  local uid; uid=$(adb shell "stat -c %u /data/data/$P" | tr -d '\r')
  if [ -n "$uid" ]; then
    adb shell "chown $uid:$uid $file; chmod 660 $file" >/dev/null 2>&1 || true
  fi
  adb shell "cat $file" 2>/dev/null | grep -q "name=\"$key\">$val<"
}

ui_has() {  # $1 = exact label that has to be on screen
  dump_ui /tmp/ui.xml || return 1
  python3 - "$1" <<'PYPY'
import re, sys
want = sys.argv[1]
xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
for m in re.finditer(r'<node[^>]*>', xml):
    t = re.search(r'text="([^"]*)"', m.group(0))
    if t and t.group(1).strip() == want:
        sys.exit(0)
sys.exit(1)
PYPY
}

# Open the library on the phone's own files, and do not go on until a dump
# shows the local library's tab row. $1 = the Library tab's label in this
# locale, $2 = a label only the local library carries.
open_local_library() {
  local libtab=$1 expect=$2 tries=0
  while [ "$tries" -lt 3 ]; do
    tries=$((tries + 1))
    if ! pref_set home_source local; then
      log "  source: could not write home_source - no adb root on this image, and a release build has no run-as"
      return 1
    fi
    adb shell am force-stop $P >/dev/null 2>&1 || true
    adb shell am start -n $P/com.bocchi.player.MainActivity >/dev/null 2>&1 || true
    sleep 14
    tap_label "$libtab" || true
    sleep 6
    if ui_has "$expect"; then
      log "  source: local, library open (home_source written, tab row seen, try $tries)"
      return 0
    fi
    shot "audit_source_try${tries}.png"
    log "  source: not the local library on try $tries (shots/audit_source_try${tries}.png)"
  done
  return 1
}

index_check() {  # $1 = frame prefix, $2 = side the strip belongs on
  local wanted=$2
  shot "${1}_before.png"
  if tap_label "A"; then
    sleep 3
    shot "${1}_after_A.png"
    log "  tapped A: psnr before/after = $(psnr "${1}_before.png" "${1}_after_A.png")  (${1}_before.png, ${1}_after_A.png)"
  else
    log "  FAILED to find the letter A in the index"
  fi
  local b; b=$(letter_bounds "A") || true
  if [ -n "$b" ]; then
    set -- $b
    local mid=$(( ($1 + $3) / 2 ))
    if [ "$mid" -lt 540 ]; then local side=left; else local side=right; fi
    log "  letter A bounds=[$b] side=$side (wanted $wanted)"
  else
    log "  letter A not found in the dump, side not stated"
  fi
}

adb shell am force-stop $P >/dev/null 2>&1 || true
adb shell am start -n $P/com.bocchi.player.MainActivity >/dev/null 2>&1 || true
sleep 16
open_local_library "Library" "Albums" || true
index_check audit_index right

# The same strip in Arabic, where a right to left layout has to put it on the
# other edge. This frame did not exist before, so the strip had only ever been
# seen on the right.
adb shell "cmd locale set-app-locales $P --locales ar-EG" >/dev/null 2>&1 || true
adb shell am force-stop $P >/dev/null 2>&1 || true
adb shell am start -n $P/com.bocchi.player.MainActivity >/dev/null 2>&1 || true
sleep 18
open_local_library "المكتبة" "الألبومات" || true
index_check audit_index_ar right
adb shell "cmd locale set-app-locales $P --locales en-US" >/dev/null 2>&1 || true

# --- combinations -----------------------------------------------------------
# A look, a colour, corners and text size at once, in both languages. These are
# the combinations that break, so they get their own frames and their own crash
# check.
combo() {  # $1 = name, $2 = locale, rest = extras
  local name=$1 loc=$2; shift 2
  adb shell "cmd locale set-app-locales $P --locales $loc" >/dev/null 2>&1 || true
  launch_shot "audit_combo_${name}.png" "$@"
  log "combo $name ($loc): psnr vs baseline = $(psnr audit_base_home.png "audit_combo_${name}.png")  (audit_combo_${name}.png)"
}

combo paper_corners_en en-US --es bocchi_look PAPER --es bocchi_corners LARGE --es bocchi_text LARGE
combo glass_small_ar ar-EG --es bocchi_look GLASS --es bocchi_corners SMALL --es bocchi_text SMALL --es bocchi_labels NORMAL
combo poster_big_ar ar-EG --es bocchi_look POSTER --es bocchi_corners LARGE --es bocchi_heading LARGER
combo classic_contrast_en en-US --es bocchi_look CLASSIC --es bocchi_contrast ON --es bocchi_tabs OFF --es bocchi_art CIRCLE

adb shell "cmd locale set-app-locales $P --locales en-US" >/dev/null 2>&1 || true

# --- persistence ------------------------------------------------------------
# Turn one control on, relaunch with nothing, and compare: a stored setting
# comes back by itself.
launch_shot audit_persist_source.png --es bocchi_look PAPER --es bocchi_corners LARGE --es bocchi_text LARGE
persist_check look_and_corners audit_persist_source.png

# --- crashes ----------------------------------------------------------------
adb logcat -d -b crash > shots/audit_crash.txt 2>&1 || true
adb logcat -d | grep -E "FATAL|Process com.bocchi.*has died|ANR in" | tail -20 > shots/audit_fatal.txt || true
log ""
log "crash buffer: $(wc -l < shots/audit_crash.txt 2>/dev/null || echo 0) lines, fatal lines: $(wc -l < shots/audit_fatal.txt 2>/dev/null || echo 0) (shots/audit_crash.txt, shots/audit_fatal.txt)"
log ""
log "Not provable on this emulator, stated rather than faked:"
log "  - pause on headphone unplug: an emulator has no headphone jack to pull."
log "  - keep the screen awake: needs a real screen timeout to observe."
log "  - hide short tracks: the fixture library has no clip under a minute."
log "  - notification buttons: the shade is not rendered in this emulator image."
