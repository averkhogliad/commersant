# SCRIPT_CONTRACTS.md — контракты инструментов реверса «Коммерсантъ»

**Статус:** документ-спутник STATE (§2). Полные контракты живут здесь и в шапках
самих скриптов; при выпуске следующей версии STATE синхронизировать §2.1
с этим файлом (версии, CLI, семантические фиксации), затем перенести K2-заметки из шапок.
Процессные правила и перегенерация — `PROCESS.md`.

**Версии на момент фиксации** (сессия правок по списку F-1..F-7 — все применены;
Фаза 2 — str_lookup.js; затем вынос дефолтов: extract_strings v2.4, str_lookup v2,
calibrate_corpus v2.3 — см. журналы разделов):

| Скрипт | Версия | Правки списка |
|---|---|---|
| `disasm_entry.js` | v2.3 | F-1.1–F-1.4 |
| `find_refs.js` | v6.3 | F-2.1–F-2.6 |
| `dump_image_hex.js` | v2.2 | F-3.1–F-3.3 |
| `calibrate_corpus.js` | v2.3 | F-4.1–F-4.3; v2.3 — hint game/ |
| `extract_strings.js` | v2.4 | дефолты сняты; маркер F-5.8 |
| `analyze_cmr.js` | v1.2 | F-6.1–F-6.4, F-8.1 |
| `mz_exe_helpers.js` | v2.1 | F-8.2 (порт ps_helpers v1.3: F-7.1–F-7.6); v2 — --ofs-notation; v2.1 — переименование (бывш. exe_helpers.js), поведение без изменений |
| `str_lookup.js` | v2 | дефолты сняты (--src обязателен, --exe вместо авто-детекта) |

Все контракты верифицированы прогонами (node --check, PSParser, функциональные тесты
на синтетических данных); поведение дизасма/поиска не менялось — добавлены флаги,
warnings и документация.

---

## 1. Сквозные соглашения

### 1.1 Нотации адресов (правило 1.15 PROCESS: file ≠ image ≠ CS:ofs)

| Нотация | Определение | Где используется |
|---|---|---|
| **file offset** | позиция в файле от 0 | `mz_exe_helpers.js` (dump-*), `--base` в dump_image_hex |
| **image offset** | `file − 0x2C00` (размер MZ-заголовка) | колонка `[0x…]` во всех дампах, `--until`/`--end` |
| **SEG:OFS** | `image = (seg << 4) + ofs` | адресация дизасма, `--ip`/`--cs` |

Формулы конвертации (правило 1.12 PROCESS):
- CS: `file = 0x2C00 + (seg << 4) + ofs`
- DS: `file = 0x18E90 + DS_ofs`
- строки в CS 05D0: `file = 0x8900 + cs_ofs` (правило 1.16 PROCESS — не `0x9C00 + cs_ofs`)

### 1.2 Каноническая и проектная форма SEG:OFS (F-7.1)

Один и тот же image offset имеет бесконечно много представлений SEG:OFS:

- **Каноническая** (`Get-SegOfs`): `(lin >> 4):(lin & 0xF)` — например `0x94F7 → 068F:0007`.
- **Проектная** (`Get-ProjSegOfs`): сегмент из таблицы PROJ_SEGS — `0x94F7 → 05D0:0BF7`.
  Для `lin < 0x10000` неоднозначна (сегмент 0000 перекрывает весь первый 64K):
  `0x94F7 = 05D0:0BF7 = 0000:68F7` — сверяйте нотацию с документом или берите
  `-AllCandidates`.

PROJ_SEGS (известные сегменты проекта, STATE §3):
`0000, 05D0, 0AB6, 0DB6, 13F2, 1400, 1462`.

### 1.3 Формат строк дампов (RE_LINE)

```
SEG:OFS [0xIMAGE]  <hex-байты>  <инструкция>
```
Регулярное выражение парсера (find_refs.js):
`/^\s*([0-9A-Fa-f]{4}):([0-9A-Fa-f]{4})\s+\[0x([0-9A-Fa-f]+)\]\s+([0-9a-f ]+?)\s{2,}(.+?)\s*$/`

Оба генератора (disasm_entry.js, dump_image_hex.js) эмитят этот формат; find_refs.js
его парсит. Смена формата любого звена — синхронно во всех трёх.

### 1.4 Кодировки и запись артефактов (правило 1.7 PROCESS)

- Все текстовые артефакты — UTF-8 без BOM, LF.
- Запись только через `--out` скриптов или `cmd /c`; PowerShell `>` даёт UTF-16LE — запрещено.
- Диагностика скриптов ([src], [warn], [info]) — в stderr; результаты — в stdout/`--out`.

### 1.5 Зависимости

- Node.js — единственный рантайм всех скриптов.
  Модуль **iced-x86** (`npm i iced-x86`) — требуется `disasm_entry.js` и
  `extract_strings.js`; устанавливается в reverse/ (рядом package.json)
  (`reverse/`, там же package.json — `node_modules/` подхватывается для
  `reverse/scripts/` по родительской цепочке).

### 1.6 Расположение скриптов (Фаза 1)

Скрипты — в `reverse/scripts/` (`disasm_entry.js`, `find_refs.js`, `dump_image_hex.js`,
`calibrate_corpus.js`, `extract_strings.js`, `analyze_cmr.js`, `str_lookup.js`,
`mz_exe_helpers.js`). **Рабочий каталог остаётся `reverse/`** — все относительные пути
(EXE, артефакты) резолвятся от него; вызовы — `node scripts/<имя>.js`. Скрипты
резолвят вход/выход относительно CWD (не своего расположения), `calibrate_corpus.js`
находит `find_refs.js` через `__dirname` — перенос прозрачен. Layout-дефолтов в
скриптах нет (F-2.6, F-4.3, F-7.6): `--src`/`-Dir` обязательны. Корпус дампов — плоский `disasm/`;
скретч-каталог сессии — `out/` (жизненный цикл — `out/README.md`).

---

## 2. `disasm_entry.js` v2.3 — линейный дизассемблер MZ-EXE

**Назначение:** линейное дизассемблирование распакованного MZ-EXE (16-bit x86 real
mode, Turbo Pascal 5.0). Invalid opcode не останавливает проход: эмитится `db 0xXX`,
дизасм продолжается (`--stop-invalid` — старое поведение v2.1).

**CLI:**
```
node scripts/disasm_entry.js <file.exe> [options]
  --ip <hex>        стартовый IP — смещение ВНУТРИ сегмента --cs (CS-relative).
                    Без --cs: cs=0, warning (F-1.3).
  --cs <hex>        сегмент кода (default: e_cs из MZ)
  --count <n>       число ИНСТРУКЦИЙ, не байтов (default 100);
                    буфер = count*16+16 (F-1.4)
  --all             весь сегмент (с --cs) или весь образ.
                    Вместе с --until: --all выигрывает, warning (F-1.2)
  --until <hex>     стоп на IMAGE offset (exclusive) — НЕ seg:ofs, НЕ file offset (F-1.1)
  --out <file>      запись в файл (UTF-8, LF, без BOM)
  --json            JSON-вывод
  --hex-only        только адрес + hex-байты
  --no-header       без метаданных
  --stop-invalid    стоп на первом invalid opcode (v2.1-поведение)
  -h, --help        справка
```

**Выход:** строки `SEG:OFS [0xIMAGE]  <hex>  <инструкция>`; в JSON — массив
`instructions` с полями image/file/cs/ip/bytes/len/mnemonic/opStr/text.

**Нотации — главная ловушка (F-1.1):** `--ip` сегментная (`image = (cs<<4) + ip`),
`--until` — линейная image. Пример: диапазон `05D0:2380..05D0:2810` →
`--cs 0x05D0 --ip 0x2380 --until 0x8510` (image end = (0x5D0<<4)+0x2810).
Ошибка «--until must be > start» при `--until 0x2810` — смешение нотаций.

**Ограничения:** линейный дизасм (ветвления не следуются, данные декодируются как
код); буфер `count*16+16` — count-я инструкция у края буфера может быть срезана.

**Примеры:**
```
node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x0 --all --out disasm/seg_0000.txt
node scripts/disasm_entry.js game/COMERSNT.EXE --ip 0x1B34 --cs 0x0DB6 --count 400 --out disasm/score.txt
node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x05D0 --ip 0x2380 --until 0x8510 --out disasm/e09_e11.txt
```

**Журнал:** v2.3 — F-1.1..F-1.4 (документация + warnings, поведение дизасма не
изменилось); v2.2 — db на invalid, --stop-invalid, защита от зацикливания; v2.1 —
стоп на invalid.

---

## 3. `find_refs.js` v6.3 — поиск ссылок в текстовых дампах

**Назначение:** поиск ссылок и байтовых паттернов по дампам disasm_entry.js /
dump_image_hex.js; вывод с SEG:OFS и `[image 0x…]`.

**CLI:**
```
node scripts/find_refs.js (--mov-di XXXX | --imm XXXX | --call SEG:OFS | --near SEG:OFS | --byte HEX)
  [--src <path>]...     файл / папка (рекурсивно; из папки — только seg_*.txt) / glob;
                        обязателен, минимум один --src (F-2.6)
  [--seg S]             только файл seg_S.txt
  [--back N] [--fwd N]  контекст в блочном выводе (default 12 / 3)
  [--fn] [--fn-back N]  аннотация начала функции (default back 3000)
  [--quiet] [--summary] [--verbose] [--no-dupes]
  [--out <file>]        результаты в файл, UTF-8 LF (F-2.4); диагностика — stderr
```

**Режимы:**
- `--mov-di XXXX` — идиома `mov di, imm16`: **только опкод 0xBF** (`bf lo hi`).
  Это НЕ общий imm16-поиск (F-2.1). `--imm` — устаревший синоним (warning в stderr,
  поведение прежнее; существующие команды не ломаются).
- `--call SEG:OFS` — far call (`call far ptr SEG:OFS`).
- `--near SEG:OFS` — переходы на адрес: `EB`/`70..7F`/`E3` rel8, `E8`/`E9` rel16,
  `0F 80..8F` rel16 (386+).
- `--byte HEX` — байтовый паттерн по склеенной hex-ленте строк.

**Выходной формат — контракт для calibrate_corpus.js (F-4.1):**
- summary-строка: `<file>:<line>  SEG:OFS  [image 0xH]  <причина>  …`
- финальная строка: `--- total hits: N ---`
Менять только синхронно с calibrate_corpus.js.

**Сознательные особенности (не баги):**
- **F-2.2:** `--byte`/`--mov-di` ищут по КОНКАТЕНАЦИИ hex-байтов всех строк — матч
  может попадать на стык инструкций (и через db-строки dump_image_hex.js — это и
  нужно для склейки). Печатается точный адрес первого байта матча.
- **F-3.2:** `--call`/`--near` корректны ТОЛЬКО на дампах disasm_entry.js; на
  image_hex.txt (все строки `db`) — некорректны.
- **F-2.3:** `--fn` ищет `push bp`, за которым СЛЕДУЮЩЕЙ пропарсенной строкой идёт
  `mov bp, sp`; любая инструкция между ними — функция не будет найдена.
- **F-2.5:** доля строк, не совпавших с RE_LINE (кандидаты = непустые строки без
  шапки/подвала disasm_entry), > 10% → warning в stderr. Смена формата источников
  видна сразу, а не как молчаливая потеря строк.

**Примеры:**
```
node scripts/find_refs.js --mov-di 0x14F8 --src disasm --summary --fn
node scripts/find_refs.js --byte f7367246 --src disasm/image_hex.txt --summary --quiet
node scripts/find_refs.js --near 0DB6:5656 --src disasm --summary --out out/hits.txt
```

**Журнал:** v6.3 — F-2.6: layout-дефолт --src снят (обязателен, hint с каноном);
v6.2 — F-2.1 (--mov-di, --imm deprecated), F-2.4 (--out), F-2.5
(parsed/candidates), F-2.2/F-2.3 (зафиксированы); v6.1 — --no-dupes; v6 — короткие
переходы в --near; v5 — точный адрес матча; v4/v3 — авто-детект кодировки, --hex.

---

## 4. `dump_image_hex.js` v2.2 — линейный hex-дамп образа

**Назначение:** полный (или диапазонный) hex-дамп образа MZ-EXE в формате RE_LINE;
каждая строка помечена псевдо-инструкцией `db` — это НЕ дизасм.

**CLI:**
```
node scripts/dump_image_hex.js <exe> [--out file] [--base 0xNNNN] [--chunk N] [--end 0xNNNN]
  --base   размер MZ-заголовка в FILE-нотации (default 0x2C00)
  --chunk  байт на строку, 1..256 (default 32)
  --end    стоп на IMAGE offset (exclusive) — та же нотация, что [0x…] и --until
           в disasm_entry.js (F-3.1). НЕ file offset! За пределами образа — clamp
           с warning. Без --end — до конца файла.
  --out    файл (UTF-8, LF, без BOM); без --out — stdout (в PowerShell 5.1 будет
           UTF-16LE — не использовать, правило 1.7 PROCESS)
```

**Особенность (F-3.2):** файл предназначен для `--byte`/`--mov-di`-поиска в
find_refs.js (склейка hex-ленты через db-строки — матчи через стыки это фича).
Режимы `--call`/`--near` на нём НЕКОРРЕКТНЫ.

**Примеры:**
```
node scripts/dump_image_hex.js game/COMERSNT.EXE --out disasm/image_hex.txt
node scripts/dump_image_hex.js game/COMERSNT.EXE --out file.txt --base 0x2C00 --chunk 32
node scripts/dump_image_hex.js game/COMERSNT.EXE --out head.txt --end 0x2000
```

**Журнал:** v2.2 — F-3.3: маркер `# generator:` первой строкой артефакта (версия
генератора проверяема по самому артефакту); v2.1 — F-3.1 (--end), F-3.2
(назначение зафиксировано); v2 — формат RE_LINE, --base/--chunk/--out.

---

## 5. `calibrate_corpus.js` v2.3 — контрольная калибровка корпуса

**Назначение:** проверка читаемости корпуса (дампов) перед выводом «не найдено»
(правила 1.8–1.9 PROCESS). Калибровочный паттерн `f7 36 72 46` = `div word ptr ds:[4672h]`
должен давать ровно 1 хит на image 0x11F6 (0000:11F6 в терминах cs:ip; 011E:0006 в
терминах hex-дампа).

**CLI:**
```
node scripts/calibrate_corpus.js --src <path>       # обязателен (F-4.3)
```

**Выход / коды завершения:**
- `[ok] …` — exit 0: 1 хит на image 0x11F6, корпус читаем.
- `[fail] …` — exit 1: 0 хитов (корпус не читаем: кодировка, --base, усечение),
  >1 хита (дубликаты источников), нет строки `total hits` (смена формата find_refs.js).

**Контракт связки (F-4.1):** вызывает `find_refs.js --byte <pattern> --src <src>
--summary --quiet` и парсит stdout: summary-строки `… [image 0x…] …` + финальная
`--- total hits: N ---`. Изменение формата вывода find_refs.js ломает калибровку —
менять только синхронно (контракт в шапке find_refs.js). Отсутствие total hits —
явная ошибка, не молчание.

**F-4.2:** матч image-метки терпим к лидирующим нулям (`0x11F6` / `0x011F6` / `0x0011F6`).

**Пример:**
```
node scripts/calibrate_corpus.js --src disasm/image_hex.txt
```

**Журнал:** v2.3 — hint обновлён: EXE перенесён в game/ (COMERSNT.EXE →
game/COMERSNT.EXE); поведение не менялось; v2.2 — F-4.3: layout-дефолт --src снят
(обязателен, hint с каноном); v2.1 — F-4.2, F-4.1 (контракт в шапке + подсказка в
ошибке); v2 — матч по `[image 0x11f6]` вместо «0000:11F6».

---

## 6. `extract_strings.js` v2.4 — извлечение CP866-строк с xrefs

**Назначение:** два прохода по образу MZ-EXE:
- **Pass 1 (xrefs):** линейный дизасм кодовых сегментов, поиск идиом загрузки
  указателей на строки → карта `imageOffset → [{seg, ofs}]`.
- **Pass 2 (strings):** printable-последовательности CP866 по всему образу.

**CLI:**
```
node scripts/extract_strings.js <file.exe> --out <file> [--min-len N]
  <file.exe>    позиционный вход, ОБЯЗАТЕЛЕН (дефолтов нет)
  --out <file>  выходной файл, ОБЯЗАТЕЛЕН — F-5.3
  --min-len N   минимальная длина последовательности (default 4) — F-5.4
```

**Кодовые сегменты (F-5.1):** `0000, 05D0, 0AB6, 0DB6, 1400, 13F2, 1462`.
Сегмент `05D0` добавлен в v2: там живёт Event dispatcher (STATE §13/§16); без
него аннотации `05D0:XXXX` и xrefs из кода событий терялись (возможная причина
коллизии адресов E27/E28 — вопрос 17.78).

**Xref-идиомы Pass 1 (F-5.5):**
- A: `mov r16, imm16; push cs` (`B8..BF lo hi 0E`)
- B: `push cs; mov r16, imm16` (`0E B8..BF lo hi`) — обратный порядок, тоже эмитится
  TP 5.0 (добавлено в v2)
- Сознательно НЕ ловятся: `mov r16,imm16; push ds` (требует значения DS — не
  статично), `mov [mem],imm16`. Идиомы — эвристика: xref аннотирует кандидата,
  а не доказывает ссылку.

**Printable CP866 (F-5.2):** `0x20–0x7E` (ASCII), `0x80–0xAF` (А–п), `0xE0–0xEF`
(р–я), `0xF0–0xF5` (Ё ё Є є Ї ї — добавлено в v2; раньше строки рвались на Ё/ё).
Исключено: `0xB0–0xDF` (псевдографика), `0xF6–0xFF` (не определены в CP866).

**Привязка xref к строке (F-5.7, v2.1 — было/стало):** Pass 1 кладёт xref по адресу,
на который указывает код — для TP-строки это **length-байт**; Pass 2 начинает
последовательность с **данных** (length-байт < 0x20 непечатен). До v2.1 поиск шёл
только по `s.offset` → xref-столбцы были пусты для ВСЕХ TP-строк (систематический
off-by-one; пример: `05D0:3D87 mov di, 14F8h` → xref @0x71F8, строка @0x71F9).
В v2.1 xref ищется по `offset` И по `offset − 1` при подтверждённом length-байте
(`image[offset−1] === len`). PChar-строки привязываются по offset напрямую.
Условие строгое — ложных привязок не добавляет (верифицировано отрицательным
контролем). Перегенерация strings.txt после v2.1 ОБЯЗАТЕЛЬНА.

**Concatenated TP-строки (F-5.7c, v2.2 — было/стало):** printable-run склеивает
несколько TP-строк, когда length-байт внутренней строки печатен (len ≥ 32 →
0x20–0x7E; уточнение к F-5.7: «length-байт непечатен» верен только для len < 32).
Проверка v2.1 `image[offset−1] === len` при этом ломается (длина run ≠ длина
строки) — xref внутренних строк терялся (пример: @0x71A7, 80 Б = 19+1+60,
«Министерство Обороны» + «На Вашу землю…»; сайты 05D0:3C20/3C25 есть в xrefs,
но не связывались ни с одной строкой). v2.2 после Pass 1 строит карту
`tpStringStarts` (dataStart → {lenByte, len, sites, via}): каждый xref-таргет `t`
пробуется как length-байт (**forward**: данные `t+1`, длина `image[t]`), при
неудаче — как данные (**reverse**: length-байт `t−1`, длина `image[t−1]`).
Окно валидации — string-safe (printable ∪ 0xB0–0xDF: псевдографика легитимна
внутри TP-строк, но не в printable-ранах Pass 2), длина `[min-len, 255]` (TP
ShortString; короче min-len не регистрируются — консистентно с Pass 2). Pass 2
режет run по зарегистрированным границам: каждая строка получает свои сайты
(parity-merge: `xrefs.get(data)` ∪ сайты регистрации, дедуп); промежутки
< min-len отбрасываются (length-байты), ≥ min-len выводятся как raw с
`xrefs.get(pos)`; overlap-guard пропускает регистрации, начавшиеся внутри уже
выведенной строки (первая по адресу побеждает). Run без регистраций — поведение
v2.1 (fallback). Регистрации логируются в stderr (`tp-reg forward|reverse|merge
target 0x… -> data 0x… len N sites …`); счётчики: `tp-strings registered
(forward/reverse)` в шапке артефакта, `seqs: split/fallback`, `gaps dropped` в
stderr. Известное ограничение: reverse-регистрация (ссылка кода на ДАННЫЕ, не
length-байт) даёт строке xref в артефакте, но цепочка `str_lookup --run-refs`
(tp → ofs−1) разрывается — сайт грузит data-адрес; различается по `via reverse`
в логе. Склейки БЕЗ xref (например, @0x7289 «Саперы…» — 4 строки, 126 Б) не
расщепляются — кандидат F-5.9 (chain-парсер). Перегенерация strings.txt после
v2.2 ОБЯЗАТЕЛЬНА.

**Шапка артефакта (F-5.6):** маркер `# generator:` (F-5.8), image length, segs
scanned (insn / invalid bytes), идиомы, min-len — правило 1.9 PROCESS (отрицательный
результат только при полном покрытии) проверяемо по самому артефакту.

**Формат строки артефакта:**
```
@IMG   [кандидаты seg:ofs …]   X:xrefs   "текст UTF-8"
```

**Примеры:**
```
node scripts/extract_strings.js game/COMERSNT.EXE --out disasm/strings.txt
```

**Журнал:** v2.3 — F-5.8 (маркер `# generator:` в шапке артефакта); v2.2 —
F-5.7c (concat: карта tpStringStarts из xref-таргетов,
forward/reverse-регистрация, string-safe окно, разбиение Pass 2, parity-merge,
gap-фильтр < min-len, overlap-guard, tp-reg лог в stderr; регенерация
strings.txt обязательна); v2.1 — F-5.7 (off-by-one Pass 1/Pass 2: xref по
length-байту, строка по данным; правка — поиск по offset−1 при
`image[offset−1] === len`; регенерация strings.txt обязательна); v2 —
F-5.1 (+05D0), F-5.2 (+F0–F5),
F-5.3 (--out), F-5.4 (--min-len), F-5.5 (идиома B), F-5.6 (шапка покрытия).

---

## 7. `analyze_cmr.js` v1.2 — анализ COMCASE.CMR

**Назначение:** разведочный анализ пар (X, Y) из COMCASE.CMR (музыкальный файл,
1580 Б): первые пары, гистограммы байтов, суммы, проверка гипотезы RLE.

**CLI:**
```
node scripts/analyze_cmr.js --in <file> [--json] [--out <file>]
  --in <file>   обязателен (F-8.1): сырой COMCASE.CMR или легаси base64 —
                формат по авто-детекту (целиком printable-ASCII + whitespace → base64)
  --json        один JSON-объект с теми же данными — F-6.3
  --out <f>     запись в файл (UTF-8, LF) вместо stdout — F-6.2
```

**Проверки (F-6.4):** размер ≠ 1580 → warning в stderr; в JSON — `sizeOk: false`.

**Выход (default):** size, первые 40 пар (`ofs X Y`), гистограмма 2-го байта,
топ-20 1-го байта, суммы чёт/нечёт индексов, счётчик `0x37` как 2-го байта.

**Примеры:**
```
node scripts/analyze_cmr.js --in game/COMCASE.CMR
node scripts/analyze_cmr.js --in game/COMCASE.CMR --json --out out/cmr_analysis.json
```

**Журнал:** v1.2 — F-8.1: `--in` обязателен, сырой CMR по авто-детекту, pipeline
cmr.b64.txt удалён (certutil-ловушка v1.1 неактуальна); v1.1 — F-6.1..F-6.4;
v1 — жёстко cmr.b64.txt из CWD, только stdout.

---

## 8. `mz_exe_helpers.js` v2.1 — низкоуровневые хелперы MZ-EXE

**Назначение:** дампы байтов, адресация file ↔ image ↔ SEG:OFS, CP866/TP-строки,
покрытие сегментов. Порт `ps_helpers.ps1` v1.3 (F-8.2), семантика 1:1 (F-7.1–F-7.6);
ps_helpers.ps1 → `archive/ps_helpers.ps1`.

**CLI:** субкоманды; числовые аргументы — hex с `0x` или decimal; рабочий каталог `reverse/`.
Флаг `--ofs-notation file|ds|cs|image` (default: `file`) — для `dump-range`, `dump-cp866`,
`dump-str-cp866`, `dump-str-sequence`: задаёт нотацию позиционного `<ofs>`.
`file` — file offset (backward compatible); `ds` — `file = 0x18E90 + ofs` (DS-таблицы,
STATE §8/§16); `image` — `file = 0x2C00 + ofs`; `cs` — `file = 0x2C00 + (seg<<4) + ofs`
(требует `--cs <seg>`). Без флага поведение 1:1 с v1.

| Субкоманда | Аргументы | Вывод |
|---|---|---|
| `dump-bytes` | `<file> --start <h> --end <h>` | строки `XXXXXX  hh hh …` (16 Б/строка; End эксклюзивный; границы клампятся молча — F-7.5) |
| `dump-head` / `dump-tail` | `<file> [N=64]` | ровно N Б (F-7.2: N<1 → 1; N > размера → весь файл; последняя строка может быть короче 16; у tail старт не выровнен по 16) |
| `dump-range` | `<file> <ofs> <len>` | **len — ДЛИНА, не конечный offset** (F-7.3) |
| `get-segofs` | `<fofs>` | каноническая `SEG:OFS` `(lin>>4):(lin&0xF)` — НЕ проектная (F-7.1); `fofs < 0x2C00` → `<header>` |
| `get-projsegofs` | `<fofs> [--all-candidates]` | проектная `SEG:OFS` (PROJ_SEGS: 0000, 05D0, 0AB6, 0DB6, 13F2, 1400, 1462); при `lin < 0x10000` неоднозначно — все кандидаты с флагом; вне досягаемости — каноническая форма |
| `get-fileoffset` | `<seg> <ofs>` | `0xFILE` |
| `get-imageoffset` | `<fofs>` | `0xIMAGE` (`<header>` при `fofs < 0x2C00`) |
| `dump-cp866` | `<file> <ofs> <len>` | CP866-строка; `len ≤ 0` → `''` (F-7.4); отрицательный len принимается |
| `dump-str-cp866` | `<file> <ofs>` | TP-строка `[len][data]` (ofs — length-байт); len=0 → `''` |
| `dump-str-sequence` | `<file> <ofs> [--max-count N=16]` | строки `0xOFS  LEN  "text"`; стоп на len=0 |
| `get-seg-coverage` | `--dir <p>` (обязателен, F-7.6) | таблица first/last/lines/bytes по seg_*.txt — проверка покрытия перед «не найдено» (1.9) |
| `show-image-base` | — | `0x2C00` |

**Семантика F-7.2 (dump-head/dump-tail):** ровно N байт (N<1 → 1; N > размера →
весь файл; последняя строка может быть короче 16). Исторический баг PS-версии
(banker's rounding: N=20 → 16 Б) исправлен в ps_helpers v1.2 и унаследован здесь
(см. archive/ps_helpers.ps1, журнал v1.2).

**Примеры:**
```
node scripts/mz_exe_helpers.js dump-str-cp866 game/COMERSNT.EXE 0x9525   # → "Мафия"
node scripts/mz_exe_helpers.js dump-str-sequence game/COMERSNT.EXE 0x1B87 --ofs-notation ds   # DS:1B87 → file 0x1AA17
node scripts/mz_exe_helpers.js dump-str-cp866 game/COMERSNT.EXE 0x0BF7 --ofs-notation cs --cs 0x05D0   # 05D0:0BF7 → file 0x94F7
node scripts/mz_exe_helpers.js get-projsegofs 0x94F7                   # → 05D0:0BF7
node scripts/mz_exe_helpers.js get-projsegofs 0x94F7 --all-candidates  # → 05D0:0BF7, 0000:68F7
node scripts/mz_exe_helpers.js get-segofs 0x94F7                       # → 068F:0007
node scripts/mz_exe_helpers.js dump-range game/COMERSNT.EXE 0x94F0 48   # 48 Б с 0x94F0 (НЕ «до 0x48»)
node scripts/mz_exe_helpers.js get-seg-coverage --dir disasm
```

**Тесты:** `tests/mz_exe_helpers_test/run_tests.ps1` (T1–T18: синтетика + якоря на
реальном EXE — «Мафия» @0x9525, 068F:0007/05D0:0BF7).

**Журнал:** v2.1 — переименование `exe_helpers.js` → `mz_exe_helpers.js` (команда `re:exe` → `re:mz-exe`, F-4.6), поведение без изменений; v2 — F-4.5: `--ofs-notation`; v1 — F-8.2: порт ps_helpers.ps1 v1.3; семантика F-7.1–F-7.6 унаследована
(включая F-7.2 «ровно N байт» v1.2 и F-7.5 клампинг); отличия от PS-версии: CLI-субкоманды
вместо PS-функций, dump-cp866 принимает отрицательный len, выход за границы — exit 2
вместо краха. v2 — `--ofs-notation file|ds|cs|image` (default: `file`) для
`dump-range`/`dump-cp866`/`dump-str-cp866`/`dump-str-sequence`: `<ofs>` в заданной
нотации → file offset. `DS_BASE = 0x18E90` (STATE §3/§8). `--cs <seg>` для cs-нотации.
Без флага — backward compatible. Решение: вариант (A) из обсуждения нотации аргумента
dump-str-sequence.

---

## 9. `str_lookup.js` v2 — поиск TP-строки по фразе

**Назначение:** по подстроке найти в strings.txt строку, вычислить адрес
length-байта (кандидат), показать xrefs; опционально — сгенерировать
find_refs.js --mov-di команду (`--run-refs`; v1 печатает готовую команду,
выполнение — отдельным запуском).

**Мотивация (F-5.7):** Pass 2 extract_strings.js выводит строку с data-байта
(offset+1 от length-байта), xrefs хранятся по length-байту. Ручной поиск даёт
off-by-one (случаи 17.78 и команд по Сапёрам). Утилита устраняет класс ошибок
на входе.

**CLI:**
```
node scripts/str_lookup.js "<phrase>" --src <file> [--exe <file>] [--run-refs] [--all]
                              [--type auto|tp|raw] [--out <file>]

  <phrase>    подстрока для поиска (обязательно, регистрозависимо)
  --src       источник, ОБЯЗАТЕЛЕН
  --exe       EXE для верификации length-байта (дефолта нет)
  --run-refs  для каждого совпадения — сгенерировать find_refs-команду
              (v1 печатает готовую команду; выполнение — отдельным запуском)
  --all       показать все совпадения; default — все (не «первое»);
              принят для совместимости, поведение не меняет
  --type      auto (default) | tp | raw — фильтр по типу строки:
              tp  — TP-string (предыдущий байт = длина);
              raw — display blob (нет length-prefix);
              auto — вывод обеих категорий с пометкой
  --out       запись в файл (UTF-8, LF, без BOM) — правило 1.7 PROCESS
```

**Выход (формат по факту реализации):**
```
Match: "<text>"
  image:     0xIMG
  candidates: seg:ofs seg:ofs ...
  xrefs:     X:seg:ofs,seg:ofs  (или "(none)")
  type:      tp|raw|? (пояснение проверки length-байта)
  length byte candidate: image 0xIMG-1
    (data offset - 1; valid TP-string if image[IMG-1] === text.length)
  → node scripts/find_refs.js --mov-di 0xOFS --seg SEG --summary   (только --run-refs)
```

**Семантика:**
- **image** — offset относительно MZ-заголовка (формат @IMG в strings.txt).
- **candidates** — сегментные представления из столбца [cands].
- **xrefs** — столбец X: из strings.txt (уже исправленный F-5.7).
- **type** — верификация по EXE: `tp` ⇔ `image[IMG-1] === text.length`,
  иначе `raw`. Байт читается из EXE, указанного флагом `--exe` (дефолтов
  и авто-детекта нет); EXE нужен только для проверки одного байта — iced-x86 НЕ требуется.
  Без `--exe` — тип `?` у всех совпадений, `--type tp|raw` деградирует
  до auto (warning в stderr).
- **length byte candidate** — image − 1. Кандидат валиден только для
  TP-string (см. type).
- **--run-refs:** сегмент команды — сегмент xref-сайта (идиома mov di найдена
  там — F-5.7), при отсутствии xrefs — все кандидаты из [cands]. Значение
  --mov-di: tp → ofs−1 (length-байт); raw → ofs (data-адрес, без −1).

**Коды завершения:** 0 — совпадения выведены; 1 — совпадений нет (в т.ч. после
фильтра --type); 2 — ошибка (нет фразы, недоступен --src, неверный --type).

**Ограничения (важно зафиксировать):**
- Работает по strings.txt, а не по EXE. Если артефакт устарел (после правки
  extract_strings.js) — результат неточен. Синхронизировать после перегенерации.
- **Concatenated sequences.** Если в одном printable-фрагменте склеены
  несколько TP-строк (например, @071a7 «Министерство Обороны<На Вашу
  землю...» — фактически две строки с length-байтами 14a6 и 14ba),
  вычисленный кандидат image − 1 не совпадёт с началом второй строки.
  Требует ручной проверки через --type tp и анализ окрестных адресов.
- Не заменяет find_refs.js. Это front-end для удобного получения адреса;
  окончательный xref-поиск — через find_refs --mov-di <length_byte>
  --seg <сегмент>.
- Для raw blob (display text без TP-префикса, напр. «Никого нет дома» по
  некоторым версиям) — --type raw покажет адрес data напрямую; тогда
  --mov-di <data_addr> (без −1).

**Примеры:**
```
node scripts/str_lookup.js "Почтальон" --src disasm/strings.txt --exe game/COMERSNT.EXE
node scripts/str_lookup.js "Пожарная" --src disasm/strings.txt --exe game/COMERSNT.EXE --run-refs
node scripts/str_lookup.js "Никого нет дома" --src disasm/strings.txt --exe game/COMERSNT.EXE
node scripts/str_lookup.js "Саперы" --src disasm/strings.txt --exe game/COMERSNT.EXE --type tp --out lookup.txt
```

**Журнал:** v2 — дефолты сняты (--src обязателен; --exe вместо авто-детекта EXE); v1 — начальная версия (Фаза 2, устранение F-5.7-класса ошибок).

**Связь с §8 (mz_exe_helpers.js):** str_lookup.js — JS-аналог dump-str-sequence +
Get-ProjSegOfs в одном вызове, но дополнительно парсит strings.txt и
подтягивает xref. Обе утилиты валидны; для строк — str_lookup.js
предпочтительнее (устраняет off-by-one).

---

## 10. Межскриптовые связи

| Источник | Потребитель | Контракт |
|---|---|---|
| `disasm_entry.js` (seg_*.txt) | `find_refs.js` | RE_LINE; все режимы (--byte/--mov-di/--call/--near) |
| `dump_image_hex.js` (image_hex.txt) | `find_refs.js` | RE_LINE; ТОЛЬКО --byte/--mov-di (F-3.2) |
| `find_refs.js` (stdout) | `calibrate_corpus.js` | summary-строки + `--- total hits: N ---` (F-4.1); менять синхронно |
| `game/COMCASE.CMR` (raw или base64) | `analyze_cmr.js` | авто-детект формата (F-8.1) |
| `game/COMERSNT.EXE` | `extract_strings.js`, `disasm_entry.js`, `dump_image_hex.js`, `str_lookup.js` | читают EXE напрямую; iced-x86 — только extract_strings.js и disasm_entry.js |
| `extract_strings.js` (disasm/strings.txt) | `str_lookup.js` | формат `@IMG [cands] X:xrefs "text"`; смена формата — синхронно (F-5.7) |
| `str_lookup.js` (--run-refs) | `find_refs.js` | печатает `--mov-di <ofs-1|ofs> --seg <seg> --summary`; tp → length-байт, raw → data-адрес |
| seg_*.txt / image_hex.txt | `get-seg-coverage` (mz_exe_helpers.js) | проверка покрытия диапазона перед «не найдено» (1.9) |

## 11. Перегенерация артефактов (рабочий каталог — reverse/, скрипты — reverse/scripts/)

```
node scripts/extract_strings.js game/COMERSNT.EXE --out disasm/strings.txt
node scripts/dump_image_hex.js game/COMERSNT.EXE --out disasm/image_hex.txt
node scripts/calibrate_corpus.js --src disasm/image_hex.txt
```

Ожидаемые результаты:
1. `disasm/strings.txt` (v2.4): в шапке — `# generator: extract_strings.js v2.4 (F-5.8)` и
   `tp-strings registered: N (forward F, reverse R)`;
   склейка @071a7 расщепится на @071a7 (19 Б, X:05d0:3c20) и @071bc (60 Б, — длина-байт
   @071bb, данные с @071bc; X:05d0:3c25); @06ea6 → @06ea7 (39 Б, X:05d0:300f) + raw-хвост @06ece;
   негативный контроль @071f9 (X:05d0:3d87) не меняется. Лог `tp-reg` в stderr
   различает гипотезы по таргетам: forward 0x71a6/0x71ba (ссылки на length-байты)
   vs reverse 0x71bb (ссылка на данные) — закрывает 17.89/17.93.
2. Калибровка — `[ok] f7367246 → 1 hit at image 0x11f6. Corpus readable.`