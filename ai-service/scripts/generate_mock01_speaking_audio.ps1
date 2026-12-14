param(
    [string]$SamplesPath = "$PSScriptRoot\..\data\test_cases\speaking_mock_01_samples.json",
    [string]$OutputDirectory = "$PSScriptRoot\..\data\test_cases\speaking_mock_01_audio"
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Speech
$samples = Get-Content -LiteralPath $SamplesPath -Raw -Encoding UTF8 | ConvertFrom-Json
$null = New-Item -ItemType Directory -Path $OutputDirectory -Force
$synth = New-Object System.Speech.Synthesis.SpeechSynthesizer
$synth.SelectVoice('Microsoft David Desktop')
$format = New-Object System.Speech.AudioFormat.SpeechAudioFormatInfo(
    16000, [System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen,
    [System.Speech.AudioFormat.AudioChannel]::Mono
)

try {
    foreach ($sample in $samples.samples) {
        $band = $sample.target_band.ToString('0.0', [cultureinfo]::InvariantCulture)
        foreach ($part in @('part1', 'part2', 'part3')) {
            $answers = $sample.parts.$part
            $segments = foreach ($answer in $answers) {
                $escaped = [System.Security.SecurityElement]::Escape($answer)
                $escaped -replace '([.!?])\s+', ('${1}<break time="' + $sample.sentence_pause_ms + 'ms"/> ')
            }
            $body = $segments -join '<break time="1000ms"/>'
            $rate = '{0:+0;-0;0}%' -f $sample.rate_percent
            $ssml = '<speak version="1.0" xmlns="http://www.w3.org/2001/10/synthesis" xml:lang="en-US"><prosody rate="' + $rate + '">' + $body + '</prosody></speak>'
            $filename = "mock01_band_${band}_${part}.wav"
            $path = Join-Path $OutputDirectory $filename
            $synth.SetOutputToWaveFile($path, $format)
            $synth.SpeakSsml($ssml)
            $synth.SetOutputToNull()
            Write-Output "Created $filename ($($answers.Count) answers)"
        }
    }
} finally {
    $synth.Dispose()
}
