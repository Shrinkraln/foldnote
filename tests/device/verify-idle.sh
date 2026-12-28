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
trap restore_emulator EXIT
wake_display
adb -e shell 'svc data disable; svc wifi disable; sleep 3' </dev/null
adb -e shell am instrument -w -e offline yes -e screen yes "${options[@]}" io.qyh.wxbook.checks/io.qyh.wxbook.WireChecks </dev/null |tee "$output" &
job=$!
wait_for_step 'offline=waiting-for-reconnect'
enable_network
wait_for_step 'display=turn-off'
adb -e shell input keyevent KEYCODE_SLEEP </dev/null
wait_for_step 'display=turn-on'
adb -e shell input keyevent KEYCODE_WAKEUP </dev/null
wait_for_step 'display=unlock'
wake_display
trap - EXIT
wait "$job"
grep -q 'INSTRUMENTATION_CODE: -1' "$output"
grep -q 'screen=PASS' "$output"
grep -q 'expiry=PASS' "$output"
