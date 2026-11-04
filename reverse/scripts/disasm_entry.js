#!/usr/bin/env node
/**
 * disasm_entry.js v2.3 — линейный дизассемблер MZ-EXE (16-bit x86 real mode).
 *
 * ── Контракт ─────────────────────────────────────────────────────
 * Назначение: линейное дизассемблирование распакованного MZ-EXE
 * («Коммерсантъ», Turbo Pascal 5.0). Invalid opcode не останавливает
 * проход: эмитится `db 0xXX`, дизасм продолжается (--stop-invalid —
 * старое поведение v2.1).
 *
 * Требует: Node.js + модуль iced-x86 (npm i iced-x86) — устанавливается
 * в reverse/ (node_modules/ — там же).
 *
 * CLI:
 *   node scripts/disasm_entry.js <file.exe> [options]
 *     --ip <hex>       стартовый IP — смещение ВНУТРИ сегмента --cs
 *                      (CS-relative). Без --cs принимается cs=0 →
 *                      0000:XXXX, о чём печатается warning (F-1.3).
 *     --cs <hex>       сегмент кода (default: e_cs из MZ)
 *     --count <n>      число ИНСТРУКЦИЙ, не байтов (default 100).
 *                      Буфер байтов = count*16+16 (F-1.4): на коротких
 *                      инструкциях избыточен, на длинных (≤6 Б) хватает;
 *                      если count-я инструкция начинается у края буфера,
 *                      она может быть срезана — увеличьте --count.
 *     --all            весь сегмент (с --cs) или весь образ. Вместе с
 *                      --until: --all выигрывает, warning (F-1.2).
 *     --until <hex>    стоп на IMAGE offset (exclusive) — линейный
 *                      адрес от начала образа. НЕ seg:ofs, НЕ file
 *                      offset (F-1.1, см. «Нотации» ниже).
 *     --out <file>     запись в файл (UTF-8, LF, без BOM)
 *     --json           JSON-вывод
 *     --hex-only       только адрес + hex-байты
 *     --no-header      без метаданных
 *     --stop-invalid   стоп на первом invalid opcode (v2.1-поведение)
 *     -h, --help       справка
 *
 * Формат строки (текстовый режим):
 *   SEG:OFS [0xIMAGE]  <hex-байты>  <инструкция>
 *
 * Нотации адресов (F-1.1 — главная ловушка):
 *   --ip задаётся в сегментной нотации: image = (cs << 4) + ip.
 *   --until задаётся в image-нотации напрямую.
 *   Пример: дизасм диапазона 05D0:2380..05D0:2810:
 *     image start = (0x05D0 << 4) + 0x2380 = 0x8080
 *     image end   = (0x05D0 << 4) + 0x2810 = 0x8510
 *     node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x05D0 --ip 0x2380 --until 0x8510
 *   Ошибка «--until must be > start» при --until 0x2810 --ip 0x2380 —
 *   следствие смешения нотаций (0x2810 < 0x8080).
 *
 * Ограничения:
 *   - линейный дизасм: ветвления не следуются, данные декодируются как код;
 *   - --all перекрывает --until (F-1.2); --ip без --cs → cs=0 (F-1.3);
 *   - буфер count*16+16 (F-1.4).
 *
 * Примеры:
 *   node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x0 --all --out disasm/seg_0000.txt
 *   node scripts/disasm_entry.js game/COMERSNT.EXE --ip 0x1B34 --cs 0x0DB6 --count 400 --out disasm/score.txt
 *   node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x05D0 --ip 0x2380 --until 0x8510 --out disasm/e09_e11.txt
 *
 * Журнал:
 *   v2.3 — F-1.1: нотации --ip/--until зафиксированы в контракте и --help;
 *          F-1.2: warning «--all wins» при --all вместе с --until;
 *          F-1.3: warning при --ip без --cs (cs=0);
 *          F-1.4: эвристика буфера count*16+16 задокументирована.
 *          Поведение дизасма не изменилось.
 *   v2.2 — db на invalid; --stop-invalid; сводка; защита от зацикливания.
 *   v2.1 — стоп на invalid opcode.
 */

const fs   = require('fs');
const path = require('path');
const { Decoder, DecoderOptions, Code } = require('iced-x86');

function usage(msg) {
    if (msg) console.error('ERROR: ' + msg + '\n');
    console.error(`
Usage: node scripts/disasm_entry.js <file.exe> [options]

Options:
  --ip <hex>       Start IP — offset INSIDE segment --cs (CS-relative).
                   Without --cs: cs=0 assumed, warning printed (F-1.3).
  --cs <hex>       Code segment (default: e_cs from MZ)
  --count <n>      Number of INSTRUCTIONS (default 100); byte buffer = count*16+16 (F-1.4)
  --all            Disassemble entire segment (requires --cs) or until end of image.
                   Together with --until: --all wins, warning (F-1.2).
  --until <hex>    Stop at IMAGE offset (linear, exclusive) — NOT seg:ofs, NOT file offset!
                   image = (cs<<4) + ip. Example: range 05D0:2380..2810 → --until 0x8510 (F-1.1)
  --out <file>     Write output to file (UTF-8, LF)
  --json           Output as JSON
  --hex-only       Output only address + hex bytes
  --no-header      Suppress metadata header
  --stop-invalid   Stop at first invalid opcode (old v2.1 behaviour)
  -h, --help       Show this help

Examples:
  node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x0 --all --out disasm/seg_0000.txt
  node scripts/disasm_entry.js game/COMERSNT.EXE --ip 0x1B34 --cs 0x0DB6 --count 400 --out disasm/score.txt
  node scripts/disasm_entry.js game/COMERSNT.EXE --ip 0x0EA0 --cs 0x0 --count 300 --out disasm/unk_0EA0.txt
  node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x05D0 --ip 0x2380 --until 0x8510 --out disasm/e09_e11.txt
`.trim());
    process.exit(1);
}

const argv = process.argv.slice(2);
if (argv.length === 0) usage();

let file = null;
let startIp = null, startCs = null, count = 100;
let doAll = false, untilImage = null;
let outFile = null;
let jsonMode = false, hexOnly = false, noHeader = false;
let stopInvalid = false;

for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if      (a === '--ip')           startIp    = parseInt(argv[++i], 16);
    else if (a === '--cs')           startCs    = parseInt(argv[++i], 16);
    else if (a === '--count')        count      = parseInt(argv[++i], 10);
    else if (a === '--all')          doAll      = true;
    else if (a === '--until')        untilImage = parseInt(argv[++i], 16);
    else if (a === '--out' || a === '-o') outFile = argv[++i];
    else if (a === '--json')         jsonMode   = true;
    else if (a === '--hex-only')     hexOnly    = true;
    else if (a === '--no-header')    noHeader   = true;
    else if (a === '--stop-invalid') stopInvalid = true;
    else if (a === '-h' || a === '--help') usage();
    else if (a.startsWith('--'))     usage('Unknown option: ' + a);
    else if (file === null)          file       = a;
    else                             usage('Extra argument: ' + a);
}

if (file === null) usage('No input file');
if (!Number.isFinite(count) || count <= 0) usage('--count must be a positive number');
if (startIp !== null && (!Number.isFinite(startIp) || startIp < 0 || startIp > 0xFFFF))
    usage('--ip must be a 16-bit hex value');
if (startCs !== null && (!Number.isFinite(startCs) || startCs < 0 || startCs > 0xFFFF))
    usage('--cs must be a 16-bit hex value');

let data;
try { data = fs.readFileSync(file); }
catch (e) { console.error(`Cannot read "${file}": ${e.message}`); process.exit(2); }
if (data.length < 32) { console.error('File too small to be an MZ EXE'); process.exit(2); }
if (data.readUInt16LE(0) !== 0x5A4D) {
    const m = data.readUInt16LE(0).toString(16).toUpperCase();
    console.error(`Not an MZ file (magic = 0x${m})`);
    process.exit(2);
}

const cparhdr = data.readUInt16LE(0x08);
const eIp     = data.readUInt16LE(0x14);
const eCs     = data.readUInt16LE(0x16);
const headerSize = cparhdr * 16;
if (headerSize >= data.length) {
    console.error(`Header size 0x${headerSize.toString(16)} exceeds file size`);
    process.exit(2);
}
const imageSize = data.length - headerSize;

let ip, cs;
if (startIp !== null) {
    ip = startIp;
    cs = (startCs !== null) ? startCs : 0;
    if (startCs === null) {
        // F-1.3: --ip без --cs молча давал cs=0 — теперь явное предупреждение.
        console.error(
            `[warn] --ip 0x${startIp.toString(16).toUpperCase()} given without --cs: assuming cs=0000, ` +
            `start = 0000:${startIp.toString(16).toUpperCase().padStart(4, '0')}. ` +
            'If a project segment was meant, pass --cs explicitly.'
        );
    }
} else if (startCs !== null) {
    ip = 0;
    cs = startCs;
} else {
    ip = eIp;
    cs = eCs;
}

const imageOff = ((cs & 0xFFFF) << 4) + (ip & 0xFFFF);
function h4(n) { return (n & 0xFFFF).toString(16).toUpperCase().padStart(4, '0'); }
function h5(n) { return (n & 0xFFFFF).toString(16).toUpperCase().padStart(5, '0'); }
function hx(n) { return n.toString(16).toUpperCase(); }

if (imageOff < 0 || imageOff >= imageSize) {
    console.error(
        `Start image offset 0x${imageOff.toString(16).toUpperCase()} ` +
        `(cs:ip = ${h4(cs)}:${h4(ip)}) outside image ` +
        `(image 0x${imageSize.toString(16).toUpperCase()}, ` +
        `file 0x${data.length.toString(16).toUpperCase()})`
    );
    process.exit(2);
}

let maxBytes;
if (doAll) {
    if (untilImage !== null) {
        // F-1.2: --all перекрывал --until молча — теперь явное предупреждение.
        console.error('[warn] --all and --until given together: --all wins, --until is ignored (F-1.2)');
    }
    if (startCs !== null) {
        const withinSeg = 0x10000 - (ip & 0xFFFF);
        maxBytes = Math.min(withinSeg, imageSize - imageOff);
    } else {
        maxBytes = imageSize - imageOff;
    }
} else if (untilImage !== null) {
    maxBytes = untilImage - imageOff;
    if (maxBytes <= 0) {
        console.error(`--until (0x${untilImage.toString(16).toUpperCase()}) must be > start`);
        process.exit(2);
    }
    maxBytes = Math.min(maxBytes, imageSize - imageOff);
} else {
    maxBytes = Math.min(count * 16 + 16, imageSize - imageOff);
}

const buf = data.subarray(headerSize + imageOff, headerSize + imageOff + maxBytes);

const decoder = new Decoder(16, buf, DecoderOptions.None);
decoder.ip = BigInt(imageOff);

const outLines = [];
function emit(s) { outLines.push(s); }

if (!jsonMode && !noHeader) {
    emit(`file    ${file}`);
    emit(`header  ${headerSize} B`);
    emit(`start   ${h4(cs)}:${h4(ip)}  (image 0x${hx(imageOff)}, file 0x${hx(headerSize + imageOff)})`);
    if (doAll)                    emit(`mode    all (max ${maxBytes} bytes)`);
    else if (untilImage !== null) emit(`mode    until 0x${hx(untilImage)}`);
    else                          emit(`count   ${count}`);
    if (stopInvalid)              emit(`flag    stop-invalid`);
    emit('-'.repeat(72));
}

const jsonResult = [];
let nInstr = 0, nDb = 0, totalBytes = 0;
let stoppedByInvalid = false;
let prevInvalidIp = -1;

// Верхняя граница итераций — защита от зацикливания
const MAX_ITERS = maxBytes * 2 + 100;

let iter = 0;
while (decoder.canDecode && iter < MAX_ITERS) {
    iter++;
    if (!doAll && untilImage === null && nInstr >= count) break;

    const instr = decoder.decode();

    const instrIp  = Number(instr.ip);
    const code     = instr.code;
    const len      = instr.length;
    const text     = instr.toString();
    const mnemonic = instr.mnemonic;
    const opStr    = instr.opStr;
    instr.free();

    const off     = instrIp - imageOff;
    const ipInSeg = instrIp - (cs << 4);

    if (code === Code.INVALID) {
        const bad = (off >= 0 && off < buf.length) ? buf[off] : -1;
        const hex1 = bad >= 0 ? bad.toString(16).padStart(2, '0') : '??';
        const dbText = bad >= 0 ? `db 0x${hex1}` : 'db ??';

        if (stopInvalid) {
            stoppedByInvalid = true;
            if (!jsonMode) {
                emit(`-- invalid opcode at ${h4(cs)}:${h4(ipInSeg)} [0x${h5(instrIp)}], byte ${bad >= 0 ? '0x'+hex1 : '??'} --`);
            }
            break;
        }

        if (jsonMode) {
            jsonResult.push({
                image: instrIp, file: headerSize + instrIp, cs,
                ip: ipInSeg, bytes: hex1, len: 1,
                mnemonic: 'db', opStr: dbText, text: dbText,
            });
        } else if (hexOnly) {
            emit(`${h4(cs)}:${h4(ipInSeg)}  ${hex1}`);
        } else {
            emit(`${h4(cs)}:${h4(ipInSeg)} [0x${h5(instrIp)}]  ${hex1.padEnd(20)}  ${dbText}`);
        }

        nDb++;
        totalBytes += 1;

        // Защита от зацикливания: если IP не сдвинулся — iced-x86 не проглотил байт.
        if (instrIp === prevInvalidIp) {
            console.error(`[warn] decoder stuck at image 0x${instrIp.toString(16)}; aborting`);
            break;
        }
        prevInvalidIp = instrIp;
        continue;
    }

    const hex = buf.subarray(off, off + len)
                   .reduce((s, b) => s + b.toString(16).padStart(2, '0'), '');

    if (jsonMode) {
        jsonResult.push({
            image: instrIp, file: headerSize + instrIp, cs,
            ip: ipInSeg, bytes: hex, len,
            mnemonic, opStr, text,
        });
    } else if (hexOnly) {
        emit(`${h4(cs)}:${h4(ipInSeg)}  ${hex}`);
    } else {
        emit(`${h4(cs)}:${h4(ipInSeg)} [0x${h5(instrIp)}]  ${hex.padEnd(20)}  ${text}`);
    }

    totalBytes += len;
    nInstr++;
}

if (iter >= MAX_ITERS) {
    console.error(`[warn] iteration cap reached (${MAX_ITERS}); output truncated`);
}

if (!jsonMode && !noHeader) {
    emit('-'.repeat(72));
    const tail = stoppedByInvalid ? ' (stopped at invalid opcode)' : '';
    emit(`emitted ${nInstr + nDb} rows (${nInstr} instr + ${nDb} db), ${totalBytes} bytes${tail}`);
}

let output;
if (jsonMode) {
    output = JSON.stringify({
        file, headerSize,
        start: { cs, ip, image: imageOff, file: headerSize + imageOff },
        countInstr: nInstr, countDb: nDb, totalBytes,
        stoppedByInvalid,
        instructions: jsonResult,
    }, null, 2);
} else {
    output = outLines.join('\n') + '\n';
}

if (outFile) {
    try {
        const resolved = path.resolve(outFile);
        const dir = path.dirname(resolved);
        if (!fs.existsSync(dir)) {
            fs.mkdirSync(dir, { recursive: true });
            process.stderr.write(`created directory ${dir}\n`);
        }
        fs.writeFileSync(resolved, output, 'utf8');
        process.stderr.write(
            `written ${nInstr} instr + ${nDb} db (${totalBytes} bytes) to ${outFile}\n`
        );
    } catch (e) {
        console.error(`Cannot write "${outFile}": ${e.message}`);
        process.exit(3);
    }
} else {
    process.stdout.write(output);
}
