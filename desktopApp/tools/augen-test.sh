#!/bin/bash
# PostBuddy Mac: misst mit Apple Vision, wie weit die Augen auf Fotos offen sind.
# Die Fotos bleiben auf dem Mac; ausgegeben werden nur Zahlen (zum Kalibrieren der
# Erkennung geschlossener Augen).
#
# Aufruf:  bash augen-test.sh <Ordner mit Fotos>
set -u
export LC_ALL=C
DIR="${1:-}"
if [ -z "$DIR" ] || [ ! -d "$DIR" ]; then
  echo "Bitte einen Ordner angeben, z. B.:  bash augen-test.sh ~/Desktop/Augen"; exit 1
fi

HELPER=""
for app in /Applications/PostBuddy.app "$HOME/Applications/PostBuddy.app" /Volumes/PostBuddy*/PostBuddy.app; do
  [ -d "$app" ] || continue
  HELPER=$(find "$app" -name postbuddy-vision -type f 2>/dev/null | head -1)
  [ -n "$HELPER" ] && break
done
if [ -z "$HELPER" ]; then
  echo "PostBuddy.app nicht gefunden. Bitte zuerst die .dmg installieren (PostBuddy in den Programme-Ordner ziehen)."; exit 1
fi

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
# Kopie ohne Quarantäne-Markierung, damit macOS das Hilfsprogramm im Terminal startet.
cat "$HELPER" > "$WORK/vision" && chmod +x "$WORK/vision"

# Quick Look liefert aufrecht gedrehte Vorschaubilder (wie die App vor der Analyse).
LIST="$WORK/list.txt"; : > "$LIST"
shopt -s nullglob nocaseglob
for f in "$DIR"/*.{jpg,jpeg,heic,png,tif,tiff,raf,dng,cr3,nef,arw}; do
  qlmanage -t -s 1600 -o "$WORK" "$f" >/dev/null 2>&1
  out="$WORK/$(basename "$f").png"
  [ -f "$out" ] && printf '%s\t%s\n' "$(basename "$f")" "$out" >> "$LIST"
done
if [ ! -s "$LIST" ]; then echo "Keine Fotos im Ordner gefunden."; exit 1; fi

val() { plutil -extract "$2" raw -o - - <<<"$1" 2>/dev/null || echo "-"; }
RESULT="$WORK/ergebnis.txt"
printf '%-16s %6s %6s %6s %6s %6s\n' Foto Gesicht links rechts yaw pitch > "$RESULT"
while IFS=$'\t' read -r name png; do
  json=$(printf '%s\n' "$png" | "$WORK/vision")
  n=$(val "$json" faces)
  if [ "$n" = "-" ] || [ "$n" = "0" ]; then
    printf '%-16s %6s\n' "$name" 0 >> "$RESULT"; continue
  fi
  printf '%-16s %6s %6.3f %6.3f %6.1f %6.1f\n' "$name" "$n" \
    "$(val "$json" faces.0.leftOpen)" "$(val "$json" faces.0.rightOpen)" \
    "$(val "$json" faces.0.yaw)" "$(val "$json" faces.0.pitch)" >> "$RESULT" 2>/dev/null
done < "$LIST"

cat "$RESULT"
pbcopy < "$RESULT" && echo && echo "Ergebnis ist in der Zwischenablage – einfach in den Chat einfügen."
