# CODM Coach — Android

Native Android companion for COD Mobile.

## Included in v0.2.1 (build under verification)
- Fixed the floating panel's voice toggle to read and update the same saved preference as the main app.
- The main voice switch now restores its saved state when the app opens.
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


## Product roadmap
The 18-feature exclusive package and the upgraded 25-feature base plan are documented in [ROHAM'S ELITE LAB](docs/ROHAMS_ELITE_LAB_FA.md). These are planned capabilities, not claims that all 18 are already implemented. Live visual AI requires a secure authenticated backend; the current capture path remains local-only.
