#!/usr/bin/env bash
# Etappe 0 der Mac-Version: alle Prüfungen nacheinander, Bericht als Markdown.
#   run.sh <gemma.litertlm> <bilder-ordner> <bericht.md>
set -uo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
MODEL=$1
IMGDIR=$2
OUT=$3
BIN="$HERE/build/install/postbuddy-mac-spike/bin/postbuddy-mac-spike"

run_measured() { # name, command...
    local name=$1; shift
    local log="$RUNNER_TMP/$name.log"
    /usr/bin/time -l "$@" > "$RUNNER_TMP/$name.out" 2> "$log"
    local code=$?
    echo '```json'
    grep '^{' "$RUNNER_TMP/$name.out" || echo "{\"ok\":false,\"exit_code\":$code}"
    echo '```'
    local rss peak real
    rss=$(awk '/maximum resident set size/ {print $1}' "$log")
    peak=$(awk '/peak memory footprint/ {print $1}' "$log")
    real=$(awk '/ real / {print $1}' "$log")
    echo "- Laufzeit gesamt: ${real:-?} s"
    [ -n "$rss" ] && echo "- Max. Arbeitsspeicher (RSS): $((rss / 1024 / 1024)) MB"
    [ -n "$peak" ] && echo "- Peak memory footprint: $((peak / 1024 / 1024)) MB"
    if [ $code -ne 0 ] || ! grep -q '"ok":true' "$RUNNER_TMP/$name.out"; then
        echo; echo "Letzte Log-Zeilen:"; echo '```'
        grep -vE '^ *[0-9.]+ +(real|maximum|page|swaps|block|messages|signals|voluntary|involuntary|instructions|cycles|peak)' "$log" | tail -15
        echo '```'
    fi
}

RUNNER_TMP=$(mktemp -d)
{
    echo "# Mac-Spike: Bericht"
    echo
    echo "## System"
    echo '```'
    sw_vers
    sysctl -n machdep.cpu.brand_string
    echo "RAM: $(( $(sysctl -n hw.memsize) / 1024 / 1024 / 1024 )) GB"
    system_profiler SPDisplaysDataType 2>/dev/null | grep -E "Chipset Model|Metal" || echo "keine GPU-Angaben"
    echo '```'
    echo
    echo "## Embedder (ONNX Runtime, CPU und Core ML)"
    run_measured onnx "$BIN" onnx "$HERE/models"
    for backend in CPU GPU; do
        echo
        echo "## Gemma 4 E2B, Backend $backend"
        run_measured "gemma-$backend" "$BIN" gemma "$MODEL" "$IMGDIR/people.jpg" "$backend" "$RUNNER_TMP/lmcache-$backend"
    done
    echo
    echo "## Apple Vision und ImageIO"
    echo '```json'
    swift "$HERE/vision/FaceProbe.swift" "$IMGDIR"/* 2>&1
    echo '```'
} | tee "$OUT"
