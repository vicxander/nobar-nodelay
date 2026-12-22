"""Builds docs/NobarNoDelay-Sync-Explained.pdf: how viewers are kept in sync.

Reuses the helpers of build_guide.py, so code excerpts come from the real source files.

    python docs/guide/build_sync_doc.py
"""
from __future__ import annotations

import subprocess
import sys
import tempfile
from pathlib import Path

from build_guide import APP, ROOT, SH, Svg, code, find_browser, note, table

OUT_PDF = ROOT / "docs" / "NobarNoDelay-Sync-Explained.pdf"
MEDIA3 = "https://github.com/androidx/media/blob/1.11.1/libraries"

REFS = [
    ("Clock synchronisation", [
        ("Cristian's algorithm (Wikipedia)", "https://en.wikipedia.org/wiki/Cristian%27s_algorithm",
         "The one-server, half-the-round-trip method. Start here: it is the closest match to ClockSync."),
        ("RFC 5905: Network Time Protocol v4", "https://www.rfc-editor.org/rfc/rfc5905.txt",
         "Section 8 has the offset and delay formulas. Section 10 has the 8-sample clock filter."),
    ]),
    ("Live streaming and timestamps", [
        ("RFC 8216: HTTP Live Streaming, section 4.3.2.6", "https://www.rfc-editor.org/rfc/rfc8216.html#section-4.3.2.6",
         "Defines EXT-X-PROGRAM-DATE-TIME, the timestamp the whole design depends on."),
        ("HLS 2nd edition (draft)", "https://datatracker.ietf.org/doc/html/draft-pantos-hls-rfc8216bis",
         "Low-Latency HLS: partial segments and PART-HOLD-BACK."),
        ("Apple: Enabling Low-Latency HLS",
         "https://developer.apple.com/documentation/http-live-streaming/enabling-low-latency-http-live-streaming-hls",
         "Overview of LL-HLS from its authors."),
        ("MediaMTX: Read with HLS", "https://mediamtx.org/docs/read/hls", "The media server used for development and the demo."),
        ("DASH-IF livesim2", "https://livesim2.dashif.org/", "The public DASH live simulator offered on the home screen."),
    ]),
    ("Media3 ExoPlayer", [
        ("Live streaming guide", "https://developer.android.com/media/media3/exoplayer/live-streaming",
         "Live window, live offset, and customising the speed adjustment. The best single page to read."),
        ("HLS guide", "https://developer.android.com/media/media3/exoplayer/hls",
         "Recommends the program date-time tag for live streams."),
        ("LivePlaybackSpeedControl (API)", "https://developer.android.com/reference/androidx/media3/exoplayer/LivePlaybackSpeedControl",
         "The interface we implement."),
        ("Timeline.Window (API)", "https://developer.android.com/reference/androidx/media3/common/Timeline.Window",
         "windowStartTimeMs and the player's current Unix time."),
        ("DefaultLivePlaybackSpeedControl.java, 1.11.1",
         f"{MEDIA3}/exoplayer/src/main/java/androidx/media3/exoplayer/DefaultLivePlaybackSpeedControl.java",
         "The stock controller, to compare with ours."),
        ("ExoPlayerImplInternal.java, 1.11.1",
         f"{MEDIA3}/exoplayer/src/main/java/androidx/media3/exoplayer/ExoPlayerImplInternal.java",
         "Where ExoPlayer computes the live offset and calls the speed control."),
    ]),
    ("Control and messaging", [
        ("Proportional control (Wikipedia)", "https://en.wikipedia.org/wiki/Proportional_control",
         "The theory behind the speed formula."),
        ("RFC 6455: The WebSocket Protocol", "https://www.rfc-editor.org/rfc/rfc6455.txt", "The connection between phone and room server."),
        ("Ktor: WebSockets in the server", "https://ktor.io/docs/server-websockets.html", "The library the room server uses."),
        ("StateFlow and SharedFlow", "https://developer.android.com/kotlin/flow/stateflow-and-sharedflow",
         "How SyncHub passes values between threads."),
    ]),
]


# --- The correction policy, re-stated here only to draw the simulated chart -------------------

def speed_for(error_ms: float) -> float:
    """Same rule and constants as DriftController (enough buffer assumed, no seeks)."""
    if abs(error_ms) <= 20:
        return 1.0
    return 1 + max(-0.03, min(0.03, error_ms / 1000 * 0.1))


def simulate(error_ms: float, seconds: int = 100) -> list[tuple[float, float]]:
    points = []
    for i in range(seconds * 4 + 1):  # one step = 250 ms, like the speed control
        points.append((i / 4, error_ms))
        error_ms -= (speed_for(error_ms) - 1) * 250
    return points


def settle_time(error_ms: float) -> int:
    return round(next(t for t, e in simulate(error_ms, 200) if abs(e) <= 20))


# --- Diagrams ----------------------------------------------------------------------------------

def frame_diagram() -> str:
    s = Svg(920, 235)
    x0, per_s = 60, 118  # x position of 12:00:04, pixels per second

    def x(sec: float) -> float:
        return x0 + (sec - 4) * per_s

    s.parts.append(f'<line x1="{x0}" y1="120" x2="{x(10.9)}" y2="120" stroke="#37474f" stroke-width="2" marker-end="url(#arrow)"/>')
    for sec in range(4, 11):
        s.parts.append(f'<line x1="{x(sec)}" y1="114" x2="{x(sec)}" y2="126" stroke="#37474f" stroke-width="1.5"/>')
        s.text(x(sec), 142, f"12:00:{sec:02d}")

    def mark(sec, y, title, sub, color):
        s.parts.append(f'<line x1="{x(sec)}" y1="{y + 24 if y < 120 else y - 16}" x2="{x(sec)}" y2="120" stroke="{color}" stroke-width="2"/>'
                       f'<circle cx="{x(sec)}" cy="120" r="6" fill="{color}" stroke="#fff" stroke-width="2"/>')
        s.text(x(sec), y, title, "big")
        s.text(x(sec), y + 15, sub)

    mark(5.5, 35, "Phone B", "shows frame 05.500", "#f47230")
    mark(6.2, 185, "Phone A", "shows frame 06.200", "#257de0")
    mark(6.0, 72, "Target", "frame 06.000", "#263238")
    mark(10.0, 35, "Now", "on the server clock", "#263238")
    s.parts.append(f'<line x1="{x(6.0) + 45}" y1="96" x2="{x(10) - 6}" y2="96" stroke="#37474f" stroke-width="1.4" stroke-dasharray="5 4" marker-end="url(#arrow)"/>')
    s.text((x(6.0) + x(10)) / 2 + 20, 88, "room target: 4.0 s behind now")
    s.text(x(8.3), 190, "frame capture time, from the stream itself")
    return s.render()


def component_diagram() -> str:
    s = Svg(920, 430)
    s.group(10, 10, 640, 410, "Your phone", "app")
    s.group(690, 10, 220, 410, "Network", "server")
    s.box("room", 380, 50, 245, 62, "RoomClient", "ping, drift report, posts", "shared")
    s.box("clock", 60, 50, 220, 62, "ClockSync", "best clock offset of last 8 pings", "shared")
    s.box("hub", 380, 170, 245, 62, "SyncHub", "holds reference and drift", "shared")
    s.box("speed", 60, 170, 220, 62, "SyncLivePlayback-", "SpeedControl (every 250 ms)", "app")
    s.box("drift", 60, 280, 220, 50, "DriftController", "error in, speed or seek out", "shared")
    s.box("coord", 380, 280, 245, 50, "LiveSyncCoordinator", "seeks when error is 2 s or more", "app")
    s.box("exo", 200, 360, 300, 48, "ExoPlayer", "plays, knows each frame's capture time", "app")
    s.box("server", 710, 50, 180, 62, "Room server", "shared clock + relay", "server")
    s.box("origin", 710, 353, 180, 62, "Stream server", "video + capture times", "ext")
    s.arrow("room", "server", "ping / pong", both=True, ly=-8)
    s.arrow("room", "clock", "pong times", ly=-8)
    s.arrow("room", "hub", "clock offset + target", lx=66)
    s.arrow("hub", "speed", "reference / drift", both=True, ly=-8)
    s.arrow("speed", "drift", "", both=True)
    s.arrow("hub", "coord", "drift", lx=20)
    s.arrow("coord", "exo", "seek", lx=24, ly=4)
    s.path([(60, 201), (35, 201), (35, 384), (198, 384)], "", False)
    s.text(110, 376, "playback speed")
    s.arrow("origin", "exo", "HLS / DASH", ly=-8)
    return s.render()


def ping_diagram() -> str:
    s = Svg(920, 250)
    s.text(110, 48, "Phone clock", "big")
    s.text(110, 208, "Server clock", "big")
    for y in (60, 190):
        s.parts.append(f'<line x1="180" y1="{y}" x2="860" y2="{y}" stroke="#90a4ae" stroke-width="2"/>')
    s.parts.append('<line x1="260" y1="60" x2="500" y2="188" stroke="#1565c0" stroke-width="2" marker-end="url(#arrow)"/>'
                   '<line x1="500" y1="190" x2="740" y2="62" stroke="#e65100" stroke-width="2" marker-end="url(#arrow)"/>'
                   '<line x1="500" y1="60" x2="500" y2="190" stroke="#607d8b" stroke-dasharray="4 4"/>')
    s.text(260, 46, "t0 = 1000", "big")
    s.text(500, 46, "midpoint = 1040", "big")
    s.text(740, 46, "t1 = 1080", "big")
    s.text(500, 212, "s = 1560", "big")
    s.text(330, 140, "Ping(t0)")
    s.text(675, 140, "Pong(t0, s)")
    s.text(500, 238, "offset = 1560 − 1040 = +520 ms: the server clock is 520 ms ahead of this phone")
    return s.render()


def drift_chart() -> str:
    s = Svg(920, 330)
    left, top, w, h = 70, 30, 800, 240

    def x(t):
        return left + t / 100 * w

    def y(e):
        return top + (2000 - e) / 3000 * h

    for e in (2000, 1000, 0, -1000):
        s.parts.append(f'<line x1="{left}" y1="{y(e):.1f}" x2="{left + w}" y2="{y(e):.1f}" stroke="{"#90a4ae" if e == 0 else "#e3e8ec"}"/>')
        s.text(left - 32, y(e) + 4, f"{e:+,}" if e else "0")
    for t in range(0, 101, 20):
        s.text(x(t), top + h + 20, f"{t} s")
    for start, color in ((1800, "#257de0"), (-900, "#f47230")):
        pts = " ".join(f"{x(t):.1f},{y(e):.1f}" for t, e in simulate(start))
        s.parts.append(f'<polyline points="{pts}" fill="none" stroke="{color}" stroke-width="2.5"/>'
                       f'<circle cx="{x(0)}" cy="{y(start):.1f}" r="5" fill="{color}" stroke="#fff" stroke-width="2"/>')
    s.text(x(40), y(1500), "Phone that starts 1.8 s behind (plays faster)", "big")
    s.text(x(40), y(-700), "Phone that starts 0.9 s ahead (plays slower)", "big")
    s.text(x(76), y(260), "both end inside ±20 ms", "al")
    s.text(left + w / 2, top + h + 46, "Seconds after joining. Vertical axis: error in ms (+ behind the target, − ahead of it)")
    return s.render()


# --- Content -----------------------------------------------------------------------------------

def refs_html() -> str:
    out = []
    for group, items in REFS:
        rows = "".join(f'<li><a href="{url}">{title}</a><br><span class="url">{url}</span><br>{why}</li>' for title, url, why in items)
        out.append(f"<h3>{group}</h3><ul class='refs'>{rows}</ul>")
    return "".join(out)


def build_html() -> str:
    body = f"""
<h1>How NobarNoDelay keeps viewers in sync</h1>
<p class="lead">Phones never talk to each other about playback, and no phone is the leader. Each phone answers one
question by itself: <b>"Am I showing the frame that was captured exactly 4 seconds ago?"</b> If every phone makes
that true, using the same clock, they all show the same frame.</p>

<p>That takes three things, and the rest of this document explains each one:</p>
{table(["Need", "Technique", "Where in the code"], [
    ["The same clock on every phone", "Ping the room server and estimate the clock difference", "<code>ClockSync</code>, <code>RoomClient</code>"],
    ["The capture time of the frame on screen", "Read the timestamp carried inside the stream", "ExoPlayer, <code>SyncLivePlaybackSpeedControl</code>"],
    ["A way to move toward the target", "Play up to 3% faster or slower; seek if far off", "<code>DriftController</code>, <code>LiveSyncCoordinator</code>"],
])}

<h2>1. The problem</h2>
<p>A live stream reaches phones as small downloaded pieces. Each player chooses how much to buffer before it starts,
and falls further behind each time it stalls. Two phones on the same link can therefore be seconds apart, and the
friend who is ahead spoils the goal in the chat.</p>
{note("<b>What this does not do.</b> It does not make the stream faster. Everyone is still about 4 seconds behind "
      "the real event. Sync removes the difference <i>between viewers</i>, not the delay from the broadcaster.")}

<h2>2. The core idea, with numbers</h2>
<p>Suppose the server clock says 12:00:10.000 and the room target is 4000 ms. The right frame is the one captured at
12:00:06.000.</p>
{frame_diagram()}
{table(["", "Phone A", "Phone B"], [
    ["Its own clock is wrong by", "300 ms fast (10.300)", "500 ms slow (09.500)"],
    ["Frame on screen", "06.200", "05.500"],
    ["Live offset by its own clock", "10.300 − 06.200 = 4100 ms", "09.500 − 05.500 = <b>4000 ms</b>"],
    ["Clock offset (server − phone)", "−300 ms", "+500 ms"],
    ["Live offset by the server clock", "4100 − 300 = 3800 ms", "4000 + 500 = <b>4500 ms</b>"],
    ["Error (minus the 4000 target)", "−200 ms: ahead", "+500 ms: behind"],
    ["Correction", "play at 0.98×", "play at 1.03×"],
])}
<p>Look at Phone B. By its own clock it is <i>perfect</i>, yet it is 700 ms behind Phone A. This is why a shared clock
is needed: a target offset alone is not enough. The full formula is:</p>
<div class="formula">error = (phoneNow − frameTime) + (serverClock − phoneClock) − target<br>
&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;= serverNow − frameTime − target</div>
<p>The phone's clock appears twice with opposite signs, so it cancels out. Only values that are the same for everybody
remain.</p>

<h2>3. The components</h2>
{component_diagram()}
<p class="caption">Blue: shared Kotlin Multiplatform code. Green: Android code. Orange: room server. Purple: stream server.</p>
{table(["Component", "Its job in sync"], [
    ["Room server (<code>Room</code>, <code>RoomSession</code>)", "Supplies the shared clock, remembers the room's target, and relays drift reports and posts. It never touches video."],
    ["<code>RoomClient</code>", "Holds the WebSocket. Sends a ping every second and reports this phone's drift every second."],
    ["<code>ClockSync</code>", "Turns ping replies into one number: server clock minus phone clock."],
    ["<code>SyncHub</code>", "Meeting point between the network side and the player side. It holds two thread-safe values: the <i>reference</i> (clock offset and target) and the measured <i>drift</i>."],
    ["<code>SyncLivePlaybackSpeedControl</code>", "Called by ExoPlayer during live playback. Computes the error and returns a speed. Runs on the playback thread."],
    ["<code>DriftController</code>", "The policy: given an error, do nothing, change speed, or seek. Pure logic with no player."],
    ["<code>LiveSyncCoordinator</code>", "Performs the seeks, which must happen on the main thread. Also measures ExoPlayer's own clock correction."],
    ["<code>ReactionTimeline</code>", "Holds reactions and chat until this phone reaches the matching frame."],
])}

<h2>4. Technique one: a shared clock</h2>
<p>The phone sends its time <code>t0</code>. The server replies with its own time <code>s</code>. The phone receives the reply at
<code>t1</code>. Assuming both directions took equally long, the server read its clock halfway between.</p>
{ping_diagram()}
{code(f"{SH}/sync/ClockSync.kt", r"fun onPong\(", doc=False)}
<p><b>How wrong can it be?</b> At worst, all the delay was in one direction, so the error is at most half the round trip:
±40 ms in this example. That leads to the second trick. The class keeps the last 8 samples and trusts the one with the
<b>shortest round trip</b>, because it has the smallest possible error. Averaging would let one slow Wi-Fi reply pull the
result away.</p>
{note("<b>Name it correctly.</b> The code comments call this “the way NTP does”. More precisely, one server "
      "timestamp and half the round trip is <b>Cristian's algorithm</b>; full NTP uses four timestamps. Preferring the "
      "lowest-delay sample out of eight is the part that resembles NTP's clock filter [RFC 5905, section 10].")}

<h2>5. Technique two: knowing which frame is on screen</h2>
<p>Playback position alone ("I am at 35 seconds") is not comparable between phones, because each may have a different
starting point. The stream itself must carry real time. In HLS that is this playlist tag:</p>
<div class="formula">#EXT-X-PROGRAM-DATE-TIME:2026-12-22T12:00:06.000Z</div>
<p>It gives the date and time of the first sample in a segment. ExoPlayer uses it to work out the start time of its live
window, then calculates the live offset: current time minus the time of the current frame. DASH streams carry equivalent
timing in their manifest.</p>
<p>ExoPlayer hands that offset to our class, which applies the formula from section 2:</p>
{code(f"{APP}/playback/SyncLivePlaybackSpeedControl.kt", r"override fun getAdjustedPlaybackSpeed\(", doc=False, max_lines=30)}
<p><b>The <code>playerClockCorrectionMs</code> term.</b> For HLS, ExoPlayer uses the phone's clock and this term is 0 or
close to it. Some DASH streams tell the player where to fetch accurate time (<code>UTCTiming</code>), so ExoPlayer has already
corrected its clock. Adding our offset on top would correct twice, so the existing correction is subtracted first.</p>
{note("<b>Do the stream server and room server need matching clocks?</b> Not for sync. If the stream's timestamps are wrong "
      "by 200 ms, they are wrong by the same 200 ms for everyone, so phones still agree with each other. Only the real "
      "distance from live changes. A very large mismatch is a problem, though: the target frame may not exist in the "
      "stream yet, or may have expired.")}

<h2>6. Technique three: correcting gently</h2>
{table(["Error size", "Action", "Why"], [
    ["20 ms or less", "Play at 1.00×", "Mostly measurement noise. Reacting would change speed constantly."],
    ["20 ms to 2 s", "Speed = 1 + error in seconds × 0.1, limited to 0.97–1.03×", "Small enough to be hard to notice, and no picture jump."],
    ["2 s or more", "Seek straight to the target", "At 3%, only 30 ms is recovered per second, so 10 s would take over 5 minutes."],
])}
{code(f"{SH}/sync/DriftController.kt", r"fun correctionFor\(", doc=False)}
<p>This is a <b>proportional controller</b>: the correction shrinks as the error shrinks, so playback eases into place instead
of overshooting. The 3% limit is reached at 300 ms of error. Above that the error falls in a straight line; below it, the
curve flattens out.</p>
{drift_chart()}
<p class="caption">Simulated from the DriftController rule with perfect measurements; not a recording of real phones. The first
phone settles after about {settle_time(1800)} s, the second after about {settle_time(-900)} s.</p>
<p>Two safety rules sit beside the main rule. The player does not speed up with <b>less than 500 ms buffered</b>, because running out of
video costs more sync than it gains. After a seek there is a <b>4 second cooldown</b>, so the new position can be measured before
another seek is allowed.</p>

<h2>7. The whole sequence when you join a room</h2>
<ol>
<li>The app opens a WebSocket and sends <code>Join</code>. The first member's target (default 4000 ms) becomes the room's target; later
members receive it.</li>
<li>The first ping goes out. Its reply gives the first clock offset, and <code>RoomClient</code> publishes the reference to
<code>SyncHub</code>. Until then, ExoPlayer's default behaviour is used.</li>
<li>While the stream plays, ExoPlayer keeps calling the speed control, which recomputes at most every 250 ms.</li>
<li>If you are 2 s or more off, <code>LiveSyncCoordinator</code> seeks once. The rest is closed with small speed changes.</li>
<li>Pings continue every second, so the clock estimate improves as better samples arrive.</li>
<li>Your drift is reported every second and shown to the room in the stats overlay. This is <b>for display only</b>: no phone
adjusts itself to another phone's drift.</li>
</ol>
{note("<b>Why no leader phone?</b> With a leader, one bad connection would drag everybody along, and the group would need "
      "a new leader whenever that person left. With a common target, a phone that stalls only affects itself and then "
      "catches up. The server also stays small, because it does no video work.")}

<h2>8. Reactions and chat use the same timeline</h2>
<p>A post is stamped with the capture time of the frame its author was watching. The server sends it to everyone at once,
but each phone holds it until its own player reaches that time. The app checks every 100 ms.</p>
{code(f"{SH}/timeline/ReactionTimeline.kt", r"class ReactionTimeline", doc=False, max_lines=14)}
<p>So a friend 300 ms behind you sees "GOAL!" with the goal, not before it. A friend who is <i>ahead</i> has already passed that
frame and sees the post as soon as it arrives. This part needs no clock sync, because it compares frame times with frame times.</p>

<h2>9. What is ours and what is ExoPlayer's?</h2>
<p>ExoPlayer already has live speed control, and our tuning numbers are the same as its
defaults. The new part is <b>what the phones aim at</b>.</p>
{table(["", "ExoPlayer default (Media3 1.11.1)", "NobarNoDelay in a room"], [
    ["Speed range, gain, deadband", "0.97–1.03×, 0.1, 20 ms", "The same"],
    ["Clock", "The phone's own (unless the stream supplies one)", "The room server's, for every phone"],
    ["Target", "Chosen per player; grows by 500 ms after a rebuffer", "One fixed target for the room"],
    ["Recalculates", "At most every 1000 ms", "At most every 250 ms"],
    ["Large error", "Speed change only", "Seeks at 2 s or more"],
])}
<p>The default's growing target is sensible for one viewer, since it avoids more stalls. In a group it would slowly pull phones apart.
Outside a room, our class passes everything to the default controller.</p>

<h2>10. How accurate is it, and where are the limits?</h2>
<p>The largest possible difference between two settled phones comes from adding their individual errors:</p>
{table(["Source", "Per phone", "Two phones, worst case"], [
    ["Deadband", "±20 ms", "40 ms"],
    ["Clock estimate, 40 ms best round trip", "±20 ms", "40 ms"],
    ["<b>Total</b>", "", "<b>80 ms</b>, inside the 100 ms goal"],
    ["Same, with a 100 ms best round trip", "±20 and ±50 ms", "140 ms, outside the goal"],
])}
<p>These are upper bounds; typical results should be smaller. One frame at 30 fps lasts 33 ms, so "same frame" really means "within
a few frames". The totals also exclude screen and audio output delay, which the app does not measure. Bluetooth headphones, for example,
add delay that it cannot see.</p>
{note("<b>Not yet proven.</b> The existing guide records an emulator run (audio-only stream) settling at +19 ms from the target. The "
      "repository has no recorded measurement of two physical phones side by side. Treat 100 ms as the design goal until you have "
      "filmed two phones showing the test pattern's clock.", "warn")}
<h3>Limits visible in the current code</h3>
<ul>
<li><b>The stream must carry capture times.</b> Without them ExoPlayer never calls the live speed control, so there is no sync.</li>
<li><b>No automatic reconnect.</b> If the room connection drops, <code>RoomClient</code> goes to <code>Failed</code> and the reference is cleared, so
playback returns to ExoPlayer's default. The Retry action restarts the player, not the room.</li>
<li><b>Paused phones report old drift.</b> ExoPlayer does not call the speed control while paused, so the last value keeps being sent. After
resuming, the phone measures again and corrects itself.</li>
<li><b>Clock changes take a moment.</b> If the phone's clock is changed while watching, old samples can stay in use for up to about 8 seconds.</li>
<li><b>The target is fixed.</b> A phone whose network cannot sustain 4 s behind live will keep stalling and catching up.</li>
</ul>

<h2>11. Words to know</h2>
{table(["Term", "Meaning"], [
    ["Live offset", "How far behind real time the frame on screen is."],
    ["Target live offset", "The live offset everyone in the room aims for: 4000 ms by default."],
    ["Clock offset", "Server clock minus phone clock."],
    ["Drift / error", "Live offset minus target. Positive means behind, negative means ahead."],
    ["Round-trip time (RTT)", "Time from sending a ping to receiving its reply."],
    ["Deadband", "Range of small errors that are deliberately ignored."],
    ["Live edge", "The newest part of the stream available to download."],
    ["LL-HLS", "Low-Latency HLS: segments are split into short parts so players can stay closer to live."],
])}

<h2>12. References</h2>
<p>If you only read three: Cristian's algorithm, the Media3 live streaming guide, and the source of
<code>DefaultLivePlaybackSpeedControl</code>.</p>
{refs_html()}
<p class="small">Links and Media3 behaviour checked on 22 December 2026 against Media3 1.11.1, the version this project uses.
To rebuild this file: <code>python docs/guide/build_sync_doc.py</code>.</p>
"""
    css = """
@page { size: A4; margin: 16mm 16mm; }
* { box-sizing: border-box; }
body { font: 10.6pt/1.5 'Segoe UI', Arial, sans-serif; color: #1f2933; }
h1 { font-size: 23pt; line-height: 1.2; color: #0d1b2a; border-bottom: 3px solid #1565c0; padding-bottom: 6px; margin: 0 0 12px; }
h2 { font-size: 15pt; color: #12355b; margin: 24px 0 6px; break-after: avoid; }
h3 { font-size: 11.5pt; color: #12355b; margin: 14px 0 4px; break-after: avoid; }
p { orphans: 3; widows: 3; } li { margin: 3px 0; break-inside: avoid; }
.lead { font-size: 12.5pt; }
code { font: 9.2pt Consolas, monospace; background: #f1f5f9; padding: 0 3px; border-radius: 3px; overflow-wrap: anywhere; }
.formula { font: 10pt/1.6 Consolas, monospace; background: #f1f5f9; border-radius: 4px; padding: 8px 12px; margin: 8px 0; break-inside: avoid; }
figure.code { margin: 10px 0; border: 1px solid #d0d7de; border-radius: 6px; overflow: hidden; break-inside: avoid; }
figure.code figcaption { background: #eef2f7; font: 600 9pt 'Segoe UI'; padding: 4px 10px; color: #12355b; }
figure.code .path { font-weight: 400; color: #5b6875; margin-left: 6px; font-size: 7.5pt; }
pre { margin: 0; padding: 8px 10px; font: 8.5pt/1.42 Consolas, monospace; white-space: pre-wrap; background: #fbfcfd; }
.comment { color: #5f6871; font-style: italic; } .string { color: #0a7d32; } .kw { color: #0033b3; font-weight: 600; }
.annot { color: #7d6f0b; } .num { color: #1750eb; }
.note, .warn { padding: 7px 12px; margin: 10px 0; border-radius: 4px; break-inside: avoid; }
.note { background: #e3f2fd; } .warn { background: #fdecea; }
table { border-collapse: collapse; width: 100%; margin: 8px 0 12px; font-size: 9.5pt; break-inside: avoid; }
th { background: #12355b; color: #fff; text-align: left; padding: 5px 7px; }
td { border-bottom: 1px solid #dde3ea; padding: 4px 7px; vertical-align: top; }
svg.diagram { width: 100%; height: auto; margin: 6px 0; break-inside: avoid; }
.caption, .small { font-size: 9pt; color: #52606d; margin-top: 0; }
.refs { padding-left: 18px; } .refs li { margin: 6px 0; } a { color: #1257a5; }
.url { font: 8pt Consolas, monospace; color: #52606d; overflow-wrap: anywhere; }
"""
    return (f"<!DOCTYPE html><html lang='en'><head><meta charset='utf-8'><title>How NobarNoDelay keeps viewers in sync</title>"
            f"<style>{css}</style></head><body>{body}</body></html>")


def main() -> None:
    browser = find_browser()
    if not browser:
        sys.exit("No Edge/Chrome found to print the PDF.")
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as tmp:
        page = Path(tmp) / "sync.html"
        page.write_text(build_html(), encoding="utf-8")
        subprocess.run([browser, "--headless", "--disable-gpu", "--no-pdf-header-footer", f"--print-to-pdf={OUT_PDF}", page.as_uri()],
                       check=True, timeout=120)
    print(f"PDF: {OUT_PDF}")


if __name__ == "__main__":
    main()
