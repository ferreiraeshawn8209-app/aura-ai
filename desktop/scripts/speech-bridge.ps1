param(
  [switch]$Probe,
  [string]$Culture = "en-US"
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

function Emit([hashtable]$Payload) {
  $json = $Payload | ConvertTo-Json -Compress -Depth 5
  [Console]::Out.WriteLine($json)
  [Console]::Out.Flush()
}

try {
  Add-Type -AssemblyName System.Speech
} catch {
  Emit @{ type = "error"; message = "Windows speech recognition is not available on this PC." }
  exit 2
}

$recognizers = @([System.Speech.Recognition.SpeechRecognitionEngine]::InstalledRecognizers())

if ($Probe) {
  if ($recognizers.Count -eq 0) {
    Emit @{ type = "probe"; ok = $false; recognizers = @(); error = "No Windows speech recognizer is installed. Add a speech language pack in Windows Settings, then restart Aura." }
    exit 0
  }
  Emit @{
    type = "probe"
    ok = $true
    recognizers = @($recognizers | ForEach-Object { @{ culture = $_.Culture.Name; description = $_.Description } })
  }
  exit 0
}

$selected = $recognizers | Where-Object { $_.Culture.Name -eq $Culture } | Select-Object -First 1
if (-not $selected) {
  $selected = $recognizers | Select-Object -First 1
}
if (-not $selected) {
  Emit @{ type = "error"; message = "No Windows speech recognizer is installed. Add a speech language pack in Windows Settings, then restart Aura." }
  exit 2
}

$engine = $null
try {
  $engine = New-Object System.Speech.Recognition.SpeechRecognitionEngine($selected.Culture)
  $engine.LoadGrammar((New-Object System.Speech.Recognition.DictationGrammar))
  try {
    $engine.SetInputToDefaultAudioDevice()
  } catch {
    Emit @{ type = "error"; message = "Windows blocked microphone access. Allow microphone access for desktop apps in Windows Settings, Privacy and security, Microphone." }
    exit 3
  }
  $engine.InitialSilenceTimeout = [TimeSpan]::FromSeconds(8)
  $engine.BabbleTimeout = [TimeSpan]::FromSeconds(2)
  $engine.EndSilenceTimeout = [TimeSpan]::FromSeconds(0.8)
  $engine.EndSilenceTimeoutAmbiguous = [TimeSpan]::FromSeconds(1.2)

  Emit @{
    type = "ready"
    culture = $selected.Culture.Name
    description = $selected.Description
    offline = $true
  }

  while ($true) {
    $result = $engine.Recognize([TimeSpan]::FromSeconds(10))
    if ($null -eq $result) {
      Emit @{ type = "silence" }
      continue
    }
    $confidence = 0.0
    if ($null -ne $result.Confidence) { $confidence = [math]::Round([double]$result.Confidence, 3) }
    Emit @{ type = "final"; text = $result.Text; confidence = $confidence }
  }
} catch {
  Emit @{ type = "error"; message = "The Windows speech engine stopped: " + $_.Exception.Message }
  exit 4
} finally {
  if ($null -ne $engine) {
    try { $engine.Dispose() } catch { }
  }
}
