param([Parameter(Mandatory=$true)][string]$Reference,[Parameter(Mandatory=$true)][string]$Out)
$ErrorActionPreference='Stop'
$ffmpeg=python -c "import imageio_ffmpeg; print(imageio_ffmpeg.get_ffmpeg_exe())"
[void][IO.Directory]::CreateDirectory($Out)
# Synthetic audio for the isolated test device only. Mux the supplied sample album art as attached pictures.
$tracks=@(
    @('Beyond the Silence','Resonance','flac',1105,156,318,220,226),
    @('Still Waters','Elen','mp3',354,475,120,294,40),
    @('Daybreak','Kairo','m4a',214,475,120,330,40),
    @('Petal','Livia','flac',77,475,120,392,40)
)
foreach ($song in $tracks) {
    $title,$artist,$ext,$x,$y,$width,$hz,$seconds=$song
    $file=Join-Path $Out "$title.$ext"
    & $ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=${hz}:sample_rate=44100:duration=$seconds" -i $Reference -map 0:a -map 1:v -filter:v "crop=${width}:${width}:${x}:${y}" -c:v mjpeg -q:v 1 -disposition:v:0 attached_pic -metadata "title=$title" -metadata "artist=$artist" -metadata "album=$title" -metadata "genre=Ambient" -ac 2 $file
    if ($LASTEXITCODE -ne 0) {throw "Cannot encode $file"}
}
foreach ($ext in @('wav','opus','ogg','aac')) {
    & $ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=512:sample_rate=48000:duration=15" -ac 2 -metadata "title=Signal $ext" (Join-Path $Out "Signal.$ext")
}
Copy-Item "$PSScriptRoot\test.lrc" -Destination $Out -Force
