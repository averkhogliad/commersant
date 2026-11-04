#!/usr/bin/env node
// find_refs.js v6.3 — поиск ссылок в текстовых дампах дизассемблера.
//
// ── Контракт ─────────────────────────────────────────────────────
// Назначение: поиск ссылок и байтовых паттернов по текстовым дампам
// (disasm_entry.js, dump_image_hex.js); вывод с SEG:OFS и [image 0x...].
//
// CLI:
//   node scripts/find_refs.js (--mov-di XXXX | --imm XXXX | --call SEG:OFS | --near SEG:OFS | --byte HEX)
//     [--src <path>]...   файл / папка (рекурсивно; из папки — только seg_*.txt) / glob;
//                         обязателен: минимум один --src (F-2.6, без layout-дефолтов)
//     [--seg S]           только файл seg_S.txt
//     [--back N] [--fwd N]   контекст в блочном выводе (default 12 / 3)
//     [--fn] [--fn-back N]   аннотация начала функции (default back 3000)
//     [--quiet] [--summary] [--verbose] [--no-dupes]
//     [--out <file>]      результаты в файл, UTF-8 LF (F-2.4); диагностика — stderr
//
// Режимы:
//   --mov-di XXXX   идиома `mov di, imm16` — ТОЛЬКО опкод 0xBF (bf lo hi).
//                   Это НЕ общий imm16-поиск (F-2.1). --imm — устаревший
//                   синоним (предупреждение в stderr, поведение прежнее).
//   --call SEG:OFS  far call (call far ptr SEG:OFS)
//   --near SEG:OFS  переходы на адрес: EB/70..7F/E3 rel8, E8/E9 rel16,
//                   0F 80..8F rel16 (386+)
//   --byte HEX      байтовый паттерн по склеенной hex-ленте строк
//
// Формат источников (RE_LINE): `SEG:OFS [0xIMAGE]  <hex>  <instr>`.
//   F-2.5: доля строк, не совпавших с RE_LINE, > 10% → warning в stderr
//   (смена формата disasm_entry.js / dump_image_hex.js видна сразу,
//   а не как молчаливая потеря всех строк).
//
// Особенности (сознательные, не баги):
//   - F-2.2: --byte/--mov-di ищут по КОНКАТЕНАЦИИ hex-байтов всех строк —
//     матч может попадать на стык инструкций (и через db-строки
//     dump_image_hex.js — это и нужно для склейки). Печатается точный
//     адрес первого байта матча.
//   - F-3.2: --call/--near корректны ТОЛЬКО на дампах disasm_entry.js;
//     на image_hex.txt (все строки `db`) они некорректны.
//   - F-2.3: --fn ищет `push bp`, за которым СЛЕДУЮЩЕЙ пропарсенной
//     строкой идёт `mov bp, sp`. Любая инструкция между ними (или db) —
//     функция не будет найдена. Ограничение задокументировано, не ослаблено
//     (ослабление рискует ложными началами функций).
//
// Выходной формат — контракт для calibrate_corpus.js (F-4.1):
//   summary-строка: `<file>:<line>  SEG:OFS  [image 0xH]  ...`
//   финальная строка: `--- total hits: N ---`
//   Менять только синхронно с calibrate_corpus.js.
//
// Примеры:
//   node scripts/find_refs.js --mov-di 0x14F8 --src disasm --summary --fn
//   node scripts/find_refs.js --byte f7367246 --src disasm/image_hex.txt --summary --quiet
//   node scripts/find_refs.js --near 0DB6:5656 --src disasm --summary --out out/hits.txt
//
// Журнал:
//   v6.3 — F-2.6: layout-дефолт --src снят (обязателен, hint с каноном);
//          поведение поиска не менялось.
//   v6.2 — F-2.1: --mov-di (каноничное имя), --imm синоним с warning;
//          F-2.4: --out; F-2.5: счётчик parsed/total + warning < 0.9;
//          F-2.2/F-2.3: поведение зафиксировано в контракте.
//   v6.1 — --no-dupes (дедуп по [image 0x...]).
//   v6   — --near: короткие переходы EB/70..7F/E3 rel8 + 0F 8x rel16.
//   v5   — точный адрес матча в --byte по конкатенированной ленте.
//   v4/v3 — авто-детект кодировки; --hex синоним; --verbose.

const fs   = require('fs');
const path = require('path');

const argv = process.argv.slice(2);
const has  = (n) => argv.includes('--' + n);
const arg  = (n, d = null) => {
    const out = [];
    for (let i = 0; i < argv.length; i++) {
        if (argv[i] === '--' + n && i + 1 < argv.length) out.push(argv[i + 1]);
    }
    if (!out.length) return d;
    return out.flatMap(v => String(v).split(',')).filter(Boolean);
};
const argOne = (n, d = null) => { const a = arg(n, null); return a ? a[0] : d; };

const SRC_ARG   = arg('src', null);
const SRC       = SRC_ARG;
const SEG_F     = argOne('seg',  null);
const BACK      = parseInt(argOne('back', '12'), 10);
const FWD       = parseInt(argOne('fwd',  '3'),  10);
const SHOW_FN   = has('fn');
const QUIET     = has('quiet');
const SUMMARY   = has('summary');
const VERBOSE   = has('verbose');
const NO_DUPES  = has('no-dupes');
const FN_BACK = parseInt(argOne('fn-back', '3000'), 10);
const OUT     = argOne('out', null);   // F-2.4: результаты в файл (UTF-8, LF)

// F-2.1: --mov-di — каноничное имя (семантика: только `mov di, imm16`, опкод 0xBF);
// --imm — устаревший синоним, предупреждение в stderr.
const movDiHex = argOne('mov-di', null);
const immHex   = argOne('imm',    null);
if (immHex !== null) {
    console.error('[warn] --imm is a deprecated synonym of --mov-di (F-2.1); ' +
                  'it matches only `mov di, imm16` (opcode 0xBF), not any imm16');
}
const immVal  = movDiHex ?? immHex;
const callRef = argOne('call', null);
const nearRef = argOne('near', null);
const byteHex = argOne('byte', null) ?? argOne('hex', null);

const modes = [immVal, callRef, nearRef, byteHex].filter(Boolean);
if (modes.length !== 1) {
    console.error('Usage: node scripts/find_refs.js (--mov-di XXXX | --imm XXXX | --call SEG:OFS | --near SEG:OFS | --byte HEX) ' +
                  '[--src <path>]... [--seg S] [--back N] [--fwd N] [--fn] [--fn-back N] ' +
                  '[--quiet] [--summary] [--verbose] [--no-dupes] [--out <file>]');
    process.exit(2);
}

// F-2.6: без layout-дефолтов — источник обязателен (покрытие задаёт пользователь,
// правило 1.9 PROCESS); подсказка с канонической командой вместо молчаливого скана.
if (!SRC || !SRC.length) {
    console.error('[err] --src is required (no built-in layout default; F-2.6)');
    console.error('       canon: node scripts/find_refs.js --byte HEX --src disasm --summary');
    process.exit(2);
}

function walk(dir, cb) {
    let entries;
    try { entries = fs.readdirSync(dir, { withFileTypes: true }); }
    catch { return; }
    for (const e of entries) {
        const full = path.join(dir, e.name);
        if (e.isDirectory()) walk(full, cb);
        else if (e.isFile())  cb(full);
    }
}
function globToRegex(pat) {
    const esc = pat.replace(/[.+^${}()|[\]\\]/g, '\\$&')
                   .replace(/\*/g, '.*')
                   .replace(/\?/g, '.');
    return new RegExp('^' + esc + '$');
}
function resolveSources(list) {
    const out = new Set();
    for (const p of list) {
        if (!fs.existsSync(p)) {
            if (/[*?]/.test(p)) {
                const slash   = Math.max(p.lastIndexOf('/'), p.lastIndexOf('\\'));
                const dir     = slash >= 0 ? p.slice(0, slash) : '.';
                const filePat = slash >= 0 ? p.slice(slash + 1) : p;
                if (!fs.existsSync(dir)) { console.error(`[warn] base dir not found: ${dir}`); continue; }
                const re = globToRegex(filePat);
                walk(dir, f => { if (re.test(path.basename(f))) out.add(f); });
            } else { console.error(`[warn] not found: ${p}`); }
            continue;
        }
        const st = fs.statSync(p);
        if (st.isDirectory()) walk(p, f => {
            if (/^seg_[0-9A-Fa-f]+\.txt$/.test(path.basename(f))) out.add(f);
        });
        else out.add(p);
    }
    let arr = [...out];
    if (SEG_F) {
        const want = `seg_${SEG_F.toLowerCase()}.txt`;
        arr = arr.filter(f => path.basename(f).toLowerCase() === want);
    }
    return arr.sort();
}

// ---- Кодировка ----
function readTextAuto(file) {
    const raw = fs.readFileSync(file);
    if (raw.length >= 2 && raw[0] === 0xFF && raw[1] === 0xFE) {
        return { text: raw.slice(2).toString('utf16le'), enc: 'utf16le', bom: true };
    }
    if (raw.length >= 2 && raw[0] === 0xFE && raw[1] === 0xFF) {
        const swapped = Buffer.alloc(raw.length - 2);
        for (let i = 2; i + 1 < raw.length; i += 2) {
            swapped[i - 2] = raw[i + 1];
            swapped[i - 1] = raw[i];
        }
        return { text: swapped.toString('utf16le'), enc: 'utf16be', bom: true };
    }
    if (raw.length >= 3 && raw[0] === 0xEF && raw[1] === 0xBB && raw[2] === 0xBF) {
        return { text: raw.slice(3).toString('utf8'), enc: 'utf8', bom: true };
    }
    let zeros = 0;
    const probe = Math.min(raw.length, 256);
    for (let i = 1; i < probe; i += 2) if (raw[i] === 0) zeros++;
    if (probe > 32 && zeros > probe / 4) {
        return { text: raw.toString('utf16le'), enc: 'utf16le(noBOM)', bom: false };
    }
    return { text: raw.toString('utf8'), enc: 'utf8', bom: false };
}

const files = resolveSources(SRC);
if (!files.length) { console.error('No source files matched --src'); process.exit(1); }
if (!QUIET) {
    console.error(`[src] ${files.length} file(s):`);
    for (const f of files) {
        if (VERBOSE) {
            const st = fs.statSync(f);
            console.error(`       ${f}  (${st.size} B)`);
        } else {
            console.error('       ' + f);
        }
    }
    console.error('');
}

const RE_LINE = /^\s*([0-9A-Fa-f]{4}):([0-9A-Fa-f]{4})\s+\[0x([0-9A-Fa-f]+)\]\s+([0-9a-f ]+?)\s{2,}(.+?)\s*$/;

function parseFile(text) {
    const lines = text.split(/\r?\n/);
    const items = [];
    for (const raw of lines) {
        const m = raw.match(RE_LINE);
        if (!m) { items.push({ raw, parsed: false }); continue; }
        items.push({
            raw, parsed: true,
            seg:   m[1].toUpperCase(), ofs: m[2].toUpperCase(),
            image: parseInt(m[3], 16),
            bytes: m[4].replace(/\s+/g, '').toLowerCase(),
            instr: m[5],
        });
    }
    return items;
}

function functionStart(items, idx) {
    for (let j = idx; j >= 0 && j > idx - FN_BACK; j--) {
        const it = items[j];
        if (!it.parsed) continue;
        if (/^push bp$/.test(it.instr)) {
            for (let k = j + 1; k < items.length; k++) {
                const nx = items[k];
                if (!nx.parsed) continue;
                if (/^mov bp, ?sp$/.test(nx.instr)) return it;
                break;
            }
        }
    }
    return null;
}
function fmtBlock(items, idx) {
    const a = Math.max(0, idx - BACK);
    const b = Math.min(items.length - 1, idx + FWD);
    const out = [];
    for (let j = a; j <= b; j++) out.push((j === idx ? '>>' : '  ') + ' ' + items[j].raw);
    return out.join('\n');
}

// ---- Прицельная подготовка паттернов ----
let byteQ = null;
if (byteHex) byteQ = byteHex.replace(/\s+/g, '').toLowerCase();
else if (immVal) {
    const v = parseInt(immVal, 16);
    if (!Number.isFinite(v)) { console.error('[err] --mov-di expects hex'); process.exit(2); }
    // F-2.1: только опкод 0xBF (`mov di, imm16`) — НЕ общий imm16-поиск
    byteQ = 'bf' + (v & 0xFF).toString(16).padStart(2, '0') + ((v >> 8) & 0xFF).toString(16).padStart(2, '0');
}
const callQ = callRef ? callRef.replace(/\s+/g, '').toUpperCase().replace(/^0X/, '') : null;
let nearSeg = null, nearOfs = null;
if (nearRef) {
    const m = nearRef.match(/^([0-9A-Fa-f]{4}):([0-9A-Fa-f]{4})$/);
    if (!m) { console.error('--near expects SEG:OFS'); process.exit(2); }
    nearSeg = m[1].toUpperCase(); nearOfs = parseInt(m[2], 16);
}

// ---- Ядро: соответствует ли инструкция цели --near? ----
// Возвращает строку-описание перехода или null.
function nearMatchKind(it) {
    if (it.seg !== nearSeg) return null;
    const b   = it.bytes;
    const ofs = parseInt(it.ofs, 16);

    // 2-байтные: EB rel8 / 70..7F rel8 (Jcc) / E3 rel8 (JCXZ)
    if (b.length === 4) {
        const op = parseInt(b.slice(0, 2), 16);
        let kind = null;
        if (op === 0xEB)                      kind = 'jmp short';
        else if (op >= 0x70 && op <= 0x7F)    kind = 'jcc short';
        else if (op === 0xE3)                 kind = 'jcxz';
        if (kind) {
            const rel8 = parseInt(b.slice(2, 4), 16);
            const srel = rel8 >= 0x80 ? rel8 - 0x100 : rel8;
            const nextOfs = (ofs + 2) & 0xFFFF;
            const target  = (nextOfs + srel) & 0xFFFF;
            if (target === nearOfs) return `near ${kind}`;
        }
    }

    // 3-байтные: E8 rel16 (call) / E9 rel16 (jmp)
    if ((b.startsWith('e8') || b.startsWith('e9')) && b.length >= 6) {
        const lo = parseInt(b.slice(2, 4), 16);
        const hi = parseInt(b.slice(4, 6), 16);
        let rel = (hi << 8) | lo;
        if (rel >= 0x8000) rel -= 0x10000;
        const instrLen = b.length / 2;
        const nextOfs  = (ofs + instrLen) & 0xFFFF;
        const target   = (nextOfs + rel) & 0xFFFF;
        if (target === nearOfs) {
            const kind = b.startsWith('e8') ? 'call' : 'jmp';
            return `near ${kind}`;
        }
    }

    // 4-байтные: 0F 80..8F rel16 (Jcc near, 386+)
    if (b.startsWith('0f') && b.length >= 8) {
        const op2 = parseInt(b.slice(2, 4), 16);
        if (op2 >= 0x80 && op2 <= 0x8F) {
            const lo = parseInt(b.slice(4, 6), 16);
            const hi = parseInt(b.slice(6, 8), 16);
            let rel = (hi << 8) | lo;
            if (rel >= 0x8000) rel -= 0x10000;
            const instrLen = b.length / 2;
            const nextOfs  = (ofs + instrLen) & 0xFFFF;
            const target   = (nextOfs + rel) & 0xFFFF;
            if (target === nearOfs) return `near jcc rel16`;
        }
    }
    return null;
}

// ---- Основной проход ----
let total = 0;
const seenImage = NO_DUPES ? new Set() : null;

// F-2.4: --out — результаты копятся в outLines и пишутся в файл (UTF-8, LF);
// диагностика ([src], [enc], warnings) остаётся в stderr.
const outLines = [];
const emit = (s) => outLines.push(s);

for (const file of files) {
    const { text, enc, bom } = readTextAuto(file);
    if (VERBOSE) {
        console.error(`[enc] ${path.basename(file)}: ${enc}${bom ? ' (BOM stripped)' : ''}`);
    }
    const items = parseFile(text);

    // F-2.5: контроль формата источников — доля строк, совпавших с RE_LINE.
    // Шапка/подвал disasm_entry.js (file/header/start/mode/count/flag/emitted,
    // разделители '----') не считаются кандидатами — иначе малые дампы дают
    // ложный warning из-за 6 служебных строк.
    const HEADER_RE = /^\s*(file\s|header\s|start\s|mode\s|count\s|flag\s|emitted\s|-{5,}\s*$)/;
    let nParsed = 0, nCand = 0;
    for (const it of items) {
        if (it.parsed) { nParsed++; nCand++; }
        else if (it.raw.trim() !== '' && !HEADER_RE.test(it.raw)) nCand++;
    }
    if (VERBOSE) {
        console.error(`[parse] ${path.basename(file)}: ${nParsed}/${nCand} candidate lines match RE_LINE`);
    }
    if (nCand > 0 && nParsed / nCand < 0.9) {
        console.error(`[warn] ${path.basename(file)}: only ${nParsed} of ${nCand} lines match RE_LINE — ` +
                      'source format changed? (F-2.5)');
    }

    // === --byte / --imm: поиск по склеенной hex-ленте ===
    if (byteQ) {
        let concat = '';
        const pos2idx = [];
        for (let i = 0; i < items.length; i++) {
            const it = items[i];
            if (!it.parsed) continue;
            pos2idx.push({ pos: concat.length, idx: i, bytes: it.bytes });
            concat += it.bytes;
        }
        let from = 0;
        while (true) {
            const p = concat.indexOf(byteQ, from);
            if (p < 0) break;
            let hit = null, hitM = null;
            for (const mm of pos2idx) {
                if (mm.pos <= p && p < mm.pos + mm.bytes.length) { hit = mm.idx; hitM = mm; break; }
            }
            if (hit !== null) {
                const it = items[hit];
                const offHex     = p - hitM.pos;
                const offBytes   = offHex >> 1;
                const matchImage = it.image + offBytes;
                const matchOfs   = (parseInt(it.ofs, 16) + offBytes) & 0xFFFF;
                const matchOfsS  = matchOfs.toString(16).toUpperCase().padStart(4, '0');
                const matchImgS  = matchImage.toString(16);

                if (seenImage) {
                    const k = matchImage;
                    if (seenImage.has(k)) { from = p + 1; continue; }
                    seenImage.add(k);
                }

                total++;
                if (SUMMARY) {
                    const fn = SHOW_FN ? functionStart(items, hit) : null;
                    const fnStr = fn ? ` fn=${fn.seg}:${fn.ofs}` : '';
                    emit(`${file}:${hit+1}  ${it.seg}:${matchOfsS}  [image 0x${matchImgS}]  byte ${byteQ}@${p}${fnStr}`);
                } else {
                    emit(`\n===== ${path.basename(file)} : line ${hit+1}  (byte ${byteQ}@${p}, image 0x${matchImgS}) =====`);
                    if (SHOW_FN) {
                        const fn = functionStart(items, hit);
                        emit(fn ? `[fn] starts at ${fn.seg}:${fn.ofs}  (image 0x${fn.image.toString(16)})`
                                : `[fn] start not found within ${BACK} lines`);
                    }
                    emit(fmtBlock(items, hit));
                }
            }
            from = p + 1;
        }
        continue;
    }

    // === --call / --near: построчно ===
    for (let i = 0; i < items.length; i++) {
        const it = items[i];
        if (!it.parsed) continue;
        let why = null;
        if (callQ && /call far ptr/i.test(it.instr)) {
            const m = it.instr.match(/([0-9A-Fa-f]{4})h:([0-9A-Fa-f]{4})h/);
            if (m && `${m[1].toUpperCase()}:${m[2].toUpperCase()}` === callQ) why = 'call far ' + callQ;
        } else if (nearRef) {
            why = nearMatchKind(it);
            if (why) why += ` -> ${nearSeg}:${nearOfs.toString(16).toUpperCase().padStart(4,'0')}`;
        }
        if (!why) continue;

        if (seenImage) {
            const k = it.image;
            if (seenImage.has(k)) continue;
            seenImage.add(k);
        }

        total++;
        if (SUMMARY) {
            const fn = SHOW_FN ? functionStart(items, i) : null;
            const fnStr = fn ? ` fn=${fn.seg}:${fn.ofs}` : '';
            emit(`${file}:${i+1}  ${it.seg}:${it.ofs}  [image 0x${it.image.toString(16)}]  ${why}  ${it.instr}${fnStr}`);
            continue;
        }
        emit(`\n===== ${path.basename(file)} : line ${i+1}  (${why}) =====`);
        if (SHOW_FN) {
            const fn = functionStart(items, i);
            emit(fn ? `[fn] starts at ${fn.seg}:${fn.ofs}  (image 0x${fn.image.toString(16)})`
                    : `[fn] start not found within ${BACK} lines`);
        }
        emit(fmtBlock(items, i));
    }
}

emit(`\n--- total hits: ${total} ---`);

// F-2.4: --out — запись результатов; без него — stdout (как раньше).
if (OUT) {
    const resolved = path.resolve(OUT);
    const dir = path.dirname(resolved);
    if (!fs.existsSync(dir)) fs.mkdirSync(dir, { recursive: true });
    fs.writeFileSync(resolved, outLines.join('\n') + '\n', 'utf8');
    console.error(`[out] wrote ${outLines.length} line(s) to ${OUT}`);
} else {
    process.stdout.write(outLines.join('\n') + '\n');
}
