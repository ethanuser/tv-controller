#!/bin/bash
# Downloads the clips and recordings listed in media/sources.tsv, converts them for the TV,
# and copies them onto it. Media files are not kept in this repo: they stay in media/cache.
#
#   media/prepare.sh <tv-ip-address>     (or "none" to prepare without copying)
#
# Videos: scaled to 1080p H.264. Kind "video" drops the clip's sound, kind "scene" keeps it,
#         leveled, so "Match video" in the app can play it.
# Sounds: leveled to the same loudness so nothing jumps out. Night is 3 dB quieter than day.
#         Day recordings lose the rumble below 100 Hz (wind, distant roads); birds sit far above it.
#         The optional "cut" column lists seconds to remove ("start-end;start-end"), for example
#         where people talk; the pieces are joined with 1 s crossfades. find-voices.swift finds them.
# The optional "sound" column gives a "scene" clip a recording as its own sound, for clips filmed
# without one: "<url>" or "<url>#t=<seconds>" to start partway in. It is cut to the clip's length
# and leveled like the recordings.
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

# A filter that keeps everything outside the cut ranges and crossfades the pieces together.
cutfilter() {
    python3 -I - "$1" "$2" <<'PY'
import sys, subprocess
src, spec = sys.argv[1], sys.argv[2]
dur = float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", src],
                           capture_output=True, text=True).stdout)
cuts = sorted(tuple(map(float, r.split("-"))) for r in spec.split(";") if r)
keep, t = [], 0.0
for a, b in cuts:
    if a - t > 3: keep.append((t, a))
    t = max(t, b)
if dur - t > 3: keep.append((t, dur))
parts = [f"[0:a]atrim=start={a}:end={b},asetpts=PTS-STARTPTS[p{i}]" for i, (a, b) in enumerate(keep)]
last = "p0"
for i in range(1, len(keep)):
    parts.append(f"[{last}][p{i}]acrossfade=d=1:c1=tri:c2=tri[x{i}]")
    last = f"x{i}"
parts.append(f"[{last}]anull[out]")
print(";".join(parts))
PY
}

# Leveling plus a gentle compressor 6 dB above the target, so a close bird call, a big wave or a
# loud crackle doesn't jump out. The compressor takes off a little loudness, so measure again and
# make up the difference. Prints the whole filter for $1 at $2 LUFS ($3 is prepended, e.g. a highpass).
soundchain() {
    local thr chain got
    thr=$(python3 -I -c "print(round(10 ** (($2 + 6) / 20), 4))")
    chain="${3:-}$(level "$1" "$2"),acompressor=threshold=${thr}:ratio=4:knee=4:attack=10:release=600"
    got=$(ffmpeg -nostdin -hide_banner -i "$1" -vn -af "$chain,ebur128" -f null - 2>&1 | awk '/^ +I:/{v=$2} END{print v}')
    printf '%s,volume=%sdB' "$chain" "$(python3 -I -c "print(round($2 - ($got), 2))")"
}

# Downloads $1 into the cache once and prints its path.
fetch() {
    local ext="${1##*.}" f
    ext="${ext%%\?*}"
    f="$CACHE/$(printf '%s' "$1" | shasum | cut -c1-12).$ext"
    [ -s "$f" ] || { curl -fsSL -A "Mozilla/5.0" -o "$f.part" "$1" && mv "$f.part" "$f"; }
    printf '%s' "$f"
}

mkdir -p "$CACHE" "$OUT" "$CACHE/stamps"
# Only items that are new are converted; FORCE=1 converts everything again.
[ "${FORCE:-0}" = 1 ] && rm -rf "${OUT:?}"/*
want=$(mktemp)

# Tabs become \037 first: bash merges runs of tabs, which would shift columns after an empty one.
tail -n +2 sources.tsv | tr '\t' '\037' | while IFS=$'\037' read -r mode kind name url license credit cut sound; do
    [ -z "$mode" ] && continue
    ext="${url##*.}"; ext="${ext%%\?*}"
    src="$CACHE/$(printf '%s' "$url" | shasum | cut -c1-12).$ext"
    if [ "$kind" = sound ]; then dst="$OUT/$mode/sound/$name.m4a"; else dst="$OUT/$mode/video/$name.mp4"; fi
    echo "$dst" >> "$want"
    # Convert again when the item's row changed (a new cut, or a different kind).
    row="$kind|$url|${cut:-}${sound:+|$sound}"
    stamp="$CACHE/stamps/$(printf '%s' "$dst" | shasum | cut -c1-12)"
    [ -s "$dst" ] && [ "$(cat "$stamp" 2>/dev/null)" = "$row" ] && continue
    [ -s "$src" ] || { echo "Downloading $name"; curl -fsSL -A "Mozilla/5.0" -o "$src.part" "$url" && mv "$src.part" "$src"; }
    [ "$kind" = sound ] && mkdir -p "$OUT/$mode/sound"
    target=$DAY_LUFS; [ "$mode" = night ] && target=$NIGHT_LUFS
    if [ "$kind" = video ] || [ "$kind" = scene ]; then
        # "scene" keeps the clip's own sound (leveled like the recordings); "video" drops it.
        echo "Converting video: $name"
        inputs=(-i "$src")
        if [ "$kind" = scene ] && [ -n "${sound:-}" ]; then
            # A recording as the clip's sound: cut a stretch as long as the clip, looping if needed.
            surl="${sound%%#*}"; start=0
            case "$sound" in *"#t="*) start="${sound##*#t=}" ;; esac
            ssrc=$(fetch "$surl")
            dur=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$src")
            seg="$CACHE/$(printf '%s' "$sound|$dur" | shasum | cut -c1-12).seg.wav"
            [ -s "$seg" ] || ffmpeg -nostdin -v error -y -stream_loop -1 -ss "$start" -i "$ssrc" -t "$dur" -vn -c:a pcm_s24le "$seg"
            inputs+=(-i "$seg")
            audio=(-map 0:v -map 1:a -af "$(soundchain "$seg" "$target")" -ar 48000 -c:a aac -b:a 192k)
        elif [ "$kind" = scene ]; then audio=(-af "$(level "$src" "$target")" -ar 48000 -c:a aac -b:a 192k)
        else audio=(-an); fi
        mkdir -p "$OUT/$mode/video"
        ffmpeg -nostdin -v error -y "${inputs[@]}" "${audio[@]}" \
            -vf "scale=1920:1080:force_original_aspect_ratio=increase,crop=1920:1080,fps=30" \
            -c:v libx264 -preset slow -crf 21 -profile:v high -pix_fmt yuv420p -movflags +faststart \
            "$dst.part.mp4" && mv "$dst.part.mp4" "$dst"
    else
        if [ -n "${cut:-}" ]; then
            cutsrc="$CACHE/$(printf '%s' "$url|$cut" | shasum | cut -c1-12).cut.wav"
            [ -s "$cutsrc" ] || { echo "Cutting: $name"; ffmpeg -nostdin -v error -y -i "$src" -vn \
                -filter_complex "$(cutfilter "$src" "$cut")" -map "[out]" -c:a pcm_s24le "$cutsrc"; }
            src=$cutsrc
        fi
        echo "Leveling sound: $name ($target LUFS)"
        hp=""; [ "$mode" = day ] && hp="highpass=f=100:poles=2,"
        ffmpeg -nostdin -v error -y -i "$src" -vn -af "$(soundchain "$src" "$target" "$hp")" \
            -ar 48000 -c:a aac -b:a 192k "$dst.part.m4a" && mv "$dst.part.m4a" "$dst"
    fi
    echo "$row" > "$stamp"
done

# Drop converted files that are no longer listed.
find "$OUT" -type f | while read -r f; do grep -qxF "$f" "$want" || { echo "Removing $f"; rm -f "$f"; }; done
rm -f "$want"

if [ "$TV" = none ]; then echo "Prepared in media/$OUT (not copied)"; exit 0; fi

echo "Copying to the TV"
adb connect "$TV:5555" >/dev/null
# Sync: copy files that are missing or a different size, delete the ones no longer listed.
for d in day/video day/sound night/video night/sound; do
    mkdir -p "$OUT/$d"
    adb shell "mkdir -p '$DEST/$d'"
    adb shell "cd '$DEST/$d' && for f in *; do [ -f \"\$f\" ] && echo \"\$(stat -c %s \"\$f\")/\$f\"; done" | tr -d '\r' > "$OUT/.tv" || true
    while IFS=/ read -r size f; do
        [ -f "$OUT/$d/$f" ] || { echo "Deleting from TV: $d/$f"; adb shell "rm -f '$DEST/$d/$f'" < /dev/null; }
    done < "$OUT/.tv"
    for f in "$OUT/$d"/*; do
        [ -f "$f" ] || continue
        b=$(basename "$f")
        grep -qxF "$(stat -f %z "$f")/$b" "$OUT/.tv" || { echo "Copying $d/$b"; adb push "$f" "$DEST/$d/$b" < /dev/null >/dev/null; }
    done
    rm -f "$OUT/.tv"
done
adb shell ls -R "$DEST"
