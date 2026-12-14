# Run against the dedicated test emulator prepared per docs/TESTS.md.
param([string]$Serial="emulator-5584",[string]$Out="$PSScriptRoot/../docs/screens")
$ErrorActionPreference='Stop'
if($Serial -notmatch '^emulator-[0-9]+$'){throw 'Requires an isolated Android emulator'}
$env:ANDROID_SERIAL=$Serial
[void][IO.Directory]::CreateDirectory($Out)
if((adb shell wm size) -notmatch '1080x2360'){throw 'Use 1080x2360'}
function Save-PlayerFrame([string]$Page) {
    Start-Sleep -Milliseconds 1600
    adb shell screencap -p /data/local/tmp/resonance-frame.png
    adb pull /data/local/tmp/resonance-frame.png "$Out/$Page.png"
}
function Read-PlayerSession([string]$Step) {
    Start-Sleep -Milliseconds 750
    $state=(adb shell dumpsys media_session | Select-String 'state=PlaybackState' | Select-Object -First 1).Line
    if(!$state -or $state -notmatch 'error=null') {throw "$Step failed"}
    Write-Host "$Step $state"
    if($state -match 'position=([0-9]+)'){return [int64]$Matches[1]}
}
adb shell am force-stop app.resonance
adb shell am start -W -n app.resonance/.MainActivity
Start-Sleep -Milliseconds 2300
adb shell input tap 322 383
Start-Sleep -Milliseconds 930
adb shell input tap 353 1096
Start-Sleep -Milliseconds 1700
adb shell input swipe 308 1464 622 1464 400
$pos=Read-PlayerSession "Drag"
if($pos -lt 126000 -or $pos -gt 145000){throw 'Seek did not reach expected position'}
adb shell input tap 318 1691
$back=Read-PlayerSession "Rewind"
if($pos-$back -lt 5000){throw 'Rewind failed'}
adb shell input tap 765 1691
$forward=Read-PlayerSession "Forward"
if($forward-$back -lt 9000){throw 'Forward failed'}
Save-PlayerFrame "NowPlaying"
adb shell input tap 536 1923
Start-Sleep -Milliseconds 700
Save-PlayerFrame "Lyrics"
adb shell input tap 266 610
$line=Read-PlayerSession "Lyric"
if($line -lt 59900 -or $line -gt 64000){throw 'Lyric seek failed'}
adb shell input tap 635 1718
Start-Sleep -Milliseconds 500
adb shell input keyevent 4
Start-Sleep -Milliseconds 800
adb shell input keyevent 4
Start-Sleep -Milliseconds 820
adb shell input tap 106 381
Save-PlayerFrame "Library"
adb shell input keyevent 127
$null=Read-PlayerSession "Pause"
