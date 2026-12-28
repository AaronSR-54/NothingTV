#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p out/icons

# Color propio de cada app para el modo colorido.
declare -A color=(
    [com.android.tv.settings]="#607D8B"
    [com.android.vending]="#01875F"
    [com.antena3.atresplayer.tv]="#F00020"
    [com.cxinventor.file.explorer]="#1AA3D8"
    [com.google.android.youtube.tv]="#FF0000"
    [com.google.android.youtube.tvmusic]="#FF0000"
    [com.limelight]="#7C8A9A"
    [com.netflix.ninja]="#E50914"
    [com.rtve.androidtv]="#F08000"
    [com.stremio.one]="#685CEE"
    [com.ugreen.nasprotv]="#00A862"
    [flar2.homebutton]="#00A0F0"
    [io.gh.reisxd.tizentube.cobalt]="#FF0000"
    [org.jellyfin.androidtv]="#00A4DC"
    [org.localsend.localsend_app]="#008080"
    [tv.twitch.android.app]="#9146FF"
)

for src in icons/*.svg; do
    name=$(basename "$src" .svg)
    # Silueta monocroma para los modos liso y de puntos.
    rsvg-convert -b white -w 384 -h 384 --page-width 448 --page-height 448 --left 32 --top 32 "$src" -o "out/icons/$name.png"
    # Icono a color con fondo transparente para el modo colorido.
    css=$(mktemp)
    printf 'svg { fill: %s; }\n' "${color[$name]:-#000000}" > "$css"
    if [[ "$name" == "com.rtve.androidtv" ]]; then
        printf 'path { stroke: %s; }\n' "${color[$name]}" >> "$css"
    fi
    rsvg-convert --stylesheet "$css" -w 384 -h 384 --page-width 448 --page-height 448 --left 32 --top 32 "$src" -o "out/icons/$name.color.png"
    rm -f "$css"
done
for src in icons/*.png; do
    [[ "$src" == *.color.png ]] && continue
    [[ -f "$src" ]] || continue
    name=$(basename "$src" .png)
    cp "$src" out/icons/
    if [[ -f "icons/$name.color.png" ]]; then
        cp "icons/$name.color.png" "out/icons/$name.color.png"
    fi
done
