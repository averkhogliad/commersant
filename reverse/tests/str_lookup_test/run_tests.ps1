# run_tests.ps1 — функциональные тесты str_lookup.js v1 (синтетика)
$ErrorActionPreference = 'Stop'
$root = 'C:\Projects\my\commersant'
$sl   = Join-Path $root 'reverse\scripts\str_lookup.js'
$td   = Join-Path $root 'reverse\tests\str_lookup_test'

New-Item -ItemType Directory -Force -Path $td | Out-Null

# ---- синтетический EXE: MZ, header 0x2C00, image 0x6000 ----
$img = New-Object byte[] 0x6000
$enc = [Text.Encoding]::ASCII
function Put-Bytes([byte[]]$buf, [int]$off, [string]$s) {
    $b = $enc.GetBytes($s); [Array]::Copy($b, 0, $buf, $off, $b.Length)
}
$img[0x100]  = 9;  Put-Bytes $img 0x101  'FireDept!'      # TP: len 9
$img[0x200]  = 0;  Put-Bytes $img 0x201  'Nobody home!'   # raw: prefix 0 != 12
$img[0x300]  = 14; Put-Bytes $img 0x301  'MinistryDefen!' # concatenated:
$img[0x30F]  = 12; Put-Bytes $img 0x310  'YourLandText!'  #   2 TP-строки в 1 фрагменте
$img[0x5E00] = 9;  Put-Bytes $img 0x5E01 'Sapero!!!'      # TP в регионе 05D0
$exe = New-Object byte[] (0x2C00 + $img.Length)
$exe[0] = 0x4D; $exe[1] = 0x5A
$exe[0x08] = 0xC0; $exe[0x09] = 0x02      # cparhdr = 0x2C0
[Array]::Copy($img, 0, $exe, 0x2C00, $img.Length)
[IO.File]::WriteAllBytes((Join-Path $td 'COMERSNT.EXE'), $exe)

# ---- синтетический strings.txt (формат extract_strings v2.1) ----
$lines = @(
  '# COMERSNT.EXE',
  '# image at file offset 0x2c00, size 24576',
  '# code segs: 0x0000, 0x05d0, 0x0ab6, 0x0db6, 0x13f2, 0x1400, 0x1462',
  '#',
  '# @IMG   [candidate seg:ofs ...]   xrefs   "text"',
  '',
  '@00101  [0000:0101]  X:0000:0500          "FireDept!"',
  '@00201  [0000:0201]  X:0000:0600          "Nobody home!"',
  '@00301  [0000:0301]                       "MinistryDefen!YourLandText!"',
  '@05e01  [0000:5e01 05d0:0e01]  X:05d0:3d87 "Sapero!!!"'
)
[IO.File]::WriteAllText((Join-Path $td 'strings.txt'), ($lines -join "`n") + "`n", (New-Object Text.UTF8Encoding $false))

function T($name) { Write-Output "`n===== $name =====" }

Push-Location $td
T 'T1 syntax check';            node --check $sl;                                   Write-Output "exit=$LASTEXITCODE"
T 'T2 tp match';                node $sl 'FireDept' --src strings.txt --exe COMERSNT.EXE;              Write-Output "exit=$LASTEXITCODE"
T 'T3 tp --run-refs';           node $sl 'FireDept' --src strings.txt --exe COMERSNT.EXE --run-refs;   Write-Output "exit=$LASTEXITCODE"
T 'T4 raw --run-refs';          node $sl 'Nobody'   --src strings.txt --exe COMERSNT.EXE --run-refs;   Write-Output "exit=$LASTEXITCODE"
T 'T5 xref-seg 05d0 --run-refs'; node $sl 'Sapero'  --src strings.txt --exe COMERSNT.EXE --run-refs;   Write-Output "exit=$LASTEXITCODE"
T 'T6 --type tp';               node $sl '!' --src strings.txt --exe COMERSNT.EXE --type tp;            Write-Output "exit=$LASTEXITCODE"
T 'T7 --type raw';              node $sl '!' --src strings.txt --exe COMERSNT.EXE --type raw;          Write-Output "exit=$LASTEXITCODE"
T 'T8 concatenated limitation';  node $sl 'YourLand' --src strings.txt --exe COMERSNT.EXE;             Write-Output "exit=$LASTEXITCODE"
T 'T9 --out';                   node $sl 'FireDept' --src strings.txt --exe COMERSNT.EXE --out out.txt; Write-Output "exit=$LASTEXITCODE"
T 'T10 no match';               node $sl 'Zzzz' --src strings.txt --exe COMERSNT.EXE;                  Write-Output "exit=$LASTEXITCODE"
T 'T11 no phrase';              node $sl --src strings.txt --exe COMERSNT.EXE;      Write-Output "exit=$LASTEXITCODE"
T 'T12 bad --type';             node $sl 'FireDept' --src strings.txt --exe COMERSNT.EXE --type bogus; Write-Output "exit=$LASTEXITCODE"
T 'T13 missing --src';          node $sl 'FireDept' --src missing.txt --exe COMERSNT.EXE;             Write-Output "exit=$LASTEXITCODE"
T 'T14 --all accepted';         node $sl 'FireDept' --src strings.txt --exe COMERSNT.EXE --all;        Write-Output "exit=$LASTEXITCODE"
Pop-Location

Write-Output "`n===== out.txt checks ====="
$raw = [IO.File]::ReadAllBytes((Join-Path $td 'out.txt'))
Write-Output ("BOM: "    + ($raw[0] -eq 0xEF -and $raw[1] -eq 0xBB -and $raw[2] -eq 0xBF))
Write-Output ("has CR: " + ([Text.Encoding]::UTF8.GetString($raw).Contains([char]13)))
Write-Output ("size: "  + $raw.Length)

# ---- без EXE: тип '?', фильтр деградирует ----
$td2 = Join-Path $td 'noexe'
New-Item -ItemType Directory -Force -Path $td2 | Out-Null
Copy-Item (Join-Path $td 'strings.txt') $td2
Push-Location $td2
T 'T15 no --exe: type ?';          node $sl 'FireDept' --src strings.txt;  Write-Output "exit=$LASTEXITCODE"
T 'T16 no --exe: --type tp degrades'; node $sl '!' --src strings.txt --type tp; Write-Output "exit=$LASTEXITCODE"
Pop-Location
Write-Output "`n===== DONE ====="