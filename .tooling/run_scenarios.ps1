param([string]$Label)
$ErrorActionPreference = 'SilentlyContinue'
$adb = (Resolve-Path '.tooling\android-sdk\platform-tools\adb.exe').Path
$pkg = 'ru.kartaopasnosti.app'
$plus = '57 317'; $minus = '173 317'
function Reset-Gfx { & $adb -s a3da2329 shell dumpsys gfxinfo $pkg reset | Out-Null }
function Save-Gfx([string]$name) {
  Start-Sleep -Milliseconds 800
  $path = ".tooling\v01039-$Label-$name-gfxinfo.txt"
  & $adb -s a3da2329 shell dumpsys gfxinfo $pkg > $path
  $lines = Select-String -Path $path -Pattern 'Total frames rendered|Janky frames:|50th percentile|90th percentile|95th percentile|99th percentile|Number Missed Vsync' | ForEach-Object { $_.Line.Trim() }
  "=== $Label scenario $name ===" | Out-File -FilePath ".tooling\v01039-scenarios-$Label.txt" -Append -Encoding utf8
  $lines | Out-File -FilePath ".tooling\v01039-scenarios-$Label.txt" -Append -Encoding utf8
}
function Swipe { & $adb -s a3da2329 shell input swipe 880 560 480 560 350; Start-Sleep -Milliseconds 180 }
function TapPlus { & $adb -s a3da2329 shell input tap 57 317; Start-Sleep -Milliseconds 180 }
function TapMinus { & $adb -s a3da2329 shell input tap 173 317; Start-Sleep -Milliseconds 180 }
# A: 10 swipes
Reset-Gfx; 1..10 | ForEach-Object { Swipe }; Save-Gfx 'A-pan'
# B: 15 alternating zoom taps
Reset-Gfx; 1..8 | ForEach-Object { TapPlus; TapMinus }; TapPlus; Save-Gfx 'B-zoom'
# C: 5 swipes + 5 alternating zoom taps
Reset-Gfx; 1..5 | ForEach-Object { Swipe; if ($_ % 2 -eq 1) { TapPlus } else { TapMinus } }; Save-Gfx 'C-mixed'
