# OhanRecorder

**Press the red dot and talk.** A sound recorder with a live dot-matrix waveform that keeps recording with the screen off. Pick voice, standard, high or lossless WAV, clean up background noise, bookmark moments as they happen, then play back at any speed, skip the silences and trim the ends. No internet.

<p align="center">
  <a href="https://github.com/Nyakito/ohanrecorder/releases/latest/download/OhanRecorder.apk"><b>Download OhanRecorder (APK)</b></a> · <a href="https://github.com/Nyakito/ohanrecorder/releases/latest">What's new</a>
</p>

<p align="center">
  <img src="docs/screenshots/library.png" width="30%" alt="Your recordings, each with its waveform" />
  <img src="docs/screenshots/recording.png" width="30%" alt="Recording: live timer, waveform and a bookmark" />
  <img src="docs/screenshots/player.png" width="30%" alt="The player, with bookmarks, speed and skip silence" />
</p>
<p align="center">
  <img src="docs/screenshots/trim.png" width="30%" alt="Trimming the start and end" />
  <img src="docs/screenshots/quality.png" width="30%" alt="Quality and voice clean-up" />
  <img src="docs/screenshots/organise.png" width="30%" alt="A starred, tagged recording saved to the Recordings folder" />
</p>
<p align="center">
  <img src="docs/screenshots/search.png" width="30%" alt="Searching recordings by name and tag" />
  <img src="docs/screenshots/widget.png" width="30%" alt="The one-tap record widget" />
</p>

<sub>Screenshots use made-up recordings.</sub>

**Status: all three phases are out.** [Download the latest release](https://github.com/Nyakito/ohanrecorder/releases/latest).

## How to use it

- **Tap the red dot** to record. The pause button stops for a while; the square saves; the **flag** bookmarks the moment (the notification has a Bookmark button too).
- **The slider button** picks the quality and turns on **Clean up voice**, which uses the phone's own voice processing to cut background noise and even out loudness. It's best for talks, not music.
- **Turn the screen off** or leave the app: recording goes on. The notification, also on the lock screen, can pause or save it.
- **Tap a recording** to play it. Tap or drag along the waveform to jump; « and » skip 10 seconds; tap a bookmark to jump to it.
- **1×** steps through 1.25×, 1.5×, 2×, 0.5× and 0.75×. **Skip** jumps over silences. It measures each recording's own background hum, so it works in a noisy room too. It needs recordings made with 0.2 or newer.
- **Trim**: drag the two handles, **Hear it**, then save it as a new recording or replace the original. Nothing is re-encoded, so the sound is untouched.
- Recordings are saved as `Recording 2026-12-30 11.34.m4a`; Rename gives them a name of your own.
- **Star** a recording from its player (the star by its name), and **Tags** gives it labels like `work` or `lecture`. The chips over the list show just the starred ones or one tag.
- **Search** finds words in names, tags and dates ("lecture", "december").
- **Save** copies a recording into the phone's `Recordings/OhanRecorder` folder (`Music/OhanRecorder` on Android 10 and 11), where music players and file apps can see it. The original stays in the app.
- **Start recording without opening the app**: hold the app icon and tap **Record**, add the **Record** tile to Quick Settings, or put the Record widget on your home screen. While recording, the tile and the widget stop and save. Android needs the app's screen to start the microphone, so it opens for a moment.
- The sliders button opens **Settings**: pick the app's name (OhanRecorder, Recorder, Voice memos or Dictaphone), the recording quality and voice clean-up.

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

- [x] Quality choice: voice, standard or hi-fi (including lossless WAV).
- [x] Noise reduction and level control for voice.
- [x] Bookmarks: tap while recording to flag a moment, then jump to it.
- [x] Waveform you can scrub through (it came early, in Phase 1).
- [x] Playback speed from 0.5× to 2×, and skip silence.
- [x] Trim the start and end.

### Phase 3: organise and reach

- [x] Search, star and tag recordings.
- [x] Quick Settings tile and home-screen widget to start recording in one tap.
- [x] Hold the app icon to start a recording straight away.
- [x] Export to the phone's Music or Recordings folder.

## Privacy

OhanRecorder has no internet permission. The microphone is used only while you are recording, and the notification is shown the whole time. Recordings stay on your phone unless you share them or save them to the shared Recordings folder, where other apps on the phone can read them.

## Install

You need an Android phone running **Android 10 or newer**.

1. On your phone, tap **[Download OhanRecorder.apk](https://github.com/Nyakito/ohanrecorder/releases/latest/download/OhanRecorder.apk)**. It's always the newest version.
2. Open it, allow installs from your browser or file manager when Android asks, and tap **Install**.
3. Open OhanRecorder and allow the microphone and notifications.

## Build

You need JDK 17 or newer and the Android SDK with platform 37.1.

```bash
./gradlew :core:test            # timing, waveform, WAV, bookmark, silence, trim, tag and file-name tests
./gradlew :app:installDebug     # to a phone connected by USB
./gradlew :app:assembleRelease  # app/build/outputs/apk/release/app-release.apk
```

Recording runs in a foreground service (`RecorderService.kt`), writing to a hidden `.part` file that becomes the `.m4a` or `.wav` when you save, so a half-written file never shows in the list. `Engine.kt` has two ways of recording: MediaRecorder for AAC, and AudioRecord writing 16-bit PCM straight into a WAV file for lossless. Each recording keeps a few small files beside it: its waveform (so the list draws instantly), its loudness every 100 ms (for skipping silence and trimming), its bookmarks, and its star and tags. Trimming copies AAC frames with MediaExtractor and MediaMuxer, or WAV samples byte for byte. Timing, levels, waveforms, WAV headers, bookmarks, silence finding, trimming, tags, search and file names live in `core/` as plain Kotlin with tests. The tile, widget and icon shortcut are in `Reach.kt`.

A debug build shows the widget as the home screen would, for screenshots:

```bash
adb shell am start -n com.ohansoftwares.ohanrecorder/.MainActivity --ez widget true
```

## License

[GNU General Public License v3.0](LICENSE).
