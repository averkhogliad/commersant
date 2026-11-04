# Команды `re:` — корпус дампов (группа corpus)

> Группа командного слоя пространства имён `re:`. Домен — корпус `disasm/`:
> извлечение строк, поиск ссылок, калибровка корпуса, перегенерация артефактов.
> Полный контракт каждой команды — ниже. Контракты скриптов (CLI, флаги,
> семантика, журналы версий) — `SCRIPT_CONTRACTS.md`; при разночтении
> действует шапка конкретного скрипта.

**Колонка «Дефолт» в таблицах ниже:** значение без пометки — встроенный
дефолт скрипта (часть его CLI; подробности — `SCRIPT_CONTRACTS.md`);
`канон: <значение>` — проектное значение, которое подставляет вызывающая
сторона (в скрипте такого дефолта нет).

## Результат вызова (конвенция группы)

Команды группы — обёртки над вызовами скриптов `reverse/scripts/` (`re:regen` вызывает три
скрипта подряд — на каждый свой блок). Ответ на вызов — ровно один текстовый блок,
и больше ничего: ни строки `Выполняю:`, ни заголовков, ни сводок, ни разбора, ни разделителей.

```shell
$ <вызванная shell-команда>
<вывод команды (output)>
```

- Первая строка — фактически исполненная shell-команда с `$`, например
  `$ node scripts/find_refs.js --call 0AB6:5F29 --src disasm --summary`.
- Далее — вывод команды как есть (stdout/stderr), без усечения и пересказа.
- Вывод слишком большой — предложить сохранить в файл (`--out` команды или
  скретч `out/<имя>`); формат ответа при этом не меняется. У `re:str-extract` /
  `re:dump-image-hex` `--out` — канонический артефакт `disasm/strings.txt` /
  `disasm/image_hex.txt`, в скретч он не подменяется.
- Анализ результата — только по отдельной инструкции в том же промпте.

## `re:str-extract` — извлечение строк

**Назначение:** извлечение CP866-строк из образа MZ-EXE с xref-аннотациями
(TP-формат `[len][data]` и PChar). После правок скрипта — обязательная
перегенерация (`re:regen`). **Скрипт:** `scripts/extract_strings.js` (v2.4,
контракт — SCRIPT_CONTRACTS.md §5).

**Синтаксис:**
```
re:str-extract <exe> --out <f> [--min-len <n>]
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `exe` | `канон: game/COMERSNT.EXE` | **да** (позиционный, v2.4) | входной EXE |
| `--out` | `канон: disasm/strings.txt` | **да** (F-5.3) | файл вывода (артефакт) |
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

## `re:find-refs` — поиск ссылок в дампах

**Назначение:** поиск ссылок и байтовых паттернов по текстовым дампам
(disasm_entry / dump_image_hex). Вывод с SEG:OFS и image offset.
**Скрипт:** `scripts/find_refs.js` (v6.3, контракт — SCRIPT_CONTRACTS.md §6).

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
| `--src` | `канон: disasm/` (или `disasm/image_hex.txt`) | **да** (F-2.6) | файл / папка (рекурсивно seg_*.txt) / glob; несколько значений — `--src a,b` или повтор флага |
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

## `re:str-lookup` — поиск строки по фразе

**Назначение:** поиск TP-строки по подстроке в strings.txt → вычисление адреса
length-байта, вывод xrefs. Опционально — генерация команды re:find-refs
(`--run-refs`). **Скрипт:** `scripts/str_lookup.js` (v2, контракт —
SCRIPT_CONTRACTS.md §9).

**Синтаксис:**
```
re:str-lookup "<фраза>" --src <f> [--exe <f>] [--run-refs] [--all] [--type auto|tp|raw] [--out <f>]
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `"<фраза>"` | — | да | подстрока для поиска (регистрозависимо) |
| `--src` | `канон: disasm/strings.txt` | **да** (v2) | источник строк |
| `--exe` | `канон: game/COMERSNT.EXE` | нет | EXE для верификации length-байта |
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

## `re:calibrate` — калибровка корпуса

**Назначение:** проверка читаемости корпуса дампов перед выводом «не найдено»
— предусловие отрицательного результата. Калибровочный паттерн `f7 36 72 46`
(`div word ptr ds:[4672h]`) должен давать ровно 1 хит на image 0x11F6.
**Скрипт:** `scripts/calibrate_corpus.js` (v2.3, контракт — SCRIPT_CONTRACTS.md §2).

**Синтаксис:**
```
re:calibrate --src <f>
```

**Аргументы:**

| Аргумент | Дефолт | Обязателен | Описание |
|---|---|---|---|
| `--src` | `канон: disasm/image_hex.txt` | **да** (F-4.3) | корпус дампов |

**Результат:** `[ok] f7367246 → 1 hit at image 0x11f6` — корпус читаем (exit 0);
`[fail]` — не читаем (exit 1: 0 хитов, >1 хита, нет строки `total hits`);
exit 2 — не задан `--src`.

**Связь:** вызывает `find_refs.js --byte <pattern> --src <src> --summary --quiet`
и парсит его stdout (F-4.1) — формат менять только синхронно.

**Пример:**
```
re:calibrate --src disasm/image_hex.txt
```

## `re:regen` — перегенерация артефактов

**Назначение:** полная перегенерация канонических артефактов: strings.txt +
image_hex.txt + калибровка корпуса. Применяется после правок extract_strings.js
/ dump_image_hex.js. **Скрипты:** `extract_strings.js`, `dump_image_hex.js`,
`calibrate_corpus.js` (контракты — SCRIPT_CONTRACTS.md §5, §4, §2).

**Синтаксис:** `re:regen`

**Аргументы:** нет. Канонические значения аргументов — в контрактах
вызываемых команд (выше по файлу).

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