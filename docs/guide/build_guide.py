"""Builds docs/NobarNoDelay-Guide.pdf: the learning guide for this repo.

Code excerpts are read from the real source files at build time, so the guide always matches the
code. Only the Python standard library is needed; Microsoft Edge (or Chrome) prints the HTML to PDF.

    python docs/guide/build_guide.py
"""
from __future__ import annotations

import html
import math
import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT_HTML = ROOT / "docs" / "guide" / "guide.html"
OUT_PDF = ROOT / "docs" / "NobarNoDelay-Guide.pdf"

APP = "app/src/main/java/com/victordaud/nobarnodelay"
SH = "shared/src/commonMain/kotlin/com/victordaud/shared"
SRV = "server/src/main/kotlin/com/victordaud/server"


# ----------------------------------------------------------------------------------------------
# Code excerpts
# ----------------------------------------------------------------------------------------------

def excerpt(path: str, start: str, *, doc: bool = True, max_lines: int = 60, until: str | None = None) -> str:
    """Returns the Kotlin block starting at the first line matching `start`.

    The block ends when brackets balance and the next line doesn't continue the expression, at a
    line matching `until`, or after max_lines. With doc=True the comment/annotation lines directly
    above the start line are included too.
    """
    lines = (ROOT / path).read_text(encoding="utf-8").splitlines()
    idx = next((i for i, line in enumerate(lines) if re.search(start, line)), None)
    if idx is None:
        raise SystemExit(f"Excerpt anchor not found: {start!r} in {path}")
    first = idx
    if doc:
        j = idx - 1
        while j >= 0 and lines[j].strip().startswith(("*", "/*", "//", "@")):
            j -= 1
        first = j + 1
    out = lines[first:idx]
    depth = 0
    for i in range(idx, len(lines)):
        line = lines[i]
        out.append(line)
        if until and re.search(until, line):
            break
        if len(out) - (idx - first) >= max_lines:
            out.append("    // ... (see the file for the rest)")
            break
        code_part = re.sub(r'"(\\.|[^"\\])*"', '""', line.split("//")[0])
        depth += sum(code_part.count(c) for c in "({[") - sum(code_part.count(c) for c in ")}]")
        if until or depth > 0:
            continue
        stripped = code_part.rstrip()
        nxt = next((l.strip() for l in lines[i + 1:] if l.strip()), "")
        continues = stripped.endswith(("(", ",", "=", "{", "->", ".", "?:", "&&", "||")) or nxt.startswith(
            (".", "?.", "?:", ")", "&&", "||", "get(")
        )
        if not continues:
            break
    indent = min((len(l) - len(l.lstrip()) for l in out if l.strip()), default=0)
    return "\n".join(l[indent:] for l in out)


KEYWORDS = (
    "abstract|actual|annotation|as|break|by|catch|class|companion|const|continue|data|do|else|enum|expect|"
    "false|final|finally|for|fun|get|if|import|in|inline|interface|internal|is|lateinit|null|object|open|"
    "operator|out|override|package|private|protected|public|return|sealed|set|super|suspend|this|throw|"
    "true|try|typealias|val|var|vararg|when|where|while|reified"
)
TOKEN = re.compile(
    r'(?P<comment>//[^\n]*|/\*.*?\*/)'
    r'|(?P<string>"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*")'
    r'|(?P<annot>@[A-Za-z_][\w.]*)'
    rf'|(?P<kw>\b(?:{KEYWORDS})\b)'
    r'|(?P<num>\b\d[\d_]*L?\b)',
    re.S,
)


def highlight(code: str) -> str:
    out, pos = [], 0
    for m in TOKEN.finditer(code):
        out.append(html.escape(code[pos:m.start()]))
        out.append(f'<span class="{m.lastgroup}">{html.escape(m.group())}</span>')
        pos = m.end()
    out.append(html.escape(code[pos:]))
    return "".join(out)


def code(path: str, start: str, caption: str | None = None, **kw) -> str:
    src = excerpt(path, start, **kw)
    label = caption or path.split("/")[-1]
    return f'<figure class="code"><figcaption>{html.escape(label)} <span class="path">{html.escape(path)}</span></figcaption><pre>{highlight(src)}</pre></figure>'


def raw_code(src: str, caption: str = "", lang: str = "") -> str:
    body = highlight(src) if lang == "kotlin" else html.escape(src)
    cap = f"<figcaption>{html.escape(caption)}</figcaption>" if caption else ""
    return f'<figure class="code">{cap}<pre>{body}</pre></figure>'


def idiom(title: str, body: str) -> str:
    return f'<div class="idiom"><div class="idiom-title">Kotlin idiom · {title}</div>{body}</div>'


def note(body: str, kind: str = "note") -> str:
    return f'<div class="{kind}">{body}</div>'


# ----------------------------------------------------------------------------------------------
# SVG diagrams
# ----------------------------------------------------------------------------------------------

COLORS = {
    "app": ("#e8f5e9", "#2e7d32"),
    "shared": ("#e3f2fd", "#1565c0"),
    "server": ("#fff3e0", "#e65100"),
    "ext": ("#f3e5f5", "#6a1b9a"),
    "plain": ("#ffffff", "#455a64"),
}


class Svg:
    def __init__(self, w: int, h: int):
        self.w, self.h, self.parts, self.boxes = w, h, [], {}

    def group(self, x, y, w, h, title, kind):
        fill, stroke = COLORS[kind]
        self.parts.append(
            f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="14" fill="{fill}" stroke="{stroke}" '
            f'stroke-width="1.5" stroke-dasharray="6 4"/>'
            f'<text x="{x + 12}" y="{y + 22}" class="gt" fill="{stroke}">{html.escape(title)}</text>'
        )

    def box(self, key, x, y, w, h, title, sub="", kind="plain"):
        fill, stroke = COLORS[kind]
        self.boxes[key] = (x, y, w, h)
        lines = [f'<text x="{x + w / 2}" y="{y + (h / 2 if not sub else h / 2 - 6)}" class="bt">{html.escape(title)}</text>']
        for i, s in enumerate(sub.split("\n") if sub else []):
            lines.append(f'<text x="{x + w / 2}" y="{y + h / 2 + 11 + i * 13}" class="bs">{html.escape(s)}</text>')
        self.parts.append(
            f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="8" fill="#fff" stroke="{stroke}" stroke-width="1.6"/>'
            + "".join(lines)
        )

    @staticmethod
    def _edge(box, tx, ty):
        x, y, w, h = box
        cx, cy = x + w / 2, y + h / 2
        dx, dy = tx - cx, ty - cy
        if dx == 0 and dy == 0:
            return cx, cy
        scale = min((w / 2) / abs(dx) if dx else math.inf, (h / 2) / abs(dy) if dy else math.inf)
        return cx + dx * scale, cy + dy * scale

    def arrow(self, a, b, label="", dashed=False, both=False, color="#37474f", lx=0, ly=0):
        ax, ay, aw, ah = self.boxes[a]
        bx, by, bw, bh = self.boxes[b]
        x1, y1 = self._edge(self.boxes[a], bx + bw / 2, by + bh / 2)
        x2, y2 = self._edge(self.boxes[b], ax + aw / 2, ay + ah / 2)
        dash = ' stroke-dasharray="5 4"' if dashed else ""
        start = ' marker-start="url(#arrowS)"' if both else ""
        self.parts.append(
            f'<line x1="{x1:.1f}" y1="{y1:.1f}" x2="{x2:.1f}" y2="{y2:.1f}" stroke="{color}" stroke-width="1.6"{dash}'
            f' marker-end="url(#arrow)"{start}/>'
        )
        if label:
            mx, my = (x1 + x2) / 2 + lx, (y1 + y2) / 2 + ly
            self.parts.append(
                f'<text x="{mx:.1f}" y="{my:.1f}" class="al" paint-order="stroke" stroke="#fff" stroke-width="4">{html.escape(label)}</text>'
            )

    def path(self, points, label="", dashed=False, lx=0, ly=-6):
        dash = ' stroke-dasharray="5 4"' if dashed else ""
        pts = " ".join(f"{x},{y}" for x, y in points)
        self.parts.append(f'<polyline points="{pts}" fill="none" stroke="#37474f" stroke-width="1.6"{dash} marker-end="url(#arrow)"/>')
        if label:
            (x1, y1), (x2, y2) = points[len(points) // 2 - 1], points[len(points) // 2]
            self.parts.append(
                f'<text x="{(x1 + x2) / 2 + lx}" y="{(y1 + y2) / 2 + ly}" class="al" paint-order="stroke" stroke="#fff" stroke-width="4">{html.escape(label)}</text>'
            )

    def text(self, x, y, s, cls="al"):
        self.parts.append(f'<text x="{x}" y="{y}" class="{cls}">{html.escape(s)}</text>')

    def render(self) -> str:
        defs = (
            '<defs><marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">'
            '<path d="M0,0 L10,5 L0,10 z" fill="#37474f"/></marker>'
            '<marker id="arrowS" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">'
            '<path d="M0,0 L10,5 L0,10 z" fill="#37474f"/></marker></defs>'
        )
        style = (
            "<style>.gt{font:700 14px 'Segoe UI',sans-serif}.bt{font:600 12.5px 'Segoe UI',sans-serif;text-anchor:middle;fill:#263238}"
            ".bs{font:11px 'Segoe UI',sans-serif;text-anchor:middle;fill:#546e7a}.al{font:italic 11px 'Segoe UI',sans-serif;"
            "text-anchor:middle;fill:#37474f}.big{font:700 13px 'Segoe UI',sans-serif;text-anchor:middle;fill:#263238}</style>"
        )
        return f'<svg viewBox="0 0 {self.w} {self.h}" xmlns="http://www.w3.org/2000/svg" class="diagram">{style}{defs}{"".join(self.parts)}</svg>'


def architecture_diagram() -> str:
    s = Svg(920, 690)
    # Module containers
    s.group(10, 10, 330, 620, ":app  (Android)", "app")
    s.group(360, 10, 330, 620, ":shared  (Kotlin Multiplatform)", "shared")
    s.group(710, 10, 200, 390, ":server  (Ktor, JVM)", "server")
    s.group(710, 420, 200, 210, "External", "ext")

    # :app
    s.box("ui", 30, 45, 290, 58, "Compose UI", "HomeScreen · WatchScreen · NavHost\nMainActivity (picture-in-picture)", "app")
    s.box("koin", 30, 125, 290, 44, "Koin AppModule", "wires Android + shared objects", "app")
    s.box("mcp", 30, 190, 290, 50, "MediaControllerPlayer", "implements PlayerController", "app")
    s.group(22, 262, 306, 360, "PlaybackService (MediaSessionService)", "app")
    s.box("exo", 40, 296, 270, 50, "ExoPlayer", "PlayerFactory: LoadControl + ABR", "app")
    s.box("speed", 40, 372, 270, 50, "SyncLivePlaybackSpeedControl", "playback thread · speed 0.97–1.03×", "app")
    s.box("coord", 40, 446, 270, 50, "LiveSyncCoordinator", "main thread · seeks · clock fix", "app")
    s.box("qoe", 40, 520, 270, 50, "QoeTracker", "AnalyticsListener", "app")
    s.box("session", 40, 584, 270, 30, "MediaSession → notification / lock screen", "", "app")

    # :shared  (left half x380-520, right half x530-670)
    s.box("vm", 380, 45, 290, 58, "WatchViewModel · HomeViewModel", "one immutable UiState via StateFlow", "shared")
    s.box("pc", 380, 125, 290, 44, "PlayerController (interface)", "no Media3 types in shared code", "shared")
    s.box("room", 380, 190, 290, 50, "RoomClient + RoomTransport", "join · ping loop · drift loop · posts", "shared")
    s.box("clock", 530, 280, 140, 50, "ClockSync", "NTP-style offset", "shared")
    s.box("hub", 380, 372, 140, 50, "SyncHub", "reference ↓ drift ↑", "shared")
    s.box("timeline", 530, 372, 140, 50, "ReactionTimeline", "hold until reached", "shared")
    s.box("drift", 380, 446, 140, 50, "DriftController", "speed / seek policy", "shared")
    s.box("expect", 530, 446, 140, 50, "expect / actual", "clock · HTTP engine", "shared")
    s.box("qacc", 380, 520, 140, 50, "QoeAccumulator", "startup · rebuffers", "shared")
    s.box("proto", 530, 520, 140, 50, "Protocol", "@Serializable messages", "shared")

    # :server
    s.box("main", 725, 45, 170, 50, "Main.kt", "embeddedServer(CIO)\n/ws  ·  /health", "server")
    s.box("rsess", 725, 120, 170, 50, "RoomSession", "one per WebSocket", "server")
    s.box("rooms", 725, 195, 170, 50, "Room · RoomRegistry", "Mutex-guarded members", "server")
    s.box("srvproto", 725, 300, 170, 44, "uses :shared Protocol", "(JVM target)", "server")

    # External
    s.box("origin", 725, 455, 170, 58, "Stream origin", "MediaMTX LL-HLS / DASH\n(EXT-X-PROGRAM-DATE-TIME)", "ext")
    s.box("drm", 725, 548, 170, 50, "Widevine licence server", "Media3 demo samples", "ext")

    s.arrow("ui", "vm", "events ↑ / UiState ↓", both=True, ly=-6)
    s.arrow("vm", "pc", "")
    s.arrow("mcp", "pc", "implements", dashed=True, ly=-4)
    s.arrow("koin", "mcp", "")
    s.arrow("mcp", "exo", "MediaController", lx=55)
    s.arrow("room", "hub", "clock offset + target", lx=-2, ly=-30)
    s.arrow("room", "clock", "", dashed=True)
    s.arrow("hub", "speed", "reference / drift", both=True, ly=-6)
    s.arrow("speed", "drift", "", dashed=True)
    s.arrow("coord", "hub", "", dashed=True)
    s.arrow("qoe", "qacc", "", dashed=True)
    s.arrow("room", "rsess", "WebSocket JSON", both=True, ly=-6)
    s.arrow("main", "rsess", "")
    s.arrow("rsess", "rooms", "")
    s.arrow("srvproto", "rsess", "", dashed=True)
    # Media traffic, routed around the bottom of the diagram.
    s.path([(40, 321), (18, 321), (18, 655), (700, 655), (700, 484), (723, 484)], "HLS / DASH segments", ly=-6)
    s.path([(40, 335), (24, 335), (24, 648), (706, 648), (706, 573), (723, 573)], dashed=True)
    s.text(470, 676, "licence requests (DRM) · dashed")
    return s.render()


def sync_loop_diagram() -> str:
    s = Svg(920, 520)
    cx, cy, r = 460, 255, 185
    steps = [
        ("1  Ping", "RoomClient sends its clock t0\nevery 1 s", "shared"),
        ("2  Pong", "server adds its clock s;\nphone receives at t1", "server"),
        ("3  ClockSync", "offset = s − (t0 + rtt/2)\nkeep the lowest-rtt sample", "shared"),
        ("4  SyncHub.reference", "(clockOffset, target 4000 ms)\npublished as a StateFlow", "shared"),
        ("5  Speed control", "error = liveOffset − fix + offset − target\nDriftController → speed", "app"),
        ("6  SyncHub.drift", "reported to the room;\nseek if |error| > 2 s", "app"),
    ]
    keys = []
    for i, (title, sub, kind) in enumerate(steps):
        ang = -math.pi / 2 + i * 2 * math.pi / len(steps)
        w, h = 250, 64
        x, y = cx + r * 1.32 * math.cos(ang) - w / 2, cy + r * math.sin(ang) - h / 2
        s.box(f"s{i}", round(x), round(y), w, h, title, sub, kind)
        keys.append(f"s{i}")
    for i in range(len(keys)):
        s.arrow(keys[i], keys[(i + 1) % len(keys)])
    s.text(cx, cy - 10, "Every phone aims at the SAME target", "big")
    s.text(cx, cy + 10, "measured on the SAME (server) clock", "big")
    s.text(cx, cy + 34, "→ they converge on the same frame")
    return s.render()


def layers_diagram() -> str:
    s = Svg(920, 250)
    s.box("v", 20, 90, 160, 60, "Compose screen", "draws UiState", "app")
    s.box("m", 230, 90, 180, 60, "ViewModel (shared)", "StateFlow<UiState>", "shared")
    s.box("i", 460, 30, 200, 56, "PlayerController", "interface (shared)", "shared")
    s.box("r", 460, 150, 200, 56, "RoomClient", "shared, Ktor WebSocket", "shared")
    s.box("e", 710, 30, 190, 56, "MediaControllerPlayer", "→ ExoPlayer in service", "app")
    s.box("srv", 710, 150, 190, 56, "Room server", "Ktor", "server")
    s.arrow("v", "m", "onEvent(…)", ly=-8)
    s.arrow("m", "i", "")
    s.arrow("m", "r", "")
    s.arrow("e", "i", "implements", dashed=True, ly=-6)
    s.arrow("r", "srv", "JSON", both=True, ly=-6)
    s.text(320, 185, "state flows down, events flow up (UDF)")
    return s.render()


# ----------------------------------------------------------------------------------------------
# Content
# ----------------------------------------------------------------------------------------------

def table(headers, rows, cls="") -> str:
    th = "".join(f"<th>{h}</th>" for h in headers)
    trs = "".join("<tr>" + "".join(f"<td>{c}</td>" for c in row) + "</tr>" for row in rows)
    return f'<table class="{cls}"><thead><tr>{th}</tr></thead><tbody>{trs}</tbody></table>'


def build_html() -> str:
    S = []  # sections
    add = S.append

    # Cover ------------------------------------------------------------------------------------
    add(f"""
<section class="cover">
  <div class="kicker">Learning guide</div>
  <h1 class="title">NobarNoDelay</h1>
  <p class="tagline">No delay between you and your friends.</p>
  <p class="lead">A synced live co-watching app for Android, built with Kotlin, Kotlin Multiplatform,
  Jetpack Compose and Media3 ExoPlayer. This guide explains how the finished app works, piece by piece,
  and gives you a step-by-step plan to rebuild it yourself.</p>
  <div class="cover-grid">
    <div><b>Part 1</b> The big picture and architecture</div>
    <div><b>Part 2</b> Code walkthrough: shared, server, Android</div>
    <div><b>Part 3</b> Testing, tooling, and lessons learned</div>
    <div><b>Part 4</b> Step-by-step rebuild plan</div>
  </div>
  <p class="small">Every code excerpt in this guide is read from the repository when the guide is built
  (<code>python docs/guide/build_guide.py</code>), so it matches the code you have.</p>
</section>""")

    # How to use ------------------------------------------------------------------------------
    add("""
<section>
<h1>How to use this guide</h1>
<p>You learn best by rebuilding, so the guide works in two passes:</p>
<ol>
  <li><b>Read Parts 1–3 with the repo open.</b> For each file, read the explanation here, then the whole
  file in Android Studio. The yellow <i>Kotlin idiom</i> boxes compare Kotlin features with the Java you
  already know.</li>
  <li><b>Rebuild with Part 4.</b> Start a fresh branch (or a new folder) and follow the milestones in order.
  Each milestone says which files to write, what to test, and how to know you're done. Look at the
  reference code only when you're stuck. Then compare your version with it, and ask Claude to review.</li>
</ol>
<h2>Repository map</h2>
""" + table(["Path", "What lives there"], [
        ["<code>shared/</code>", "Kotlin Multiplatform module (Android, JVM, iOS). Protocol, clock sync, drift policy, room client, reaction timeline, QoE maths, ViewModels."],
        ["<code>app/</code>", "Android app. Media3 player in a <code>MediaSessionService</code>, sync speed control, QoE tracking, Compose UI, Koin, picture-in-picture."],
        ["<code>server/</code>", "Ktor WebSocket room server. Reuses the protocol from <code>:shared</code> (JVM target)."],
        ["<code>scripts/</code>", "<code>dev-stream.ps1</code> (fake live channel, single or ABR ladder), <code>room-server.ps1</code>."],
        ["<code>deploy/</code>", "Docker Compose + Caddy + MediaMTX config for a demo VPS (LL-HLS, HTTPS, publish auth)."],
        ["<code>config/detekt/</code>, <code>.editorconfig</code>", "Static analysis rules (detekt, ktlint)."],
        [".github/workflows/build.yml", "CI: ktlint, detekt, lint, tests + coverage, debug APK and server build."],
    ]) + "</section>")

    # Part 1 -----------------------------------------------------------------------------------
    add(f"""
<section>
<div class="part">Part 1</div>
<h1>The big picture</h1>
<h2>The problem</h2>
<p>When friends watch the same live stream on their own phones, each player decides by itself how far
behind live to play. One phone may be 3 s behind the broadcaster, another 9 s. The goal reaches one friend
6 seconds before the other, and the group chat spoils it.</p>
<p>NobarNoDelay doesn't make live streaming itself faster: Low-Latency HLS is still 2–5 s behind the
broadcaster. It removes the <b>difference between viewers</b>. Every phone in a room plays the same frame
within roughly 100 ms (in testing it settles within the ±20 ms deadband).</p>
<h2>Three ideas make it work</h2>
<ol>
<li><b>A shared clock.</b> Phone clocks disagree by up to seconds (the test emulator was 927 ms off). Each
phone measures its offset to the room server's clock with NTP-style pings, so all phones can talk about
"time" in the same units.</li>
<li><b>A shared target.</b> The room has one <i>target live offset</i> (4000 ms). For a live stream,
ExoPlayer knows the wall-clock time each frame was captured (from <code>EXT-X-PROGRAM-DATE-TIME</code>).
So each phone can compute "how far behind live am I, on the server clock?" and compare it with the target.</li>
<li><b>Gentle correction.</b> A phone that's behind plays up to 3% faster; one that's ahead plays up to 3%
slower. Nobody notices 3%, and it fixes 30 ms of drift per second. Only a large error (more than 2 s)
triggers a seek.</li>
</ol>
<p>Reactions and chat reuse the same timeline. A post is stamped with the stream position it belongs to
(the frame's wall-clock time). Receivers hold it until their own player reaches that position.</p>
<h2>Architecture</h2>
{architecture_diagram()}
<p class="caption">Figure 1. Modules and the main objects. Green: Android (<code>:app</code>). Blue:
Kotlin Multiplatform (<code>:shared</code>). Orange: server. Dashed arrows: "uses" or "implements".</p>
</section>

<section>
<h2>MVVM + unidirectional data flow</h2>
{layers_diagram()}
<p class="caption">Figure 2. A screen draws one immutable <code>UiState</code> and sends events up. The
ViewModel only depends on interfaces, so it can live in shared code and be tested without a device.</p>
<p>The rules, which every screen follows:</p>
<ul>
<li>Each screen has <b>one</b> <code>data class XxxUiState</code>, exposed as <code>StateFlow&lt;XxxUiState&gt;</code>.</li>
<li>The UI never changes state directly: it calls <code>viewModel.onEvent(XxxEvent.Something)</code>.</li>
<li>The composable is split in two. A <i>Route</i> gets the ViewModel and collects state. A stateless
<i>Screen</i> takes <code>(state, onEvent)</code>, which makes it trivial to preview.</li>
<li>ViewModels never own the player. ExoPlayer lives in <code>PlaybackService</code>, and the UI side reaches
it through a <code>MediaController</code>. That's why playback survives rotation, the Home button,
picture-in-picture and the lock screen.</li>
</ul>
<h2>Which thread runs what</h2>
""" + table(["Thread", "What runs there", "How it talks to the others"], [
        ["Main", "Compose UI, both ViewModels (ticker every 100 ms), MediaController, <code>LiveSyncCoordinator</code>, <code>QoeTracker</code> callbacks", "Collects StateFlows"],
        ["ExoPlayer playback thread", "Loading, decoding, and <code>SyncLivePlaybackSpeedControl.getAdjustedPlaybackSpeed()</code>", "Reads <code>SyncHub.reference</code>, writes <code>SyncHub.drift</code>; reads a <code>@Volatile</code> clock correction"],
        ["Dispatchers.Default", "<code>RoomClient</code>: WebSocket receive loop, ping loop, drift-report loop", "Writes <code>SyncHub.reference</code>, reads <code>SyncHub.drift</code>"],
        ["Server (Ktor CIO)", "One coroutine per WebSocket plus an outbox sender", "Room state guarded by a <code>Mutex</code>"],
    ]) + """
<p><code>SyncHub</code> is the meeting point: two <code>MutableStateFlow</code>s, which are thread-safe, so
the room connection and the player never reference each other directly.</p>
</section>

<section>
<h2>One sync cycle</h2>
""" + sync_loop_diagram() + """
<p class="caption">Figure 3. The sync loop runs continuously. Steps 1–4 run about once per second. Step 5
runs every 250 ms on ExoPlayer's playback thread.</p>
<h3>The numbers from a real run (emulator, audio-only stream)</h3>
""" + table(["Time", "Drift", "Speed", "What happened"], [
        ["join", "+789 ms", "1.03×", "Started behind the 4000 ms target; speed clamped at +3%"],
        ["+20 s", "+587 ms", "1.03×", "Closing about 30 ms per second, exactly what 3% gives"],
        ["+40 s", "+19 ms", "1.00×", "Inside the ±20 ms deadband: normal speed"],
        ["rejoin ahead", "−427 ms", "0.97×", "Joining ahead of target slows down instead"],
    ]) + "</section>")

    # Part 2: shared ---------------------------------------------------------------------------
    add(f"""
<section>
<div class="part">Part 2</div>
<h1>Code walkthrough · <code>:shared</code></h1>
<p>Start here. Everything in <code>commonMain</code> is plain Kotlin with no Android or Media3 imports, so
it runs on Android, the JVM server and iOS, and it's covered by fast JVM unit tests.</p>

<h2>2.1 The wire protocol</h2>
<p>App and server exchange JSON over a WebSocket. Both compile the same <code>Messages.kt</code>, so they
can't drift apart. Messages are <b>sealed interfaces</b>: the compiler knows every possible message type.</p>
{code(f"{SH}/protocol/Messages.kt", r"^sealed interface ClientMessage", max_lines=48)}
{idiom("sealed interface + data class", """<p>A <code>sealed interface</code> is a closed set of subtypes, all declared in the same module. It's
like a Java <code>sealed interface ... permits</code>. A <code>when</code> over it must handle every case, or
it won't compile. <code>data class</code> gives you <code>equals/hashCode/toString/copy</code> for free:
a Java record, plus <code>copy()</code>.</p><p><code>@SerialName("ping")</code> sets the value of the
<code>"type"</code> field. The generated JSON is <code>{"type":"ping","clientSendMs":42}</code>.</p>""")}
{code(f"{SH}/protocol/Messages.kt", r"^val ProtocolJson", caption="One Json configuration for both sides")}
<p><code>ignoreUnknownKeys = true</code> means an older app can still read messages from a newer server
that added fields. That matters as soon as you ship more than one version.</p>
</section>

<section>
<h2>2.2 Time: <code>EpochClock</code> and <code>expect</code>/<code>actual</code></h2>
{code(f"{SH}/time/EpochClock.kt", r"^fun interface EpochClock", max_lines=30)}
{idiom("fun interface · companion object · expect/actual", """<p><code>fun interface</code> is a single-method interface you can build from a lambda:
<code>EpochClock {{ 1000L }}</code>. Tests use that to control time.</p><p>A <code>companion object</code>
holds what Java would make <code>static</code>: here, <code>EpochClock.System</code>.</p><p><code>expect fun</code>
declares an API in common code. Each platform supplies an <code>actual fun</code> in androidMain, jvmMain or
iosMain. The iOS version calls <code>NSDate</code>. This is KMP's version of "an interface with one
implementation per platform", resolved at compile time.</p>""")}

<h2>2.3 <code>ClockSync</code>: how far is my clock from the server's?</h2>
{code(f"{SH}/sync/ClockSync.kt", r"^class ClockSync", max_lines=45)}
<p>The maths: if the network delay is the same in both directions, the server read its clock halfway
through the round trip, at device time <code>t0 + rtt/2</code>. So
<code>offset = s − (t0 + rtt/2)</code>. That assumption can be wrong by at most <code>rtt/2</code>, so the
sample with the smallest round trip is the most trustworthy. We keep the last 8 samples and use the
best one. One slow Wi-Fi round trip can't move the estimate.</p>
{idiom("ArrayDeque, minByOrNull, coerceAtLeast", """<p>Kotlin's standard library has the collection helpers you'd write by hand in Java:
<code>minByOrNull {{ it.rttMs }}</code> returns the element with the smallest key, or null if empty.
<code>coerceAtLeast(0)</code> is <code>Math.max(x, 0)</code>. A property with a custom <code>get()</code>
(<code>val offsetMs: Long? get() = ...</code>) is computed on every read, like a getter with no field.</p>""")}
</section>

<section>
<h2>2.4 <code>DriftController</code>: the correction policy</h2>
{code(f"{SH}/sync/DriftController.kt", r"fun correctionFor\(", doc=False)}
<p>This is a <b>proportional controller</b> with a deadband and limits: <code>speed = 1 + error × 0.1/s</code>,
so 200 ms behind gives 1.02×, clamped to 0.97–1.03×. Every number is a constructor parameter with a
default, which makes the tuning explicit and testable:</p>
""" + table(["Parameter", "Value", "Why"], [
        ["deadbandMs", "20", "Below this is measurement noise; constant speed changes would be audible."],
        ["gainPerSecond", "0.1", "200 ms of error → 2% faster. Fast enough, and it doesn't overshoot."],
        ["maxAdjustment", "0.03", "Pitch and motion changes under 3% go unnoticed."],
        ["seekThresholdMs", "2000", "At 3% that would take over a minute to fix, so jump instead."],
        ["minBufferForSpeedUpMs", "500", "Speeding up on an empty buffer causes a stall, which is worse."],
    ]) + f"""
{idiom("sealed results instead of flags", """<p><code>Correction</code> is either <code>Speed(speed)</code> or <code>Seek(deltaMs)</code>. Callers
use <code>when (c) {{ is Speed -> ...; is Seek -> ... }}</code>, and after <code>is Speed</code> the compiler
<b>smart-casts</b> <code>c</code>, so <code>c.speed</code> works without an explicit cast.</p>""")}

<h2>2.5 <code>SyncHub</code>: where room and player meet</h2>
{code(f"{SH}/sync/SyncHub.kt", r"^class SyncHub", max_lines=40)}
{idiom("MutableStateFlow / asStateFlow", """<p>A <code>StateFlow</code> always holds one current value and notifies collectors when it changes, like
LiveData but plain Kotlin and thread-safe. The common pattern is a private <code>MutableStateFlow</code>
with a public read-only view (<code>asStateFlow()</code>). Only the owner can write; everyone can read
<code>.value</code> or <code>collect</code>.</p>""")}
</section>

<section>
<h2>2.6 <code>RoomClient</code>: the room connection</h2>
<p><code>RoomTransport</code> is an interface (<code>connect(url): RoomConnection</code>), so tests can use an
in-memory fake. The real one, <code>KtorRoomTransport</code>, opens a Ktor WebSocket and turns frames into a
<code>Flow&lt;ServerMessage&gt;</code>.</p>
{code(f"{SH}/room/RoomClient.kt", r"    fun join\(", doc=False, max_lines=34)}
{code(f"{SH}/room/RoomClient.kt", r"private suspend fun runSession", max_lines=20)}
{idiom("structured concurrency", """<p><code>coroutineScope {{ ... }}</code> creates a scope that waits for all its children. The ping and drift
loops are <code>launch</code>ed inside it. When the receive loop ends (server closed the connection), we cancel
them, and if any child fails, the whole session is cancelled. <code>leave()</code> cancels the one parent
<code>Job</code>, which stops everything below it. No thread bookkeeping is needed.</p><p><b>Always rethrow
<code>CancellationException</code></b> when you catch exceptions in a coroutine. Swallowing it breaks
cancellation.</p>""")}
{code(f"{SH}/room/RoomClient.kt", r"private fun onPong", max_lines=14)}
{note("<b>Lesson learned.</b> The first version did <code>publishReference(...)</code> inside "
      "<code>_state.update {{ }}</code>. <code>update</code> may run its lambda <i>more than once</i> when "
      "another writer races, so side effects must never go inside it. The fix reads the state once with a "
      "safe cast (<code>as?</code>) and writes it back.", "warn")}
{idiom("StateFlow vs SharedFlow", """<p><code>state</code> is a <code>StateFlow</code> (there's always a current room state). <code>events</code> is
a <code>SharedFlow</code>. Each reaction matters once, and two equal reactions must both be delivered, while a
StateFlow would drop an equal value.</p>""")}
</section>

<section>
<h2>2.7 <code>ReactionTimeline</code>: never spoil the goal</h2>
{code(f"{SH}/timeline/ReactionTimeline.kt", r"^class ReactionTimeline", max_lines=40)}
<p>A sorted list (insertion by binary search) plus a set of seen ids. <code>release(now)</code> removes and
returns everything at or before the local player's position. A friend 300 ms behind receives the event
immediately, but it stays here for 300 ms.</p>

<h2>2.8 <code>QoeAccumulator</code>: quality-of-experience maths</h2>
<p>Every event method takes a timestamp, and the class never reads a clock itself, so it's deterministic in
tests. It tracks startup time (to the first video frame), rebuffers (stalls <i>after</i> the first frame),
rebuffer ratio = stalled / (playing + stalled), ABR switches and dropped frames.</p>
{code(f"{SH}/qoe/QoeAccumulator.kt", r"fun onBufferingChanged\(", max_lines=22)}
</section>

<section>
<h2>2.9 <code>PlayerController</code> and <code>WatchViewModel</code></h2>
{code(f"{SH}/player/PlayerController.kt", r"^interface PlayerController", max_lines=40)}
<p>Shared code describes what it needs from a player, and Android implements it with Media3. The method that
matters most for sync is <code>mediaTimeMs()</code>: the frame's wall-clock time, identical on every phone
for the same frame.</p>
{code(f"{SH}/watch/WatchViewModel.kt", r"^class WatchViewModel", doc=False, until=r"^\) : ViewModel", max_lines=20)}
{idiom("generics with an upper bound", """<p><code>WatchViewModel&lt;P : PlayerController&gt;</code> works with any player type. Shared logic only uses the
interface, but Android gets back its concrete <code>MediaControllerPlayer</code> (it needs the Media3
<code>Player</code> to draw video) <i>without a cast</i>. Tests use <code>WatchViewModel&lt;FakePlayerController&gt;</code>.</p>
<p>The <code>scope</code> parameter goes to <code>ViewModel(scope)</code> and becomes <code>viewModelScope</code>.
Tests pass a test scope so the endless ticker stops when the test ends.</p>""")}
{code(f"{SH}/watch/WatchViewModel.kt", r"val uiState: StateFlow<WatchUiState>", max_lines=16)}
{idiom("combine + stateIn", """<p><code>combine(a, b, c, d) {{ ... }}</code> re-runs the lambda whenever <i>any</i> input emits, producing
one value from four sources. <code>stateIn(scope, SharingStarted.Eagerly, initial)</code> turns that cold
flow into a <code>StateFlow</code> with a current value, which is exactly what Compose collects.</p>""")}
{code(f"{SH}/watch/WatchViewModel.kt", r"private fun tick\(\)", max_lines=18)}
<p>Positions change continuously rather than as events, so a 100 ms ticker releases due reactions/chat and
refreshes QoE (only while the stats overlay is open).</p>
</section>

<section>
<h2>2.10 <code>HomeViewModel</code>: validation as a computed property</h2>
{code(f"{SH}/home/HomeViewModel.kt", r"val joinTarget: WatchParams\?", max_lines=16)}
<p>The Join button is enabled exactly when <code>joinTarget != null</code>. The UI can't build an invalid
<code>WatchParams</code>, and the rule is unit-tested without Compose.</p>
{idiom("when without a subject · takeIf · elvis", """<p><code>when {{ cond1 -> a; cond2 -> b; else -> c }}</code> replaces an if/else-if chain.
<code>x.takeIf {{ pred }}</code> returns <code>x</code> or null. <code>?:</code> (elvis) supplies a fallback when the
left side is null, and <code>?: return null</code> is the idiomatic guard clause.</p>""")}

<h2>2.11 Dependency injection: <code>sharedModule</code></h2>
{code(f"{SH}/di/SharedModule.kt", r"^val sharedModule", max_lines=14)}
<p>Koin is a small DI library that works in KMP. <code>single</code> means one instance for the app. The
Android module adds the platform pieces (next part). <code>SyncHub</code> must be a single: the
ViewModel's room client and the service's speed control have to share it.</p>
</section>""")

    # Part 2: server ---------------------------------------------------------------------------
    add(f"""
<section>
<h1>Code walkthrough · <code>:server</code></h1>
<p>The server is deliberately small. It knows nothing about video: it relays clocks, drift and events, and each
phone corrects itself. A small VPS can host many rooms.</p>
{code(f"{SRV}/Main.kt", r"^fun Application.roomServer", max_lines=20)}
{idiom("extension functions", """<p><code>fun Application.roomServer()</code> adds a method to Ktor's <code>Application</code> class without
subclassing it. Production calls it from <code>embeddedServer {{ roomServer() }}</code>, and tests call the very
same function inside <code>testApplication {{ application {{ roomServer() }} }}</code>.</p>""")}
{code(f"{SRV}/Room.kt", r"^class Room\(", max_lines=48)}
{idiom("Mutex instead of synchronized", """<p>Coroutines must not block threads, so instead of <code>synchronized</code> we use
<code>kotlinx.coroutines.sync.Mutex</code>: <code>mutex.withLock {{ }}</code> <i>suspends</i> while waiting. Kotlin's
Mutex is <b>not reentrant</b>, which is why helpers that assume the lock is held are named <code>...Locked()</code>.</p>""")}
{code(f"{SRV}/RoomSession.kt", r"private val outbox = Channel", doc=True, max_lines=6)}
<p>Each connection has a bounded outbox with <code>DROP_OLDEST</code>, so a phone on a bad network can never
block the room. The messages it would lose (member lists, pongs) are superseded by newer ones anyway.
<code>Sanitize.kt</code> caps chat at 280 characters: never trust the client.</p>
</section>""")

    # Part 2: Android --------------------------------------------------------------------------
    add(f"""
<section>
<h1>Code walkthrough · <code>:app</code> (Android + Media3)</h1>
<h2>3.1 <code>PlaybackService</code>: the player's home</h2>
{code(f"{APP}/playback/PlaybackService.kt", r"override fun onCreate\(\)", doc=True, max_lines=26)}
<p>A <code>MediaSessionService</code> owns the single ExoPlayer. The UI, the system notification, the lock
screen and Bluetooth buttons are all <i>controllers</i> of the same <code>MediaSession</code>. The service
gets <code>SyncHub</code> and <code>QoeTracker</code> from Koin with <code>by inject()</code>: lazy property
delegation, the value is looked up on first use.</p>

<h2>3.2 <code>PlayerFactory</code>: tuning for live</h2>
{code(f"{APP}/playback/PlayerFactory.kt", r"private fun liveLoadControl", max_lines=22)}
{code(f"{APP}/playback/PlayerFactory.kt", r"private fun trackSelector", doc=True, max_lines=30)}
<p>The defaults are made for on-demand video. On live you can never buffer further ahead than the live edge
(about 4 s here), so a 50 s max buffer is meaningless. Fast down-switches keep the room in sync: a short dip
in quality is barely noticed, but a stall forces a resync.</p>
</section>

<section>
<h2>3.3 <code>SyncLivePlaybackSpeedControl</code>: the heart of the app</h2>
<p>Media3 has an extension point for exactly this: <code>LivePlaybackSpeedControl</code>. While a live stream
plays, ExoPlayer calls <code>getAdjustedPlaybackSpeed(liveOffsetUs, bufferedDurationUs)</code> on its
playback thread and applies the speed you return. Those two arguments are exactly
<code>DriftController</code>'s inputs.</p>
{code(f"{APP}/playback/SyncLivePlaybackSpeedControl.kt", r"override fun getAdjustedPlaybackSpeed\(", doc=False, max_lines=30)}
<h3>The clock conversion, step by step</h3>
<ol>
<li>ExoPlayer: <code>liveOffset = playerNow − frameTime</code>. For HLS, <code>playerNow</code> is the device clock.</li>
<li>For DASH with a <code>UTCTiming</code> element, ExoPlayer has already corrected its clock against the stream
server. <code>playerClockCorrectionMs</code> (player clock − device clock) undoes that, so we're back on the
device clock.</li>
<li>Add our room offset: <code>serverLiveOffset = liveOffset − correction + clockOffset</code>.</li>
<li><code>error = serverLiveOffset − target</code>: positive means behind, so play faster.</li>
</ol>
<p>Without a room (<code>reference == null</code>) it simply delegates to ExoPlayer's
<code>DefaultLivePlaybackSpeedControl</code>, which is the decorator pattern. <code>getTargetLiveOffsetUs()</code>
returns the room target converted to the device clock, so seeking to the default position lands close to
the other members.</p>
{idiom("@Volatile", """<p><code>playerClockCorrectionMs</code> is written on the main thread and read on the playback thread.
<code>@Volatile</code> is Java's <code>volatile</code>: every write is immediately visible to other threads.
The other fields are only touched on the playback thread, so they need nothing.</p>""")}
{note("<b>Lesson learned.</b> The first version only added the room clock offset. Testing the DASH-IF live "
      "simulator revealed its <code>UTCTiming</code> element: ExoPlayer was already correcting that stream's clock, "
      "so adding our offset double-corrected it, differently on each phone. Measuring the player's own correction "
      "on the main thread (<code>LiveSyncCoordinator</code>) fixed it.", "warn")}

<h2>3.4 <code>LiveSyncCoordinator</code>: the main-thread half</h2>
{code(f"{APP}/playback/LiveSyncCoordinator.kt", r"fun start\(scope: CoroutineScope\)", doc=False, max_lines=16)}
<p>Seeking isn't allowed from the playback thread, so big jumps happen here, with a 4 s cooldown so the new
position can be measured first. It also reads <code>Timeline.Window</code> on every timeline change to
compute the clock correction above.</p>
</section>

<section>
<h2>3.5 <code>QoeTracker</code>: <code>AnalyticsListener</code> → QoE</h2>
{code(f"{APP}/playback/QoeTracker.kt", r"override fun onVideoInputFormatChanged\(", max_lines=14)}
<p><code>AnalyticsListener</code> gets every player event with an <code>EventTime</code>. This class only
translates callbacks into the shared <code>QoeAccumulator</code>. The callbacks arrive on the main thread,
where the ViewModel also reads the snapshot, so no locking is needed. Quality switches are logged under the
<code>QoE</code> tag.</p>

<h2>3.6 <code>MediaControllerPlayer</code>: the Android <code>PlayerController</code></h2>
{code(f"{APP}/playback/MediaControllerPlayer.kt", r"override suspend fun connect\(\)", doc=False, max_lines=14)}
{code(f"{APP}/playback/MediaControllerPlayer.kt", r"override fun mediaTimeMs\(\)", max_lines=12)}
{code(f"{APP}/playback/MediaControllerPlayer.kt", r"override fun setSyncQualityFloor", max_lines=12)}
{idiom("suspending on a Java future", """<p><code>MediaController.Builder(...).buildAsync()</code> returns a Guava <code>ListenableFuture</code>.
<code>.await()</code> from <code>kotlinx-coroutines-guava</code> suspends the coroutine until it completes, without
blocking the main thread and without callback code.</p>""")}
{code(f"{APP}/playback/MediaControllerPlayer.kt", r"^internal fun StreamSource.toMediaItem", max_lines=24, caption="DRM: just a MediaItem setting")}
<p>Widevine needs nothing more than <code>DrmConfiguration(C.WIDEVINE_UUID)</code> with a license URL.
ExoPlayer's default <code>DrmSessionManagerProvider</code> does the rest.</p>
</section>

<section>
<h2>3.7 Koin wiring, navigation, screens</h2>
{code(f"{APP}/di/AppModule.kt", r"^val appModule", max_lines=22)}
<p><code>bind</code> registers an object under an extra type too. <code>viewModel {{ (params: WatchParams) -> ... }}</code>
receives runtime parameters. The screen passes them with <code>koinViewModel {{ parametersOf(params) }}</code>.</p>
{code(f"{APP}/ui/navigation/NobarNavHost.kt", r"^data class WatchDestination", doc=True, max_lines=20)}
<p>Type-safe navigation: destinations are <code>@Serializable</code> classes, so there are no
<code>"watch/{{id}}"</code> route strings to get wrong.</p>
{code(f"{APP}/ui/watch/WatchScreen.kt", r"^fun WatchRoute\(", doc=False, max_lines=30)}
{idiom("DisposableEffect, collectAsStateWithLifecycle, by", """<p><code>val state by flow.collectAsStateWithLifecycle()</code> collects only while the screen is visible.
<code>by</code> delegates to the State's <code>value</code>. <code>DisposableEffect(Unit) {{ ...; onDispose {{ }} }}</code>
runs setup when the composable appears and cleanup when it leaves. Here it tells the Activity that a video is on
screen, so picture-in-picture is allowed.</p>""")}

<h2>3.8 Picture-in-picture</h2>
{code(f"{APP}/MainActivity.kt", r"private fun pipParams\(\)", max_lines=10)}
<p>On Android 12+, <code>setAutoEnterEnabled(true)</code> enters PiP on Home with a smooth animation that
starts from the video's on-screen bounds (<code>setSourceRectHint</code>, reported by
<code>onGloballyPositioned</code>). On Android 8–11, <code>onUserLeaveHint()</code> enters it manually. In
PiP mode the screen shows only the video and reactions.</p>
</section>""")

    # Part 3 -----------------------------------------------------------------------------------
    add(f"""
<section>
<div class="part">Part 3</div>
<h1>Testing, tooling, lessons</h1>
<h2>Test strategy</h2>
""" + table(["Layer", "Tests", "Technique"], [
        ["Pure logic", "ClockSync, DriftController, ReactionTimeline, QoeAccumulator, ProtocolJson", "Plain inputs → outputs. No mocks."],
        ["Coroutines", "RoomClient (8 tests)", "<code>FakeRoomTransport</code> (in-memory channel) + <code>runTest</code> virtual time; the fake clock reads <code>testScheduler.currentTime</code>"],
        ["ViewModels", "WatchViewModel (8), HomeViewModel (5)", "<code>FakePlayerController</code>, <code>backgroundScope</code> as the ViewModel scope"],
        ["Android maths", "SyncLivePlaybackSpeedControl (5), WatchDestination (2)", "JVM unit tests with a fake fallback control"],
        ["Server", "Room (6) + end to end (4)", "<code>testApplication</code>: real Ktor server and real WebSocket clients, in memory"],
        ["Manual", "Emulator run with a bot member", "Join, clock sync, drift convergence, chat/reaction round trip, stats overlay, PiP"],
    ]) + f"""
{code("shared/src/commonTest/kotlin/com/victordaud/shared/watch/WatchViewModelTest.kt", r"fun reactionIsShownOnlyWhenOurPlayerReachesItsPosition", doc=False, max_lines=24)}
{note("<b>Lesson learned: endless loops in tests.</b> The first ViewModel tests hung for 10 minutes. "
      "<code>runTest</code> waits until all coroutines on its scheduler are idle, and the ViewModel's ticker "
      "(<code>while (isActive) {{ delay(100) }}</code>) is never idle. Passing <code>backgroundScope</code> as the "
      "ViewModel's scope fixed it: background work is cancelled when the test body ends.", "warn")}
<h2>Quality gates</h2>
<ul>
<li><b>ktlint</b> (Android Studio style) and <b>detekt</b> (with a few documented overrides, e.g. guard-clause
returns allowed, Composables PascalCase).</li>
<li><b>Android lint</b>: Media3 <code>@UnstableApi</code> needs an explicit <code>@OptIn</code>, kept on the smallest scope.</li>
<li><b>Kover</b> coverage: shared ≈ 90% of lines, server ≈ 92%. The app module is mostly UI and player glue,
verified on a device.</li>
<li><b>CI</b> runs all of it on every pull request.</li>
</ul>
<h2>Other lessons from building it</h2>
""" + table(["Symptom", "Cause", "Fix"], [
        ["App can't reach <code>10.0.2.2</code> on the emulator", "App traffic leaves through the emulator's Wi-Fi interface", "<code>adb reverse</code> + <code>127.0.0.1</code>"],
        ["Every H.264 stream fails on the emulator", "<code>c2.goldfish.h264.decoder</code> bug in the API 37 16k image", "Use a real phone; audio-only stream for emulator sync tests"],
        ["<code>pingInterval</code> unresolved", "Ktor 3.6 config property is <code>pingIntervalMillis</code>", "Check the API with <code>javap</code> on the jar"],
        ["Script parameter <code>-Input</code> misbehaves", "<code>$input</code> is a PowerShell automatic variable (names are case-insensitive)", "Renamed to <code>-File</code>"],
        ["Overlay showed 480p on an audio-only stream", "Format kept after the video track disappeared", "<code>onVideoDisabled</code> → <code>onVideoTrackGone()</code>"],
        ["Sync off on DASH-IF livesim", "Player clock already UTC-corrected", "<code>playerClockCorrectionMs</code>"],
    ]) + """
<h2>Kotlin for Java developers: cheat sheet</h2>
""" + table(["Java", "Kotlin", "Seen in"], [
        ["<code>String s = null;</code>", "<code>val s: String? = null</code>; <code>s?.length ?: 0</code>", "everywhere"],
        ["record / POJO + equals", "<code>data class</code> + <code>copy()</code>", "UiState, messages"],
        ["sealed interface permits", "<code>sealed interface</code> + exhaustive <code>when</code>", "PlayerUi, Correction"],
        ["static members", "<code>companion object</code> / top-level <code>const val</code>", "EpochClock.System"],
        ["utility class method", "extension function", "<code>Application.roomServer()</code>, <code>toMediaItem()</code>"],
        ["anonymous inner class", "lambda / <code>object : Listener {}</code>", "Player.Listener"],
        ["ExecutorService + Future", "coroutines: <code>launch</code>, <code>suspend</code>, <code>await()</code>", "RoomClient, connect()"],
        ["LiveData / Rx", "<code>StateFlow</code>, <code>SharedFlow</code>, <code>combine</code>", "SyncHub, WatchViewModel"],
        ["synchronized", "<code>Mutex.withLock</code> (suspending)", "Room"],
        ["volatile", "<code>@Volatile</code>", "speed control"],
        ["builder chains", "<code>apply { }</code>, named and default arguments", "MediaItem, DriftController"],
        ["interfaces per platform", "<code>expect</code>/<code>actual</code>", "EpochClock, HttpClient engine"],
    ]) + "</section>")

    # Part 4 -----------------------------------------------------------------------------------
    milestones = [
        ("Project skeleton", "Android app + KMP <code>:shared</code> module from the wizard; version catalog; Compose; minSdk 26.",
         "<code>settings.gradle.kts</code>, <code>gradle/libs.versions.toml</code>, both <code>build.gradle.kts</code>",
         "App launches with a blank screen.", "./gradlew :app:assembleDebug"),
        ("Tooling first", "ktlint, detekt (<code>buildUponDefaultConfig</code>), Kover, CI workflow. Doing this early means every later step is checked.",
         "<code>.editorconfig</code>, <code>config/detekt/detekt.yml</code>, <code>.github/workflows/build.yml</code>",
         "<code>ktlintCheck detekt lint</code> pass.", "./gradlew ktlintCheck detekt lint"),
        ("Play a live stream in a service", "<code>PlaybackService</code> with ExoPlayer + <code>MediaSession</code>; a temporary screen that connects a <code>MediaController</code> and plays the dev stream (start <code>scripts/dev-stream.ps1</code>). Debug-only cleartext config.",
         "<code>playback/PlaybackService.kt</code>, manifest service entry",
         "Plays; survives rotation and Home; notification controls work.", "./scripts/dev-stream.ps1"),
        ("Protocol + clock", "<code>Messages.kt</code> (sealed, @Serializable), <code>ProtocolJson</code>, <code>EpochClock</code> with expect/actual, add the <code>jvm()</code> target.",
         "<code>protocol/</code>, <code>time/</code>", "ProtocolJsonTest passes.", "./gradlew :shared:jvmTest"),
        ("Sync maths", "<code>ClockSync</code> and <code>DriftController</code>, test-first: write the tests from section 2.3–2.4, then the code.",
         "<code>sync/ClockSync.kt</code>, <code>sync/DriftController.kt</code> + tests", "12 tests green.", "./gradlew :shared:jvmTest"),
        ("Room server", "<code>:server</code> module (kotlin-jvm + application). <code>Room</code> with a Mutex, <code>RoomSession</code> with a bounded outbox, <code>roomServer()</code>. End-to-end tests with <code>testApplication</code>.",
         "<code>server/</code>", "Server tests green; <code>curl localhost:8080/health</code> says ok.", "./scripts/room-server.ps1"),
        ("Room client", "<code>SyncHub</code>, <code>RoomTransport</code> + Ktor implementation, <code>RoomClient</code> with the three loops. Test with a fake transport and virtual time.",
         "<code>sync/SyncHub.kt</code>, <code>room/</code>, <code>net/</code>", "RoomClientTest green.", "./gradlew :shared:jvmTest"),
        ("Speed control in ExoPlayer", "<code>SyncLivePlaybackSpeedControl</code> + <code>LiveSyncCoordinator</code> + <code>PlayerFactory</code>; register in the service. Unit-test the clock conversion.",
         "<code>playback/</code>", "Drift shrinks in logcat when joined.", "./gradlew :app:testDebugUnitTest"),
        ("Timeline + QoE", "<code>ReactionTimeline</code>, <code>QoeAccumulator</code> (shared, tested), <code>QoeTracker</code> (AnalyticsListener).",
         "<code>timeline/</code>, <code>qoe/</code>, <code>playback/QoeTracker.kt</code>", "Tests green; <code>adb logcat -s QoE</code> shows quality.", ""),
        ("PlayerController + WatchViewModel", "Interface in shared; <code>MediaControllerPlayer</code> on Android; <code>WatchViewModel</code> with <code>combine</code> + ticker; tests with a fake player and <code>backgroundScope</code>.",
         "<code>player/</code>, <code>watch/</code>, <code>playback/MediaControllerPlayer.kt</code>", "WatchViewModelTest green.", ""),
        ("Screens + DI + navigation", "Koin modules, <code>HomeViewModel</code>, type-safe NavHost, Home and Watch screens, stats overlay, reaction animation.",
         "<code>di/</code>, <code>ui/</code>, <code>home/</code>", "Join a room from the app; chat with a second device.", "./gradlew :app:installDebug"),
        ("ABR + DRM + PiP", "480p floor while syncing; ABR ladder (<code>dev-stream.ps1 -Mode ladder</code>); Widevine preset; PiP params, source-rect hint, PiP-only layout.",
         "<code>MediaControllerPlayer</code>, <code>AppModule</code>, <code>MainActivity</code>", "Switches visible in stats; DRM sample plays on a phone; Home enters PiP.", ""),
        ("Two phones, side by side", "Run stream + server, join the same room on two devices. Open Stats on both.",
         "—", "Drift on both settles within about ±20 ms; reactions appear at the same moment.", ""),
        ("Ship it", "README, demo deployment (<code>deploy/</code>), screenshots and a demo video.",
         "<code>README.md</code>, <code>deploy/</code>", "CI green on the PR.", ""),
    ]
    rows = []
    for i, (title, what, files, done, cmd) in enumerate(milestones, 1):
        cmd_html = f"<div class='cmd'>{html.escape(cmd)}</div>" if cmd else ""
        rows.append(f"""<div class="milestone"><div class="mnum">{i}</div><div class="mbody">
<div class="mtitle">{title}</div><p>{what}</p>
<p><b>Files:</b> {files}</p><p><b>Done when:</b> {done}</p>{cmd_html}</div></div>""")
    add(f"""
<section>
<div class="part">Part 4</div>
<h1>Rebuild it yourself, step by step</h1>
<p>Each milestone is small enough for one sitting and ends with something you can run or test. Commit after
each one (one branch and PR per few milestones is a good rhythm). The order goes from logic to UI on
purpose: the hardest ideas are pure Kotlin and testable long before there's a screen.</p>
{''.join(rows)}
</section>""")

    add("""
<section>
<h2>Running everything locally</h2>
""" + raw_code("""# Terminal 1: fake live channel (test pattern, or -File gameplay.mp4), also sets adb reverse
./scripts/dev-stream.ps1                 # MediaMTX, one rendition (LL-HLS)
./scripts/dev-stream.ps1 -Mode ladder    # 720p / 480p / 360p ladder for ABR

# Terminal 2: room server on :8080
./scripts/room-server.ps1

# Terminal 3: app on each device, then join the same room code
./gradlew :app:installDebug

# Checks (same as CI)
./gradlew ktlintCheck detekt lint koverHtmlReport :app:assembleDebug :server:installDist""", "PowerShell") + """
<h2>Where to go next</h2>
<ul>
<li><b>Measure for the README:</b> record drift over time on two phones with and without sync (the stats
overlay values can be logged) and plot before/after charts.</li>
<li><b>Deploy the demo</b> with <code>deploy/</code> (OBS keyframe interval 1 s) and test over mobile data.</li>
<li><b>iOS:</b> the shared module already compiles for iOS. An AVPlayer <code>PlayerController</code> would be the
next KMP showcase.</li>
<li><b>Ads/score sync:</b> the same timeline idea can show score overlays or SCTE-35 ad markers at the exact frame.</li>
</ul>
<p class="small">Regenerate this guide after changing the code: <code>python docs/guide/build_guide.py</code>.</p>
</section>""")

    css = """
@page { size: A4; margin: 16mm 15mm 16mm 15mm; }
* { box-sizing: border-box; }
body { font-family: 'Segoe UI', Arial, sans-serif; font-size: 10.6pt; line-height: 1.5; color: #1f2933; }
section { page-break-before: always; }
section.cover { page-break-before: avoid; padding-top: 70mm; }
.kicker { text-transform: uppercase; letter-spacing: 3px; color: #1565c0; font-weight: 700; }
.title { font-size: 44pt; margin: 4px 0 0; color: #0d1b2a; border: none; }
.tagline { font-size: 16pt; color: #2e7d32; margin-top: 0; }
.lead { font-size: 12pt; max-width: 150mm; }
.cover-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; margin: 20px 0; max-width: 160mm; }
.cover-grid div { background: #f1f5f9; border-left: 4px solid #1565c0; padding: 8px 10px; border-radius: 4px; }
h1 { font-size: 21pt; color: #0d1b2a; border-bottom: 3px solid #1565c0; padding-bottom: 4px; margin-top: 0; }
h2 { font-size: 14pt; color: #12355b; margin: 18px 0 6px; page-break-after: avoid; }
h3 { font-size: 11.5pt; color: #12355b; margin: 12px 0 4px; }
.part { color: #e65100; font-weight: 700; text-transform: uppercase; letter-spacing: 2px; font-size: 10pt; }
code { font-family: Consolas, monospace; font-size: 9.2pt; background: #f1f5f9; padding: 0 3px; border-radius: 3px; }
figure.code { margin: 10px 0; border: 1px solid #d0d7de; border-radius: 6px; overflow: hidden; page-break-inside: avoid; }
figure.code figcaption { background: #eef2f7; font: 600 9pt 'Segoe UI'; padding: 4px 10px; color: #12355b; }
figure.code .path { font-weight: 400; color: #6b7785; margin-left: 6px; font-size: 8pt; }
pre { margin: 0; padding: 8px 10px; font: 8.6pt/1.42 Consolas, monospace; white-space: pre-wrap; background: #fbfcfd; }
.comment { color: #6a737d; font-style: italic; } .string { color: #0a7d32; } .kw { color: #0033b3; font-weight: 600; }
.annot { color: #9e880d; } .num { color: #1750eb; }
.idiom { background: #fff8e1; border-left: 4px solid #f9a825; padding: 6px 12px; margin: 10px 0; border-radius: 4px; page-break-inside: avoid; }
.idiom-title { font-weight: 700; color: #8d6e00; font-size: 9.5pt; text-transform: uppercase; letter-spacing: 0.5px; }
.idiom p { margin: 4px 0; }
.note { background: #e3f2fd; border-left: 4px solid #1565c0; padding: 6px 12px; margin: 10px 0; border-radius: 4px; }
.warn { background: #fdecea; border-left: 4px solid #c62828; padding: 6px 12px; margin: 10px 0; border-radius: 4px; page-break-inside: avoid; }
table { border-collapse: collapse; width: 100%; margin: 8px 0 12px; font-size: 9.4pt; page-break-inside: avoid; }
th { background: #12355b; color: #fff; text-align: left; padding: 5px 7px; }
td { border-bottom: 1px solid #dde3ea; padding: 4px 7px; vertical-align: top; }
tr:nth-child(even) td { background: #f7f9fb; }
svg.diagram { width: 100%; height: auto; margin: 6px 0; }
.caption { font-size: 9pt; color: #52606d; font-style: italic; margin-top: 0; }
.small { font-size: 9pt; color: #52606d; }
.milestone { display: flex; gap: 12px; border: 1px solid #d0d7de; border-radius: 6px; padding: 8px 12px; margin: 8px 0; page-break-inside: avoid; }
.mnum { flex: 0 0 30px; height: 30px; border-radius: 50%; background: #1565c0; color: #fff; font-weight: 700; display: flex; align-items: center; justify-content: center; }
.mtitle { font-weight: 700; font-size: 11.5pt; color: #12355b; }
.mbody p { margin: 3px 0; }
.cmd { font: 8.8pt Consolas, monospace; background: #0d1b2a; color: #e0f2f1; padding: 3px 8px; border-radius: 4px; display: inline-block; margin-top: 3px; }
"""
    return f"<!DOCTYPE html><html lang='en'><head><meta charset='utf-8'><title>NobarNoDelay · Learning guide</title><style>{css}</style></head><body>{''.join(S)}</body></html>"


def find_browser() -> str | None:
    for p in [
        r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files\Google\Chrome\Application\chrome.exe",
    ]:
        if Path(p).exists():
            return p
    return shutil.which("msedge") or shutil.which("google-chrome") or shutil.which("chromium")


def main() -> None:
    OUT_HTML.write_text(build_html(), encoding="utf-8")
    print(f"HTML: {OUT_HTML}")
    browser = find_browser()
    if not browser:
        sys.exit("No Edge/Chrome found: open guide.html in a browser and print it to PDF.")
    subprocess.run(
        [browser, "--headless", "--disable-gpu", "--no-pdf-header-footer", "--print-to-pdf-no-header",
         f"--print-to-pdf={OUT_PDF}", OUT_HTML.as_uri()],
        check=True, timeout=120,
    )
    print(f"PDF:  {OUT_PDF}")


if __name__ == "__main__":
    main()
