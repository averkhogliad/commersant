#!/usr/bin/env node
// mz_exe_helpers.js v2.1 — низкоуровневые хелперы MZ-EXE («Коммерсантъ», MZ/Turbo Pascal 5.0).
// (до v2.1 — exe_helpers.js; переименование без изменения поведения)
//
// ── Контракт ─────────────────────────────────────────────────────
// Порт ps_helpers.ps1 v1.3 (F-8.2), семантика 1:1:
//   F-7.1 — get-segofs: каноническая SEG:OFS (lin>>4):(lin&0xF), НЕ проектная;
//           get-projsegofs: проектный сегмент из PROJ_SEGS; при lin < 0x10000
//           неоднозначно (0000 перекрывает первые 64K) — --all-candidates;
//           вне досягаемости сегментов — каноническая форма.
//   F-7.2 — dump-head/dump-tail: ровно N байт (N<1 → 1; N>размера → весь файл;
//           последняя строка может быть короче 16).
//   F-7.3 — dump-range: третий аргумент — ДЛИНА, не конечный offset.
//   F-7.4 — dump-cp866: Length ≤ 0 → ''.
//   F-7.5 — dump-bytes: границы клампятся молча (Start<0 → 0; End>длины → длина;
//           End эксклюзивный).
//   F-7.6 — get-seg-coverage: --dir обязателен (layout-дефолтов нет).
//   v2   — --ofs-notation file|ds|cs|image (default: file) для dump-range,
//          dump-cp866, dump-str-cp866, dump-str-sequence: позиционный <ofs>
//          интерпретируется в заданной нотации и конвертируется в file offset.
//          ds: file = DS_BASE + ofs (DS_BASE = 0x18E90, STATE §8/§16);
//          image: file = IMAGE_BASE + ofs; cs: file = IMAGE_BASE + (seg<<4) + ofs
//          (требует --cs <seg>). Без флага — file offset (backward compatible).
// Константы: IMAGE_BASE = 0x2C00 (MZ-заголовок рабочей копии game/COMERSNT.EXE);
// DS_BASE = 0x18E90 (база DS в file-пространстве, STATE §3/§8);
// PROJ_SEGS = 0000, 05D0, 0AB6, 0DB6, 13F2, 1400, 1462 (STATE §3).
// CP866 — TextDecoder('cp866'); вывод — UTF-8.
//
// CLI:
//   node scripts/mz_exe_helpers.js <subcommand> [args] [flags]
//     dump-bytes <file> --start <h> --end <h>            hex-дамп, 16 Б/строку
//     dump-head <file> [N=64]                            первые ровно N байт
//     dump-tail <file> [N=64]                            последние ровно N байт
//     dump-range <file> <ofs> <len>                      len — ДЛИНА (F-7.3)
//     get-segofs <fofs>                                  каноническая SEG:OFS
//     get-projsegofs <fofs> [--all-candidates]           проектная SEG:OFS
//     get-fileoffset <seg> <ofs>                         → 0xFILE
//     get-imageoffset <fofs>                             → 0xIMAGE (<header>, если fofs < 0x2C00)
//     dump-cp866 <file> <ofs> <len>                      CP866-строка (len ≤ 0 → '')
//     dump-str-cp866 <file> <ofs>                        TP-строка [len][data]
//     dump-str-sequence <file> <ofs> [--max-count N=16]  цепочка TP-строк:
//                                                        строки `0xOFS  LEN  "text"`
//     get-seg-coverage --dir <p>                         first/last/lines/bytes по seg_*.txt
//     show-image-base                                    → 0x2C00
//   Флаг --ofs-notation file|ds|cs|image (default: file) — для dump-range,
//   dump-cp866, dump-str-cp866, dump-str-sequence: задаёт нотацию <ofs>.
//   --cs <seg> — сегмент для --ofs-notation cs.
//
// Числовые аргументы — hex с 0x или decimal (parseInt radix 0).
// Коды завершения: 0 — ок; 1 — предупреждение (пустое покрытие); 2 — ошибка.
//
// Примеры:
//   node scripts/mz_exe_helpers.js dump-str-cp866 game/COMERSNT.EXE 0x9525  # → "Мафия"
//   node scripts/mz_exe_helpers.js dump-str-sequence game/COMERSNT.EXE 0x1B87 --ofs-notation ds  # DS:1B87
//   node scripts/mz_exe_helpers.js get-projsegofs 0x94F7                   # → 05D0:0BF7
//   node scripts/mz_exe_helpers.js get-projsegofs 0x94F7 --all-candidates  # → 05D0:0BF7, 0000:68F7
//   node scripts/mz_exe_helpers.js get-segofs 0x94F7                       # → 068F:0007
//   node scripts/mz_exe_helpers.js get-seg-coverage --dir disasm
//
// Журнал:
//   v1 — F-8.2: порт ps_helpers.ps1 v1.3 (Dump-Bytes/Head/Tail/Range,
//        Get-SegOfs/ProjSegOfs/FileOffset/ImageOffset, Dump-Cp866/StrCp866/
//        StrSequence, Get-SegCoverage, Show-ImageBase). ps_helpers.ps1
//        перенесён в archive/. Отличия от PS-версии: CLI-субкоманды вместо
//        функций, выход за границы файла — ошибка exit 2 (в PS — крах),
//        get-imageoffset при fofs < IMAGE_BASE → '<header>'.
//   v2 — --ofs-notation file|ds|cs|image (default: file) для dump-range/dump-cp866/
//        dump-str-cp866/dump-str-sequence: <ofs> в заданной нотации → file offset.
//        DS_BASE = 0x18E90 (STATE §8/§16). --cs <seg> для cs-нотации.
//        Без флага — backward compatible (file offset). Решение: вариант (A)
//        из обсуждения нотации аргумента dump-str-sequence.
//   v2.1 — переименование exe_helpers.js → mz_exe_helpers.js (команда re:exe →
//        re:mz-exe; команда и скрипт переименованы одним заходом, зеркало
//        «команда ≈ скрипт» сохранено). Поведение и CLI без изменений.

'use strict';

const fs   = require('fs');
const path = require('path');

const IMAGE_BASE = 0x2C00;
const DS_BASE    = 0x18E90;   // база DS в file-пространстве (STATE §8/§16: file = 0x18E90 + DS_ofs)
const CP866 = new TextDecoder('cp866');
// Известные сегменты проекта (STATE §3) — для get-projsegofs (F-7.1)
const PROJ_SEGS = [0x0000, 0x05D0, 0x0AB6, 0x0DB6, 0x13F2, 0x1400, 0x1462];
// Нотации --ofs-notation (v2): <ofs> → file offset
const OFS_NOTATIONS = ['file', 'ds', 'cs', 'image'];

const hexW = (v, w = 4) => v.toString(16).toUpperCase().padStart(w, '0');

const USAGE = `Usage: node scripts/mz_exe_helpers.js <subcommand> [args] [flags]
  dump-bytes <file> --start <h> --end <h>
  dump-head <file> [N=64] | dump-tail <file> [N=64]
  dump-range <file> <ofs> <len>            # len — ДЛИНА (F-7.3)
  get-segofs <fofs> | get-projsegofs <fofs> [--all-candidates]
  get-fileoffset <seg> <ofs> | get-imageoffset <fofs>
  dump-cp866 <file> <ofs> <len> | dump-str-cp866 <file> <ofs>
  dump-str-sequence <file> <ofs> [--max-count N=16]
  get-seg-coverage --dir <p>               # --dir обязателен (F-7.6)
  show-image-base
  --ofs-notation file|ds|cs|image (default: file) — для dump-range/dump-cp866/
      dump-str-cp866/dump-str-sequence: нотация <ofs>.
  --cs <seg> — сегмент для --ofs-notation cs`;

const fail = (msg) => {
    console.error(`[err] ${msg}`);
    console.error(USAGE);
    process.exit(2);
};

const argv = process.argv.slice(2);
const sub  = argv[0];
if (!sub)                fail('no subcommand');
if (sub.startsWith('--')) fail(`unknown option: ${sub}`);

const pos = [], flags = {};
for (let i = 1; i < argv.length; i++) {
    const a = argv[i];
    if      (a === '--all-candidates') flags.all = true;
    else if (a === '--dir' || a === '--max-count' || a === '--start' || a === '--end'
         || a === '--ofs-notation' || a === '--cs') {
        if (i + 1 >= argv.length) fail(`missing value for ${a}`);
        flags[a.slice(2)] = argv[++i];
    }
    else if (a.startsWith('--')) fail(`unknown option: ${a}`);
    else pos.push(a);
}

// v2: --ofs-notation — конвертация <ofs> в file offset.
// file: ofs as-is; ds: DS_BASE + ofs; image: IMAGE_BASE + ofs;
// cs: IMAGE_BASE + (seg<<4) + ofs (требует --cs).
// Issue 2: флаги --ofs-notation/--cs имеют смысл только для 4 субкоманд.
const OFS_SUBS = ['dump-range', 'dump-cp866', 'dump-str-cp866', 'dump-str-sequence'];
function resolveOfs(ofs) {
    const notation = flags['ofs-notation'] || 'file';
    if (!OFS_NOTATIONS.includes(notation))
        fail(`--ofs-notation: expected one of ${OFS_NOTATIONS.join('|')}, got "${notation}"`);
    switch (notation) {
        case 'file':  return ofs;
        case 'ds':    return DS_BASE + ofs;
        case 'image': return IMAGE_BASE + ofs;
        case 'cs': {
            if (flags.cs === undefined)
                fail(`--ofs-notation cs requires --cs <seg>`);
            const seg = num(flags.cs, '--cs');
            if (!PROJ_SEGS.includes(seg))   // Issue 3: soft warning для сегмента вне PROJ_SEGS
                console.error(`[warn] --cs 0x${hexW(seg)} not in PROJ_SEGS [${PROJ_SEGS.map(s => hexW(s)).join(', ')}]`);
            return IMAGE_BASE + (seg << 4) + ofs;
        }
        default: return ofs;   // unreachable
    }
}
// Issue 2: reject --ofs-notation/--cs на субкомандах, где они не применяются.
if ((flags['ofs-notation'] !== undefined || flags.cs !== undefined) && !OFS_SUBS.includes(sub))
    fail(`--ofs-notation/--cs not supported by subcommand "${sub}" (supported: ${OFS_SUBS.join(', ')})`);

const num = (s, what, allowNeg = false) => {
    const v = parseInt(s, 0);
    if (!Number.isFinite(v) || (!allowNeg && v < 0)) fail(`${what}: expected hex (0x…) or decimal${allowNeg ? ' (может быть отрицательным)' : ''}, got "${s}"`);
    return v;
};
const readAll = (p) => {
    try { return fs.readFileSync(p); }
    catch (e) { console.error(`[err] cannot read "${p}": ${e.message}`); process.exit(2); }
};

// ─── Дамп байтов (F-7.5: границы клампятся молча; End эксклюзивный) ───
function dumpBytes(buf, start, end) {
    if (start < 0) start = 0;
    end = Math.min(end, buf.length);
    const lines = [];
    for (let i = start; i < end; i += 16) {
        const e = Math.min(i + 15, end - 1);
        let hx = '';
        for (let k = i; k <= e; k++) {
            hx += (hx ? ' ' : '') + buf[k].toString(16).toUpperCase().padStart(2, '0');
        }
        lines.push(hexW(i, 6) + '  ' + hx);
    }
    return lines;
}

// Каноническая SEG:OFS (F-7.1): (lin >> 4):(lin & 0xF)
const canonical = (lin) => `${hexW(lin >> 4)}:${hexW(lin & 0xF)}`;

switch (sub) {
    case 'dump-bytes': {
        if (!pos.length) fail('dump-bytes requires <file> --start <h> --end <h>');
        if (flags.start === undefined || flags.end === undefined) fail('dump-bytes requires --start and --end');
        const buf = readAll(pos[0]);
        dumpBytes(buf, num(flags.start, '--start'), num(flags.end, '--end')).forEach(l => console.log(l));
        break;
    }
    case 'dump-head': {                       // F-7.2: ровно N байт
        if (!pos.length) fail('dump-head requires <file> [N]');
        const buf = readAll(pos[0]);
        let n = pos[1] !== undefined ? num(pos[1], 'N') : 64;
        if (n < 1) n = 1;
        dumpBytes(buf, 0, Math.min(n, buf.length)).forEach(l => console.log(l));
        break;
    }
    case 'dump-tail': {                       // F-7.2: ровно N байт с конца
        if (!pos.length) fail('dump-tail requires <file> [N]');
        const buf = readAll(pos[0]);
        let n = pos[1] !== undefined ? num(pos[1], 'N') : 64;
        if (n < 1) n = 1;
        dumpBytes(buf, Math.max(0, buf.length - n), buf.length).forEach(l => console.log(l));
        break;
    }
    case 'dump-range': {                      // F-7.3: len — ДЛИНА, не конечный offset
        if (pos.length < 3) fail('dump-range requires <file> <ofs> <len>');
        const buf = readAll(pos[0]);
        const ofs = resolveOfs(num(pos[1], 'ofs')), len = num(pos[2], 'len');
        if (ofs >= buf.length) fail(`offset 0x${ofs.toString(16)} beyond file size ${buf.length}`);
        dumpBytes(buf, ofs, ofs + len).forEach(l => console.log(l));
        break;
    }
    case 'get-segofs': {
        if (!pos.length) fail('get-segofs requires <fofs>');
        const fofs = num(pos[0], 'fofs');
        console.log(fofs < IMAGE_BASE ? '<header>' : canonical(fofs - IMAGE_BASE));
        break;
    }
    case 'get-projsegofs': {                  // F-7.1: проектные сегменты
        if (!pos.length) fail('get-projsegofs requires <fofs>');
        const fofs = num(pos[0], 'fofs');
        if (fofs < IMAGE_BASE) { console.log('<header>'); break; }
        const lin = fofs - IMAGE_BASE;
        const cands = [];
        for (const seg of [...PROJ_SEGS].sort((a, b) => b - a)) {
            const ofs = lin - (seg << 4);
            if (ofs >= 0 && ofs < 0x10000) cands.push(`${hexW(seg)}:${hexW(ofs)}`);
        }
        console.log(cands.length ? (flags.all ? cands.join(', ') : cands[0]) : canonical(lin));
        break;
    }
    case 'get-fileoffset': {
        if (pos.length < 2) fail('get-fileoffset requires <seg> <ofs>');
        const v = IMAGE_BASE + ((num(pos[0], 'seg') << 4) + num(pos[1], 'ofs'));
        console.log('0x' + hexW(v, 4));
        break;
    }
    case 'get-imageoffset': {
        if (!pos.length) fail('get-imageoffset requires <fofs>');
        const fofs = num(pos[0], 'fofs');
        console.log(fofs < IMAGE_BASE ? '<header>' : '0x' + hexW(fofs - IMAGE_BASE, 4));
        break;
    }
    case 'dump-cp866': {                      // F-7.4: len ≤ 0 → ''
        if (pos.length < 3) fail('dump-cp866 requires <file> <ofs> <len>');
        const buf = readAll(pos[0]);
        const ofs = resolveOfs(num(pos[1], 'ofs')), len = num(pos[2], 'len', true);   // F-7.4: len может быть ≤ 0
        if (len <= 0) { console.log(''); break; }
        if (ofs + len > buf.length) fail(`range 0x${ofs.toString(16)}+${len} beyond file size ${buf.length}`);
        console.log(CP866.decode(buf.subarray(ofs, ofs + len)));
        break;
    }
    case 'dump-str-cp866': {
        if (pos.length < 2) fail('dump-str-cp866 requires <file> <ofs>');
        const buf = readAll(pos[0]);
        const ofs = resolveOfs(num(pos[1], 'ofs'));
        if (ofs >= buf.length) fail(`offset 0x${ofs.toString(16)} beyond file size ${buf.length}`);
        const len = buf[ofs];
        if (len === 0) { console.log(''); break; }
        if (ofs + 1 + len > buf.length) fail(`TP-string at 0x${ofs.toString(16)} beyond file size ${buf.length}`);
        console.log(CP866.decode(buf.subarray(ofs + 1, ofs + 1 + len)));
        break;
    }
    case 'dump-str-sequence': {
        if (pos.length < 2) fail('dump-str-sequence requires <file> <ofs>');
        const buf = readAll(pos[0]);
        const ofs0 = resolveOfs(num(pos[1], 'ofs'));
        const maxCount = flags['max-count'] !== undefined ? num(flags['max-count'], '--max-count') : 16;
        if (ofs0 >= buf.length) fail(`offset 0x${ofs0.toString(16)} beyond file size ${buf.length}`);
        let p = ofs0;
        for (let i = 0; i < maxCount && p < buf.length; i++) {
            const len = buf[p];
            if (len === 0) break;
            if (p + 1 + len > buf.length) fail(`TP-string at 0x${p.toString(16)} beyond file size ${buf.length}`);
            console.log(`0x${p.toString(16).toUpperCase()}  ${len}  "${CP866.decode(buf.subarray(p + 1, p + 1 + len))}"`);
            p += len + 1;
        }
        break;
    }
    case 'get-seg-coverage': {                // F-7.6: --dir обязателен
        if (!flags.dir) fail('get-seg-coverage requires --dir <path>');
        let files;
        try {
            files = fs.readdirSync(flags.dir).filter(f => /^seg_.*\.txt$/i.test(f)).sort();
        } catch (e) {
            console.error(`[err] cannot read dir "${flags.dir}": ${e.message}`);
            process.exit(2);
        }
        if (!files.length) {
            console.error(`[warn] no seg_*.txt found in ${flags.dir}`);
            process.exit(1);
        }
        console.log(`${'file'.padEnd(20)} ${'first'.padStart(12)} ${'last'.padStart(12)} ${'lines'.padStart(12)} ${'bytes'.padStart(12)}`);
        const re = /^\s*([0-9A-Fa-f]{4}):([0-9A-Fa-f]{4})/;
        for (const name of files) {
            const full = path.join(flags.dir, name);
            let first = null, last = null, n = 0;
            const text = fs.readFileSync(full, 'utf8');
            for (const line of text.split(/\r?\n/)) {
                const m = line.match(re);
                if (m) {
                    const addr = `${m[1]}:${m[2]}`;
                    if (first === null) first = addr;
                    last = addr;
                    n++;
                }
            }
            console.log(`${name.padEnd(20)} ${String(first).padStart(12)} ${String(last).padStart(12)} ${String(n).padStart(12)} ${String(fs.statSync(full).size).padStart(12)}`);
        }
        break;
    }
    case 'show-image-base':
        console.log('0x2C00');
        break;
    default:
        fail(`unknown subcommand: ${sub}`);
}