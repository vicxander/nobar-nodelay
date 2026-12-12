# NobarNoDelay

**No delay between you and your friends.**

NobarNoDelay is an Android app for watching a live stream together ("nobar" is Indonesian for *nonton
bareng*, watching together). Everyone in a room sees the **same frame at the same time**: the phones
continuously measure how far apart they are and correct themselves, so they stay within about
100 ms of each other. Reactions and chat are pinned to the stream timeline, so the friend who is a
little behind gets your "GOAL!" when *their* player reaches the goal, not before.

> **What "no delay" means here.** This solves the *viewer-to-viewer* difference. The usual
> broadcaster-to-viewer latency still exists: with Low-Latency HLS it is about 2–5 s (the default
> target is 4 s behind live). What disappears is the 1–10 s spread *between* viewers that normally
> spoils shared moments: one friend cheering in the group chat before the others have seen the goal.

## Features

| Feature | How | Media3 / Android skills |
|---|---|---|
| **Drift correction** | NTP-style clock sync with the room server, then 0.97–1.03× speed nudges toward one shared target live offset; seek if more than 2 s off | Custom `LivePlaybackSpeedControl`, `LiveConfiguration`, `Timeline.Window` (program date-time) |
| **ABR rules** | 480p floor while syncing; faster up-switches tuned for live; quality switches logged | `TrackSelectionParameters`, `AdaptiveTrackSelection.Factory`, `DefaultLoadControl`, `AnalyticsListener` |
| **QoE overlay** | Startup time, rebuffer count/ratio, bitrate and switches, dropped frames, live offset, drift, clock offset | `AnalyticsListener` → shared `QoeAccumulator` |
| **Timeline-anchored reactions and chat** | Each post carries the stream position; receivers hold it until their own player reaches it | Shared `ReactionTimeline` |
| **DRM** | Widevine sample from the Media3 demo | `MediaItem.DrmConfiguration` |
| **Background and system** | Playback in a `MediaSessionService`; notification and lock-screen controls; picture-in-picture | `MediaSession`, `MediaController`, PiP with auto-enter and source-rect hint |

## Architecture

```mermaid
flowchart LR
  subgraph Phone["Android app (:app)"]
    UI["Compose UI<br/>Home / Watch screens"]
    VM["WatchViewModel<br/>(shared, commonMain)"]
    MCP["MediaControllerPlayer<br/>implements PlayerController"]
    subgraph Service["PlaybackService (MediaSessionService)"]
      EXO["ExoPlayer"]
      SPEED["SyncLivePlaybackSpeedControl<br/>(playback thread)"]
      COORD["LiveSyncCoordinator<br/>(main thread: seeks, clock fix)"]
      QOE["QoeTracker<br/>(AnalyticsListener)"]
    end
    HUB(("SyncHub<br/>StateFlows"))
    ROOM["RoomClient<br/>(shared)"]
  end
  SERVER["Room server (:server)<br/>Ktor WebSocket"]
  CDN["Stream origin<br/>MediaMTX LL-HLS / DASH"]

  UI -- events --> VM
  VM -- UiState --> UI
  VM --> MCP
  MCP -- MediaController --> EXO
  VM --> ROOM
  ROOM <-- "ping/pong, drift, posts" --> SERVER
  ROOM -- "clock offset + target" --> HUB
  HUB --> SPEED
  SPEED -- drift --> HUB
  HUB --> COORD
  EXO --- SPEED
  EXO --- QOE
  QOE -. snapshot .-> VM
  EXO -- HLS/DASH --> CDN
```

**Modules**

- `:shared` (Kotlin Multiplatform: Android, JVM, iOS): protocol, clock sync, drift policy, room
  client, reaction timeline, QoE maths and both ViewModels. No Media3 types: the player is behind the
  `PlayerController` interface.
- `:app` (Android): Media3 player in a `MediaSessionService`, the `PlayerController` implementation,
  Compose UI, Koin wiring, picture-in-picture.
- `:server` (Ktor, JVM): rooms over WebSocket. It reuses `:shared`'s protocol through the JVM target, so
  the app and server can't disagree on the message format.

**How sync works, in one paragraph.** Every second each phone pings the room server and keeps the
reply with the lowest round-trip time to estimate `serverClock − deviceClock`. ExoPlayer reports the
live offset (`now − frameCaptureTime`, from `EXT-X-PROGRAM-DATE-TIME`) to our
`SyncLivePlaybackSpeedControl`. That class converts it to the server clock, compares it with the room's
target (4 s), and returns a playback speed: 1.0× within ±20 ms, proportional up to ±3%, and a seek
beyond 2 s. Because every phone aims at the same server-clock target, they converge on the same frame.

## Tuning choices

- **Speed range 0.97–1.03×**: small enough that pitch and motion changes aren't noticeable, and still
  fixes 30 ms of drift per second. A seek is used beyond 2 s, because nudging would take over a minute.
- **±20 ms deadband**: below that it's measurement noise (clock-sync error and frame duration). Constant
  speed changes would be audible.
- **No speed-up with under 500 ms buffered**: catching up early is worth less than a stall, which would
  desync the viewer far more.
- **480p floor while syncing**: a room watching a match must be able to read the score. A brief
  rebuffer is self-correcting (we re-sync); an unreadable picture is not.
- **Live LoadControl**: start after 1 s buffered (default 2.5 s) for faster joins; 2 s after a rebuffer
  to avoid stall loops; 8 s max, since live can't buffer far ahead of the live edge anyway.
- **Target offset 4 s**: about 3 LL-HLS parts plus a safety margin. The first member of a room sets it.

## Running it locally

Requirements: Android Studio (AGP 9.5, JDK 25 toolchain), an emulator or phone, `ffmpeg`, `mediamtx`.

```powershell
# 1. Fake live channel (test pattern with a clock), served at :8888. Also sets adb reverse.
./scripts/dev-stream.ps1                 # MediaMTX, one rendition
./scripts/dev-stream.ps1 -Mode ladder    # 720p/480p/360p ABR ladder

# 2. Room server at :8080 (WebSocket /ws)
./scripts/room-server.ps1

# 3. Install the debug app on two devices and join the same room code.
./gradlew :app:installDebug
```

Debug builds use `127.0.0.1` with `adb reverse`. For phones on Wi-Fi, put
`nobar.devStreamHost=192.168.x.y` in `local.properties`. Only that host is allowed over cleartext, and
only in debug builds.

No local stream? Pick **DASH-IF live simulator** on the home screen: a public 24/7 test stream that works
for sync testing across any devices.

> Emulator note: the API 37 `sdk_gphone16k` emulator image can't decode H.264 at all
> (`c2.goldfish.h264.decoder`), so use a real phone or another system image for video.

## Quality

```powershell
./gradlew ktlintCheck detekt lint koverHtmlReport
```

- Unit tests for every piece of sync logic: clock sync, drift policy, reaction timeline, QoE maths, room
  client (fake transport), both ViewModels, the speed-control clock maths, and the server (including
  end-to-end WebSocket tests).
- ktlint (Android Studio style), detekt, Android lint, Kover coverage, and CI on every pull request.

## Demo deployment

`deploy/` has a Docker Compose setup for one small VPS: OBS → MediaMTX (RTMP in, LL-HLS out, publish
password required) and the room server, both behind Caddy with automatic HTTPS. Set the OBS keyframe
interval to 1 s. Build the release app with `nobar.roomServerUrl=wss://your-domain/ws` and
`nobar.streamUrl=https://your-domain/live/index.m3u8` in `local.properties`.

*(Not yet tested end to end on a real VPS.)*

## Streams and credits

- Only streams we're allowed to play: our own MediaMTX channel, DASH-IF test streams and the Media3 demo
  DRM samples. Never Twitch or YouTube URLs.
- *Tears of Steel* (DRM sample) © Blender Foundation, CC BY 3.0.
