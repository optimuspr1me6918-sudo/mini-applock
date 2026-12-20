#Requires -Version 5.1
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$Apk = 'F:\adb\app-debug.apk'
$Adb = 'F:\adb\adb.exe'
$ServiceShort = 'com.example.miniapplock/.LockAccessibilityService'
$ServiceFull = 'com.example.miniapplock/com.example.miniapplock.LockAccessibilityService'

function Invoke-Adb {
    param(
        [Parameter(ValueFromRemainingArguments = $true)]
        [string[]]$Arguments
    )

    $output = & $Adb @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) {
        $text = ($output | Out-String).Trim()
        throw "adb $($Arguments -join ' ') failed with exit code $LASTEXITCODE. $text"
    }
    return $output
}

$problems = @()

if (-not (Test-Path -LiteralPath $Adb -PathType Leaf)) {
    $problems += "adb not found: $Adb"
}
if (-not (Test-Path -LiteralPath $Apk -PathType Leaf)) {
    $problems += "APK not found: $Apk"
}

$devices = @()
if (Test-Path -LiteralPath $Adb -PathType Leaf) {
    $deviceLines = @(Invoke-Adb devices)
    $devices = @($deviceLines | Select-String -Pattern '^\S+\s+device\s*$' | ForEach-Object { ($_.Line -split '\s+')[0] })
    $unauthorized = @($deviceLines | Select-String -Pattern '^\S+\s+unauthorized\s*$' | ForEach-Object { ($_.Line -split '\s+')[0] })
    $offline = @($deviceLines | Select-String -Pattern '^\S+\s+offline\s*$' | ForEach-Object { ($_.Line -split '\s+')[0] })

    if ($unauthorized.Count -gt 0) {
        $problems += "adb device unauthorized: $($unauthorized -join ', '). Allow USB debugging on the phone."
    }
    if ($offline.Count -gt 0) {
        $problems += "adb device offline: $($offline -join ', '). Reconnect the phone."
    }
    if ($devices.Count -eq 0 -and $unauthorized.Count -eq 0 -and $offline.Count -eq 0) {
        $problems += 'No connected device found in adb devices. Connect the phone and enable USB debugging.'
    }
}

if ($problems.Count -gt 0) {
    $problems | ForEach-Object { Write-Host "ERROR: $_" }
    exit 1
}

Write-Host "Device: $($devices -join ', ')"

try {
    Invoke-Adb logcat -c | Out-Null
} catch {
    Write-Warning "Could not clear logcat: $($_.Exception.Message)"
}

Write-Host "Installing $Apk"
Invoke-Adb install -r $Apk | Out-Host

Write-Host 'Checking accessibility service via settings get secure enabled_accessibility_services'
$enabled = (Invoke-Adb shell settings get secure enabled_accessibility_services | Out-String).Trim()
if ($enabled -match [regex]::Escape($ServiceShort) -or $enabled -match [regex]::Escape($ServiceFull)) {
    Write-Host "OK: $ServiceShort is enabled."
} else {
    Write-Warning "$ServiceShort is NOT enabled."
    Write-Host "  enabled_accessibility_services = $enabled"
    Write-Host '  Open MiniAppLock > Accessibility settings and enable the service.'
}

Write-Host 'Fresh filtered logcat (MiniAppLock / LockAccessibilityService):'
$log = Invoke-Adb logcat -d -t 300
$matches = $log | Select-String -Pattern 'MiniAppLock','LockAccessibilityService'
if ($matches) {
    $matches | ForEach-Object { $_.Line }
} else {
    Write-Host 'No MiniAppLock / LockAccessibilityService lines in the last 300 logcat entries.'
}
