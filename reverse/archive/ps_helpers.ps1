# ─────────────────────────────────────────────────────────────────
# ps_helpers.ps1 v1.3 — PowerShell-хелперы для разбора COMERSNT.EXE
#
# ── Контракт (23.13: сигнатуры, возвращаемое значение, примеры) ──
# Загрузка (один раз за сессию):
#   . .\scripts\ps_helpers.ps1
# Требует: PowerShell 5.1+ (встроен в Windows 10+). Без внешних зависимостей.
# Работает только с бинарным COMERSNT.EXE. Дизасм и поиск по текстовым
# дампам — JS-скрипты (disasm_entry.js, find_refs.js, dump_image_hex.js,
# calibrate_corpus.js, extract_strings.js, analyze_cmr.js).
#
# Функции (вход → выход):
#   Dump-Bytes       -Bytes byte[] -Start int -End int  → строки "XXXXXX  hh hh …" (16 Б/строка;
#                     End эксклюзивный; границы клампятся молча — F-7.5)
#   Dump-Head        Path [N=64]                         → строки; ровно N Б (N<1 → 1;
#                     последняя строка может быть короче 16) — v1.2, F-7.2
#   Dump-Tail        Path [N=64]                         → строки; ровно N Б с конца
#                     (последняя строка может быть короче 16) — v1.2, F-7.2
#   Dump-Range       Path Offset LengthBytes            → строки; LengthBytes — ДЛИНА,
#                     не конечный offset (F-7.3); аргументы позиционные
#   Get-SegOfs       FileOffset                         → "SEG:OFS" КАНОНИЧЕСКАЯ форма
#                     (lin -shr 4):(lin -band 0xF) — НЕ проектный сегмент (F-7.1)
#   Get-ProjSegOfs   FileOffset [-AllCandidates]        → "SEG:OFS" проектного сегмента |
#                     массив кандидатов (F-7.1)
#   Get-FileOffset   Seg Ofs                            → int file offset
#   Get-ImageOffset  FileOffset                          → int image offset
#   Dump-Cp866       Path Offset Length                 → string CP866; Length ≤ 0 → '' (F-7.4)
#   Dump-StrCp866    Path Offset                        → string TP-строка ([len][data])
#   Dump-StrSequence Path Offset [-MaxCount=16]         → PSCustomObject[] {Offset,Length,Text}
#   Get-SegCoverage  -Dir <путь> (обязателен)          → таблица first/last/lines/bytes по seg_*.txt
#   Show-ImageBase                                      → "0x2C00"
#
# Нотации (19.15: file ≠ image ≠ CS:ofs): file offset — позиция в файле;
#   image offset = file − 0x2C00; SEG:OFS: image = (seg -shl 4) + ofs.
#   В PowerShell сдвиг — -shr / -shl (не shr / shl).
#
# Журнал:
#   v1.3 — F-7.6: Get-SegCoverage — Dir обязателен (layout-дефолт .\regen
#          снят; путь был мёртв). Остальное без изменений.
#   v1.2 — F-7.2 (доработка): Dump-Head/Dump-Tail выводят ровно N байт
#          (N<1 → 1; раньше k*16 с banker's rounding — молчаливое
#          усечение/расширение при N, не кратном 16: 20→16, 24→32, 40→32).
#   v1.1 — F-7.1: Get-ProjSegOfs (таблица PROJ_SEGS, -AllCandidates),
#          docstring Get-SegOfs исправлен (каноническая форма, не проектная);
#          F-7.2: округление Dump-Head/Tail задокументировано точно —
#          banker's rounding, а не «вверх до кратного 16»;
#          F-7.3: Dump-Range $Length → $LengthBytes;
#          F-7.4: guard Length ≤ 0 в Dump-Cp866 (обратный срез);
#          F-7.5: клампинг границ Dump-Bytes задокументирован.
#   v1 — начальная версия.
# ─────────────────────────────────────────────────────────────────

$script:IMAGE_BASE = 0x2C00     # размер MZ-заголовка распакованного COMERSNT.EXE
$script:CP866 = [Text.Encoding]::GetEncoding(866)

# Известные сегменты проекта (RE_STATE §3) — для Get-ProjSegOfs (F-7.1)
$script:PROJ_SEGS = @(0x0000, 0x05D0, 0x0AB6, 0x0DB6, 0x13F2, 0x1400, 0x1462)


# ─── Дамп байтов ─────────────────────────────────────────────────

function Dump-Bytes {
    <#
    .SYNOPSIS
      Печатает hex-дамп массива байтов построчно (16 байт/строка).

    .DESCRIPTION
      F-7.5: границы клампятся молча — Start < 0 → 0;
      End > длины массива → длина массива. End — эксклюзивный.
      Последняя строка может быть короче 16 байт.

    .EXAMPLE
      $b = [IO.File]::ReadAllBytes((Resolve-Path COMERSNT.EXE))
      Dump-Bytes -Bytes $b -Start 0x94F0 -End 0x9520
    #>
    param(
        [Parameter(Mandatory)][byte[]]$Bytes,
        [Parameter(Mandatory)][int]$Start,
        [Parameter(Mandatory)][int]$End
    )
    if ($Start -lt 0) { $Start = 0 }
    $End = [Math]::Min($End, $Bytes.Length)
    for ($i = $Start; $i -lt $End; $i += 16) {
        $e    = [Math]::Min($i + 15, $End - 1)
        $line = ($Bytes[$i..$e] | ForEach-Object { $_.ToString('X2') }) -join ' '
        '{0:X6}  {1}' -f $i, $line
    }
}

function Dump-Head {
    <#
    .SYNOPSIS
      Первые ровно N байт файла (v1.2).
    .DESCRIPTION
      F-7.2: выводится точно N байт — последняя строка может быть
      короче 16. N < 1 → 1; N > размера файла → весь файл.
      До v1.2 выводилось k*16 (banker's rounding): N=20 → 16 Б,
      N=24 → 32 Б, N=40 → 32 Б — молчаливое усечение/расширение;
      устранено в v1.2.
    .EXAMPLE
      Dump-Head COMERSNT.EXE 32
    #>
    param([string]$Path, [int]$N = 64)
    $b = [IO.File]::ReadAllBytes((Resolve-Path $Path))
    if ($N -lt 1) { $N = 1 }
    Dump-Bytes -Bytes $b -Start 0 -End ([Math]::Min($N, $b.Length))
}

function Dump-Tail {
    <#
    .SYNOPSIS
      Последние ровно N байт файла (v1.2).
    .DESCRIPTION
      F-7.2: выводится точно N байт с конца — последняя строка может
      быть короче 16, стартовая метка не выравнена по 16.
      N < 1 → 1; N > размера файла → весь файл.
      До v1.2 выводилось k*16 (banker's rounding): N=20 → 16 Б,
      N=24 → 32 Б, N=40 → 32 Б — молчаливое усечение/расширение;
      устранено в v1.2.
    .EXAMPLE
      Dump-Tail COMERSNT.EXE 64
    #>
    param([string]$Path, [int]$N = 64)
    $b = [IO.File]::ReadAllBytes((Resolve-Path $Path))
    if ($N -lt 1) { $N = 1 }
    $total = $b.Length
    $start = [Math]::Max(0, $total - $N)
    Dump-Bytes -Bytes $b -Start $start -End $total
}

function Dump-Range {
    <#
    .SYNOPSIS
      Дамп диапазона файла (file offset, длина в байтах).
    .DESCRIPTION
      F-7.3: три ПОЗИЦИОННЫХ аргумента: Path Offset LengthBytes.
      Третий аргумент — ДЛИНА, а не конечный offset (ср. Dump-Bytes
      -Start -End, где End эксклюзивный). Offset и LengthBytes —
      в байтах (hex или dec).
    .EXAMPLE
      Dump-Range COMERSNT.EXE 0x94F0 48    # 48 Б начиная с 0x94F0 (НЕ «до 0x48»)
    #>
    param([string]$Path, [int]$Offset, [int]$LengthBytes)
    $b = [IO.File]::ReadAllBytes((Resolve-Path $Path))
    Dump-Bytes -Bytes $b -Start $Offset -End ($Offset + $LengthBytes)
}


# ─── Адресация (file_offset ↔ seg:ofs) ───────────────────────────
# Внимание: в PowerShell оператор сдвига — -shr / -shl (не shr / shl).

function Get-SegOfs {
    <#
    .SYNOPSIS
      file_offset → "SEG:OFS" в КАНОНИЧЕСКОЙ форме (lin -shr 4):(lin -band 0xF).
    .DESCRIPTION
      F-7.1: это НЕ нотация проектных сегментов! Пример:
      0x94F7 → 068F:0007 (canonical), а не 05D0:0BF7. Для сверки с §3/§4
      RE_STATE (проектные сегменты) использовать Get-ProjSegOfs.
    .EXAMPLE
      Get-SegOfs 0x94F7      # → 068F:0007 (canonical)
    #>
    param([int]$FileOffset)
    if ($FileOffset -lt $script:IMAGE_BASE) { return '<header>' }
    $lin = $FileOffset - $script:IMAGE_BASE
    '{0:X4}:{1:X4}' -f ($lin -shr 4), ($lin -band 0xF)
}

function Get-ProjSegOfs {
    <#
    .SYNOPSIS
      file_offset → "SEG:OFS" в нотации ПРОЕКТНЫХ сегментов (F-7.1, вариант Б).
    .DESCRIPTION
      Естественный сегмент = наибольшая база из PROJ_SEGS, для которой
      ofs = lin − (seg -shl 4) лежит в [0, 0xFFFF] (эквивалентно
      наименьшему ofs). Сегмент 0000 перекрывает весь первый 64K образа,
      поэтому для lin < 0x10000 адрес неоднозначен (0x94F7 = 05D0:0BF7 =
      0000:68F7): сверяйте нотацию с документом или возьмите все
      кандидаты через -AllCandidates. Если адрес вне досягаемости всех
      проектных сегментов — каноническая форма (как Get-SegOfs).
    .EXAMPLE
      Get-ProjSegOfs 0x94F7                   # → 05D0:0BF7
    .EXAMPLE
      Get-ProjSegOfs 0x94F7 -AllCandidates    # → @('05D0:0BF7', '0000:68F7')
    #>
    param([int]$FileOffset, [switch]$AllCandidates)
    if ($FileOffset -lt $script:IMAGE_BASE) { return '<header>' }
    $lin = $FileOffset - $script:IMAGE_BASE
    $cands = @()
    foreach ($seg in ($script:PROJ_SEGS | Sort-Object -Descending)) {
        $ofs = $lin - ($seg -shl 4)
        if ($ofs -ge 0 -and $ofs -lt 0x10000) {
            $cands += ('{0:X4}:{1:X4}' -f $seg, $ofs)
        }
    }
    if (-not $cands) {
        return ('{0:X4}:{1:X4}' -f ($lin -shr 4), ($lin -band 0xF))
    }
    if ($AllCandidates) { return $cands }
    return $cands[0]
}

function Get-FileOffset {
    <#
    .SYNOPSIS
      "SEG:OFS" → file_offset.
    .EXAMPLE
      Get-FileOffset 0x05D0 0x0BF7     # → 0x94F7
    #>
    param([int]$Seg, [int]$Ofs)
    $script:IMAGE_BASE + ($Seg -shl 4) + $Ofs
}

function Get-ImageOffset {
    <#
    .SYNOPSIS
      file_offset → image_offset (без MZ-заголовка).
    .EXAMPLE
      Get-ImageOffset 0x94F7          # → 0x68F7
    #>
    param([int]$FileOffset)
    $FileOffset - $script:IMAGE_BASE
}


# ─── Декодирование строк (CP866) ─────────────────────────────────

function Dump-Cp866 {
    <#
    .SYNOPSIS
      Декодирует N байт файла, начиная с Offset, как CP866-строку.
    .DESCRIPTION
      Сырое декодирование — без интерпретации TP-префикса длины.
      Для TP-строк использовать Dump-StrCp866.
      F-7.4: Length ≤ 0 → '' (без guard срез $b[$Offset..($Offset-1)]
      в PowerShell — обратный, непустой).
    .EXAMPLE
      Dump-Cp866 COMERSNT.EXE 0x94F7 6      # → "Друзья"
    #>
    param([string]$Path, [int]$Offset, [int]$Length)
    $b = [IO.File]::ReadAllBytes((Resolve-Path $Path))
    if ($Length -le 0) { return '' }   # F-7.4
    $script:CP866.GetString($b[$Offset..($Offset + $Length - 1)])
}

function Dump-StrCp866 {
    <#
    .SYNOPSIS
      Читает TP-строку по file_offset: первый байт — длина, затем N байт CP866.
    .DESCRIPTION
      Используется для всех шаблонов диалогов. Если длина = 0, возвращает "".
    .EXAMPLE
      Dump-StrCp866 COMERSNT.EXE 0x9525      # → "Мафия"
      Dump-StrCp866 COMERSNT.EXE 0x952B      # → "Ты помнишь как ты не пожалел своей жены?"
    #>
    param([string]$Path, [int]$Offset)
    $b = [IO.File]::ReadAllBytes((Resolve-Path $Path))
    $len = $b[$Offset]
    if ($len -eq 0) { return '' }
    $script:CP866.GetString($b[($Offset + 1)..($Offset + $len)])
}

function Dump-StrSequence {
    <#
    .SYNOPSIS
      Читает последовательность TP-строк подряд, начиная с Offset.
    .DESCRIPTION
      Возвращает массив строк. Останавливается, когда встречает строку
      длиной 0 или когда прошло больше MaxCount строк / вышло за границы.
      Удобно для дампа всех шаблонов одного региона.
    .EXAMPLE
      Dump-StrSequence COMERSNT.EXE 0x9525 -MaxCount 8
    #>
    param(
        [string]$Path,
        [int]$Offset,
        [int]$MaxCount = 16
    )
    $b = [IO.File]::ReadAllBytes((Resolve-Path $Path))
    $pos = $Offset
    $result = @()
    for ($i = 0; $i -lt $MaxCount -and $pos -lt $b.Length; $i++) {
        $len = $b[$pos]
        if ($len -eq 0) { break }
        $str = $script:CP866.GetString($b[($pos + 1)..($pos + $len)])
        $result += [PSCustomObject]@{
            Offset = ('0x{0:X}' -f $pos)
            Length = $len
            Text   = $str
        }
        $pos += $len + 1
    }
    $result
}


# ─── Покрытие корпуса ────────────────────────────────────────────

function Get-SegCoverage {
    <#
    .SYNOPSIS
      Показывает first/last/lines/bytes по каждому seg_*.txt в папке.
    .DESCRIPTION
      Ключевой инструмент перед публикацией «не найдено»: убедиться,
      что целевой диапазон адресов входит в first..last файла.
    .EXAMPLE
      Get-SegCoverage -Dir .\disasm
    #>
    param([Parameter(Mandatory = $true)][string]$Dir)
    $files = Get-ChildItem $Dir -Filter 'seg_*.txt' -ErrorAction SilentlyContinue
    if (-not $files) {
        Write-Warning "No seg_*.txt found in $Dir"
        return
    }
    '{0,-20} {1,12} {2,12} {3,12} {4,12}' -f 'file','first','last','lines','bytes'
    foreach ($f in $files) {
        $first=$null; $last=$null; $n=0
        $re = '^\s*([0-9A-Fa-f]{4}):([0-9A-Fa-f]{4})'
        foreach ($line in [IO.File]::ReadLines($f.FullName)) {
            if ($line -match $re) {
                $addr = $Matches[1] + ':' + $Matches[2]
                if (-not $first) { $first = $addr }
                $last = $addr
                $n++
            }
        }
        '{0,-20} {1,12} {2,12} {3,12} {4,12}' -f $f.Name, $first, $last, $n, $f.Length
    }
}


# ─── Прочее ──────────────────────────────────────────────────────

function Show-ImageBase {
    <#
    .SYNOPSIS
      Показывает текущее значение IMAGE_BASE.
    #>
    '0x{0:X}' -f $script:IMAGE_BASE
}
