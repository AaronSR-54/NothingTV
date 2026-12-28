#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
target=${1:-out/icons}
mkdir -p "$target"
for src in icons/*.svg; do
    name=$(basename "$src" .svg)
    rsvg-convert -b white -w 384 -h 384 --page-width 448 --page-height 448 --left 32 --top 32 "$src" -o "$target/$name.png"
done
# Los PNG locales solo se copian al preparar iconos para uso personal.
[[ $# -eq 0 ]] || exit 0
for src in icons/*.png; do
    [[ -e "$src" ]] || continue
    cp "$src" "$target/"
done
