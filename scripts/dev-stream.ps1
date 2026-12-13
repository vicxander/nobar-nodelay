<#
.SYNOPSIS
  Starts a fake 24/7 live channel on this laptop for NobarNoDelay development.

.DESCRIPTION
  -Mode simple  : ffmpeg pushes one rendition over RTSP to MediaMTX, which serves LL-HLS on :8888.
                  Closest to the real OBS -> MediaMTX setup. Needs `mediamtx` on PATH.
  -Mode ladder  : ffmpeg itself encodes a 720p/480p/360p bitrate ladder as live HLS (with
                  EXT-X-PROGRAM-DATE-TIME) and a tiny HTTP server serves it on :8888.
                  Use this to see ABR switching in the stats overlay.

  Without -File, a test pattern with a running clock is generated (no video file needed), which
  also makes it easy to compare two phones side by side.

  Both modes serve http://<host>:8888/live/index.m3u8, the URL debug builds use.

.EXAMPLE
  ./scripts/dev-stream.ps1
  ./scripts/dev-stream.ps1 -Mode ladder -File gameplay.mp4
#>
param(
    [ValidateSet('simple', 'ladder')] [string] $Mode = 'simple',
    [string] $File = '',
    [switch] $NoAdbReverse
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

# Source: a looping file, or a generated 30 fps test pattern + tone.
# ($input is a PowerShell automatic variable, hence the parameter name -File.)
if ($File) {
    $source = @('-re', '-stream_loop', '-1', '-i', $File)
    $audio = '0:a:0'
} else {
    $audio = '1:a:0'
    $source = @('-re', '-f', 'lavfi', '-i', 'testsrc2=size=1280x720:rate=30',
                '-f', 'lavfi', '-i', 'sine=frequency=440:sample_rate=48000')
}

# Phones/emulators reach the laptop through adb reverse (see app/build.gradle.kts).
if (-not $NoAdbReverse -and (Get-Command adb -ErrorAction SilentlyContinue)) {
    adb reverse tcp:8888 tcp:8888 | Out-Null
    adb reverse tcp:8080 tcp:8080 | Out-Null
    Write-Host 'adb reverse set for ports 8888 (stream) and 8080 (room server)'
}

# 1 s keyframes (like the OBS setting in the README) so segments can be 1 s long.
$gop = @('-g', '30', '-keyint_min', '30', '-sc_threshold', '0')

if ($Mode -eq 'simple') {
    $mediamtx = Start-Process mediamtx -PassThru -NoNewWindow
    try {
        Start-Sleep -Seconds 2
        ffmpeg -hide_banner @source -c:v libx264 -preset veryfast -tune zerolatency -b:v 2500k @gop `
            -c:a aac -b:a 128k -f rtsp rtsp://localhost:8554/live
    } finally {
        Stop-Process -Id $mediamtx.Id -ErrorAction SilentlyContinue
    }
    return
}

# Ladder mode: ffmpeg writes HLS files; Python serves them.
$out = Join-Path $root 'build/dev-stream'
Remove-Item -Recurse -Force $out -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force (Join-Path $out 'live') | Out-Null
$server = Start-Process python -ArgumentList @('-m', 'http.server', '8888', '--directory', $out) -PassThru -NoNewWindow
try {
    ffmpeg -hide_banner @source `
        -filter_complex '[0:v]split=3[a][b][c];[a]scale=1280:720[v720];[b]scale=854:480[v480];[c]scale=640:360[v360]' `
        -map '[v720]' -map '[v480]' -map '[v360]' -map $audio -map $audio -map $audio `
        -c:v libx264 -preset veryfast @gop `
        -b:v:0 2800k -maxrate:v:0 3000k -bufsize:v:0 3000k `
        -b:v:1 1200k -maxrate:v:1 1300k -bufsize:v:1 1300k `
        -b:v:2 600k -maxrate:v:2 650k -bufsize:v:2 650k `
        -c:a aac -b:a 96k -ac 2 `
        -f hls -hls_time 1 -hls_list_size 12 `
        -hls_flags 'delete_segments+program_date_time+independent_segments' `
        -master_pl_name index.m3u8 -var_stream_map 'v:0,a:0 v:1,a:1 v:2,a:2' `
        -hls_segment_filename "$out/live/%v/seg_%05d.ts" "$out/live/%v/playlist.m3u8"
} finally {
    Stop-Process -Id $server.Id -ErrorAction SilentlyContinue
}
