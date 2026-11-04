# Команды `re:` — бинарники (группа binary)

> Группа командного слоя пространства имён `re:`. Домен — игровые бинарники:
> распакованный EXE (дизасм, hex-дамп, адресация) и музыкальный ресурс CMR.
> Полный контракт каждой команды — ниже. Контракты скриптов (CLI, флаги,
> семантика, журналы версий) — `SCRIPT_CONTRACTS.md`; при разночтении
> действует шапка конкретного скрипта.

**Колонка «Дефолт» в таблицах ниже:** значение без пометки — встроенный
дефолт скрипта (часть его CLI; подробности — `SCRIPT_CONTRACTS.md`);
`канон: <значение>` — проектное значение, которое подставляет вызывающая
сторона (в скрипте такого дефолта нет).

## Результат вызова (конвенция группы)

Команды группы — обёртки над вызовами скриптов `reverse/scripts/`. Ответ на вызов — ровно
один текстовый блок, и больше ничего: ни строки `Выполняю:`, ни заголовков, ни сводок,
ни разбора, ни разделителей.

```shell
$ <вызванная shell-команда>
<вывод команды (output)>
```

- Первая строка — фактически исполненная shell-команда с `$`, например
  `$ node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x0 --all`.
- Далее — вывод команды как есть (stdout/stderr), без усечения и пересказа.
- Вывод слишком большой — предложить сохранить в файл (`--out` команды или
  скретч `out/<имя>`); формат ответа при этом не меняется.
- Анализ результата — только по отдельной инструкции в том же промпте.

## `re:disasm` — дизассемблирование

**Назначение:** линейное дизассемблирование распакованного MZ-EXE (16-bit x86
real mode). Invalid opcode не останавливает проход (эмитится `db`, дизасм
продолжается). **Скрипт:** `scripts/disasm_entry.js` (v2.3, контракт —
SCRIPT_CONTRACTS.md §3).

**Синтаксис:**
```
re:disasm <file> [--ip <h>] [--cs <h>] [--count <n>] [--all] [--until <h>] [--out <f>] [--json] [--hex-only] [--no-header] [--stop-invalid]
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `file` | `канон: game/COMERSNT.EXE` | да (позиционный) | входной EXE |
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

## `re:dump-image-hex` — hex-дамп образа

**Назначение:** полный или диапазонный hex-дамп образа MZ-EXE. Каждая строка
помечена `db` — это не дизасм. Предназначен для `--byte`/`--mov-di`-поиска
в re:find-refs. **Скрипт:** `scripts/dump_image_hex.js` (v2.2, контракт —
SCRIPT_CONTRACTS.md §4).

**Синтаксис:**
```
re:dump-image-hex <exe> [--out <f>] [--base <h>] [--chunk <n>] [--end <h>]
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `exe` | `канон: game/COMERSNT.EXE` | да (позиционный) | входной EXE |
| `--out` | `канон: disasm/image_hex.txt` | нет | файл вывода (перегенерация артефакта) |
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

## `re:mz-exe` — низкоуровневые хелперы MZ-EXE

**Назначение:** дампы байтов, адресация file ↔ image ↔ SEG:OFS, CP866/TP-строки,
покрытие сегментов. **Скрипт:** `scripts/mz_exe_helpers.js` (v2.1, контракт —
SCRIPT_CONTRACTS.md §8).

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

**Вход:** позиционный `<file>` — входной EXE; каноническое значение —
`game/COMERSNT.EXE` (подставляет агент; в скрипте дефолта нет).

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
re:mz-exe dump-str-cp866 0x9525                        # → «Мафия» (file offset)
re:mz-exe dump-str-sequence 0x1B87 --ofs-notation ds   # DS:1B87 → file 0x1AA17
re:mz-exe dump-str-cp866 0x0BF7 --ofs-notation cs --cs 0x05D0   # 05D0:0BF7 → file 0x94F7
re:mz-exe get-projsegofs 0x94F7                        # → 05D0:0BF7
re:mz-exe get-seg-coverage --dir disasm
```

## `re:cmr` — анализ COMCASE.CMR

**Назначение:** разведочный анализ музыкального файла COMCASE.CMR: первые пары
байтов, гистограммы, суммы, проверка гипотезы RLE. **Скрипт:**
`scripts/analyze_cmr.js` (v1.2, контракт — SCRIPT_CONTRACTS.md §7).

**Синтаксис:**
```
re:cmr --in <f> [--json] [--out <f>]
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `--in` | `канон: game/COMCASE.CMR` | **да** (F-8.1) | сырой CMR или легаси base64 (авто-детект) |
| `--json` | — | нет | JSON-вывод (поле `sizeOk: false` при размере ≠ 1580, F-6.4) |
| `--out` | stdout | нет | файл вывода (UTF-8, LF) |

**Коды завершения:** 0 — ок; 2 — не задан/не читается `--in`; 3 — ошибка записи
`--out`.

**Примеры:**
```
re:cmr --in game/COMCASE.CMR
re:cmr --in game/COMCASE.CMR --json --out out/cmr_analysis.json
```