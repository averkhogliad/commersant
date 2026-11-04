#!/usr/bin/env node
// analyze_cmr.js v1.2 — анализ COMCASE.CMR (музыкальный файл, 1580 Б).
//
// ── Контракт ─────────────────────────────────────────────────────
// Назначение: разведочный анализ пар (X, Y) из COMCASE.CMR — первые
// пары, гистограммы байтов, суммы, проверка гипотезы RLE.
//
// Вход (F-8.1): --in <file> обязателен (дефолтов нет). Формат определяется
//   авто-детектом: файл, целиком состоящий из printable-ASCII (base64 с
//   whitespace), декодируется как base64; иначе читается как сырой CMR.
//   Канон: --in game/COMCASE.CMR (pipeline cmr.b64.txt удалён).
//
// Выход:
//   (default)  текст в stdout: size, первые 40 пар, гистограмма 2-го байта,
//              топ-20 1-го байта, суммы чёт/нечёт индексов, счётчик 0x37
//   --json      один JSON-объект с теми же данными (F-6.3)
//   --out <f>   запись в файл (UTF-8, LF) вместо stdout (F-6.2)
//
// Проверки: size ≠ 1580 → warning в stderr (F-6.4); в JSON — sizeOk: false.
//
// Примеры:
//   node scripts/analyze_cmr.js --in game/COMCASE.CMR
//   node scripts/analyze_cmr.js --in game/COMCASE.CMR --json --out out/cmr_analysis.json
//
// Журнал:
//   v1.2 — F-8.1: --in принимает сырой CMR (авто-детект base64/бинарник),
//          --in обязателен; pipeline cmr.b64.txt удалён.
//   v1.1 — F-6.1: --in + pipeline b64 в контракте; F-6.2: --out;
//          F-6.3: --json; F-6.4: warning при размере ≠ 1580.
//   v1   — базовая версия (жёстко cmr.b64.txt из CWD, только stdout).

const fs = require('fs');

const argv = process.argv.slice(2);
const getOpt = (n, d) => {
    const i = argv.indexOf('--' + n);
    return (i >= 0 && i + 1 < argv.length) ? argv[i + 1] : d;
};
const IN        = getOpt('in',  null);
const OUT       = getOpt('out', null);
const JSON_MODE = argv.includes('--json');

if (!IN) {
    console.error('[err] --in is required (no built-in layout default; F-8.1)');
    console.error('       canon: node scripts/analyze_cmr.js --in game/COMCASE.CMR');
    process.exit(2);
}

const EXPECTED_SIZE = 1580;   // COMCASE.CMR (§1 паспорта)

let raw;
try {
    raw = fs.readFileSync(IN);
} catch (e) {
    console.error(`[fail] cannot read "${IN}": ${e.message}`);
    process.exit(2);
}
// F-8.1: авто-детект формата. base64-вход (легаси cmr.b64.txt) — целиком
// printable-ASCII с whitespace; иначе — сырой CMR.
const isBase64 = raw.length > 0 && [...raw].every(b =>
    (b >= 0x41 && b <= 0x5A) || (b >= 0x61 && b <= 0x7A) ||
    (b >= 0x30 && b <= 0x39) || b === 0x2B || b === 0x2F ||
    b === 0x3D || b === 0x0A || b === 0x0D || b === 0x20 || b === 0x09);
const buf = isBase64
    ? Buffer.from(raw.toString('utf8').replace(/\s+/g, ''), 'base64')
    : raw;

// F-6.4: размер известен (1580 Б); другой размер — явное предупреждение.
const sizeOk = buf.length === EXPECTED_SIZE;
if (!sizeOk) {
    console.error(`[warn] size ${buf.length} != expected ${EXPECTED_SIZE} (COMCASE.CMR) — F-6.4`);
}

// ---------- Метрики ----------

// Первые 40 пар как (X, Y)
const firstPairs = [];
for (let i = 0; i + 1 < buf.length && firstPairs.length < 40; i += 2) {
    firstPairs.push({ offset: i, x: buf[i], y: buf[i + 1] });
}

// Гистограмма вторых байтов
const hist2 = new Array(256).fill(0);
for (let i = 1; i < buf.length; i += 2) hist2[buf[i]]++;

// Гистограмма первых байтов (топ-20)
const hist0 = new Array(256).fill(0);
for (let i = 0; i < buf.length; i += 2) hist0[buf[i]]++;
const top20 = [...hist0.entries()].sort((a, b) => b[1] - a[1]).slice(0, 20);

// Проверка гипотезы RLE: суммы «значений» и «счётчиков» при обоих порядках
let sumEven = 0, sumOdd = 0;
for (let i = 0; i < buf.length; i += 2) {
    sumEven += buf[i];
    sumOdd  += (buf[i + 1] ?? 0);
}

// Сколько раз встречается «0x37 как второй байт»
let c37 = 0;
for (let i = 1; i < buf.length; i += 2) if (buf[i] === 0x37) c37++;

// ---------- Вывод ----------

function renderText() {
    const L = [];
    L.push(`size: ${buf.length}`);

    // Первые 40 пар как (X, Y) — формат v1: `ofs X Y` построчно
    L.push('\n=== First 40 pairs ===');
    for (const p of firstPairs) {
        L.push(`${p.offset.toString(16).padStart(4, '0')} ${p.x.toString(16).padStart(2, '0')} ${p.y.toString(16).padStart(2, '0')}`);
    }

    L.push('\n=== Histogram of 2nd byte ===');
    for (let i = 0; i < 256; i++) {
        if (hist2[i] > 0) L.push(`  ${i.toString(16).padStart(2, '0')} : ${hist2[i]}`);
    }

    L.push('\n=== Top-20 of 1st byte ===');
    for (const [b, c] of top20) L.push(`  ${b.toString(16).padStart(2, '0')} : ${c}`);

    L.push(`\nsum of even-indexed bytes: ${sumEven}  (=0x${sumEven.toString(16)})`);
    L.push(`sum of odd-indexed  bytes: ${sumOdd}   (=0x${sumOdd.toString(16)})`);
    L.push('  if odd = count: expect ~2000 (80x25) or ~3200/4000 (screen with attrs)');

    L.push(`\n0x37 as 2nd byte: ${c37} / ${Math.floor(buf.length / 2)}`);
    return L.join('\n') + '\n';
}

function renderJson() {
    return JSON.stringify({
        file: IN,
        size: buf.length,
        expectedSize: EXPECTED_SIZE,
        sizeOk,
        firstPairs: firstPairs.map(p => ({
            offset: p.offset, offsetHex: p.offset.toString(16).padStart(4, '0'),
            x: p.x, y: p.y,
        })),
        histogram2ndByte: hist2
            .map((count, byte) => ({ byte, count }))
            .filter(e => e.count > 0),
        top20FirstByte: top20.map(([byte, count]) => ({ byte, count })),
        sumEvenIndexed: sumEven,
        sumOddIndexed: sumOdd,
        count0x37As2ndByte: c37,
        totalPairs: Math.floor(buf.length / 2),
    }, null, 2) + '\n';
}

const output = JSON_MODE ? renderJson() : renderText();

if (OUT) {
    try {
        fs.writeFileSync(OUT, output, 'utf8');
        console.error(`[out] wrote ${OUT}`);
    } catch (e) {
        console.error(`[fail] cannot write "${OUT}": ${e.message}`);
        process.exit(3);
    }
} else {
    process.stdout.write(output);
}