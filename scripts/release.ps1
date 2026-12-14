param([Parameter(Mandatory=$true)][int]$Code,[Parameter(Mandatory=$true)][string]$Version,[Parameter(Mandatory=$true)][string]$Notes,[ValidateSet("stable","beta")][string]$Channel="stable",[switch]$Upload)
$ErrorActionPreference='Stop'
if(!$env:RESONANCE_KEYSTORE -or !$env:MANIFEST_KEY){throw 'External signing configuration required'}
$notesFile=(Resolve-Path -LiteralPath $Notes).Path
Push-Location "$PSScriptRoot\.."
try {
    & .\gradlew.bat :app:assembleRelease "-PversionCode=$Code" "-PversionName=$Version"
    if ($LASTEXITCODE -ne 0) {throw 'Build failed'}
    $flags=@()
    if($Upload){$flags+='--upload'}
    python server/update-service/publish.py app/build/outputs/apk/release/app-release.apk $notesFile --channel $Channel @flags
    if ($LASTEXITCODE -ne 0) {throw 'Release failed'}
} finally { Pop-Location }