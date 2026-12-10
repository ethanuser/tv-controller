#!/bin/bash
# Downloads the clips and recordings listed in media/sources.tsv, converts them for the TV,
# and copies them onto it. Media files are not kept in this repo: they stay in media/cache.
#
#   media/prepare.sh <tv-ip-address>
#
# Videos: scaled to 1080p H.264 without sound (the app plays sound separately).
# Sounds: leveled to the same loudness so nothing jumps out. Night is 3 dB quieter than day.
set -euo pipefail
cd "$(dirname "$0")"

TV="${1:?usage: media/prepare.sh <tv-ip-address>}"
DAY_LUFS=-30
NIGHT_LUFS=-33
CACHE=cache
OUT=out
DEST=/sdcard/Android/data/com.tvcontroller.ambient/files

mkdir -p "$CACHE" "$OUT"
rm -rf "${OUT:?}"/*

tail -n +2 sources.tsv | while IFS=$'\t' read -r mode kind name url license credit; do
    [ -z "$mode" ] && continue
    ext="${url##*.}"; ext="${ext%%\?*}"
    src="$CACHE/$(printf '%s' "$url" | shasum | cut -c1-12).$ext"
    [ -s "$src" ] || { echo "Downloading $name"; curl -fsSL -A "Mozilla/5.0" -o "$src" "$url"; }
    mkdir -p "$OUT/$mode/$kind"
    if [ "$kind" = video ]; then
        echo "Converting video: $name"
        ffmpeg -nostdin -v error -y -i "$src" -an \
            -vf "scale=1920:1080:force_original_aspect_ratio=increase,crop=1920:1080,fps=30" \
            -c:v libx264 -preset slow -crf 21 -profile:v high -pix_fmt yuv420p -movflags +faststart \
            "$OUT/$mode/$kind/$name.mp4"
    else
        target=$DAY_LUFS; [ "$mode" = night ] && target=$NIGHT_LUFS
        echo "Leveling sound: $name ($target LUFS)"
        # Two-pass loudness normalization: measure first, then apply exactly.
        stats=$(ffmpeg -nostdin -hide_banner -i "$src" -af "loudnorm=I=$target:TP=-3:LRA=15:print_format=json" -f null - 2>&1 | sed -n '/^{/,/^}/p')
        get() { printf '%s' "$stats" | python3 -I -c "import json,sys; print(json.load(sys.stdin)['$1'])"; }
        ffmpeg -nostdin -v error -y -i "$src" -vn -af "loudnorm=I=$target:TP=-3:LRA=15:measured_I=$(get input_i):measured_TP=$(get input_tp):measured_LRA=$(get input_lra):measured_thresh=$(get input_thresh):offset=$(get target_offset):linear=true" \
            -ar 48000 -c:a aac -b:a 192k "$OUT/$mode/$kind/$name.m4a"
    fi
done

echo "Copying to the TV"
adb connect "$TV:5555" >/dev/null
for d in day/video day/sound night/video night/sound; do
    adb shell "mkdir -p '$DEST/$d' && rm -f '$DEST/$d'/*"
    if [ -d "$OUT/$d" ] && [ -n "$(ls -A "$OUT/$d")" ]; then adb push "$OUT/$d/." "$DEST/$d/" >/dev/null; fi
done
adb shell ls -R "$DEST"
