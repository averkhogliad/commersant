#!/usr/bin/env node
// dump_image_hex.js v2.2 — линейный hex-дамп распакованного образа.
//
// ── Контракт ─────────────────────────────────────────────────────
// Назначение: полный (или диапазонный) hex-дамп образа MZ-EXE в формате,
// совместимом с find_refs.js (RE_LINE: `SEG:OFS [0xIMAGE]  <hex>  db`).
// Каждая строка помечена псевдо-инструкцией `db` — это НЕ дизасм.
//
// CLI:
//   node scripts/dump_image_hex.js <exe> [--out file] [--base 0xNNNN] [--chunk N] [--end 0xNNNN]
//     --base  размер MZ-заголовка в FILE-нотации (default 0x2C00 —
//             рабочей копии game/COMERSNT.EXE)
//     --chunk байт на строку, 1..256 (default 32)
//     --end   стоп на IMAGE offset (exclusive) — та же нотация, что колонка
//             [0x...] и флаг --until в disasm_entry.js (F-3.1). НЕ file
//             offset! Без --end — дамп до конца файла.
//     --out   файл (UTF-8, LF, без BOM). Без --out — stdout, но тогда в
//             PowerShell 5.1 получите UTF-16LE — не использовать (1.7 PROCESS).
//
// Нотации (F-1.1 — та же ловушка, что в disasm_entry.js):
//   --base — FILE offset (0x2C00); колонка [0x...] и --end — IMAGE offset
//   (file = image + base). Пример: дамп начала образа до image 0x2000 →
//   --end 0x2000 (file 0x4C00).
//
// Особенности (F-3.2 — сознательное, не баг):
//   Файл предназначен для --byte/--mov-di-поиска в find_refs.js (склейка
//   hex-ленты через db-строки — матчи через стыки это фича). Режимы
//   --call/--near на нём НЕКОРРЕКТНЫ: каждая строка `db`, разбор rel8/16
//   невозможен и бессмыслен.
//
// Примеры:
//   node scripts/dump_image_hex.js game/COMERSNT.EXE --out disasm/image_hex.txt
//   node scripts/dump_image_hex.js game/COMERSNT.EXE --out file.txt --base 0x2C00 --chunk 32
//   node scripts/dump_image_hex.js game/COMERSNT.EXE --out head.txt --end 0x2000
//
// Журнал:
//   v2.2 — F-3.3: маркер `# generator:` первой строкой артефакта (версия
//          генератора проверяема по самому артефакту); строка не RE_LINE —
//          find_refs.js пропускает её как кандидата шапки. Данные не менялись.
//   v2.1 — F-3.1: --end (image-нотация, exclusive, clamp с warning);
//          F-3.2: назначение (только --byte/--mov-di) зафиксировано в контракте.
//   v2   — формат RE_LINE; --base/--chunk/--out.

const fs = require('fs');

const argv = process.argv.slice(2);
if (!argv.length) {
    console.error('Usage: node scripts/dump_image_hex.js <exe> [--out file] [--base 0xNNNN] [--chunk N] [--end 0xNNNN]');
    process.exit(2);
}
const file    = argv[0];
const getOpt  = (name, dflt) => {
    const i = argv.indexOf('--' + name);
    return (i >= 0 && i + 1 < argv.length) ? argv[i + 1] : dflt;
};
const IMAGE_BASE = parseInt(getOpt('base',  '0x2C00'), 0);
const CHUNK      = parseInt(getOpt('chunk', '32'),     10);
const OUT        = getOpt('out', null);
const END_ARG    = getOpt('end', null);   // F-3.1: IMAGE offset, exclusive

if (!Number.isFinite(IMAGE_BASE) || IMAGE_BASE < 0 || IMAGE_BASE > 0x100000) {
    console.error('[err] --base must be a hex/dec offset'); process.exit(2);
}
if (!Number.isFinite(CHUNK) || CHUNK < 1 || CHUNK > 256) {
    console.error('[err] --chunk must be 1..256'); process.exit(2);
}
let END = null;
if (END_ARG !== null) {
    END = parseInt(END_ARG, 0);
    if (!Number.isFinite(END) || END < 0) {
        console.error('[err] --end must be a non-negative hex/dec IMAGE offset'); process.exit(2);
    }
}

const buf = fs.readFileSync(file);
if (buf.length < IMAGE_BASE) {
    console.error(`[err] file too small: ${buf.length} < ${IMAGE_BASE}`);
    process.exit(1);
}

const imageLen = buf.length - IMAGE_BASE;
let endLin = imageLen;
if (END !== null) {
    if (END > imageLen) {
        console.error(`[warn] --end 0x${END.toString(16)} > image length 0x${imageLen.toString(16)} — clamped (F-3.1)`);
        endLin = imageLen;
    } else {
        endLin = END;
    }
}

console.error(`[info] file=${file} total=${buf.length} base=0x${IMAGE_BASE.toString(16)} image=0x${imageLen.toString(16)}`);
console.error(`[info] chunk=${CHUNK} lines≈${Math.ceil(endLin / CHUNK)} end=image 0x${endLin.toString(16)} (exclusive)`);

const outStream = OUT
    ? fs.createWriteStream(OUT, { encoding: 'utf8', flags: 'w' })
    : process.stdout;

// F-3.3: маркер генератора первой строкой артефакта.
outStream.write(`# generator: dump_image_hex.js v2.2 (F-3.3)\n`);

const PAD = CHUNK * 3 - 1;

for (let off = IMAGE_BASE; off < IMAGE_BASE + endLin; off += CHUNK) {
    const n   = Math.min(CHUNK, IMAGE_BASE + endLin - off);
    const lin = off - IMAGE_BASE;
    const seg = ((lin >> 4) & 0xFFFF).toString(16).toUpperCase().padStart(4, '0');
    const ofs = (lin & 0xF).toString(16).toUpperCase().padStart(4, '0');
    const b   = buf.slice(off, off + n);
    const hex = [...b].map(x => x.toString(16).padStart(2, '0')).join(' ');
    const hexP = hex.padEnd(PAD, ' ');
    // RE_LINE: SEG:OFS [0xHEX]  <hex>  <instr>
    outStream.write(`${seg}:${ofs} [0x${lin.toString(16).toUpperCase()}]  ${hexP}  db\n`);
}

if (OUT) {
    outStream.end(() => {
        console.error(`[info] wrote ${OUT}`);
    });
}