# CODM Coach — Android

Native Android companion for COD Mobile.

## Included in v0.2.0
- User-approved Android MediaProjection screen capture.
- Low-rate local frame sampling (about one JPEG every 1.4 seconds) to reduce unnecessary work.
- Latest captured frame preview inside the app; the frame stays in the app-private cache.
- Persian push-to-talk input: hold to record, release to finish.
- Partial speech feedback and Persian text-to-speech.
- TTS on/off and adjustable speech rate.
- Local Persian voice commands for status, battery, network, session timer, mode selection and quick coaching.
- Selectable coaching context: Multiplayer, Battle Royale, Training Range.
- Quick coaching prompts for cover, rotations, team communication and aim practice.
- Session stopwatch.
- Battery percentage/temperature and network transport/connectivity status.
- Persistent, clearable local conversation history.

## Important limits
- Screen frames are captured locally only. This build does **not** upload frames or send them to a vision model.
- Voice recognition depends on the Android speech-recognition service on the phone.
- The local coaching phrases are general gameplay tips, not live scene analysis. An authenticated backend connection is required before AI can truthfully interpret the captured frame or provide open-ended online voice chat.
- The app never controls the game or automates player input.
