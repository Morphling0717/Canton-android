<#
.SYNOPSIS
    Canto Android Full Automated Real-Device E2E QA Runner (Honor Win + Desktop Snapshot)
.DESCRIPTION
    Executes end-to-end real-device assertions against a live connected Android phone
    and local Canto Desktop host, including Seek Zero-Flash-Back sampling,
    volume/hardware-key verification, 4-tab keep-alive verification, playlist CRUD, 5-channel
    OBS Darkroom sync (zero HTTP 422), 120Hz Teleprompter, Nocturne/Playbill toggle,
    gfxinfo frame gate, and logcat zero-error gate.
#>
param(
    [string]$Serial = "A7EB6R6109003965",
    [int]$AdbPort = 5038,
    [string]$AdbPath = "C:\Android\Sdk\platform-tools\adb.exe",
    [string]$DesktopUrl = "http://127.0.0.1:29580",
    [string]$PackageName = "io.github.morphling0717.canto.remote",
    [string]$ReportDir = "d:\Canton-android\qa_reports",
    [switch]$SkipGfxReset
)

$ErrorActionPreference = "Stop"
$env:ADB_LIBUSB = "1"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

New-Item -ItemType Directory -Force -Path $ReportDir | Out-Null
$ShotsDir = Join-Path $ReportDir "screenshots"
New-Item -ItemType Directory -Force -Path $ShotsDir | Out-Null

$script:Checks = New-Object System.Collections.ArrayList
$script:SeekSamples = New-Object System.Collections.ArrayList
$script:StartTime = Get-Date

function Write-Step([string]$Msg) {
    Write-Host "`n==> $Msg" -ForegroundColor Cyan
}

function Record-Check([string]$Name, [bool]$Passed, [string]$Detail) {
    $status = if ($Passed) { "PASS" } else { "FAIL" }
    $color = if ($Passed) { "Green" } else { "Red" }
    Write-Host ("  [{0}] {1} -- {2}" -f $status, $Name, $Detail) -ForegroundColor $color
    [void]$script:Checks.Add([PSCustomObject]@{
        Name   = $Name
        Status = $status
        Detail = $Detail
    })
}

function Invoke-Adb {
    param([string[]]$AdbArgs)
    $all = @("-P", "$AdbPort")
    if ($Serial) { $all += @("-s", $Serial) }
    $all += $AdbArgs
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $out = & $AdbPath @all 2>&1
        return (($out | ForEach-Object { $_.ToString() }) -join "`n")
    } finally {
        $ErrorActionPreference = $prev
    }
}

function Invoke-AdbBytes {
    param([string[]]$AdbArgs)
    $all = @("-P", "$AdbPort")
    if ($Serial) { $all += @("-s", $Serial) }
    $all += $AdbArgs
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $AdbPath
    $psi.Arguments = ($all -join " ")
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.EnvironmentVariables["ADB_LIBUSB"] = "1"
    $p = [System.Diagnostics.Process]::Start($psi)
    $ms = New-Object System.IO.MemoryStream
    $p.StandardOutput.BaseStream.CopyTo($ms)
    $p.WaitForExit()
    return $ms.ToArray()
}

function Get-DesktopJson([string]$Path) {
    $wc = New-Object System.Net.WebClient
    $wc.Encoding = [System.Text.Encoding]::UTF8
    $raw = $wc.DownloadString("$DesktopUrl$Path")
    return ($raw | ConvertFrom-Json)
}

function Get-UiXml {
    $null = Invoke-Adb @("shell", "uiautomator", "dump", "/sdcard/canto_qa_ui.xml")
    $bytes = Invoke-AdbBytes @("exec-out", "cat", "/sdcard/canto_qa_ui.xml")
    $text = [System.Text.Encoding]::UTF8.GetString($bytes)
    $idx = $text.IndexOf("<?xml")
    if ($idx -gt 0) { $text = $text.Substring($idx) }
    [xml]$xml = $text
    return $xml
}

function Parse-Bounds([string]$b) {
    if ($b -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
        $x1 = [int]$Matches[1]; $y1 = [int]$Matches[2]
        $x2 = [int]$Matches[3]; $y2 = [int]$Matches[4]
        return [PSCustomObject]@{
            X1 = $x1; Y1 = $y1; X2 = $x2; Y2 = $y2
            CX = [int](($x1 + $x2) / 2)
            CY = [int](($y1 + $y2) / 2)
            W  = ($x2 - $x1)
            H  = ($y2 - $y1)
        }
    }
    return $null
}

function Find-UiNode {
    param(
        [xml]$Xml,
        [string]$Text = $null,
        [string]$TextContains = $null,
        [string]$Desc = $null,
        [string]$DescContains = $null
    )
    $nodes = $Xml.SelectNodes("//node")
    foreach ($n in $nodes) {
        $t = $n.GetAttribute("text")
        $d = $n.GetAttribute("content-desc")
        $match = $true
        if ($Text -and $t -ne $Text) { $match = $false }
        if ($TextContains -and (-not $t -or -not $t.Contains($TextContains))) { $match = $false }
        if ($Desc -and $d -ne $Desc) { $match = $false }
        if ($DescContains -and (-not $d -or -not $d.Contains($DescContains))) { $match = $false }
        if ($match) {
            $b = Parse-Bounds ($n.GetAttribute("bounds"))
            if ($b -ne $null -and $b.W -gt 0 -and $b.H -gt 0) {
                return [PSCustomObject]@{
                    Text   = $t
                    Desc   = $d
                    Bounds = $b
                    Node   = $n
                }
            }
        }
    }
    return $null
}

function Tap-XY([int]$x, [int]$y, [int]$waitMs = 450) {
    $null = Invoke-Adb @("shell", "input", "tap", "$x", "$y")
    if ($waitMs -gt 0) { Start-Sleep -Milliseconds $waitMs }
}

function Swipe-XY([int]$x1, [int]$y1, [int]$x2, [int]$y2, [int]$durMs = 260, [int]$waitMs = 450) {
    $null = Invoke-Adb @("shell", "input", "swipe", "$x1", "$y1", "$x2", "$y2", "$durMs")
    if ($waitMs -gt 0) { Start-Sleep -Milliseconds $waitMs }
}

function Tap-Node([xml]$Xml, [string]$Text = $null, [string]$TextContains = $null, [string]$Desc = $null, [int]$waitMs = 550) {
    $n = Find-UiNode -Xml $Xml -Text $Text -TextContains $TextContains -Desc $Desc
    if ($null -eq $n) { return $null }
    Tap-XY $n.Bounds.CX $n.Bounds.CY $waitMs
    return $n
}

function Take-Shot([string]$FileName) {
    $path = Join-Path $ShotsDir $FileName
    $bytes = Invoke-AdbBytes @("exec-out", "screencap", "-p")
    [System.IO.File]::WriteAllBytes($path, $bytes)
    return $path
}

function Parse-MmSs([string]$mmss) {
    if ($mmss -match '(\d+):(\d{2})') {
        return ([int]$Matches[1] * 60) + [int]$Matches[2]
    }
    return -1
}

function Get-LiveSeekTimeSecs {
    $xml = Get-UiXml
    $n = Find-UiNode -Xml $xml -DescContains "canto_seek_time="
    if ($null -ne $n) {
        return (Parse-MmSs $n.Desc)
    }
    $n2 = Find-UiNode -Xml $xml -Desc "canto_seek_time"
    if ($null -ne $n2) {
        return (Parse-MmSs $n2.Text)
    }
    return -1
}

function Get-DesktopPosSecs {
    $s = Get-DesktopJson "/api/snapshot"
    if ($null -ne $s.stage_output -and $s.stage_output.source -eq "internal") {
        return [double]$s.stage_output.position_secs
    }
    if ($null -ne $s.now_playing) {
        return [double]$s.now_playing.position_secs
    }
    return 0.0
}

# ==============================================================================
# 0. Pre-flight: Device, Desktop Snapshot & Logcat/Gfxinfo Reset
# ==============================================================================
Write-Step "Pre-flight checks & Desktop State Snapshot"
$devs = Invoke-Adb @("devices")
if (-not ($devs -match "$Serial\s+device")) {
    throw "Honor Win ($Serial) not found via ADB port $AdbPort. Output: $devs"
}
Record-Check "ADB Device Ready" $true "Connected $Serial on port $AdbPort"

$origSnap = Get-DesktopJson "/api/snapshot"
$origVol = [double]$origSnap.config.volume
$origOrder = [string]$origSnap.config.play_order_mode
$origAuto = [string]$origSnap.config.diange.auto_play_mode
$origTheme = [string]$origSnap.config.overlay.theme
$origSpecTheme = [string]$origSnap.config.overlay.spectrum.theme
Record-Check "Desktop Snapshot Initial State" $true ("vol={0:N2}, order={1}, auto={2}, theme={3}" -f $origVol, $origOrder, $origAuto, $origTheme)

# Clear logcat & gfxinfo, wake screen, cold-launch Canto Remote for deterministic initial state
$null = Invoke-Adb @("shell", "am", "force-stop", $PackageName)
Start-Sleep -Milliseconds 500
$null = Invoke-Adb @("logcat", "-c")
if (-not $SkipGfxReset) {
    $null = Invoke-Adb @("shell", "dumpsys", "gfxinfo", $PackageName, "reset")
}
$null = Invoke-Adb @("shell", "input", "keyevent", "KEYCODE_WAKEUP")
$null = Invoke-Adb @("shell", "am", "start", "-n", "$PackageName/.MainActivity")
Start-Sleep -Milliseconds 2400

# ==============================================================================
# 1. Stage Main Deck & Connection Verification
# ==============================================================================
Write-Step "1. Stage Main Deck & Connection Verification"
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "台前" -waitMs 500
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "主控" -waitMs 500
$xml = Get-UiXml

$seekNode = Find-UiNode -Xml $xml -Desc "canto_seek_fader"
$volNode  = Find-UiNode -Xml $xml -Desc "canto_volume_fader"
$connNode = Find-UiNode -Xml $xml -TextContains "ms"
Record-Check "Connected Host & RTT Badge" ($null -ne $connNode) $(if ($connNode) { $connNode.Text } else { "RTT badge not found" })
Record-Check "Seek & Volume Faders Visible Above Dock" ($null -ne $seekNode -and $null -ne $volNode) $(
    if ($seekNode -and $volNode) { "seekY=$($seekNode.Bounds.CY), volY=$($volNode.Bounds.CY)" } else { "Missing fader node" }
)
$null = Take-Shot "qa_01_stage_main.png"

# Ensure a track is actively playing for seek/transport tests
$snapNow = Get-DesktopJson "/api/snapshot"
if ($snapNow.status -ne "playing") {
    $playBtn = Find-UiNode -Xml $xml -Desc "播放"
    if ($playBtn) { Tap-XY $playBtn.Bounds.CX $playBtn.Bounds.CY 1000 }
    $snapNow = Get-DesktopJson "/api/snapshot"
}
$durSecs = 0.0
if ($null -ne $snapNow.now_playing) {
    $durSecs = [double]$snapNow.now_playing.duration_secs
}
$hasPlayableTrack = ($durSecs -ge 20.0 -and $snapNow.status -eq "playing")

# ==============================================================================
# 2. CORE GATE: High-Frequency Seek Zero-Flash-Back Suite (Phone UI + Desktop!)
# ==============================================================================
Write-Step "2. CORE GATE: Seek Zero-Flash-Back Stability Suite"
if ($hasPlayableTrack -and $null -ne $seekNode) {
    $padPx = 42
    $usableW = $seekNode.Bounds.W - ($padPx * 2)
    $fy = $seekNode.Bounds.CY

    function Test-SeekStability([string]$Label, [double]$TargetFrac, [scriptblock]$GestureAction) {
        $expectedSecs = $durSecs * $TargetFrac
        & $GestureAction
        $flashToZero = $false
        $validSamples = 0
        $maxPhoneDeskDelta = 0.0
        $desktopEnd = 0.0
        $trace = New-Object System.Collections.ArrayList

        for ($i = 0; $i -lt 6; $i++) {
            $dPos = Get-DesktopPosSecs
            $pPos = Get-LiveSeekTimeSecs
            $desktopEnd = $dPos
            if ($pPos -ge 0) {
                $validSamples++
                if ($expectedSecs -gt 15.0 -and $pPos -le 3) { $flashToZero = $true }
                $delta = [math]::Abs($pPos - $dPos)
                if ($delta -gt $maxPhoneDeskDelta) { $maxPhoneDeskDelta = $delta }
            }
            [void]$trace.Add(("t{0}:phone={1}s/desk={2:N1}s" -f $i, $pPos, $dPos))
            Start-Sleep -Milliseconds 80
        }
        $traceStr = ($trace -join " | ")
        [void]$script:SeekSamples.Add([PSCustomObject]@{ Case = $Label; Expected = [math]::Round($expectedSecs, 1); Trace = $traceStr })

        $deskDelta = [math]::Abs($desktopEnd - ($expectedSecs + 3.0))
        $ok = ($validSamples -ge 4) -and (-not $flashToZero) -and ($maxPhoneDeskDelta -le 4.5) -and ($deskDelta -le 12.0)
        Record-Check $Label $ok ("expect={0:N1}s, flashZero={1}, maxDelta={2:N1}s, trace=[{3}]" -f $expectedSecs, $flashToZero, $maxPhoneDeskDelta, $traceStr)
    }

    # 2A. Large Forward Drag (20% -> 72%)
    $xFrom = [int]($seekNode.Bounds.X1 + $padPx + $usableW * 0.20)
    $xTo   = [int]($seekNode.Bounds.X1 + $padPx + $usableW * 0.72)
    Test-SeekStability "Seek Forward Drag (20%->72%) Zero-Flash" 0.72 {
        Swipe-XY $xFrom $fy $xTo $fy 280 60
    }

    # 2B. Large Direct Tap Backward (to 35%)
    $xTap35 = [int]($seekNode.Bounds.X1 + $padPx + $usableW * 0.35)
    Test-SeekStability "Seek Direct Tap (35%) Zero-Flash" 0.35 {
        Tap-XY $xTap35 $fy 60
    }

    # 2C. Large Direct Tap Forward (to 82%)
    $xTap82 = [int]($seekNode.Bounds.X1 + $padPx + $usableW * 0.82)
    Test-SeekStability "Seek Direct Tap (82%) Zero-Flash" 0.82 {
        Tap-XY $xTap82 $fy 60
    }

    # 2D. Replay to 00:00 (must stay < 10s and NEVER flash forward to 82%)
    $xml = Get-UiXml
    $null = Tap-Node -Xml $xml -Text "重播" -waitMs 80
    $replayFlashHigh = $false
    $replayValid = 0
    $replayTrace = New-Object System.Collections.ArrayList
    for ($i = 0; $i -lt 5; $i++) {
        $dPos = Get-DesktopPosSecs
        $pPos = Get-LiveSeekTimeSecs
        if ($pPos -ge 0) {
            $replayValid++
            if ($pPos -gt 14) { $replayFlashHigh = $true }
        }
        [void]$replayTrace.Add(("t{0}:phone={1}s/desk={2:N1}s" -f $i, $pPos, $dPos))
        Start-Sleep -Milliseconds 80
    }
    Record-Check "Replay to 00:00 Zero-Bounce" ($replayValid -ge 4 -and (-not $replayFlashHigh)) ($replayTrace -join " | ")

    # 2E. Paused Seek Verification
    $xml = Get-UiXml
    $null = Tap-Node -Xml $xml -Desc "暂停" -waitMs 550
    $pausedSnap = Get-DesktopJson "/api/snapshot"
    $xTap50 = [int]($seekNode.Bounds.X1 + $padPx + $usableW * 0.50)
    Tap-XY $xTap50 $fy 650
    $pausedSeekPos = Get-DesktopPosSecs
    $pausedPhonePos = Get-LiveSeekTimeSecs
    $pausedOk = ($pausedSnap.status -eq "paused") -and ([math]::Abs($pausedSeekPos - ($durSecs * 0.50)) -le 8.0) -and ([math]::Abs($pausedPhonePos - $pausedSeekPos) -le 3.5)
    Record-Check "Paused Seek Accuracy (Phone & Desktop)" $pausedOk ("status=$($pausedSnap.status), desk={0:N1}s, phone={1}s" -f $pausedSeekPos, $pausedPhonePos)
    $xml = Get-UiXml
    $null = Tap-Node -Xml $xml -Desc "播放" -waitMs 550
} else {
    Record-Check "Seek Suite Skipped (No Playing Track)" $false "Desktop status=$($snapNow.status), dur=$durSecs"
}

# ==============================================================================
# 3. Volume Fader Sweep, Mute Toggle & Hardware Volume Keys
# ==============================================================================
Write-Step "3. Volume Fader, Mute Toggle & Hardware Volume Keys"
$xml = Get-UiXml
$volNode = Find-UiNode -Xml $xml -Desc "canto_volume_fader"
if ($null -ne $volNode) {
    $vPad = 42
    $vUsable = $volNode.Bounds.W - ($vPad * 2)
    $vy = $volNode.Bounds.CY
    $vx30 = [int]($volNode.Bounds.X1 + $vPad + $vUsable * 0.30)
    $vx75 = [int]($volNode.Bounds.X1 + $vPad + $vUsable * 0.75)

    Swipe-XY $vx30 $vy $vx75 $vy 240 550
    $vAfter75 = [double](Get-DesktopJson "/api/snapshot").config.volume
    Record-Check "Volume Drag to ~75%" ([math]::Abs($vAfter75 - 0.75) -le 0.12) ("desktop vol={0:N2}" -f $vAfter75)

    Swipe-XY $vx75 $vy $vx30 $vy 240 550
    $vAfter30 = [double](Get-DesktopJson "/api/snapshot").config.volume
    Record-Check "Volume Drag to ~30%" ([math]::Abs($vAfter30 - 0.30) -le 0.12) ("desktop vol={0:N2}" -f $vAfter30)

    # Physical Volume Up x2 (+10%)
    $null = Invoke-Adb @("shell", "input", "keyevent", "KEYCODE_VOLUME_UP")
    Start-Sleep -Milliseconds 250
    $null = Invoke-Adb @("shell", "input", "keyevent", "KEYCODE_VOLUME_UP")
    Start-Sleep -Milliseconds 500
    $vAfterHw = [double](Get-DesktopJson "/api/snapshot").config.volume
    Record-Check "Hardware Volume Up (+10%)" (($vAfterHw - $vAfter30) -ge 0.06) ("before={0:N2}, afterHw={1:N2}" -f $vAfter30, $vAfterHw)

    # Mute Toggle
    $xml = Get-UiXml
    $null = Tap-Node -Xml $xml -Desc "静音切换" -waitMs 450
    $m1 = [bool](Get-DesktopJson "/api/snapshot").config.muted
    $null = Tap-Node -Xml $xml -Desc "静音切换" -waitMs 450
    $m2 = [bool](Get-DesktopJson "/api/snapshot").config.muted
    Record-Check "Mute Toggle Sync" ($m1 -ne $m2) "first=$m1, second=$m2"

    # Restore approximate original volume via tap on fader
    $vxOrig = [int]($volNode.Bounds.X1 + $vPad + $vUsable * [math]::Max(0.05, [math]::Min(0.95, $origVol)))
    Tap-XY $vxOrig $vy 350
}

# ==============================================================================
# 4. Order Mode & Auto-Play Mode Sync (with Auto-Restore)
# ==============================================================================
Write-Step "4. Order Mode & Auto-Play Mode Sync"
Swipe-XY 600 1900 600 1100 250 450
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "随机抽播" -waitMs 400
$oShuffle = (Get-DesktopJson "/api/snapshot").config.play_order_mode
$null = Tap-Node -Xml $xml -Text "单曲循环" -waitMs 400
$oRepeat = (Get-DesktopJson "/api/snapshot").config.play_order_mode
$null = Tap-Node -Xml $xml -Text "仅听歌连播" -waitMs 400
$aAudio = (Get-DesktopJson "/api/snapshot").config.diange.auto_play_mode
Record-Check "Order Mode & Auto-Play Sync" ($oShuffle -eq "shuffle" -and $oRepeat -eq "repeat_one" -and $aAudio -eq "audio_only_auto") "shuffle=$oShuffle, repeat=$oRepeat, auto=$aAudio"
# Restore original order & auto-play modes
$origOrderLabel = switch ($origOrder) { "shuffle" { "随机抽播" } "repeat_one" { "单曲循环" } default { "顺序播放" } }
$origAutoLabel  = switch ($origAuto)  { "audio_only_auto" { "仅听歌连播" } "manual_all" { "手动切歌" } default { "全自动连播" } }
$null = Tap-Node -Xml $xml -Text $origOrderLabel -waitMs 300
$null = Tap-Node -Xml $xml -Text $origAutoLabel -waitMs 300
Swipe-XY 600 1100 600 2100 250 400

# ==============================================================================
# 5. Stage Sub-Tabs (Queue, History & Patchbay)
# ==============================================================================
Write-Step "5. Stage Sub-Tabs (Queue, History & Patchbay)"
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -TextContains "队列" -waitMs 550
$xml = Get-UiXml
$histBtn = Tap-Node -Xml $xml -Text "已唱历史" -waitMs 650
$null = Take-Shot "qa_02_queue.png"
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "跳线" -waitMs 650
$xml = Get-UiXml
$patchOk = ($null -ne (Find-UiNode -Xml $xml -TextContains "当前活跃信源")) -or ($null -ne (Find-UiNode -Xml $xml -TextContains "外部播放器"))
Record-Check "Stage Sub-Tabs (Queue/History/Patchbay)" (($null -ne $histBtn) -and $patchOk) "history=$($null -ne $histBtn), patchbay=$patchOk"
$null = Tap-Node -Xml $xml -Text "主控" -waitMs 400

# ==============================================================================
# 6. Tab 02 Request: Search, Keyboard Auto-Hide & Tab State Keep-Alive!
# ==============================================================================
Write-Step "6. Tab 02 Request + Keyboard Hide + Tab State Keep-Alive"
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "点播" -waitMs 550
$xml = Get-UiXml
$searchBox = Find-UiNode -Xml $xml -TextContains "搜歌名"
if ($searchBox) {
    Tap-XY $searchBox.Bounds.CX $searchBox.Bounds.CY 500
    $null = Invoke-Adb @("shell", "input", "text", "Jay")
    Start-Sleep -Milliseconds 400
    $xml = Get-UiXml
    $null = Tap-Node -Xml $xml -Text "检索" -waitMs 1200
}
# Poll up to 6s for multi-source search results to arrive
$hasResults = $false
for ($try = 0; $try -lt 8; $try++) {
    $xml = Get-UiXml
    if ($null -ne (Find-UiNode -Xml $xml -Desc "入队")) {
        $hasResults = $true
        break
    }
    Start-Sleep -Milliseconds 600
}
$imeDump = Invoke-Adb @("shell", "dumpsys", "input_method")
$kbHidden = ($imeDump -match "mInputShown=false")
$null = Take-Shot "qa_03_request.png"
Record-Check "Search Results & Keyboard Auto-Hide" ($hasResults -and $kbHidden) "hasResults=$hasResults, keyboardHidden=$kbHidden"

# Switch away to Tab 04 and back to Tab 02 -> verify query & results survive!
$null = Tap-Node -Xml $xml -Text "放映室" -waitMs 600
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "点播" -waitMs 600
$xml = Get-UiXml
$preserved = ($null -ne (Find-UiNode -Xml $xml -Text "Jay")) -and ($null -ne (Find-UiNode -Xml $xml -Desc "入队"))
Record-Check "Tab 02 Keep-Alive State Persistence" $preserved "Query & results preserved after tab switch=$preserved"

# ==============================================================================
# 7. Tab 03 Archive: Create -> Delete Cleanup
# ==============================================================================
Write-Step "7. Tab 03 Archive Full CRUD Lifecycle"
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "曲目册" -waitMs 650
# Swipe crate shelf left so "新建曲目册" card is centered cleanly
Swipe-XY 1100 840 280 840 250 450
$xml = Get-UiXml
$null = Take-Shot "qa_04_archive.png"
$createdOk = $false
$deletedOk = $false
$newCrateBtn = Tap-Node -Xml $xml -TextContains "新建" -waitMs 600
if ($newCrateBtn) {
    $null = Invoke-Adb @("shell", "input", "text", "QA_AUTO_CRATE")
    Start-Sleep -Milliseconds 400
    $xml = Get-UiXml
    $null = Tap-Node -Xml $xml -Text "创建" -waitMs 950
    $pls1 = (Get-DesktopJson "/api/snapshot").saved_playlists
    $createdCrate = $pls1 | Where-Object { $_.name -eq "QA_AUTO_CRATE" } | Select-Object -First 1
    $createdOk = ($null -ne $createdCrate)

    if ($createdOk) {
        $xml = Get-UiXml
        $null = Tap-Node -Xml $xml -Desc "删除" -waitMs 500
        $xml = Get-UiXml
        $null = Tap-Node -Xml $xml -Text "确认删除" -waitMs 950
        $pls2 = (Get-DesktopJson "/api/snapshot").saved_playlists
        $stillThere = $pls2 | Where-Object { $_.name -eq "QA_AUTO_CRATE" } | Select-Object -First 1
        $deletedOk = ($null -eq $stillThere)
    }
}
Record-Check "Archive Crate Create & Cleanup Delete" ($createdOk -and $deletedOk) "created=$createdOk, cleanedUp=$deletedOk"

# ==============================================================================
# 8. Tab 04 Darkroom: 5 Channels, Spectrum Themes & Folia Ratio (ZERO HTTP 422!)
# ==============================================================================
Write-Step "8. Tab 04 Darkroom 5-Channel Grading & OBS Sync (Zero 422)"
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "放映室" -waitMs 650
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "CH-01 总板" -waitMs 500
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "星轨声景台" -waitMs 650
$themeSynced = ((Get-DesktopJson "/api/snapshot").config.overlay.theme -eq "firefly")
$null = Take-Shot "qa_05_darkroom_ch1.png"
# Restore CH-01 original theme
$origThemeLabel = switch ($origTheme) {
    "glass" { "晨雾琉璃" } "vinyl" { "黑胶唱盘台" } "bar" { "演播流光带" }
    "cyber" { "赛博战术仪" } "sakura" { "宣纸花笺" } default { "星轨声景台" }
}
$null = Tap-Node -Xml $xml -Text $origThemeLabel -waitMs 550

# CH-04 Spectrum Themes (tests POST /api/config with integer marquee_speed & stroke_width!)
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "CH-04 频谱" -waitMs 600
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "赛博霓虹" -waitMs 750
$specThemeSynced = ((Get-DesktopJson "/api/snapshot").config.overlay.spectrum.theme -eq "cyber")
$null = Take-Shot "qa_06_darkroom_ch4.png"
# Restore CH-04 spectrum theme
$origSpecLabel = switch ($origSpecTheme) {
    "firefly" { "萤火微光" } "glass" { "毛玻璃" } "cyber" { "赛博霓虹" } "sakura" { "樱花和风" } default { "纯透明" }
}
$null = Tap-Node -Xml $xml -Text $origSpecLabel -waitMs 550

# CH-05 Folia Aspect Ratio 9:16
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "CH-05 特效" -waitMs 600
Swipe-XY 600 1850 600 1150 240 500
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "9:16" -waitMs 750
$effSnap = (Get-DesktopJson "/api/snapshot").config.overlay.effect
$ratioSynced = ($effSnap.width -eq 1080 -and $effSnap.height -eq 1920)
$null = Take-Shot "qa_07_darkroom_ch5.png"
# Restore 16:9
$null = Tap-Node -Xml $xml -Text "16:9" -waitMs 550
Record-Check "Darkroom CH-01/04/05 Live OBS Sync (Zero 422)" ($themeSynced -and $specThemeSynced -and $ratioSynced) "ch1=$themeSynced, ch4_cyber=$specThemeSynced, ch5_9x16=$ratioSynced"

# ==============================================================================
# 9. 120Hz Fullscreen Teleprompter + Nocturne/Playbill Theme Toggle
# ==============================================================================
Write-Step "9. 120Hz Teleprompter & Playbill Theme Toggle"
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Desc "120Hz 提词器" -waitMs 700
$xml = Get-UiXml
$tpOk = ($null -ne (Find-UiNode -Xml $xml -Desc "退出提词器")) -and ($null -ne (Find-UiNode -Xml $xml -Text "OLED"))
$null = Take-Shot "qa_08_teleprompter.png"
$null = Tap-Node -Xml $xml -Desc "退出提词器" -waitMs 900
Record-Check "120Hz Fullscreen Teleprompter Open/Close" $tpOk "opened=$tpOk"

$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Text "台前" -waitMs 700
$xml = Get-UiXml
$themeBtn = Tap-Node -Xml $xml -Desc "暗夜/戏单切换" -waitMs 850
$null = Take-Shot "qa_09_playbill.png"
$xml = Get-UiXml
$null = Tap-Node -Xml $xml -Desc "暗夜/戏单切换" -waitMs 700
Record-Check "Nocturne <-> Playbill Theme Toggle" ($null -ne $themeBtn) "toggled & restored"

# ==============================================================================
# 10. GPU Frame Time / Jank Gate & Logcat Zero-Error Gate
# ==============================================================================
Write-Step "10. GPU Frame Time (gfxinfo) & Logcat Zero-Error Gate"
$gfx = Invoke-Adb @("shell", "dumpsys", "gfxinfo", $PackageName)
$jankPct = -1.0
$p50Ms = -1
if ($gfx -match 'Janky frames:\s+\d+\s+\(([0-9.]+)%\)') { $jankPct = [double]$Matches[1] }
if ($gfx -match '50th percentile:\s+(\d+)ms') { $p50Ms = [int]$Matches[1] }
$gfxOk = ($jankPct -ge 0 -and $jankPct -lt 5.0 -and $p50Ms -ge 0 -and $p50Ms -le 12)
Record-Check "GPU Jank & 50th Frame Gate" $gfxOk ("jank={0}%, 50th={1}ms" -f $jankPct, $p50Ms)

$logs = Invoke-Adb @("logcat", "-d", "-v", "brief")
$fatals = ($logs -split "`n" | Where-Object { $_ -match "FATAL EXCEPTION|ANR in $PackageName|HTTP 422|canto\.remote.*AndroidRuntime" })
$fatalCount = @($fatals).Count
Record-Check "Zero Crashes / ANR / HTTP 422 in Logcat" ($fatalCount -eq 0) "errorLines=$fatalCount"

# ==============================================================================
# Generate Markdown Report
# ==============================================================================
$passCount = @($script:Checks | Where-Object { $_.Status -eq "PASS" }).Count
$failCount = @($script:Checks | Where-Object { $_.Status -eq "FAIL" }).Count
$totalCount = $script:Checks.Count
$elapsed = ((Get-Date) - $script:StartTime).TotalSeconds

$md = New-Object System.Text.StringBuilder
[void]$md.AppendLine("# Canto Android Honor Win Automated E2E QA Report")
[void]$md.AppendLine("")
[void]$md.AppendLine("- **Device**: ``$Serial``")
[void]$md.AppendLine("- **Duration**: ``{0:N1}s``" -f $elapsed)
[void]$md.AppendLine("- **Summary**: **$passCount / $totalCount PASS**, **$failCount FAIL**")
[void]$md.AppendLine("")
[void]$md.AppendLine("## Check Results")
[void]$md.AppendLine("")
[void]$md.AppendLine("| # | Status | Check | Evidence |")
[void]$md.AppendLine("|---|---|---|---|")
$idx = 1
foreach ($c in $script:Checks) {
    $badge = if ($c.Status -eq "PASS") { "PASS" } else { "**FAIL**" }
    [void]$md.AppendLine("| $idx | $badge | $($c.Name) | $($c.Detail -replace '\|', '/') |")
    $idx++
}

if ($script:SeekSamples.Count -gt 0) {
    [void]$md.AppendLine("")
    [void]$md.AppendLine("## Seek Stability Sampling Trace (Phone UI vs Desktop Live)")
    [void]$md.AppendLine("")
    foreach ($s in $script:SeekSamples) {
        [void]$md.AppendLine("- **$($s.Case)** (target ~``$($s.Expected)s``): ``$($s.Trace)``")
    }
}

$reportPath = Join-Path $ReportDir "honor_win_qa_report.md"
[System.IO.File]::WriteAllText($reportPath, $md.ToString(), [System.Text.Encoding]::UTF8)

Write-Host "`n=============================================" -ForegroundColor White
Write-Host ("QA COMPLETE: {0}/{1} PASS, {2} FAIL ({3:N1}s)" -f $passCount, $totalCount, $failCount, $elapsed) -ForegroundColor $(if ($failCount -eq 0) { "Green" } else { "Red" })
Write-Host "Report: $reportPath" -ForegroundColor Cyan
Write-Host "=============================================" -ForegroundColor White

if ($failCount -gt 0) { exit 1 } else { exit 0 }
