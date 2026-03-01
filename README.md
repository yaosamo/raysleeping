# Noise

Minimal native Android app that plays generated white noise continuously until stopped.

## Architecture

- Kotlin
- Jetpack Compose
- Foreground service for reliable background playback
- `AudioTrack` generator for real-time white noise

## Run

1. Open the `Noise` folder in Android Studio.
2. Let Gradle sync.
3. Run on an Android device.
4. Tap `Play Noise`.

The app keeps playing while the foreground service is active. A persistent notification includes a stop action.

## Notes

- This is the correct stack if you want reliable background playback on Android.
- The service is declared as `mediaPlayback`.
