param([string]$OutputDirectory = (Join-Path $PSScriptRoot '../test-logs'))
$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$bundledAdb = Join-Path $PSScriptRoot '../installer/adb/adb.exe'
$adb = if (Test-Path -LiteralPath $bundledAdb) { $bundledAdb } else { 'adb' }
& $adb -d logcat -d -v threadtime -s 'MainActivity:I' 'PenflowClient:I' 'VideoDecoder:I' 'AndroidRuntime:E' |
    Set-Content -LiteralPath (Join-Path $OutputDirectory "android-$stamp.log")
if ($LASTEXITCODE -ne 0) { throw 'Could not read tablet logs. Connect one USB tablet and authorize USB debugging.' }
$desktopLog = Join-Path $env:APPDATA 'Penflow Lab/debug.log'
if (Test-Path -LiteralPath $desktopLog) {
    Copy-Item -LiteralPath $desktopLog -Destination (Join-Path $OutputDirectory "desktop-$stamp.log")
}
Write-Output "Saved local test logs in $OutputDirectory"
