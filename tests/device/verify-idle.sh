#!/usr/bin/env bash
# For a disposable Android 9 emulator with Wi-Fi and mobile data initially enabled.
# No sockets: both the bot and the optional Outlook requests use WireChecks fixtures.
set -euo pipefail
cd "$(dirname "$0")/../.."
adb -e shell getprop ro.build.fingerprint | grep -q 'generic'
adb -e shell getprop ro.build.version.sdk | tr -d '\r' | grep -qx 28
output=build/instrumentation/idle.log
mkdir -p build/instrumentation
: >"$output"
function enable_network() {
    adb -e shell 'svc wifi enable; svc data enable' </dev/null
}
function wake_display() {
    adb -e shell 'input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard' </dev/null
}
function restore_emulator() {
    adb -e shell 'settings put global low_power 0; dumpsys battery reset' </dev/null || true
    enable_network || true
    wake_display || true
}
function wait_for_step() {
    for ((trial=0; trial<200; trial++)); do
        if grep -q "$1" "$output"; then return 0; fi
        if grep -qE 'INSTRUMENTATION_CODE|INSTRUMENTATION_FAILED' "$output"; then break; fi
        sleep 1
    done
    echo "No signal for $1" >&2
    return 1
}
options=()
if [[ -n "${TEST_OWNER:-}" ]]; then options=(-e owner "$TEST_OWNER");fi
adb -e shell settings get global low_power | tr -d '\r' | grep -qxE '0|null'
trap restore_emulator EXIT
wake_display
adb -e shell 'svc data disable; svc wifi disable; sleep 3' </dev/null
adb -e shell am instrument -w -e offline yes -e screen yes -e saver yes "${options[@]}" io.qyh.wxbook.checks/io.qyh.wxbook.WireChecks </dev/null |tee "$output" &
job=$!
wait_for_step 'offline=waiting-for-reconnect'
enable_network
wait_for_step 'display=turn-off'
adb -e shell input keyevent KEYCODE_SLEEP </dev/null
wait_for_step 'display=turn-on'
adb -e shell input keyevent KEYCODE_WAKEUP </dev/null
wait_for_step 'display=unlock'
wake_display
wait_for_step 'display=saver-dark'
adb -e shell input keyevent KEYCODE_SLEEP </dev/null
wait_for_step 'display=saver-on'
adb -e shell 'dumpsys battery unplug; settings put global low_power 1' </dev/null
wait_for_step 'display=saver-off'
adb -e shell 'settings put global low_power 0; dumpsys battery reset' </dev/null
wait_for_step 'display=saver-wake'
wake_display
wait "$job"
trap - EXIT
grep -q 'saver=PASS' "$output"
grep -q 'quiet=PASS' "$output"
grep -q 'INSTRUMENTATION_CODE: -1' "$output"
grep -q 'screen=PASS' "$output"
grep -q 'expiry=PASS' "$output"
