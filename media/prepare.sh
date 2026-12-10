#!/bin/bash
# Downloads the clips and recordings listed in media/sources.tsv, converts them for the TV,
# and copies them onto it. Media files are not kept in this repo: they stay in media/cache.
#
#   media/prepare.sh <tv-ip-address>     (or "none" to prepare without copying)
#
# Videos: scaled to 1080p H.264. Kind "video" drops the clip's sound, kind "scene" keeps it,
#         leveled, so "Match video" in the app can play it.
# Sounds: leveled to the same loudness so nothing jumps out. Night is 3 dB quieter than day.
set -euo pipefail
cd "$(dirname "$0")"

TV="${1:?usage: media/prepare.sh <tv-ip-address>}"
DAY_LUFS=-30
NIGHT_LUFS=-33
CACHE=cache
OUT=out
DEST=/sdcard/Android/data/com.tvcontroller.ambient/files

# Two-pass loudness normalization: measure the file, then return a filter that levels it exactly.
level() {
    local stats
    stats=$(ffmpeg -nostdin -hide_banner -i "$1" -vn -af "loudnorm=I=$2:TP=-3:LRA=15:print_format=json" -f null - 2>&1 | sed -n '/^{/,/^}/p')
    printf '%s' "$stats" | python3 -I -c "
import json,sys; m=json.load(sys.stdin)
print(f\"loudnorm=I=$2:TP=-3:LRA=15:measured_I={m['input_i']}:measured_TP={m['input_tp']}:measured_LRA={m['input_lra']}:measured_thresh={m['input_thresh']}:offset={m['target_offset']}:linear=true\")"
}

mkdir -p "$CACHE" "$OUT"
rm -rf "${OUT:?}"/*

tail -n +2 sources.tsv | while IFS=$'\t' read -r mode kind name url license credit; do
    [ -z "$mode" ] && continue
    ext="${url##*.}"; ext="${ext%%\?*}"
    src="$CACHE/$(printf '%s' "$url" | shasum | cut -c1-12).$ext"
    [ -s "$src" ] || { echo "Downloading $name"; curl -fsSL -A "Mozilla/5.0" -o "$src" "$url"; }
    [ "$kind" = sound ] && mkdir -p "$OUT/$mode/sound"
    target=$DAY_LUFS; [ "$mode" = night ] && target=$NIGHT_LUFS
    if [ "$kind" = video ] || [ "$kind" = scene ]; then
        # "scene" keeps the clip's own sound (leveled like the recordings); "video" drops it.
        echo "Converting video: $name"
        if [ "$kind" = scene ]; then audio=(-af "$(level "$src" "$target")" -ar 48000 -c:a aac -b:a 192k); else audio=(-an); fi
        mkdir -p "$OUT/$mode/video"
        ffmpeg -nostdin -v error -y -i "$src" "${audio[@]}" \
            -vf "scale=1920:1080:force_original_aspect_ratio=increase,crop=1920:1080,fps=30" \
            -c:v libx264 -preset slow -crf 21 -profile:v high -pix_fmt yuv420p -movflags +faststart \
            "$OUT/$mode/video/$name.mp4"
    else
        echo "Leveling sound: $name ($target LUFS)"
        # A gentle compressor 6 dB above the target keeps a close bird call or a big wave from jumping out.
        thr=$(python3 -I -c "print(round(10 ** (($target + 6) / 20), 4))")
        chain="$(level "$src" "$target"),acompressor=threshold=${thr}:ratio=4:knee=4:attack=10:release=600"
        # The compressor takes off a little loudness, so measure again and make up the difference.
        got=$(ffmpeg -nostdin -hide_banner -i "$src" -vn -af "$chain,ebur128" -f null - 2>&1 | awk '/^ +I:/{v=$2} END{print v}')
        ffmpeg -nostdin -v error -y -i "$src" -vn -af "$chain,volume=$(python3 -I -c "print(round($target - ($got), 2))")dB" \
            -ar 48000 -c:a aac -b:a 192k "$OUT/$mode/$kind/$name.m4a"
    fi
done

if [ "$TV" = none ]; then echo "Prepared in media/$OUT (not copied)"; exit 0; fi

echo "Copying to the TV"
adb connect "$TV:5555" >/dev/null
for d in day/video day/sound night/video night/sound; do
    adb shell "mkdir -p '$DEST/$d' && rm -f '$DEST/$d'/*"
    if [ -d "$OUT/$d" ] && [ -n "$(ls -A "$OUT/$d")" ]; then adb push "$OUT/$d/." "$DEST/$d/" >/dev/null; fi
done
adb shell ls -R "$DEST"
