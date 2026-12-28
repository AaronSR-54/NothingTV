#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
mkdir -p references device
for repo in Gathin23/cleanyourtv DavidRedz10/dot-tv-launcher; do
  dir=references/${repo#*/}
  if [ ! -d "$dir/.git" ]; then git clone --depth 1 "https://github.com/$repo.git" "$dir" || echo "No se pudo clonar $repo"; fi
done
tv=${1:-}
if [[ -z "$tv" && -s device/identity ]]; then
    identity=$(cat device/identity)
    tv=$(adb mdns services | awk -v id="adb-$identity" '$1==id && $2=="_adb._tcp" {print $3; exit}')
fi
if [[ -z "$tv" && -s device/serial ]]; then tv=$(cat device/serial); fi
if [[ -z "$tv" ]]; then
  echo "No hay una TV guardada. Ejecuta ./connect.sh IP:PUERTO para indicar la dirección." >&2
  exit 2
fi
adb connect "$tv"
adb -s "$tv" shell 'for k in ro.product.brand ro.product.model ro.hardware ro.soc.model ro.build.version.release ro.build.version.sdk ro.product.cpu.abilist; do echo "$k=$(getprop "$k")"; done; wm size; wm density' > device/properties.tmp
cat device/properties.tmp
grep -iq '^ro.product.model=Thomson 240G' device/properties.tmp || { echo "Comprueba el modelo antes de continuar"; exit 1; }
serial=$(adb -s "$tv" shell getprop ro.serialno | tr -d '\r')
if [[ $# == 0 && -s device/identity && "$serial" != "$(cat device/identity)" ]]; then
    echo "La identidad de la TV ha cambiado. Comprueba la dirección."
    exit 1
fi
if [[ -n "$serial" && "$serial" != unknown ]]; then echo "$serial" > device/identity; fi
mv device/properties.tmp device/properties.txt
echo "$tv" > device/serial
