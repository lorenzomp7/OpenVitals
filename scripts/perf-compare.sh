#!/usr/bin/env bash
# Diagnostic: the same gestures on each published APK, with the frames, the jank and the CPU
# the app spends standing still and while scrolling. A loop that keeps the app drawing or
# computing shows up as idle frames or idle CPU.
set -uo pipefail
pkg=tech.mmarca.openvitals.debug
out=perf-evidence
mkdir -p "$out"
adb root >/dev/null 2>&1 || true
sleep 3
aapt=$(find "$ANDROID_HOME/build-tools" -name aapt -type f | sort -V | tail -1)
size=$(adb shell wm size | sed -nE 's/.*: ([0-9]+)x([0-9]+).*/\1 \2/p' | tail -1)
w=${size% *}; h=${size#* }
x=$((w / 2)); low=$((h * 3 / 4)); high=$((h / 4))

ticks() { # utime+stime of the process and of its main thread
  adb shell "cat /proc/$1/stat; cat /proc/$1/task/$1/stat" 2>/dev/null | awk '{print $14+$15}' | tr '\n' ' '
}
gfx() {
  adb shell dumpsys gfxinfo "$pkg" | grep -E "Total frames rendered|Janky frames|50th percentile|90th percentile|99th percentile|Slow UI thread" | tr '\n' ';'
}

for run in ${PERF_RUNS:-apks/*}; do
  dir=${run%%@*}; mode=${run#*@}; [[ $mode == "$run" ]] && mode=speed-profile
  v="$(basename "$dir")-$mode"
  apk=$(find "$dir" -name '*.apk' | head -1)
  echo "=== $v"
  adb uninstall "$pkg" >/dev/null 2>&1 || true
  adb install "$apk" >/dev/null
  "$aapt" dump permissions "$apk" | sed -nE "s/.*name='(android\.permission\.health\.[A-Z_]+)'.*/\1/p" | while read -r p; do
    adb shell pm grant "$pkg" "$p" >/dev/null 2>&1 || true
  done
  adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
  # "installed": as on the phone right after an update, before any background compilation.
  # "speed": fully compiled ahead of time. "speed-profile": compiled from the profile the APK carries.
  if [[ $mode != installed ]]; then adb shell cmd package compile -m "$mode" -f "$pkg" >/dev/null 2>&1 || true; fi
  adb shell dumpsys package "$pkg" | grep -A3 "Dexopt state" | tr '\n' ' ' >> "$out/summary.txt"; echo >> "$out/summary.txt"
  adb shell am start -W -n "$pkg/tech.mmarca.openvitals.MainActivity" > "$out/$v-launch.txt"
  sleep 25
  pid=$(adb shell pidof "$pkg" | tr -d '\r')
  adb exec-out screencap -p > "$out/$v-1-start.png"
  for pass in 1 2; do
    adb shell dumpsys gfxinfo "$pkg" reset >/dev/null
    a=($(ticks "$pid")); sleep 10; b=($(ticks "$pid"))
    echo "$v idle$pass: cpu_ticks_10s=$(( ${b[0]:-0} - ${a[0]:-0} )) main_thread_ticks_10s=$(( ${b[1]:-0} - ${a[1]:-0} )) | $(gfx)" | tee -a "$out/summary.txt"
    adb shell dumpsys gfxinfo "$pkg" reset >/dev/null
    a=($(ticks "$pid"))
    for i in 1 2 3 4 5 6 7 8; do
      adb shell input swipe "$x" "$low" "$x" "$high" 250; sleep 0.4
      adb shell input swipe "$x" "$high" "$x" "$low" 250; sleep 0.4
    done
    b=($(ticks "$pid"))
    echo "$v scroll$pass: cpu_ticks=$(( ${b[0]:-0} - ${a[0]:-0} )) main_thread_ticks=$(( ${b[1]:-0} - ${a[1]:-0} )) | $(gfx)" | tee -a "$out/summary.txt"
  done
  adb exec-out screencap -p > "$out/$v-2-end.png"
  adb shell dumpsys gfxinfo "$pkg" > "$out/$v-gfxinfo.txt"
  adb logcat -d -t 400 --pid="$pid" > "$out/$v-logcat.txt" 2>/dev/null || true
done
cat "$out/summary.txt"
