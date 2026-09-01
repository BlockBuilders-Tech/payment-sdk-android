<#
.SYNOPSIS
    Checks that the payment WebView and its Activity are actually released
    when the payment screen closes.

.DESCRIPTION
    PaymentActivity used to call finish() without ever calling
    webView.destroy(). Finishing an Activity does not release a WebView: it
    owns a native counterpart and a renderer process that live until destroy()
    is called, and its JavaScript - including the gateway's five-second status
    poll - keeps running until then. JsBridge was also an inner class, so the
    WebView held the whole Activity with it.

    This measures both, using nothing but adb.

    Run it against the OLD build first if you can. A test that has never once
    failed has not been shown to test anything.

.PARAMETER Package
    Application id of the app under test.

.PARAMETER Serial
    Device serial, when more than one is attached (see: adb devices).

.EXAMPLE
    .\verify-webview-teardown.ps1
    .\verify-webview-teardown.ps1 -Package ps.blockbuilders.demo -Serial emulator-5554
#>

[CmdletBinding()]
param(
    [string] $Package = 'ps.blockbuilders.demo',
    [string] $Serial  = ''
)

$ErrorActionPreference = 'Stop'

# -- plumbing ------------------------------------------------------------

function Invoke-Adb {
    param([Parameter(ValueFromRemainingArguments = $true)] [string[]] $Arguments)

    $prefix = @()
    if ($Serial) { $prefix = @('-s', $Serial) }

    # adb chatters on stderr even when it succeeds.
    & adb @prefix @Arguments 2>$null
}

function Assert-Environment {
    if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
        throw "adb is not on PATH. Add <Android SDK>\platform-tools to PATH, or open a terminal from Android Studio."
    }

    $devices = @(& adb devices 2>$null |
        Select-Object -Skip 1 |
        Where-Object { $_ -match '\sdevice$' })

    if ($devices.Count -eq 0) {
        throw "No device attached. Check 'adb devices' and that USB debugging is enabled."
    }
    if ($devices.Count -gt 1 -and -not $Serial) {
        throw "$($devices.Count) devices attached. Re-run with -Serial <serial>."
    }
}

function Get-AppPid {
    $found = (Invoke-Adb shell pidof $Package | Out-String).Trim()
    if (-not $found) { return $null }
    # pidof can return several pids; the first is the main process.
    return ($found -split '\s+')[0]
}

# Live Activity objects in the app process.
#
# dumpsys meminfo prints an Objects block:
#
#     Views:       42        ViewRootImpl:      1
#     AppContexts:  5          Activities:      2
#
# A destroyed Activity still counted here is still reachable - which is
# exactly what this leak looks like.
function Get-ActivityCount {
    $dump = Invoke-Adb shell dumpsys meminfo $Package | Out-String

    if ($dump -match 'Activities:\s+(\d+)') {
        return [int]$Matches[1]
    }

    # No Objects block means the process is not running.
    return -1
}

# WebView renderer processes belonging to this app. Each live WebView keeps a
# sandboxed renderer; it goes away on destroy() and lingers without it.
function Get-RendererCount {
    # The quotes around '-A' are load-bearing. Bare, PowerShell reads it as an
    # abbreviation of this function's own -Arguments parameter and fails with
    # "Missing an argument for parameter 'Arguments'" before adb is ever run.
    $psOut = Invoke-Adb shell ps '-A' | Out-String
    $lines = $psOut -split "`r?`n"
    return @($lines | Where-Object {
        $_ -match [regex]::Escape($Package) -and $_ -match 'sandboxed_process|webview'
    }).Count
}

# Nudge the app into collecting garbage.
#
# Activity counts only mean something after a collection: an Activity that is
# merely uncollected-yet is not a leak. Trimming to COMPLETE asks the runtime
# to release what it can. That is a request, not a guarantee, so sample a few
# times and take the lowest reading.
function Measure-SettledActivityCount {
    param([int] $Samples = 4)

    $appPid = Get-AppPid
    $readings = @()

    for ($i = 1; $i -le $Samples; $i++) {
        if ($appPid) { Invoke-Adb shell am send-trim-memory $appPid COMPLETE | Out-Null }
        Start-Sleep -Seconds 2
        $readings += (Get-ActivityCount)
    }

    Write-Host "        readings: $($readings -join ', ')" -ForegroundColor DarkGray
    return ($readings | Measure-Object -Minimum).Minimum
}

function Write-Step { param([string] $Text) Write-Host "`n=== $Text ===" -ForegroundColor Cyan }
function Write-Pass { param([string] $Text) Write-Host "  PASS  $Text" -ForegroundColor Green }
function Write-Fail { param([string] $Text) Write-Host "  FAIL  $Text" -ForegroundColor Red }
function Write-Note { param([string] $Text) Write-Host "        $Text" -ForegroundColor DarkGray }

function Wait-ForTester {
    param([string] $Instruction)
    Write-Host ""
    Write-Host "  ON THE DEVICE: $Instruction" -ForegroundColor Yellow
    Read-Host  "  press Enter when done" | Out-Null
}

# -- the test ------------------------------------------------------------

Assert-Environment

Write-Host "Package: $Package"
if ($Serial) { Write-Host "Device:  $Serial" }

$failures = 0

Write-Step "1. Baseline"

Wait-ForTester "open the app and stay on its first screen - do NOT start a payment yet"

if (-not (Get-AppPid)) {
    throw "$Package is not running. Launch it on the device, then re-run."
}

$baselineActivities = Measure-SettledActivityCount
$baselineRenderers  = Get-RendererCount

Write-Note "activities: $baselineActivities, webview renderers: $baselineRenderers"

if ($baselineActivities -lt 1) {
    throw "Expected at least one Activity. Is the app in the foreground?"
}

Write-Step "2. Payment screen open"

Wait-ForTester "start a payment and pick QR or e-SADAD so the gateway is polling. Leave it up ~20s"

$openActivities = Get-ActivityCount
$openRenderers  = Get-RendererCount

Write-Note "activities: $openActivities, webview renderers: $openRenderers"

if ($openActivities -gt $baselineActivities) {
    Write-Pass "payment screen is up ($baselineActivities -> $openActivities activities)"
} else {
    Write-Fail "activity count did not rise - was a payment actually opened?"
    Write-Note "Everything below is meaningless if the screen never opened."
    $failures++
}

if ($openRenderers -lt 1) {
    Write-Note "No renderer process seen; some devices name these differently."
    Write-Note "The activity check below is the one that matters."
}

Write-Step "3. Close it - the actual test"

Wait-ForTester "press Back to leave the payment screen, and stop there"

Write-Note "settling (trim + sample)..."
$closedActivities = Measure-SettledActivityCount
$closedRenderers  = Get-RendererCount

Write-Note "activities: $closedActivities, webview renderers: $closedRenderers"

if ($closedActivities -le $baselineActivities) {
    Write-Pass "PaymentActivity was released (back to $closedActivities)"
} else {
    Write-Fail "PaymentActivity still alive after closing ($closedActivities, baseline $baselineActivities)"
    Write-Note "This is the leak: the WebView outlives the screen and holds the"
    Write-Note "Activity through its JavascriptInterface. Expected to FAIL on the old build."
    $failures++
}

if ($openRenderers -eq 0) {
    Write-Note "renderer check skipped - none were detected while open"
} elseif ($closedRenderers -lt $openRenderers) {
    Write-Pass "webview renderer released ($openRenderers -> $closedRenderers)"
} else {
    Write-Fail "webview renderer still running ($openRenderers -> $closedRenderers)"
    Write-Note "destroy() is what releases it; finish() alone does not."
    $failures++
}

Write-Step "4. Backgrounding pauses the WebView"

Wait-ForTester "open a payment again, then press Home"

$appPid = Get-AppPid
if ($appPid) {
    Write-Pass "app still resident in the background (pid $appPid)"
    Write-Note "onPause forwards to webView.onPause(), suspending JS timers, so the"
    Write-Note "five-second poll stops while the user is elsewhere. Not observable"
    Write-Note "from adb - use a proxy if you need proof rather than code review."
} else {
    Write-Note "app process is gone; nothing to check here."
}

Wait-ForTester "return to the app and confirm the payment screen still works"

Write-Step "5. Normal path still works"

Write-Note "Teardown must not break delivery. finishWith() dispatches the callbacks"
Write-Note "BEFORE finish(), and this is what checks that ordering survived."

Wait-ForTester "complete one real payment and watch the demo's on-screen log"

$answer = Read-Host "  did the callback fire and the result reach the app? [y/N]"
if ($answer -match '^(y|yes)$') {
    Write-Pass "callbacks still delivered"
} else {
    Write-Fail "callbacks did not arrive - teardown has broken result delivery"
    $failures++
}

# -- verdict -------------------------------------------------------------

Write-Host ""
if ($failures -eq 0) {
    Write-Host "ALL CHECKS PASSED" -ForegroundColor Green
    exit 0
}

Write-Host "$failures CHECK(S) FAILED" -ForegroundColor Red
Write-Host "On the old build (payment-sdk-android 1.0.2), step 3 is expected to fail." -ForegroundColor DarkGray
exit 1
