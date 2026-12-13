<#
.SYNOPSIS
  Runs the NobarNoDelay room server on http://localhost:8080 (WebSocket at /ws, health at /health).
#>
param([int] $Port = 8080)
$env:PORT = "$Port"
& (Join-Path (Split-Path -Parent $PSScriptRoot) 'gradlew.bat') :server:run --console=plain
