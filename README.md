# Ambient for Fire TV

A small app that runs on a Fire TV (built for an Insignia Fire TV Edition, Fire OS 7) and turns it
into a calm nature screen:

- **Day** (default 7:00 AM to 8:00 PM): forest, creek and bird videos with real birdsong recordings.
- **Night**: moonlit beach videos filmed after dark (or a black, dimmed screen) with real shoreline recordings.
- Opens by itself when the TV wakes from standby (about 2.5 s) or after a full power-up (about 1 to 2 min).
- Switches between day and night on schedule, with fades.
- Separate brightness for day and night (night defaults to 40%).

Videos and recordings are not in this repo. `media/sources.tsv` lists where each one comes from
and its license, and `media/prepare.sh` downloads, converts and loads them onto the TV.

## Playback

Each of Day video, Day sound, Night video and Night sound can be set to:

| Choice | What it does |
|---|---|
| Match video (sound only) | Plays the clip's own sound when it has one, otherwise the recordings |
| Rotate | Plays everything, moving smoothly from one to the next (video dips to black, sound crossfades) |
| New each day | One item per day, going through all of them before repeating |
| A specific item | Plays just that one, looping smoothly |
| Off | Black screen, or silence |

## Remote

| Button | Action |
|---|---|
| OK or ≡ | Settings |
| ◀◀ ▶▶ | Previous or next video and sound |
| ▶❚❚ | Fade out and pause, or resume |
| ↩ or ⌂ | Leave to the Fire TV home screen |

The night sleep timer fades everything out after the chosen time and lets the TV's own sleep
setting (Settings > Display & Sounds > Power) turn it off.

## Build and install

```bash
./build.sh                                  # makes ambient.apk
adb connect <tv-ip-address>:5555            # Settings > My Fire TV > About > Network
adb install -r ambient.apk
adb shell dumpsys deviceidle whitelist +com.tvcontroller.ambient
media/prepare.sh <tv-ip-address>            # download, convert and load the media
```

Needs `brew install android-platform-tools ffmpeg` and `brew install --cask android-commandlinetools`, then
`sdkmanager "platforms;android-34" "build-tools;36.1.0"`. Keep `signing.keystore`: updates must be signed with it.

## Media

`media/prepare.sh` reads `media/sources.tsv` (tab-separated: mode, kind, name, url, license, credit, and an optional cut):

- Videos are converted to 1080p H.264. Kind `video` drops the clip's sound; kind `scene` keeps it, leveled like the recordings.
- Recordings are leveled with two-pass loudness normalization, day to -30 LUFS and night to -33 LUFS,
  so every recording sits at the same comfortable background level and none is louder than the others.
  A gentle compressor then keeps a close bird call or a big wave from jumping out.

The current picks are 9 day and 5 night clips from Pexels, plus 2 birdsong and 3 shoreline
recordings from Wikimedia Commons and the Radio Aporee archive. Each one's author and license
is credited in `media/sources.tsv`.

Recordings are checked for people talking with `media/find-voices.swift` (Apple's built-in sound
classifier). Those moments are listed in the `cut` column of `sources.tsv`, and the script removes
them, crossfading over each join. A clip whose own sound has voices is listed as `video`, so it plays
silent with the recordings over it.

Running `media/prepare.sh` again converts only new or changed items and syncs the TV: it copies what is missing
and deletes what is no longer listed. `FORCE=1` converts everything again.

Your own files work too: put them in `/sdcard/Android/data/com.tvcontroller.ambient/files/<day|night>/<video|sound>/`.
The file name (without extension) is what the settings show.

## Ads

The ads on a Fire TV come from Amazon's home screen, not from this app. [dumbtv](https://github.com/humblemuzzu/dumbtv)
replaces that home screen and switches off Amazon's ad and tracking packages over ADB, without root.
Ambient keeps opening by itself on wake with dumbtv installed.
