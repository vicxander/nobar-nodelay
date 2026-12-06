# NobarNoDelay

Synced live co-watching app for Android. A small group of friends watches the same live stream
(e.g. someone's game livestream) and every phone stays on the **same frame** (target: within ~100 ms of each other).
Reactions and chat are anchored to the stream timeline, so a friend who is slightly behind sees them at the right moment.

Tagline: *"No delay between you and your friends."*
Note: the name means no delay **between viewers**. The broadcaster-to-viewer latency still exists (LL-HLS is still ~2–5 s); keep the README honest about that.

## Goals
- Portfolio project that shows deep **Media3 ExoPlayer** skills, plus Kotlin, Kotlin Multiplatform and modern Android architecture.
- The owner is **learning Kotlin through this project** (strong Java / Android MVVM / Spring Boot background, also C/C++/C#).
  - Explain Kotlin idioms when introducing them, especially where they differ from Java (null safety, data/sealed classes, extension functions, coroutines/Flow, scope functions).
  - Prefer idiomatic Kotlin over Java-style Kotlin. Build in small steps the owner can follow and understand.

## Tech stack (decided)
- Kotlin, Jetpack Compose, **MVVM + UDF** (one immutable `UiState` per screen via `StateFlow`; UI sends events up to the ViewModel).
- Coroutines + Flow (no LiveData, no Rx).
- **androidx.media3** (ExoPlayer, session, ui-compose). Do not use the deprecated `com.google.android.exoplayer2`.
- The player lives in a `MediaSessionService`; ViewModels talk to it through a `MediaController`. ViewModels never own the player.
- **KMP shared module** (`commonMain`): sync protocol, room/chat logic, reaction timeline, shared ViewModels (`androidx.lifecycle` KMP).
  ExoPlayer stays in the Android layer behind a small `PlayerController` interface.
- Koin (DI, works with KMP), Ktor (HTTP + WebSocket for sync), kotlinx.serialization.
- Code quality is important: tests for the sync logic, static analysis (detekt/ktlint), coverage reports.

## Core features (ExoPlayer skills each one exercises)
1. **Drift correction / sync**: shared clock between devices, then small `setPlaybackSpeed` nudges (0.97–1.03×) toward a common target position; `LiveConfiguration` for a fixed target live offset.
2. **Adaptive bitrate control**: custom `LoadControl` / `TrackSelector` rules (e.g. don't drop below 480p while syncing); log quality switches through `AnalyticsListener`.
3. **QoE overlay**: startup time, rebuffer ratio, bitrate switches, dropped frames, live offset, sync drift.
4. **Timeline-anchored reactions/chat**: events stamped with the stream position and shown when the local player reaches that position.
5. **DRM**: Widevine playback using the Media3 demo app's sample streams.
6. **Background / system**: `MediaSessionService`, picture-in-picture, lock-screen controls.

## Stream sources
- **Daily dev**: local MediaMTX + ffmpeg looping recorded gameplay as a fake 24/7 live channel:
  `ffmpeg -re -stream_loop -1 -i gameplay.mp4 -c copy -f rtsp rtsp://localhost:8554/live`
  → HLS at `http://<laptop-ip>:8888/live/index.m3u8` (debug builds need a cleartext network-security-config exception for the LAN IP only).
  Later: an ffmpeg bitrate ladder (1080p/720p/480p) so ABR has something to switch between.
- **Demo**: OBS → MediaMTX on a VPS (or AWS IVS) with LL-HLS, HTTPS via Caddy, publish auth enabled. OBS keyframe interval 1 s. Infrastructure as Terraform if possible.
- **Edge cases**: DASH-IF livesim (live/low-latency DASH), Unified Streaming demo streams (SCTE-35), Media3 demo samples (DRM).
- **Fallback content**: Blender open movies (CC BY), with credit.
- Never play Twitch/YouTube streams directly (no legal stream URLs / against their ToS).

## Naming
- App: NobarNoDelay. Package (final): `com.victordaud.nobarnodelay` (app namespace/applicationId), `com.victordaud.shared` (KMP shared module). Don't change: hard to change after a Play Store release.

## README framing
Pitch it as "solving viewer-to-viewer latency differences on live streams", not "better than YouTube". Include before/after QoE charts,
the reasoning behind the tuning choices, an architecture diagram, and a demo video of two phones in sync.
