#!/usr/bin/env bash
# Run only on a fresh, throwaway Android 9 emulator. No real accounts or network requests.
set -euo pipefail
if [[ $# != 2 ]]; then
    echo "Usage: bash tests/verify-upgrade.sh previous.apk current.apk" >&2
    exit 2
fi
here="$(cd "$(dirname "$0")" && pwd)"
out="$here/../build/instrumentation"
test -s "$out/check.apk" || { echo 'Build tests/device/build-test.sh first.' >&2; exit 1; }
python3 "$here/verify-release.py" "$2" --previous "$1" | tee "$out/metadata.log"
grep -Eq '^Upgrade metadata PASS 1\.(9|10) -> ' "$out/metadata.log"

# Pin the same emulator for every operation, even if another device later connects.
serial=$(adb -e get-serialno)
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
device() { adb -s "$serial" "$@"; }
prop() { device shell getprop "$1" | tr -d '\r'; }
[[ $(prop ro.kernel.qemu) == 1 && $(prop ro.build.version.sdk) == 28 ]]
[[ $(prop ro.build.fingerprint) == *generic* && $(prop sys.boot_completed) == 1 ]]
packages="$(device shell pm list packages -u | tr -d '\r')"
grep -qx 'package:android' <<<"$packages"
if grep -Eq '^package:io\.qyh\.wxbook(\.checks)?$' <<<"$packages"; then
    echo 'Use a fresh emulator without the application or its tests. No packages were changed.' >&2
    exit 1
fi
run_suite() {
    local output="$out/$1.log"
    device shell am instrument -w "io.qyh.wxbook.checks/io.qyh.wxbook.$1" | tee "$output"
    grep -q 'INSTRUMENTATION_CODE: -1' "$output"
    grep -q "$2" "$output"
}
device install "$1"
device install "$out/check.apk"
run_suite UpgradeSeed 'seed=PASS 1[.][0-9]*, schema=5'
device install -r "$2"
run_suite DeviceChecks 'passed=PASS'
grep -q 'migration=PASS' "$out/DeviceChecks.log"
grep -q 'upgradeSeed=PASS' "$out/DeviceChecks.log"
grep -q 'workbench=PASS' "$out/DeviceChecks.log"
echo 'Upgrade checks passed. Synthetic data remains in this disposable emulator.'
