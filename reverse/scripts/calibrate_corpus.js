#!/usr/bin/env node
// calibrate_corpus.js v2.3 — контрольная калибровка корпуса.
//
// ── Контракт ─────────────────────────────────────────────────────
// Назначение: контроль читаемости корпуса (image_hex.txt): паттерн
// f7 36 72 46 = `div word ptr ds:[4672h]` должен давать ровно 1 хит
// на image 0x11F6 (0000:11F6 в терминах cs:ip, 011E:0006 в терминах
// hex-дампа lin>>4:lin&0xF).
//
// CLI: node scripts/calibrate_corpus.js --src <path>
//   --src <path>  корпус (обязателен; layout-дефолтов нет — F-4.3;
//                 канон: disasm/image_hex.txt)
//
// Зависимость от find_refs.js (F-4.1): парсит его stdout —
//   summary-строка: `<file>:<line>  SEG:OFS  [image 0xH]  ...`
//   финальная строка: `--- total hits: N ---`
// Формат стабилен с find_refs.js v6.1 и не меняется в v6.2; при изменении
// вывода find_refs.js — обновлять оба скрипта синхронно. Отсутствие
// "total hits" — явная ошибка (не молчаливый провал).
//
// Журнал:
//   v2.3 — hint обновлён: EXE перенесён в game/ (COMERSNT.EXE → game/COMERSNT.EXE);
//          поведение не менялось.
//   v2.2 — F-4.3: layout-дефолт --src снят (--src обязателен, hint с каноном);
//          поведение проверки не менялось.
//   v2.1 — F-4.2: IMAGE_RE терпим к лидирующим нулям (0x0*11f6);
//          F-4.1: контракт формата find_refs.js зафиксирован в шапке.
//   v2 — матч по [image 0x11f6] (метка есть и в disasm_entry, и в dump_image_hex).
//     Раньше ждали только "0000:11F6".

const { execFileSync } = require('child_process');
const fs   = require('fs');
const path = require('path');

const argv = process.argv.slice(2);
const getOpt = (n, d) => {
    const i = argv.indexOf('--' + n);
    return (i >= 0 && i + 1 < argv.length) ? argv[i + 1] : d;
};
const SRC = getOpt('src', null);

if (!SRC) {
    console.error('[err] --src is required (no built-in layout default; F-4.3)');
    console.error('       canon: node scripts/calibrate_corpus.js --src disasm/image_hex.txt');
    process.exit(2);
}

if (!fs.existsSync(SRC)) {
    console.error(`[fail] corpus not found: ${SRC}`);
    console.error('       run: node scripts/dump_image_hex.js game/COMERSNT.EXE --out ' + SRC);
    process.exit(1);
}
const st = fs.statSync(SRC);
console.log(`[cal] corpus: ${SRC}  (${st.size} B)`);

const PATTERN = 'f7367246';
const EXPECT_IMAGE = 0x11F6;
// F-4.2: 0* — лидирующие нули в hex-метке image не ломают матч
const IMAGE_RE = new RegExp(`\\[image 0x0*${EXPECT_IMAGE.toString(16)}\\]`, 'i');

let out;
try {
    out = execFileSync('node', [
        path.join(__dirname, 'find_refs.js'),
        '--byte', PATTERN,
        '--src', SRC,
        '--summary', '--quiet'
    ], { encoding: 'utf8' });
} catch (e) {
    console.error('[fail] find_refs.js error:', e.message);
    process.exit(1);
}

const hits    = out.split(/\r?\n/).filter(l => IMAGE_RE.test(l));
const totalM  = out.match(/total hits:\s*(\d+)/);
if (!totalM) {
    console.error(`[fail] no "total hits" line. Output:\n${out}`);
    console.error('       find_refs.js output format changed? Sync with its header contract (F-4.1).');
    process.exit(1);
}
const n = parseInt(totalM[1], 10);

if (n === 1 && hits.length === 1) {
    console.log(`[ok] ${PATTERN} → 1 hit at image 0x${EXPECT_IMAGE.toString(16)}. Corpus readable.`);
    process.exit(0);
}
if (n === 0) {
    console.error(`[fail] ${PATTERN} → 0 hits. Corpus NOT readable.`);
    console.error('       Possible: wrong encoding, wrong --base, or truncated corpus.');
    process.exit(1);
}
console.error(`[fail] ${PATTERN} → ${n} hits (expected 1). Duplicated sources?`);
for (const l of hits) console.error('       ' + l);
process.exit(1);
