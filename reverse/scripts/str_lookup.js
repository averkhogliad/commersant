#!/usr/bin/env node
// str_lookup.js v2 — поиск TP-строки по фразе («Коммерсантъ»).
//
// ── Контракт ─────────────────────────────────────────────────────
// Назначение: по подстроке найти в strings.txt строку, вычислить адрес
//   length-байта (кандидат), показать xrefs; опционально — сгенерировать
//   find_refs.js --mov-di команду (--run-refs).
//
// Мотивация (F-5.7): Pass 2 extract_strings.js выводит строку с data-байта
//   (offset+1 от length-байта), xrefs хранятся по length-байту. Ручной
//   поиск даёт off-by-one (случаи 17.78 и команд по Сапёрам). Утилита
//   устраняет класс ошибок на входе.
//
// CLI:
//   node scripts/str_lookup.js "<phrase>" --src <file> [--exe <file>] [--run-refs]
//                               [--all] [--type auto|tp|raw] [--out <file>]
//     <phrase>    подстрока для поиска (обязательно, регистрозависимо)
//     --src       источник, ОБЯЗАТЕЛЕН (дефолта нет)
//     --exe       EXE для верификации length-байта (канон: game/COMERSNT.EXE)
//     --run-refs  для каждого совпадения — сгенерировать find_refs-команду
//                 (v1 печатает готовую команду; выполнение — отдельным запуском)
//     --all       показать все совпадения; default — все (не «первое»);
//                 принят для совместимости, поведение не меняет
//     --type      auto (default) | tp | raw — фильтр по типу строки:
//                   tp  — TP-string (предыдущий байт = длина);
//                   raw — display blob (нет length-prefix);
//                   auto — вывод обеих категорий с пометкой
//     --out       запись в файл (UTF-8, LF, без BOM)
//
// Верификация типа: tp <=> image[IMG-1] === text.length. Байт читается из
//   EXE, указанного флагом --exe (дефолтов и авто-детекта нет; значение
//   подставляет вызывающая сторона).
//   strings.txt остаётся индексом поиска (текст, кандидаты, xrefs); EXE
//   нужен ТОЛЬКО для проверки одного байта, iced-x86 не требуется. Без
//   --exe — тип всех совпадений «?», --type tp/raw деградирует до
//   auto (warning в stderr), --run-refs предполагает TP (ofs-1).
//
// --run-refs: сегменты команды = сегменты xref-сайтов (идиома mov di
//   найдена там — F-5.7), при отсутствии xrefs — все кандидаты из [cands].
//   Значение --mov-di: tp → ofs-1 (length-байт); raw → ofs (data-адрес).
//
// Ограничения:
//   - Индекс — strings.txt, а не EXE: если артефакт устарел (после правки
//     extract_strings.js) — результат неточен. Синхронизировать после
//     перегенерации.
//   - Concatenated sequences: если в одном printable-фрагменте склеены
//     несколько TP-строк (например, @071a7 «Министерство Обороны<На Вашу
//     землю...» — фактически две строки с length-байтами 14a6 и 14ba),
//     вычисленный кандидат image-1 не совпадёт с началом второй строки.
//     Требует ручной проверки через --type tp и анализ окрестных адресов.
//   - Не заменяет find_refs.js: это front-end для удобного получения
//     адреса; окончательный xref-поиск — find_refs --mov-di <length_byte>
//     --seg <сегмент>.
//   - Для raw blob (display text без TP-префикса, напр. «Никого нет дома»)
//     --type raw покажет адрес data напрямую; тогда --mov-di <data_addr>
//     (без -1).
//
// Выход (формат по факту реализации):
//   Match: "<text>"
//     image:     0xIMG
//     candidates: seg:ofs seg:ofs ...
//     xrefs:     X:seg:ofs,seg:ofs  (или "(none)")
//     type:      tp|raw|? (пояснение проверки)
//     length byte candidate: image 0xIMG-1
//       (data offset - 1; valid TP-string if image[IMG-1] === text.length)
//     → node scripts/find_refs.js --mov-di 0xOFS --seg SEG --summary  (--run-refs)
//
// Коды завершения: 0 — совпадения выведены; 1 — совпадений нет (в т.ч.
//   после фильтра --type); 2 — ошибка (нет фразы, недоступен --src,
//   неверный --type).
//
// Примеры:
//   node scripts/str_lookup.js "Почтальон" --src disasm/strings.txt --exe game/COMERSNT.EXE
//   node scripts/str_lookup.js "Пожарная" --src disasm/strings.txt --exe game/COMERSNT.EXE --run-refs
//   node scripts/str_lookup.js "Никого нет дома" --src disasm/strings.txt --exe game/COMERSNT.EXE
//   node scripts/str_lookup.js "Саперы" --src disasm/strings.txt --exe game/COMERSNT.EXE --type tp --out lookup.txt
//
// Журнал:
//   v2 — дефолты сняты: --src обязателен (был default strings.txt); EXE-
//        верификация только по явному --exe (auto-detect CWD/каталога --src
//        удалён); поведение поиска не менялось.
//   v1 — начальная версия (Фаза 2, устранение F-5.7-класса ошибок).

const fs = require('fs');

// ---- CLI ----
const argv = process.argv.slice(2);
let phrase = null, src = null, exePath = null, runRefs = false, type = 'auto', out = null;

function usage() {
    console.error('Usage: node scripts/str_lookup.js "<phrase>" --src <file> [--exe <file>] [--run-refs] [--all] ' +
                  '[--type auto|tp|raw] [--out <file>]');
    process.exit(2);
}

for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if      (a === '--src')      { src = argv[++i]; if (src === undefined) usage(); }
    else if (a === '--exe')      { exePath = argv[++i]; if (exePath === undefined) usage(); }
    else if (a === '--run-refs') runRefs = true;
    else if (a === '--all')      { /* default и так все совпадения */ }
    else if (a === '--type')     type = (argv[++i] || '').toLowerCase();
    else if (a === '--out')      { out = argv[++i]; if (out === undefined) usage(); }
    else if (a.startsWith('--')) { console.error('[err] unknown option: ' + a); usage(); }
    else if (phrase === null)    phrase = a;
    else                         { console.error('[err] extra argument: ' + a); usage(); }
}
if (!phrase) usage();
if (!src) { console.error('[err] --src is required (no built-in default)'); process.exit(2); }
if (!['auto', 'tp', 'raw'].includes(type)) {
    console.error('[err] --type must be auto|tp|raw');
    usage();
}

// ---- strings.txt — индекс поиска ----
let srcText;
try { srcText = fs.readFileSync(src, 'utf8'); }
catch (e) { console.error(`[err] cannot read --src: ${src}`); process.exit(2); }

// ---- EXE — верификация length-байта (один байт; индекс — strings.txt) ----
let image = null;
if (exePath) {
    try {
        const buf = fs.readFileSync(exePath);
        if (buf.readUInt16LE(0) !== 0x5A4D) throw new Error('not MZ');
        image = buf.subarray(buf.readUInt16LE(0x08) * 16);
        console.error(`[exe] ${exePath} (image ${image.length} B)`);
    } catch (e) {
        console.error(`[warn] cannot read --exe ${exePath}: ${e.message} — length byte not verified, all types "?"`);
    }
} else {
    console.error('[warn] no --exe — length byte not verified, all types "?"');
}

// ---- Парсинг strings.txt ----
// Формат строки (extract_strings.js v2.1):
//   @IMG  [candidate seg:ofs ...]  X:seg:ofs,...  "text"
const RE = /^@([0-9A-Fa-f]+)\s+\[([^\]]*)\]\s+(X:[^\s"]*)?\s*"(.*)"\s*$/;

const found = [];
let atLines = 0, parsed = 0;
for (const line of srcText.split(/\r?\n/)) {
    if (line.startsWith('@')) atLines++;
    const m = line.match(RE);
    if (!m) continue;
    parsed++;
    if (!m[4].includes(phrase)) continue;
    found.push({ imgHex: m[1], img: parseInt(m[1], 16), cands: m[2] || '', xr: m[3] || '', text: m[4] });
}
if (atLines > parsed) {
    console.error(`[warn] ${atLines - parsed} of ${atLines} @-line(s) not parsed — ` +
                  'strings.txt format changed? Sync with extract_strings.js');
}

// ---- Тип строки: tp <=> image[IMG-1] === text.length ----
// Длина в БАЙТАХ: эскейп \xNN в артефакте = 1 байт (не 4 символа).
// Для printable-последовательностей эскейпов не бывает (extract_strings
// эмитит только печатные CP866) — страховка на случай смены формата.
function classify(f) {
    const byteLen = f.text.replace(/\\x[0-9a-f]{2}/g, '?').length;
    if (!image) return { t: '?', why: 'EXE not found — length byte not verified; TP assumed for --run-refs' };
    const lb = f.img - 1;
    if (lb < 0 || lb >= image.length) return { t: '?', why: `image 0x${lb.toString(16)} outside EXE image` };
    const b  = image[lb];
    const bh = '0x' + b.toString(16).padStart(2, '0');
    if (b === byteLen) return { t: 'tp', why: `image[0x${lb.toString(16)}] = ${bh} === text.length ${byteLen}` };
    return { t: 'raw', why: `image[0x${lb.toString(16)}] = ${bh} !== text.length ${byteLen} — no length prefix` };
}
for (const f of found) f.cls = classify(f);

// ---- Фильтр --type ----
let shown = found;
if (type !== 'auto') {
    if (!image) {
        console.error(`[warn] --type ${type}: EXE not read (--exe not provided) — filter disabled, showing all as "?"`);
    } else {
        shown = found.filter(f => f.cls.t === type);
    }
}

// ---- Сегменты для --run-refs ----
function segsFor(f) {
    const segs = [];
    const add = (s) => { if (Number.isFinite(s) && !segs.includes(s)) segs.push(s); };
    if (f.xr) {
        // сегменты xref-сайтов — идиома mov di найдена там (F-5.7)
        for (const site of f.xr.slice(2).split(',')) add(parseInt(site.split(':')[0], 16));
    } else {
        // нет xrefs — все кандидаты из [cands]
        for (const c of f.cands.split(/\s+/).filter(Boolean)) add(parseInt(c.split(':')[0], 16));
    }
    return segs;
}

// ---- Вывод ----
const blocks = [];
for (const f of shown) {
    const lb = f.img - 1;
    const b = [];
    b.push(`Match: "${f.text}"`);
    b.push(`  image:     0x${f.imgHex}`);
    b.push(`  candidates: ${f.cands || '(none)'}`);
    b.push(`  xrefs:     ${f.xr || '(none)'}`);
    b.push(`  type:      ${f.cls.t} (${f.cls.why})`);
    b.push(`  length byte candidate: image 0x${lb.toString(16)}`);
    b.push('    (data offset - 1; valid TP-string if image[IMG-1] === text.length)');
    if (runRefs) {
        for (const seg of segsFor(f)) {
            const ofs = f.img - (seg << 4);
            const val = f.cls.t === 'raw' ? ofs : ofs - 1;   // «?» → TP-предположение
            if (val < 0) continue;                            // length-байт вне сегмента
            b.push(`  → node scripts/find_refs.js --mov-di 0x${val.toString(16)} --seg ${seg.toString(16).padStart(4, '0')} --summary`);
        }
    }
    blocks.push(b.join('\n'));
}

if (!shown.length) {
    const why = found.length ? ` (${found.length} found, 0 pass --type ${type})` : '';
    console.error(`[info] no matches for "${phrase}" in ${src}${why}`);
    process.exit(1);
}

const result = blocks.join('\n\n') + '\n';
if (out) {
    fs.writeFileSync(out, result, 'utf8');   // UTF-8, LF, без BOM
    console.error(`[info] wrote ${out}`);
} else {
    process.stdout.write(result);
}
console.error(`[info] ${shown.length} match(es) for "${phrase}" in ${src}`);