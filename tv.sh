#!/usr/bin/env bash
# Manual invocation by the owner from a network-enabled terminal.
set -euo pipefail
cd "$(dirname "$0")"
umask 077
./connect.sh "$@"
tv=$(cat device/serial)
pkg=com.aaronsr.nothingtv
adbtv() { adb -s "$tv" "$@"; }
adb connect "$tv"
model=$(adbtv shell getprop ro.product.model | tr -d '\r')
[[ "$model" == "Thomson 240G" ]] || { echo "Modelo inesperado: $model"; exit 1; }
log=device/$(date +%Y%m%d-%H%M%S)
mkdir "$log"
echo "Resultados en $log"
home() { adbtv shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME; }
home > "$log/home-before.txt"
adbtv install --no-incremental -r out/NothingTV.apk
home > "$log/home-after.txt"
diff -u "$log"/home-{before,after}.txt
active_user=$(adbtv shell am get-current-user | tr -d "\r")
[[ "$active_user" =~ ^[0-9]+$ ]]
uid=$(adbtv shell pm list packages --user "$active_user" -U "$pkg" | awk -v p="package:$pkg" '$1==p {sub("uid:","",$2);print $2}' | tr -d '\r')
[[ "$uid" =~ ^[0-9]+$ ]]
since=$(adbtv shell date '+%m-%d_%H:%M:%S.000' | tr -d '\r' | tr _ ' ')
collect() {
    adbtv logcat -d --uid="$uid" -T "$since" -v threadtime > "$log/logcat.txt" || return 1
    grep -Ei 'AndroidRuntime|FATAL EXCEPTION|ANR in|SecurityException|OutOfMemoryError|Skipped [0-9]+ frames| E ' "$log/logcat.txt" > "$log/warnings.txt" || true
    cat "$log/warnings.txt"
}
trap 'collect || true' EXIT
adbtv shell am start -W -S -n "$pkg/.MainActivity" | tee "$log/launch.txt"
sleep 2
foreground() {
    adbtv shell dumpsys window | awk -v component="$pkg/" '/mCurrentFocus=/ { if (index($0, component) && index($0, "MainActivity")) found=1 } END { exit !found }' ||
        { echo "NothingTV no tiene el foco. Prueba detenida."; exit 1; }
}
shot() {
    foreground
    adbtv exec-out screencap -p > "$log/$1.png"
    [[ $(stat -c%s "$log/$1.png") -gt 1000 ]]
    file "$log/$1.png" | grep 'PNG image'
}
key() {
    foreground
    adbtv shell input keyevent "KEYCODE_$1"
    sleep .35
}
shot inicio
key DPAD_RIGHT
shot derecha
key DPAD_UP
shot cabecera
key DPAD_DOWN
key DPAD_LEFT
key BUTTON_Y
sleep 1
shot biblioteca
key DPAD_RIGHT
key DPAD_LEFT
key BACK
shot vuelta
adbtv shell dumpsys gfxinfo "$pkg" > "$log/gfxinfo.txt"
collect
trap - EXIT
grep 'NothingTV' "$log/logcat.txt" | tee "$log/focus.txt"
grep -q 'home 0 ' "$log/focus.txt"
grep -q 'library ' "$log/focus.txt"
tail -1 "$log/focus.txt" | grep -q 'home 1 '
! grep -q 'FATAL EXCEPTION' "$log/warnings.txt" || exit 1
echo "Navegación completada. Resultados en $log."
