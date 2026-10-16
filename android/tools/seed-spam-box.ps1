# Fills Squelch's spam box on a USB-connected phone with the SMS messages from an
# "SMS Backup & Restore" export, so the spam box UI can be tried with real-looking data.
# The export never goes into the app or the repo; it's pushed straight into the app's private
# storage (debug builds only, via run-as). Replaces the current spam box contents.
#
#   powershell -File android\tools\seed-spam-box.ps1 [-Xml samples\sms-....xml] [-Count 40]
param(
    [string]$Xml = (Get-ChildItem "$PSScriptRoot\..\..\samples\*.xml" | Sort-Object LastWriteTime | Select-Object -Last 1).FullName,
    [int]$Count = 40
)
$ErrorActionPreference = 'Stop'
$adb = "$env:LOCALAPPDATA\AndroidDev\sdk\platform-tools\adb.exe"
$pkg = 'com.politicaladblocker.prototype'

[xml]$doc = Get-Content -Raw -Encoding UTF8 $Xml
$sms = @($doc.smses.sms) | Where-Object { $_.type -eq '1' -and $_.body } |
    Sort-Object { [long]$_.date } -Descending | Select-Object -First $Count

$id = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
$entries = foreach ($m in $sms) {
    $id++
    [ordered]@{
        id         = $id
        receivedAt = [long]$m.date
        sender     = $null
        number     = $m.address
        text       = $m.body
        reason     = 'Sample from your export'
    }
}

$tmp = Join-Path $env:TEMP 'spam_box.json'
# No BOM: Android's JSON parser rejects it.
[IO.File]::WriteAllText($tmp, (ConvertTo-Json @($entries) -Depth 3), (New-Object Text.UTF8Encoding($false)))

& $adb shell am force-stop $pkg
& $adb push $tmp /data/local/tmp/spam_box.json | Out-Null
# files/ doesn't exist yet on a freshly cleared app.
& $adb shell "run-as $pkg mkdir -p files && run-as $pkg cp /data/local/tmp/spam_box.json files/spam_box.json"
if ($LASTEXITCODE -ne 0) { throw "Copy into the app's storage failed" }
& $adb shell rm /data/local/tmp/spam_box.json
Remove-Item $tmp
"Seeded $(@($entries).Count) messages into the spam box from $(Split-Path $Xml -Leaf)"
