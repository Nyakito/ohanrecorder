# OhanRecorder

**Press the red dot and talk.** A sound recorder with a live dot-matrix waveform that keeps recording with the screen off, and a clean list to play, rename and share what you've recorded. No internet.

> **Status: planning.** The roadmap below is the plan. Screenshots and the first download come with Phase 1.

## Roadmap

Each phase ships as its own release, and each item is ticked off as it lands.

### Phase 1: record and play

- [ ] One big button to record, pause, resume and save.
- [ ] Live dot-matrix waveform and timer.
- [ ] Keeps recording with the screen off or the app closed, with a notification to pause or stop.
- [ ] Pauses itself for a phone call.
- [ ] High-quality AAC (`.m4a`) files.
- [ ] List of recordings with length, date and size.
- [ ] Player with seek, skip back and forward 10 s.
- [ ] Rename, delete and share.

### Phase 2: better sound, better playback

- [ ] Quality choice: voice, standard or hi-fi (including lossless WAV).
- [ ] Noise reduction and level control for voice.
- [ ] Bookmarks: tap while recording to flag a moment, then jump to it.
- [ ] Waveform you can scrub through.
- [ ] Playback speed from 0.5× to 2×, and skip silence.
- [ ] Trim the start and end.

### Phase 3: organise and reach

- [ ] Search, star and tag recordings.
- [ ] Quick Settings tile and home-screen widget to start recording in one tap.
- [ ] Hold the app icon to start a recording straight away.
- [ ] Export to the phone's Music or Recordings folder.

## Privacy

OhanRecorder has no internet permission. The microphone is used only while you are recording, and the notification is shown the whole time. Recordings stay on your phone unless you share them.

## Build

You need JDK 17 or newer and the Android SDK with platform 37.1.

```bash
./gradlew :core:test            # timing, waveform and file-name tests
./gradlew :app:installDebug     # to a phone connected by USB
```

## License

[GNU General Public License v3.0](LICENSE).
