#!/usr/bin/env node
// extract_strings.js v2.4 — извлечение CP866-строк из образа MZ-EXE
// («Коммерсантъ», Turbo Pascal 5.0).
//
// ── Контракт ─────────────────────────────────────────────────────
// Назначение: два прохода по образу:
//   Pass 1 (xrefs): линейный дизасм кодовых сегментов, поиск идиом
//     загрузки указателей на строки → карта imageOffset → [{seg, ofs}].
//   Pass 2 (strings): printable-последовательности CP866 по всему образу.
// Выход: строки с кандидатами SEG:OFS, xrefs и текстом (UTF-8).
//
// Требует: Node.js + модуль iced-x86 (npm i iced-x86) — устанавливается
// в reverse/ (рядом package.json; node_modules подхватывается по родительской
// цепочке).
//
// CLI:
//   node scripts/extract_strings.js <file.exe> --out <file> [--min-len N]
//     <file.exe>    позиционный вход, ОБЯЗАТЕЛЕН (дефолтов нет; каноническое
//                   значение подставляет вызывающая сторона)
//     --out <file>  выходной файл, ОБЯЗАТЕЛЕН — F-5.3
//     --min-len N   минимальная длина последовательности (default 4) — F-5.4
//
// Кодовые сегменты (F-5.1): 0000, 05D0, 0AB6, 0DB6, 1400, 13F2, 1462.
//   05D0 добавлен в v2: там живёт Event dispatcher (STATE §13/§16);
//   без него аннотации 05D0:XXXX и xrefs из кода событий терялись
//   (возможная причина коллизии адресов E27/E28 — вопрос 17.78).
//
// Xref-идиомы Pass 1 (F-5.5):
//   A: mov r16, imm16; push cs   (B8..BF lo hi 0E)
//   B: push cs; mov r16, imm16   (0E B8..BF lo hi) — обратный порядок,
//      тоже эмитится TP 5.0 (добавлено в v2)
//   Сознательно НЕ ловятся: `mov r16,imm16; push ds` (требует значения
//   DS — не статично), `mov [mem],imm16`. Идиомы — эвристика: xref
//   аннотирует кандидата, а не доказывает ссылку.
//
// Привязка xref к строке (F-5.7, v2.1): Pass 1 кладёт xref по адресу из
//   идиомы — для TP-строки это LENGTH-байт; Pass 2 начинает
//   последовательность с ДАННЫХ (length-байт < 0x20 непечатен) →
//   xref ищется по offset И по offset-1 при подтверждённом length-байте
//   (image[offset-1] === len). PChar-строки (без префикса) привязываются
//   по offset напрямую. Условие строгое — ложных привязок не добавляет.
//
// Concatenated TP-строки (F-5.7c, v2.2): уточнение к F-5.7 — «length-байт
//   непечатен» верно только для len < 32; при len >= 32 length-байт печатен
//   (0x20–0x7E) и printable-run склеивает несколько TP-строк. Проверка v2.1
//   image[offset-1] === len при этом ломается (длина run ≠ длина строки) —
//   xref внутренних строк терялся (пример: @0x71A7, 80 Б = 19+1+60, сайты
//   05D0:3C20/3C25 не связывались). v2.2: после Pass 1 каждый xref-таргет
//   регистрируется как TP-строка — forward (t = length-байт, данные t+1)
//   или, при неудаче, reverse (t = данные, length-байт t-1); окно string-safe
//   (printable ∪ 0xB0–0xDF), длина [min-len, 255]. Pass 2 режет run по
//   зарегистрированным границам, промежутки < min-len отбрасываются.
//   Подробности и ограничения — SCRIPT_CONTRACTS.md §6.
//
// Printable CP866 (F-5.2): 0x20–0x7E (ASCII), 0x80–0xAF (А–п),
//   0xE0–0xEF (р–я), 0xF0–0xF5 (Ё ё Є є Ї ї — добавлено в v2; раньше
//   строки рвались на Ё/ё). Исключено: 0xB0–0xDF (псевдографика),
//   0xF6–0xFF (не определены в CP866).
//
// Шапка выхода (F-5.6): image length, segs scanned (insn/invalid),
//   идиомы, min-len — правило 1.9 PROCESS (отрицательный результат только при
//   полном покрытии) проверяемо по самому артефакту.
//
// Примеры:
//   node scripts/extract_strings.js game/COMERSNT.EXE --out disasm/strings.txt --min-len 4
//
// Журнал:
//   v2.4 — дефолты входа/выхода сняты (чистый CLI: <file.exe> и --out
//        обязательны; канонические значения подставляет вызывающая сторона);
//        извлечение не менялось. Перегенерация strings.txt (маркер v2.4).
//   v2.3 — F-5.8: маркер `# generator:` в шапке артефакта (версия генератора
//        проверяема по самому артефакту). Извлечение не менялось.
//   v2.2 — F-5.7c: расщепление concatenated TP-строк по карте xref-таргетов
//        (forward length-байт / reverse data-старт), string-safe окна
//        (псевдографика внутри строк), gap-фильтр, overlap-guard,
//        parity-merge xrefs, лог регистраций в stderr. Закрывает 17.89/17.93
//        (RE_STATE 7.26). Регенерация strings.txt обязательна.
//   v2.1 — F-5.7 (систематический, найден при проверке 17.78): off-by-one
//        между Pass 1 и Pass 2. Pass 1 кладёт xref по адресу, на который
//        указывает код — для TP-строки это length-байт; Pass 2 начинает
//        последовательность с данных → xrefs.get(offset) промахивался,
//        xref-столбцы пусты для ВСЕХ TP-строк (пример: 05D0:3D87
//        `mov di, 14F8h` → xref @0x71F8, строка выведена @0x71F9).
//        Правка: в Pass 2 xref ищется по offset и offset-1 при
//        image[offset-1] === len. Регенерация strings.txt ОБЯЗАТЕЛЬНА.
//   v2 — F-5.1: +0x05D0; F-5.2: +0xF0–0xF5; F-5.3: --out; F-5.4: --min-len;
//        F-5.5: идиома B; F-5.6: шапка покрытия.
//   v1 — начальная версия.

const fs = require('fs');
const { Decoder, DecoderOptions, Code } = require('iced-x86');

// ---- CLI ----
const argv = process.argv.slice(2);
let inFile = null, outFile = null, minLen = 4;
for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if      (a === '--out')     { outFile = argv[++i]; if (outFile === undefined) { console.error('[err] --out requires a value'); process.exit(2); } }
    else if (a === '--min-len') {
        minLen = parseInt(argv[++i], 10);
        if (!Number.isFinite(minLen) || minLen < 1) {
            console.error('[err] --min-len must be an integer >= 1');
            process.exit(2);
        }
    }
    else if (a.startsWith('--')) { console.error('[err] unknown option: ' + a); process.exit(2); }
    else if (inFile === null)    inFile = a;
    else                         { console.error('[err] extra argument: ' + a); process.exit(2); }
}
if (inFile === null) { console.error('[err] input <file.exe> is required (no built-in default)'); process.exit(2); }
if (outFile === null) { console.error('[err] --out <file> is required (no built-in default)'); process.exit(2); }

const data = fs.readFileSync(inFile);
if (data.readUInt16LE(0) !== 0x5A4D) throw new Error('not MZ');

const cparhdr    = data.readUInt16LE(0x08);
const headerSize = cparhdr * 16;
const image      = data.subarray(headerSize);

process.stderr.write(`file=${inFile} header=0x${headerSize.toString(16)} image=${image.length}\n`);

// Все кодовые сегменты, которые мы идентифицировали (F-5.1: +0x05D0)
const CODE_SEGS = [0x0000, 0x05D0, 0x0AB6, 0x0DB6, 0x1400, 0x13F2, 0x1462];

// ---------- Pass 1: xrefs ----------
const xrefs = new Map(); // адрес из идиомы (для TP-строк — length-байт) -> [{seg, ofs}, ...]
const segStats = [];     // F-5.6: покрытие для шапки артефакта

for (const seg of CODE_SEGS) {
    const baseImage = seg << 4;
    if (baseImage >= image.length) {
        segStats.push({ seg, skipped: true });
        continue;
    }
    const segLen = Math.min(0x10000, image.length - baseImage);
    const buf = image.subarray(baseImage, baseImage + segLen);

    const decoder = new Decoder(16, buf, DecoderOptions.None);
    decoder.ip = 0n;

    let n = 0, invalidRun = 0, invalidBytes = 0;
    const MAX_INVALID = 40;
    const MAX_INSN    = 200000;

    while (decoder.canDecode && n < MAX_INSN) {
        const instr = decoder.decode();
        if (instr.code === Code.INVALID) {
            invalidRun++;
            invalidBytes += instr.length;
            instr.free();
            if (invalidRun > MAX_INVALID) break;
            continue;
        }
        invalidRun = 0;
        const ip  = Number(instr.ip);
        const len = instr.length;
        instr.free();

        const addXref = (imm16) => {
            const targetImage = baseImage + imm16;
            const list = xrefs.get(targetImage) || [];
            list.push({ seg, ofs: ip });
            xrefs.set(targetImage, list);
        };

        // Идиома A: mov r16, imm16; push cs  (B8..BF lo hi 0E)
        if (len === 3 && ip + 3 < buf.length &&
            buf[ip] >= 0xB8 && buf[ip] <= 0xBF && buf[ip + 3] === 0x0E) {
            addXref(buf[ip + 1] | (buf[ip + 2] << 8));
        }
        // Идиома B (v2, F-5.5): push cs; mov r16, imm16  (0E B8..BF lo hi)
        else if (len === 1 && ip + 3 < buf.length &&
                 buf[ip] === 0x0E && buf[ip + 1] >= 0xB8 && buf[ip + 1] <= 0xBF) {
            addXref(buf[ip + 2] | (buf[ip + 3] << 8));
        }
        n++;
    }
    segStats.push({ seg, skipped: false, insn: n, invalidBytes });
    process.stderr.write(`seg ${seg.toString(16).padStart(4, '0')}: ${n} insn, ${invalidBytes} B invalid\n`);
}

const totalXrefs = [...xrefs.values()].reduce((a, v) => a + v.length, 0);
process.stderr.write(`total xref sites: ${totalXrefs}\n`);

// ---------- F-5.7c: карта известных TP-строк (из xref-таргетов) ----------
// Таргет t идиомы Pass 1 — кандидат на TP-строку; две интерпретации:
//   forward: t = length-байт → данные t+1, длина image[t];
//   reverse: t = данные      → length-байт t−1, длина image[t−1]
//            (пробуется ТОЛЬКО при неудаче forward — ссылка кода на данные
//            вместо length-байта; строка получит xref, но цепочка
//            str_lookup --run-refs (tp → ofs−1) для неё разорвётся).
// Окно валидации — string-safe: printable ∪ 0xB0–0xDF (псевдографика
// легитимна внутри TP-строк UI, но не в printable-ранах Pass 2).
// Длина [min-len, 255] (TP ShortString); короче min-len не регистрируются —
// консистентно с Pass 2. Каждая регистрация логируется в stderr (tp-reg).
const isStringSafe = (b) => isPrintable(b) || (b >= 0xB0 && b <= 0xDF);
const windowStringSafe = (start, len) => {
    if (start < 0 || len < 0 || start + len > image.length) return false;
    for (let k = 0; k < len; k++) {
        if (!isStringSafe(image[start + k])) return false;
    }
    return true;
};
const siteKey = (x) => `${x.seg}:${x.ofs}`;

const tpStringStarts = new Map(); // dataStart -> {lenByte, len, sites, via}
let regForward = 0, regReverse = 0;
for (const [t, sites] of xrefs) {
    let start = -1, lenByte = -1, len = 0, via = '';
    if (t + 1 < image.length) {                      // forward: t = length-байт
        const L = image[t];
        if (L >= minLen && L <= 255 && windowStringSafe(t + 1, L)) {
            start = t + 1; lenByte = t; len = L; via = 'forward';
        }
    }
    if (start < 0 && t >= 1 && t < image.length) {   // reverse: t = данные
        const L = image[t - 1];
        if (L >= minLen && L <= 255 && windowStringSafe(t, L)) {
            start = t; lenByte = t - 1; len = L; via = 'reverse';
        }
    }
    if (start < 0) continue;
    const prev = tpStringStarts.get(start);
    if (prev) {                     // тот же dataStart с другого таргета — дедуп сайтов
        const seen = new Set(prev.sites.map(siteKey));
        let added = 0;
        for (const s of sites) {
            if (!seen.has(siteKey(s))) { prev.sites.push(s); added++; }
        }
        process.stderr.write(`tp-reg merge target 0x${t.toString(16)} -> data 0x${start.toString(16)} (+${added} sites, via ${prev.via})\n`);
    } else {
        tpStringStarts.set(start, { lenByte, len, sites: [...sites], via });
        if (via === 'forward') regForward++; else regReverse++;
        process.stderr.write(`tp-reg ${via} target 0x${t.toString(16)} -> data 0x${start.toString(16)} len ${len} sites ${sites.map(x => `${x.seg.toString(16).padStart(4, '0')}:${x.ofs.toString(16).padStart(4, '0')}`).join(',')}\n`);
    }
}
process.stderr.write(`TP-string starts: ${tpStringStarts.size} (forward ${regForward}, reverse ${regReverse})\n`);

// ---------- Pass 2: printable sequences ----------
function isPrintable(b) {
    if (b >= 0x20 && b <= 0x7E) return true;   // ASCII
    if (b >= 0x80 && b <= 0xAF) return true;   // CP866 кириллица А–п
    if (b >= 0xE0 && b <= 0xEF) return true;   // CP866 кириллица р–я
    if (b >= 0xF0 && b <= 0xF5) return true;   // CP866 Ё ё Є є Ї ї (F-5.2)
    return false;   // 0xB0–0xDF — псевдографика; 0xF6–0xFF — не определены в CP866
}



const seqs = [];
let i = 0;
while (i < image.length) {
    if (isPrintable(image[i])) {
        let j = i;
        while (j < image.length && isPrintable(image[j])) j++;
        const len = j - i;
        if (len >= minLen) seqs.push({ offset: i, len, bytes: image.subarray(i, j) });
        i = j;
    } else i++;
}
process.stderr.write(`printable seqs >= ${minLen}: ${seqs.length}\n`);

// ---------- Output ----------
const decoder = new TextDecoder('cp866', { fatal: false });
const lines   = [];

lines.push(`# ${inFile}`);
lines.push(`# generator: extract_strings.js v2.4 (F-5.8)`);
lines.push(`# image at file offset 0x${headerSize.toString(16)}, size ${image.length}`);
lines.push(`# code segs: ${CODE_SEGS.map(s => '0x' + s.toString(16).padStart(4, '0')).join(', ')}`);
// F-5.6: покрытие — правило 1.9 PROCESS проверяемо по самому артефакту
lines.push(`# segs scanned: ${segStats.map(st =>
    st.skipped
        ? `0x${st.seg.toString(16).padStart(4, '0')} (skipped: base >= image)`
        : `0x${st.seg.toString(16).padStart(4, '0')} (${st.insn} insn, ${st.invalidBytes} B invalid)`
).join(', ')}`);
lines.push(`# xref idioms: mov r16,imm16;push cs | push cs;mov r16,imm16 (F-5.5)`);
lines.push(`# min-len: ${minLen}`);
lines.push(`# tp-strings registered: ${tpStringStarts.size} (forward ${regForward}, reverse ${regReverse}) — F-5.7c`);
lines.push(`#`);
lines.push(`# @IMG   [candidate seg:ofs ...]   xrefs   "text"`);
lines.push('');

// F-5.7c: вывод строки артефакта (кандидаты SEG:OFS, xrefs, текст).
function emitSeq(start, len, xrList) {
    const cands = [];
    for (const seg of CODE_SEGS) {
        const ofs = start - (seg << 4);
        if (ofs >= 0 && ofs < 0x10000) {
            cands.push(`${seg.toString(16).padStart(4, '0')}:${ofs.toString(16).padStart(4, '0')}`);
        }
    }
    const xrStr = xrList.length > 0
        ? 'X:' + xrList.map(x => `${x.seg.toString(16).padStart(4, '0')}:${x.ofs.toString(16).padStart(4, '0')}`).join(',')
        : '';
    let text;
    try { text = decoder.decode(image.subarray(start, start + len)); }
    catch (e) { text = '<decode error>'; }
    const esc = text.replace(/[\x00-\x1F\x7F]/g, c => '\\x' + c.charCodeAt(0).toString(16).padStart(2, '0'));
    lines.push(`@${start.toString(16).padStart(5, '0')}  [${cands.join(' ')}]  ${xrStr.padEnd(30)} "${esc}"`);
}

// F-5.7c: разбиение. Run с зарегистрированными TP-строками режется по их
// границам (parity-merge: xrefs на data ∪ сайты регистрации, дедуп по
// siteKey); промежутки < min-len отбрасываются (length-байты), >= min-len
// выводятся как raw. Run без регистраций — поведение v2.1 (fallback, F-5.7).
let splitSeqs = 0, fallbackSeqs = 0, gapsDropped = 0;
for (const s of seqs) {
    const splits = [];
    for (let k = s.offset; k < s.offset + s.len; k++) {
        if (tpStringStarts.has(k)) splits.push(k);   // k возрастает — уже отсортированы
    }

    if (splits.length === 0) {
        fallbackSeqs++;
        // F-5.7 (v2.1): одиночная TP-строка — xref по offset и offset-1
        // при подтверждённом length-байте; PChar — по offset.
        const isLenByte = (s.offset > 0) && (image[s.offset - 1] === s.len);
        const xrList = [
            ...(xrefs.get(s.offset) || []),
            ...(isLenByte ? (xrefs.get(s.offset - 1) || []) : []),
        ];
        emitSeq(s.offset, s.len, xrList);
        continue;
    }

    splitSeqs++;
    let pos = s.offset;
    for (const b of splits) {
        if (b < pos) continue;                      // overlap-guard: внутри уже выведенной строки
        if (b - pos >= minLen) {
            emitSeq(pos, b - pos, xrefs.get(pos) || []);   // raw-промежуток
        } else if (b > pos) {
            gapsDropped++;                          // length-байт / разделитель
        }
        const info = tpStringStarts.get(b);
        const seen = new Set();
        const xrList = [];
        for (const x of [...(xrefs.get(b) || []), ...info.sites]) {
            if (!seen.has(siteKey(x))) { seen.add(siteKey(x)); xrList.push(x); }
        }
        emitSeq(b, info.len, xrList);
        pos = b + info.len;
    }
    if (pos < s.offset + s.len) {
        emitSeq(pos, s.offset + s.len - pos, xrefs.get(pos) || []);   // raw-хвост
    }
}
process.stderr.write(`seqs: ${seqs.length} (split ${splitSeqs}, fallback ${fallbackSeqs}), gaps dropped (<${minLen} B): ${gapsDropped}\n`);

fs.writeFileSync(outFile, lines.join('\n'), 'utf8');
process.stderr.write(`wrote ${outFile}\n`);