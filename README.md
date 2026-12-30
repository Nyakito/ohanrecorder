# OhanRecorder

**Press the red dot and talk.** A sound recorder with a live dot-matrix waveform that keeps recording with the screen off, and a clean list to play, rename and share what you've recorded. No internet.

<p align="center">
  <img src="docs/screenshots/library.png" width="30%" alt="Your recordings, each with its waveform" />
  <img src="docs/screenshots/recording.png" width="30%" alt="Recording: live timer and waveform" />
  <img src="docs/screenshots/player.png" width="30%" alt="The player" />
</p>

**Status: Phase 1 is out.** [Download the latest release](https://github.com/Nyakito/ohanrecorder/releases/latest).

## How to use it

- **Tap the red dot** to record. The pause button stops for a while; the square saves.
- **Turn the screen off** or leave the app: recording goes on. The notification, also on the lock screen, can pause or save it.
- **Tap a recording** to play it. Tap or drag along the waveform to jump; « and » skip 10 seconds.
- Recordings are saved as `Recording 2026-12-30 11.34.m4a`; Rename gives them a name of your own.

## Roadmap

Each phase ships as its own release, and each item is ticked off as it lands.

### Phase 1: record and play

- [x] One big button to record, pause, resume and save.
- [x] Live dot-matrix waveform and timer.
- [x] Keeps recording with the screen off or the app closed, with a notification to pause or stop.
- [x] Pauses itself for a phone call.
- [x] High-quality AAC (`.m4a`) files.
- [x] List of recordings with length, date and size.
- [x] Player with seek, skip back and forward 10 s.
- [x] Rename, delete and share.

### Phase 2: better sound, better playback

- [ ] Quality choice: voice, standard or hi-fi (including lossless WAV).
- [ ] Noise reduction and level control for voice.
- [ ] Bookmarks: tap while recording to flag a moment, then jump to it.
- [x] Waveform you can scrub through (it came early, in Phase 1).
- [ ] Playback speed from 0.5× to 2×, and skip silence.
- [ ] Trim the start and end.

### Phase 3: organise and reach

- [ ] Search, star and tag recordings.
- [ ] Quick Settings tile and home-screen widget to start recording in one tap.
- [ ] Hold the app icon to start a recording straight away.
- [ ] Export to the phone's Music or Recordings folder.

## Privacy

OhanRecorder has no internet permission. The microphone is used only while you are recording, and the notification is shown the whole time. Recordings stay on your phone unless you share them.

## Install

You need an Android phone running **Android 10 or newer**.

1. Download `OhanRecorder-<version>.apk` from the [latest release](https://github.com/Nyakito/ohanrecorder/releases/latest) on your phone.
2. Open it, allow installs from your browser or file manager when Android asks, and tap **Install**.
3. Open OhanRecorder and allow the microphone and notifications.

## Build

You need JDK 17 or newer and the Android SDK with platform 37.1.

```bash
./gradlew :core:test            # timing, waveform and file-name tests
./gradlew :app:installDebug     # to a phone connected by USB
./gradlew :app:assembleRelease  # app/build/outputs/apk/release/app-release.apk
```

Recording runs in a foreground service (`RecorderService.kt`), writing AAC at 48 kHz and 128 kbps to a hidden `.part` file that becomes the `.m4a` when you save, so a half-written file never shows in the list. Each recording's waveform is kept beside it, so the list draws instantly. Timing, levels, waveforms and file names live in `core/` as plain Kotlin with tests.

## License

[GNU General Public License v3.0](LICENSE).
