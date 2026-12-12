#!/bin/sh
# Renders the built-in notes' diagrams (app/src/notes-img/*.svg) to the PNGs the app ships
# (app/src/main/assets/notes/img). Run after adding or changing a diagram.
set -e
cd "$(dirname "$0")/.."
mkdir -p app/src/main/assets/notes/img
for svg in app/src/notes-img/*.svg; do
    png="app/src/main/assets/notes/img/$(basename "${svg%.svg}").png"
    rsvg-convert -w 960 "$svg" -o "$png"
done
# every picture a note points at must exist
for ref in $(grep -oh '(img/[^)]*\.png)' app/src/main/assets/notes/*.md | tr -d '()' | sort -u); do
    [ -f "app/src/main/assets/notes/$ref" ] || { echo "missing $ref"; exit 1; }
done
