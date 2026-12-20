#Requires -Version 5.1
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$Apk = 'F:\adb\app-debug.apk'
$Adb = 'F:\adb\adb.exe'
$ServiceComponent = 'com.example.miniapplock/com.example.miniapplock.LockAccessibilityService'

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

if (-not (Test-Path -LiteralPath $Adb -PathType Leaf)) {
    throw "adb not found: $Adb"
}
if (-not (Test-Path -LiteralPath $Apk -PathType Leaf)) {
    throw "APK not found: $Apk"
}

Write-Host "Installing $Apk"
Invoke-Adb install -r $Apk | Out-Host

Write-Host 'Checking accessibility service status'
$enabled = (Invoke-Adb shell settings get secure enabled_accessibility_services | Out-String).Trim()
$accessibilityOn = (Invoke-Adb shell settings get secure accessibility_enabled | Out-String).Trim()
$dumpsys = (Invoke-Adb shell dumpsys accessibility | Out-String)

if ($accessibilityOn -eq '1' -and $enabled -match [regex]::Escape($ServiceComponent) -and $dumpsys -match [regex]::Escape($ServiceComponent)) {
    Write-Host "OK: $ServiceComponent is enabled and known to AccessibilityManager."
} else {
    Write-Warning "Accessibility service is not fully enabled: $ServiceComponent"
    Write-Host "  accessibility_enabled = $accessibilityOn"
    Write-Host "  enabled_accessibility_services = $enabled"
    Write-Host '  Open MiniAppLock > Accessibility settings and enable the service.'
}

Write-Host 'Filtered logcat (MiniAppLock):'
$log = Invoke-Adb logcat -d -t 300
$matches = $log | Select-String -Pattern 'MiniAppLock','com\.example\.miniapplock','LockAccessibilityService','PinActivity'
if ($matches) {
    $matches | ForEach-Object { $_.Line }
} else {
    Write-Host 'No MiniAppLock lines in the last 300 logcat entries.'
}
