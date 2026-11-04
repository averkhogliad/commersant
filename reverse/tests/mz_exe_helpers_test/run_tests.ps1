# run_tests.ps1 - functional tests for mz_exe_helpers.js v2.1 (synthetic EXE + real-EXE anchors)
# Note: PS 5.1 reads no-BOM scripts as ANSI - keep string literals ASCII;
# Cyrillic expectations are built via [Regex]::Unescape codepoints.
# v2: T1-T18 (backward compatible); --ofs-notation smoke-tests run separately.
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$root = 'C:\Projects\my\commersant'
$eh   = Join-Path $root 'reverse\scripts\mz_exe_helpers.js'
$rev  = Join-Path $root 'reverse'
$td   = Join-Path $root 'reverse\tests\mz_exe_helpers_test'

New-Item -ItemType Directory -Force -Path $td | Out-Null

# ---- synthetic EXE: MZ, header 0x2C00, image 0x6000 ----
$img = New-Object byte[] 0x6000
$enc = [Text.Encoding]::ASCII
function Put-Bytes([byte[]]$buf, [int]$off, [string]$s) {
    $b = $enc.GetBytes($s); [Array]::Copy($b, 0, $buf, $off, $b.Length)
}
$img[0x100]  = 9;  Put-Bytes $img 0x101  'FireDept!'
$img[0x200]  = 0;  Put-Bytes $img 0x201  'Nobody home!'
$img[0x300]  = 14; Put-Bytes $img 0x301  'MinistryDefen!'
$img[0x30F]  = 12; Put-Bytes $img 0x310  'YourLandText!'
$exe = New-Object byte[] (0x2C00 + $img.Length)
$exe[0] = 0x4D; $exe[1] = 0x5A
$exe[0x08] = 0xC0; $exe[0x09] = 0x02      # cparhdr = 0x2C0
[Array]::Copy($img, 0, $exe, 0x2C00, $img.Length)
$exeSyn = Join-Path $td 'COMERSNT.EXE'
[IO.File]::WriteAllBytes($exeSyn, $exe)

# synthetic seg file for get-seg-coverage
$segLines = @(
  '0000:0000 [0x0]  08 8f  db',
  '0000:0004 [0x4]  08 8f  db'
)
[IO.File]::WriteAllText((Join-Path $td 'seg_0000.txt'), ($segLines -join "`n") + "`n", (New-Object Text.UTF8Encoding $false))
$tdEmpty = Join-Path $td 'empty'
New-Item -ItemType Directory -Force -Path $tdEmpty | Out-Null

# Cyrillic expectations via codepoints (BOM-independent)
$expMafia = [Regex]::Unescape('\u041C\u0430\u0444\u0438\u044F')   # " Mafia"

function T($name) { Write-Output "`n===== $name =====" }

Push-Location $rev
T 'T1 syntax check';      node --check $eh;  Write-Output "exit=$LASTEXITCODE"

T 'T2 dump-head 20 = exactly 20 bytes'
$out = (node $eh dump-head $exeSyn 20) -join ' '
$nb  = ([regex]::Matches($out, '(?<=^|\s)[0-9A-Fa-f]{2}(?=\s|$)')).Count
Write-Output "bytes=$nb lines=2?=$($out.Contains('000010')) exit=$LASTEXITCODE"

T 'T3 dump-head 0 -> 1 byte'
$out = (node $eh dump-head $exeSyn 0) -join ' '
$nb  = ([regex]::Matches($out, '(?<=^|\s)[0-9A-Fa-f]{2}(?=\s|$)')).Count
Write-Output "bytes=$nb exit=$LASTEXITCODE"

T 'T4 dump-tail 16'
$out = (node $eh dump-tail $exeSyn 16) -join ' '
$nb  = ([regex]::Matches($out, '(?<=^|\s)[0-9A-Fa-f]{2}(?=\s|$)')).Count
Write-Output "bytes=$nb start=08BF0?=$($out.Contains('08BF0')) exit=$LASTEXITCODE"

T 'T5 dump-range len semantics (len byte + 2 data bytes, file 0x2D00 = image 0x100)'
$out = (node $eh dump-range $exeSyn 0x2D00 3) -join ' '
Write-Output "len3?=$($out -match '09 46 69') exit=$LASTEXITCODE"

T 'T6 dump-str-cp866 synthetic (length byte at file 0x2D00)'
$out = (node $eh dump-str-cp866 $exeSyn 0x2D00) -join ' '
Write-Output "ok?=$($out -eq 'FireDept!') got=[$out] exit=$LASTEXITCODE"

T 'T7 dump-str-cp866 len=0 -> empty (file 0x2E00)'
$out = (node $eh dump-str-cp866 $exeSyn 0x2E00) -join ' '
Write-Output "empty?=$($out -eq '') exit=$LASTEXITCODE"

T 'T8 dump-cp866 len<=0 -> empty'
$o1 = (node $eh dump-cp866 $exeSyn 0x2F00 0) -join ' '
$o2 = (node $eh dump-cp866 $exeSyn 0x2F00 -5) -join ' '
Write-Output "empty?=$(($o1 -eq '') -and ($o2 -eq '')) exit=$LASTEXITCODE"

T 'T9 dump-str-sequence (file 0x2F00 = image 0x300, 2 TP strings)'
$out = node $eh dump-str-sequence $exeSyn 0x2F00
$l1 = $out[0] -match '^0x2F00\s+14\s+"MinistryDefen!"$'
$l2 = $out[1] -match '^0x2F0F\s+12\s+"YourLandText"$'
Write-Output "l1?=$l1 l2?=$l2 exit=$LASTEXITCODE"

T 'T10 get-segofs 0x94F7 -> 068F:0007'
$out = (node $eh get-segofs 0x94F7) -join ' '
Write-Output "ok?=$($out -eq '068F:0007') got=[$out] exit=$LASTEXITCODE"

T 'T11 get-projsegofs 0x94F7 (+ all candidates)'
$out = (node $eh get-projsegofs 0x94F7) -join ' '
$all = (node $eh get-projsegofs 0x94F7 --all-candidates) -join ' '
Write-Output "ok?=$($out -eq '05D0:0BF7') all?=$($all -eq '05D0:0BF7, 0000:68F7') got=[$out] all=[$all] exit=$LASTEXITCODE"

T 'T12 get-fileoffset / get-imageoffset roundtrip'
$o1 = (node $eh get-fileoffset 0x05D0 0x0BF7) -join ' '
$o2 = (node $eh get-imageoffset 0x94F7) -join ' '
Write-Output "fo?=$($o1 -eq '0x94F7') io?=$($o2 -eq '0x68F7') got=[$o1][$o2] exit=$LASTEXITCODE"

T 'T13 show-image-base'
$out = (node $eh show-image-base) -join ' '
Write-Output "ok?=$($out -eq '0x2C00') got=[$out] exit=$LASTEXITCODE"

T 'T14 get-seg-coverage --dir (synthetic)'
$out = node $eh get-seg-coverage --dir $td
$row = $out | Select-String 'seg_0000\.txt' | Select-Object -First 1
Write-Output "header?=$($out[0] -match '^\s*file\s+first\s+last\s+lines\s+bytes') row?=$($row -match '0000:0004') lines2?=$($row -match '\s2\s') exit=$LASTEXITCODE"

T 'T15 get-seg-coverage empty dir -> warn + exit 1'
$ErrorActionPreference = 'Continue'
$out = & node $eh get-seg-coverage --dir $tdEmpty 2>&1 | Out-String
$exit15 = $LASTEXITCODE
$ErrorActionPreference = 'Stop'
Write-Output "warn?=$($out -match 'no seg_') exit=$LASTEXITCODE"

T 'T16 real EXE anchor: dump-str-cp866 game/COMERSNT.EXE 0x9525 -> Mafia'
$out = (node $eh dump-str-cp866 game/COMERSNT.EXE 0x9525) -join ' '
Write-Output "ok?=$($out -eq $expMafia) got=[$out] exit=$LASTEXITCODE"

T 'T17 real EXE: dump-str-sequence 0x9525 --max-count 3 -> 3 lines'
$out = node $eh dump-str-sequence game/COMERSNT.EXE 0x9525 --max-count 3
Write-Output "lines=$($out.Count) exit=$LASTEXITCODE"

T 'T18 errors: no sub / unknown option / missing file -> exit 2'
node $eh | Out-Null;                            $e1 = $LASTEXITCODE
node $eh dump-head $exeSyn --bogus | Out-Null;  $e2 = $LASTEXITCODE
node $eh dump-head missing.exe | Out-Null;      $e3 = $LASTEXITCODE
Write-Output "e1=$e1 e2=$e2 e3=$e3 (expect 2 2 2)"

Pop-Location
Write-Output "`n===== DONE ====="