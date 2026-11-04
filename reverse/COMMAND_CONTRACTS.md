# COMMAND_CONTRACTS.md — контракты команд `re:` реверс-инжиниринга «Коммерсантъ»

**Статус:** экспортный интерфейс для внешних систем (аналог SDK/заголовочного
файла для клиента). Ситуативная односторонняя проекция контрактов команд:
собирается по мере надобности; внутренние ссылки на этот файл не ведут, его
структура — его собственное дело. Содержание — перечень API команд (аналог
списка тулов): без ролей, процессов и внутренних документов. Контракты скриптов
(CLI, флаги, семантика, журналы версий) — в `SCRIPT_CONTRACTS.md`; этот файл их
не дублирует.

**Принцип дефолтов:** скрипты не имеют layout-дефолтов (F-2.6, F-4.3 и др.);
канонические значения подставляет агент при вызове. Дефолты приведены инлайн
в синтаксисе и в таблице §1.2. Пользователь уточняет только truly-required
аргументы (поисковая фраза, адреса) — статичные пути/файлы агент подставляет сам.

**Версии скриптов:** здесь не дублируются (единая точка — `SCRIPT_CONTRACTS.md`, §0).

---

## 1. Сквозные соглашения

### 1.1 Рабочий каталог и вызов

Рабочая директория — `reverse/`. Команда пишется в промпт в форме
`re:<команда> <аргументы>`; агент исполняет её запуском
`node scripts/<скрипт>.js` из `reverse/`.

**Нотация сигнатур:** `[...]` вокруг аргумента — необязательный (в скрипте есть
встроенный дефолт); аргумент без скобок — обязательный для скрипта (при пропуске
`exit 2`); угловые скобки `<h> <n> <f> <s:o>` — плейсхолдер значения (hex, число,
файл, SEG:OFS), не признак обязательности. Канонические значения обязательных
аргументов подставляет агент (§1.2). Сигнатуры вызовов — space-separated
(`--flag value`); запись `--flag=value` скриптами НЕ парсится (indexOf('--flag')).

### 1.2 Канонические дефолты

| Параметр | Дефолт | Применение |
|---|---|---|
| вход EXE (`<exe>`, `<file>`) | `game/COMERSNT.EXE` | re:disasm, re:dump-image-hex, re:str-extract, re:str-lookup (`--exe`), re:mz-exe |
| CMR (`--in`) | `game/COMCASE.CMR` | re:cmr |
| источник строк (`--src`) | `disasm/strings.txt` | re:str-lookup |
| корпус дампов (`--src`) | `disasm/image_hex.txt` (сегменты — `disasm/seg_<SSSS>.txt`) | re:find-refs, re:calibrate |
| `--out` re:str-extract | `disasm/strings.txt` | перегенерация артефакта |
| `--out` re:dump-image-hex | `disasm/image_hex.txt` | перегенерация артефакта |
| скретч (`--out` прочие) | `out/<имя>` | жизненный цикл — `out/README.md` |

**Обязательные в CLI (дефолтов в скриптах нет — exit 2 при пропуске):**
`--src` (re:find-refs F-2.6, re:calibrate F-4.3, re:str-lookup v2), позиционный
`<exe>` + `--out` (re:str-extract v2.4), `--in` (re:cmr F-8.1), `--dir`
(re:mz-exe get-seg-coverage F-7.6). Канон подставляет агент; при пропуске скрипт
печатает `[err] … (no built-in default)`, а find_refs/calibrate/analyze_cmr —
ещё и подсказку с канонической командой.

### 1.3 Нотации адресов

Адресные аргументы — hex с `0x`. Нотации не взаимозаменяемы:
file offset, image offset (`file − 0x2C00`), SEG:OFS. Параметры `--until`/`--end`
— image offset (exclusive); `--ip` — CS-relative (сегментный); `--cs` — сегмент
кода (default `e_cs` из MZ). Позиционный `<ofs>` команды re:mz-exe задаётся в нотации
`--ofs-notation` (default `file`): `file` — как есть; `ds` — `file = 0x18E90 + ofs`;
`image` — `file = 0x2C00 + ofs`; `cs` — `file = 0x2C00 + (seg<<4) + ofs` (требует
`--cs <seg>`). Полные определения и формулы конвертации — `SCRIPT_CONTRACTS.md` §1.1–§1.2.

### 1.4 Кодировки и запись

`--out` — UTF-8, LF, без BOM; PowerShell `>` даёт UTF-16LE —
запрещён. Диагностика скриптов — в stderr; результаты — в stdout/`--out`.

---

## 2. `re:help` — список команд

**Назначение:** вывод полного списка `re:*`-команд, их скриптов и сигнатур.
Эквивалент голому `/re`.

**Синтаксис:** `re:help`

**Аргументы:** нет.

---

## 3. `re:disasm` — дизассемблирование

**Назначение:** линейное дизассемблирование распакованного MZ-EXE (16-bit x86
real mode). Invalid opcode не останавливает проход (эмитится `db`, дизасм
продолжается).

**Синтаксис:**
```
re:disasm <file> [--ip <h>] [--cs <h>] [--count <n>] [--all] [--until <h>] [--out <f>] [--json] [--hex-only] [--no-header] [--stop-invalid]
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `file` | `game/COMERSNT.EXE` | да (позиционный) | входной EXE |
| `--ip` | `e_ip` из MZ | нет | стартовый IP — смещение ВНУТРИ сегмента `--cs` (CS-relative); без `--cs` принимается `cs=0` (warning, F-1.3) |
| `--cs` | `e_cs` из MZ | нет | сегмент кода |
| `--count` | 100 | нет | число инструкций (не байтов); буфер `count*16+16` (F-1.4) |
| `--all` | — | нет | весь сегмент (с `--cs`) или весь образ; с `--until` — `--all` выигрывает (warning, F-1.2) |
| `--until` | — | нет | стоп на image offset (exclusive) |
| `--out`, `-o` | stdout | нет | файл вывода |
| `--json` | — | нет | JSON-вывод (массив `instructions`) |
| `--hex-only` | — | нет | только адрес + hex-байты |
| `--no-header` | — | нет | без метаданных-шапки |
| `--stop-invalid` | — | нет | стоп на первом invalid opcode (поведение v2.1) |
| `-h`, `--help` | — | нет | справка |

**Вывод:** строки `SEG:OFS [0xIMAGE]  <hex-байты>  <инструкция>` (RE_LINE); при
`--json` — массив `instructions` (поля image/file/cs/ip/bytes/len/mnemonic/opStr/text).

**Коды завершения:** 0 — ок; 1 — ошибка аргументов (usage, в т.ч. `-h/--help`);
2 — файл не читается / не MZ / файл < 32 Б / `header >= file` / стартовый image
offset вне образа / `--until <= start`; 3 — ошибка записи `--out`.

**Примеры:**
```
re:disasm game/COMERSNT.EXE --cs 0x0 --all --out disasm/seg_0000.txt
re:disasm game/COMERSNT.EXE --ip 0x1B34 --cs 0x0DB6 --count 400 --out disasm/score.txt
re:disasm game/COMERSNT.EXE --cs 0x05D0 --ip 0x2380 --until 0x8510 --out disasm/e09_e11.txt
```

---

## 4. `re:find-refs` — поиск ссылок в дампах

**Назначение:** поиск ссылок и байтовых паттернов по текстовым дампам
(disasm_entry / dump_image_hex). Вывод с SEG:OFS и image offset.

**Синтаксис:**
```
re:find-refs (--mov-di <h> | --call <s:o> | --near <s:o> | --byte <hex>) --src <path> [--seg <s>] [--back <n>] [--fwd <n>] [--fn] [--fn-back <n>] [--quiet] [--summary] [--verbose] [--no-dupes] [--out <f>]
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `--mov-di` | — | один из режимов | идиома `mov di, imm16` — ТОЛЬКО опкод 0xBF (не общий imm16-поиск) |
| `--call` | — | один из режимов | far call на SEG:OFS |
| `--near` | — | один из режимов | переходы (rel8/rel16) на SEG:OFS |
| `--byte` | — | один из режимов | байтовый паттерн (hex-лента) |
| `--src` | — | **да** (F-2.6) | файл / папка (рекурсивно seg_*.txt) / glob; несколько значений — `--src a,b` или повтор флага; канон: `disasm/` или `disasm/image_hex.txt` |
| `--seg` | — | нет | только файл seg_S.txt |
| `--back` / `--fwd` | 12 / 3 | нет | контекст в блочном выводе |
| `--fn` / `--fn-back` | — / 3000 | нет | аннотация начала функции (back — глубина поиска) |
| `--quiet` | — | нет | без списка источников в stderr |
| `--summary` | — | нет | компактный вывод одной строкой на хит |
| `--verbose` | — | нет | детальный лог (размеры файлов, кодировка, parsed/candidates) |
| `--no-dupes` | — | нет | дедуп по `[image 0x…]` |
| `--out` | stdout | нет | файл вывода (UTF-8, LF) |

**Устаревшие синонимы:** `--imm` ≡ `--mov-di` (warning в stderr), `--hex` ≡ `--byte`.

**Вывод:** summary-строки `<file>:<line>  SEG:OFS  [image 0xH]  <причина>  …`
и финальная строка `--- total hits: N ---` (контракт для calibrate_corpus.js, F-4.1).

**Коды завершения:** 0 — ок; 1 — ни один источник не найден; 2 — ошибка аргументов
(нет режима, не задан `--src`).

**Ограничения:** `--call`/`--near` корректны только на дампах disasm_entry
(seg_*.txt); на image_hex.txt — некорректны (F-3.2).

**Примеры:**
```
re:find-refs --mov-di 0x14F8 --src disasm --summary --fn
re:find-refs --byte f7367246 --src disasm/image_hex.txt --summary
re:find-refs --near 0DB6:5656 --src disasm --summary --out out/hits.txt
```

---

## 5. `re:dump-image-hex` — hex-дамп образа

**Назначение:** полный или диапазонный hex-дамп образа MZ-EXE. Каждая строка
помечена `db` — это не дизасм. Предназначен для `--byte`/`--mov-di`-поиска
в re:find-refs.

**Синтаксис:**
```
re:dump-image-hex <exe> [--out <f>] [--base <h>] [--chunk <n>] [--end <h>]
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `exe` | `game/COMERSNT.EXE` | да (позиционный) | входной EXE |
| `--out` | `disasm/image_hex.txt` | нет | файл вывода (канон — перегенерация артефакта) |
| `--base` | `0x2C00` | нет | размер MZ-заголовка (file-нотация; валидный диапазон 0..0x100000) |
| `--chunk` | 32 | нет | байт на строку (1..256) |
| `--end` | конец файла | нет | стоп на image offset (exclusive); за образом — clamp с warning (F-3.1) |

**Вывод:** первая строка артефакта — маркер `# generator: dump_image_hex.js v2.2 (F-3.3)`;
далее RE_LINE-строки `SEG:OFS [0xIMAGE]  <hex>  db`.

**Коды завершения:** 0 — ок; 1 — файл меньше `--base`; 2 — ошибка аргументов
(`--base` вне 0..0x100000, `--chunk` вне 1..256, отрицательный `--end`). Нечитаемый
файл — необработанное исключение (exit 1, не обёрнуто в try/catch).

**Примеры:**
```
re:dump-image-hex game/COMERSNT.EXE --out disasm/image_hex.txt
re:dump-image-hex game/COMERSNT.EXE --out out/head.txt --end 0x2000
```

---

## 6. `re:calibrate` — калибровка корпуса

**Назначение:** проверка читаемости корпуса дампов перед выводом «не найдено».
Калибровочный паттерн `f7 36 72 46`
(`div word ptr ds:[4672h]`) должен давать ровно 1 хит на image 0x11F6.

**Синтаксис:**
```
re:calibrate --src <f>
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `--src` | — | **да** (F-4.3) | корпус дампов; канон: `disasm/image_hex.txt` |

**Результат:** `[ok] f7367246 → 1 hit at image 0x11f6` — корпус читаем (exit 0);
`[fail]` — не читаем (exit 1: 0 хитов, >1 хита, нет строки `total hits`);
exit 2 — не задан `--src`.

**Связь:** вызывает `find_refs.js --byte <pattern> --src <src> --summary --quiet`
и парсит его stdout (F-4.1) — формат менять только синхронно.

**Пример:**
```
re:calibrate --src disasm/image_hex.txt
```

---

## 7. `re:str-extract` — извлечение строк

**Назначение:** извлечение CP866-строк из образа MZ-EXE с xref-аннотациями
(TP-формат `[len][data]` и PChar). После правок скрипта — обязательная
перегенерация (`re:regen`).

**Синтаксис:**
```
re:str-extract <exe> --out <f> [--min-len <n>]
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `exe` | `game/COMERSNT.EXE` | **да** (позиционный, v2.4) | входной EXE |
| `--out` | `disasm/strings.txt` | **да** (F-5.3) | файл вывода (артефакт) |
| `--min-len` | 4 | нет | минимальная длина строки |

**Вывод:** строки `@IMG  [кандидаты seg:ofs]  X:xrefs  "текст"`; шапка с маркером
`# generator: extract_strings.js v2.4 (F-5.8)`, размером образа и покрытием сегментов.

**Коды завершения:** 0 — ок; 2 — отсутствует `<exe>` (позиционный) или `--out`,
неверный `--min-len` (< 1). Нечитаемый файл / не-MZ / отсутствующий `iced-x86` —
необработанное исключение (exit 1, не обёрнуто в try/catch).

**Пример:**
```
re:str-extract game/COMERSNT.EXE --out disasm/strings.txt
```

---

## 8. `re:cmr` — анализ COMCASE.CMR

**Назначение:** разведочный анализ музыкального файла COMCASE.CMR: первые пары
байтов, гистограммы, суммы, проверка гипотезы RLE.

**Синтаксис:**
```
re:cmr --in <f> [--json] [--out <f>]
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `--in` | `game/COMCASE.CMR` | **да** (F-8.1) | сырой CMR или легаси base64 (авто-детект) |
| `--json` | — | нет | JSON-вывод (поле `sizeOk: false` при размере ≠ 1580, F-6.4) |
| `--out` | stdout | нет | файл вывода (UTF-8, LF) |

**Коды завершения:** 0 — ок; 2 — не задан/не читается `--in`; 3 — ошибка записи
`--out`.

**Примеры:**
```
re:cmr --in game/COMCASE.CMR
re:cmr --in game/COMCASE.CMR --json --out out/cmr_analysis.json
```

---

## 9. `re:str-lookup` — поиск строки по фразе

**Назначение:** поиск TP-строки по подстроке в strings.txt → вычисление адреса
length-байта, вывод xrefs. Опционально — генерация команды re:find-refs
(`--run-refs`).

**Синтаксис:**
```
re:str-lookup "<фраза>" --src <f> [--exe <f>] [--run-refs] [--all] [--type auto|tp|raw] [--out <f>]
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `"<фраза>"` | — | да | подстрока для поиска (регистрозависимо) |
| `--src` | `disasm/strings.txt` | **да** (v2) | источник строк |
| `--exe` | `game/COMERSNT.EXE` | нет | EXE для верификации length-байта |
| `--run-refs` | — | нет | сгенерировать команду find_refs |
| `--all` | — | нет | принят для совместимости; default и так все совпадения |
| `--type` | `auto` | нет | фильтр: `tp` (TP-string) / `raw` (display blob) / `auto` |
| `--out` | stdout | нет | файл вывода (UTF-8, LF) |

**Вывод:** блок `Match: "<text>"` с полями image / candidates / xrefs / type /
length byte candidate; при `--run-refs` — строка `→ node scripts/find_refs.js --mov-di …`.

**Деградация без `--exe`:** тип всех совпадений «?», `--type tp|raw` деградирует
до `auto` (warning в stderr), `--run-refs` предполагает TP (`ofs−1`).

**Коды завершения:** 0 — совпадения выведены; 1 — совпадений нет (в т.ч. после
фильтра `--type`); 2 — ошибка (нет фразы, недоступен `--src`, неверный `--type`).
Запись `--out` не обёрнута в try/catch — I/O-ошибка даёт необработанное
исключение.

**Зависимость:** индекс — `disasm/strings.txt`; устаревший артефакт даёт неточный
результат — синхронизировать после `re:str-extract`.

**Примеры:**
```
re:str-lookup "Почтальон" --src disasm/strings.txt --exe game/COMERSNT.EXE
re:str-lookup "Пожарная" --src disasm/strings.txt --exe game/COMERSNT.EXE --run-refs
re:str-lookup "Саперы" --src disasm/strings.txt --exe game/COMERSNT.EXE --type tp --out out/lookup.txt
```

---

## 10. `re:mz-exe` — низкоуровневые хелперы MZ-EXE

**Назначение:** дампы байтов, адресация file ↔ image ↔ SEG:OFS, CP866/TP-строки,
покрытие сегментов.

**Синтаксис:**
```
re:mz-exe <субкоманда> [file] [аргументы] [--ofs-notation file|ds|cs|image] [--cs <seg>]
```

**Флаг `--ofs-notation`** (default: `file`) — для `dump-range`, `dump-cp866`,
`dump-str-cp866`, `dump-str-sequence`: задаёт нотацию позиционного `<ofs>`.
`file` — file offset (как раньше); `ds` — `file = 0x18E90 + ofs` (DS-таблицы,
STATE §8/§16); `image` — `file = 0x2C00 + ofs`; `cs` — `file = 0x2C00 + (seg<<4) + ofs`
(требует `--cs <seg>`). Адреса вида `DS:xxxx` из §8/§16 → `--ofs-notation ds`. Без
флага — backward compatible (file offset).

**Ограничения флагов:** `--ofs-notation`/`--cs` принимаются **только** четырьмя
субкомандами выше; на остальных — fail (exit 2). `--cs` вне PROJ_SEGS
(`0000, 05D0, 0AB6, 0DB6, 13F2, 1400, 1462`) — soft-warning, вычисление продолжается.

**Нотации (F-7.1):** `get-segofs` — каноническая `(lin>>4):(lin&0xF)` (НЕ проектная);
`get-projsegofs` — проектный сегмент из PROJ_SEGS; при `lin < 0x10000` неоднозначно —
`--all-candidates` выводит всех кандидатов. Для `fofs < 0x2C00` — `<header>`.

**Субкоманды:**

| Субкоманда | Аргументы | Описание |
|---|---|---|
| `dump-head` / `dump-tail` | `[N=64]` | ровно N байт из начала/конца файла (F-7.2) |
| `dump-range` | `<ofs> <len>` | len Б с offset (len — длина, не конечный offset; F-7.3) |
| `dump-bytes` | `--start <h> --end <h>` | диапазон байтов (end эксклюзивный; границы клампятся, F-7.5) |
| `dump-cp866` | `<ofs> <len>` | CP866-строка (len ≤ 0 → пустая, F-7.4) |
| `dump-str-cp866` | `<ofs>` | TP-строка `[len][data]` (ofs — length-байт) |
| `dump-str-sequence` | `<ofs> [--max-count 16]` | последовательность TP-строк (стоп на len=0) |
| `get-segofs` | `<fofs>` | каноническая SEG:OFS |
| `get-projsegofs` | `<fofs> [--all-candidates]` | проектная SEG:OFS (PROJ_SEGS) |
| `get-fileoffset` | `<seg> <ofs>` | file offset |
| `get-imageoffset` | `<fofs>` | image offset |
| `get-seg-coverage` | `--dir <p>` | таблица покрытия seg_*.txt (--dir обязателен, F-7.6) |
| `show-image-base` | — | `0x2C00` |

**Коды завершения:** 0 — ок; 1 — пустое покрытие (`get-seg-coverage` без seg_*.txt);
2 — ошибка аргументов / файл не читается / offset за границей файла.

**Примеры:**
```
re:mz-exe dump-str-cp866 0x9525                        # → "Мафия" (file offset)
re:mz-exe dump-str-sequence 0x1B87 --ofs-notation ds   # DS:1B87 → file 0x1AA17
re:mz-exe dump-str-cp866 0x0BF7 --ofs-notation cs --cs 0x05D0   # 05D0:0BF7 → file 0x94F7
re:mz-exe get-projsegofs 0x94F7                        # → 05D0:0BF7
re:mz-exe get-seg-coverage --dir disasm
```

---

## 11. `re:regen` — перегенерация артефактов

**Назначение:** полная перегенерация канонических артефактов: strings.txt +
image_hex.txt + калибровка корпуса. Применяется после правок extract_strings.js
/ dump_image_hex.js.

**Синтаксис:** `re:regen`

**Аргументы:** нет. Использует канонические дефолты (§1.2).

**Результат:** `disasm/strings.txt` и `disasm/image_hex.txt` перегенерированы;
калибровка — `[ok]`. Точные вызовы (рабочий каталог `reverse/`):

```
node scripts/extract_strings.js game/COMERSNT.EXE --out disasm/strings.txt
node scripts/dump_image_hex.js game/COMERSNT.EXE --out disasm/image_hex.txt
node scripts/calibrate_corpus.js --src disasm/image_hex.txt
```

**Ожидаемые маркеры в артефактах:** `# generator: extract_strings.js v2.4 (F-5.8)`
(строки) и `# generator: dump_image_hex.js v2.2 (F-3.3)` (дамп); калибровка —
`[ok] f7367246 → 1 hit at image 0x11f6. Corpus readable.`

---

## 12. Мета-команды и сокращения

| Вызов | Эквивалент | Описание |
|---|---|---|
| `/re` | `re:help` | вывод списка команд |
| `/re <промпт>` | — | промпт обрабатывается в контексте реверс-инжиниринга |
| `re:help` | — | вывод списка `re:*`-команд |

---

## 13. Межкомандные связи

| Источник | Потребитель | Связь |
|---|---|---|
| `re:str-extract` → `disasm/strings.txt` | `re:str-lookup` | str-lookup читает артефакт; после перегенерации — синхронно |
| `re:dump-image-hex` → `disasm/image_hex.txt` | `re:find-refs`, `re:calibrate` | find-refs ищет по корпусу; calibrate проверяет его |
| `re:disasm` → `disasm/seg_*.txt` | `re:find-refs` | find-refs ищет по дампам дизасма |
| `re:str-lookup --run-refs` | `re:find-refs` | печатает команду `--mov-di`; выполнение — отдельным вызовом |
| `disasm/seg_*.txt` | `re:mz-exe get-seg-coverage` | покрытие диапазона перед «не найдено» (1.9) |
| `re:regen` | `re:str-extract`, `re:dump-image-hex`, `re:calibrate` | оркестрация полной перегенерации |
