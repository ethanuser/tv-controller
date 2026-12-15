# TV Controller

Turns a Fire TV into a calm nature screen that starts by itself and shows no ads: forest streams
and birdsong by day, moonlit surf at night. Built for an Insignia Fire TV Edition (Fire OS 7), and
everything runs on the TV, with no computer needed once it is set up.

![Four daytime forest and waterfall scenes above four night scenes of moonlit beaches and moonrises](docs/images/scenes.jpg)

The project has three parts:

| Part | What it does |
|---|---|
| **Ambient** (`app/`) | The TV app. Plays the videos and recordings on a day and night schedule, dims the screen at night, and opens by itself when the TV turns on. |
| **Media pipeline** (`media/`) | Downloads real nature footage and field recordings, levels their loudness, cuts out any people talking, and syncs them onto the TV. |
| **Ad-free setup** | Replaces Amazon's ad-filled home screen and switches off its ad and tracking apps with [dumbtv](https://github.com/humblemuzzu/dumbtv). |

## Ambient

- **Day** (default 7:00 AM to 8:00 PM): forest, creek and waterfall videos with real birdsong and stream recordings.
- **Night**: moonlit beach videos filmed after dark (or a black screen) with real shoreline recordings,
  plus a moonlit frozen lake, fires in the snow and a fireplace in winter.
- Opens by itself when the TV wakes from standby (about 2.5 s) or after a full power-up (about 1 to 2 min).
- Switches between day and night on schedule, with fades.
- Follows the seasons: snowy streams in winter, green ones in spring and summer, autumn colors in autumn.
- Separate brightness for day and night (night defaults to 40%). This darkens the picture; the TV's
  backlight itself is only reachable from its own Picture settings, not from apps.
- A sleep timer for the night that fades everything out.

Videos and recordings are not in this repo. `media/sources.tsv` lists where each one comes from
and its license, and `media/prepare.sh` downloads, converts and loads them onto the TV.

![Settings panel on the TV in three columns: Day (start time, video, sound, brightness), Night (the same plus a sleep timer) and General (mode, volume, season, opening when the TV turns on)](docs/images/settings.jpg)

### Playback

Each of Day video, Day sound, Night video and Night sound can be set to:

| Choice | What it does |
|---|---|
| Match video (sound only) | Plays the clip's own sound when it has one, otherwise the recordings |
| Rotate | Plays everything, moving smoothly from one to the next (video dips to black, sound crossfades) |
| New each day | One item per day, going through all of them before repeating |
| A specific item | Plays just that one, looping smoothly |
| Off | Black screen, or silence |

### Remote

| Button | Action |
|---|---|
| OK or ≡ | Settings |
| ◀◀ ▶▶ | Previous or next video and sound |
| ▶❚❚ | Fade out and pause, or resume |
| ↩ or ⌂ | Leave to the home screen |

In settings, the arrows move around the three columns. OK edits the selected setting, ◀ ▶ change it, and
OK or ↩ finishes.

Skipping shows what is playing for a few seconds:

![Night scene of a red moon rising over a dark sea, with the time, the clip name and the recording name in the corner](docs/images/now-playing.jpg)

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

`media/prepare.sh` reads `media/sources.tsv` (tab-separated: mode, kind, name, url, license, credit, and an optional cut and sound):

- Videos are converted to 1080p H.264. Kind `video` drops the clip's sound; kind `scene` keeps it, leveled like the recordings.
  A `scene` filmed without sound can take a recording instead: the `sound` column gives its url,
  with `#t=<seconds>` to start partway in (the fires use crackling-fire recordings this way).
- Recordings are leveled with two-pass loudness normalization, day to -30 LUFS and night to -33 LUFS,
  so every recording sits at the same comfortable background level and none is louder than the others.
  A gentle compressor then keeps a close bird call or a big wave from jumping out.

The current picks are 15 day and 8 night clips from Pexels, plus 3 birdsong and 3 shoreline
recordings and 2 fire recordings from Wikimedia Commons and the Radio Aporee archive. Each one's author and license
is credited in `media/sources.tsv`.

Recordings are checked for people talking with `media/find-voices.swift` (Apple's built-in sound
classifier). Those moments are listed in the `cut` column of `sources.tsv`, and the script removes
them, crossfading over each join. A clip whose own sound has voices is listed as `video`, so it plays
silent with the recordings over it.

Running `media/prepare.sh` again converts only new or changed items and syncs the TV: it copies what is missing
and deletes what is no longer listed. `FORCE=1` converts everything again.

Your own files work too: put them in `/sdcard/Android/data/com.tvcontroller.ambient/files/<day|night>/<video|sound>/`.
The file name (without extension) is what the settings show.

A season in brackets at the end of a name, like `Snowy creek [winter]`, plays the clip only in that
season (several are fine: `[spring summer]`); untagged clips play all year. Season in settings follows
the calendar by default (winter is December to February, and so on) and can be set to one season or
All year.

## Ad-free setup

The ads on a Fire TV come from Amazon's home screen, not from the apps you open. [dumbtv](https://github.com/humblemuzzu/dumbtv)
fixes that over ADB, without root, and every step can be undone:

- switches off Amazon's ad, sponsored-content, screen-tracking (ACR) and telemetry apps
- turns off ad tracking, usage reporting and autoplaying promos
- runs a DNS filter on the TV that blocks Amazon's tracking and update servers
- replaces the home screen with a plain one that shows only your apps and inputs

It has been tested on this TV model (AFTDCT31). Two things to know:

- Fire OS updates are blocked while its filter runs, so updating means following its FAQ.
- If your router does not answer DNS itself, the filter's self-test reports "NO ANSWER". Give it the
  DNS servers your network hands out instead: `./scripts/configure.sh --dns-upstream "<ip> <ip>"`.

Ambient keeps opening by itself on wake and after a reboot with dumbtv installed. Ads inside
streaming apps (Prime Video, Hulu, Peacock and others) come from the same servers as the shows,
so nothing on the TV can remove them.

Stills in this README are from the Pexels clips credited in `media/sources.tsv`.
