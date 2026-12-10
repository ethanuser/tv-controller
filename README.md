# Ambient for Fire TV

A small app that runs on the Insignia Fire TV (Fire OS 7) and turns it into an ambient sound machine:

- **Day** (default 7:00 AM to 8:00 PM): a generated dawn chorus of birds over a slow, muted sky (or a black screen).
- **Night**: generated ocean surf on a black screen with the backlight dimmed.
- Opens automatically when the TV wakes from standby (about 2.5 s) or after a full power-up (about 1 to 2 min).
- Crossfades between day and night on schedule while it's running.

Built-in sounds are synthesized live, so they never loop or repeat.

## Remote

| Button | Action |
|---|---|
| OK or Menu | Settings: times, mode, day screen, volume, night sleep timer, auto-start |
| Play/Pause | Fade the sound out or back in |
| Back or Home | Leave to the normal Fire TV home screen |

The night sleep timer fades the sound out after the chosen time and lets the TV's own
sleep setting (Settings > Display & Sounds > Power) turn it off.

## Build and install

```bash
./build.sh                                  # makes ambient.apk
adb connect <tv-ip-address>:5555   # Settings > My Fire TV > About > Network
adb install -r ambient.apk
adb shell dumpsys deviceidle whitelist +com.tvcontroller.ambient
```

Needs `brew install android-platform-tools` and `brew install --cask android-commandlinetools`, then
`sdkmanager "platforms;android-34" "build-tools;36.1.0"`. Keep `signing.keystore`: updates must be signed with it.

## Use your own recordings

Any audio files (mp3, m4a, ogg, wav, flac) in these folders replace the built-in sound for that mode, shuffled and looped:

```bash
adb push birds.mp3 /sdcard/Android/data/com.tvcontroller.ambient/files/day/
adb push waves.mp3 /sdcard/Android/data/com.tvcontroller.ambient/files/night/
```

## Preview sounds on the Mac

`./preview.sh 60` writes `build/preview/birds.wav` and `build/preview/ocean.wav`.
