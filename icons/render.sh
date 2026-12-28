#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p out/icons
for src in icons/*.svg; do
    name=$(basename "$src" .svg)
    rsvg-convert -b white -w 384 -h 384 --page-width 448 --page-height 448 --left 32 --top 32 "$src" -o "out/icons/$name.png"
done
for src in icons/*.png; do
    [[ -e "$src" ]] || continue
    cp "$src" out/icons/
done
