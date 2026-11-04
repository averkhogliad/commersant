# fix.8 — R2 (Score/лидерборд/REC/xrefs) → STATE v7.43 (единый выпуск)

> Базовое состояние: `STATE_7.42.md` (R1 идёт параллельно — не 7.43).
> Метки «v7.44» в ТЗ/closing-plan перекрыты: R1/R2/R3 — фазы работы, не отдельные релизы.
> Целевая версия: **v7.43** (единый выпуск). STATE — read-only, не правился.
> Метод: `search_for_text` по SEG:OFS → `read_file` узких диапазонов 20–300 строк.
> Дампы: `seg_0000.txt`, `seg_05D0.txt`, `seg_0AB6.txt`, `seg_0DB6.txt` (seg 13F2/1400/1462 не сдамплены).
> Скрипты: `find_refs.js --call` для xrefs (с учётом дублей по физическим адресам).
> Скретч: `out/r2-score-disasm.txt`, `out/r2-turnover-semantics.txt`, `out/r2-leaderboard-rec.txt`, `out/r2-xrefs-rtl.txt`.

---

## Фаза A — Score `0DB6:1B34..1E2B` (17.69, Этап 23; §11 v7.42)

| # | Утверждение §11 | Вердикт | Решающая цитата (адрес + байты) |
|---|---|---|---|
| A1 | Вход: `time_played[active]` < 0x172 → принудительно 0x320 | **OK** | `1B56: cmp word ptr [di+4C6h],172h` / `1B5C: jae 0F6D5h` / `1B69: mov word ptr [di+4C6h],320h` / `1B6F: mov word ptr [di+4C8h],0`. Порог 0x172=370 сек; принудительно 0x320=800 сек. Индексация `di=active×4` (2 shl). |
| A2 | `R = balance + deposits_sum − loans_sum + car_value + house_value + oil×global_oil_price + land×land_price` | **OK** | Порядок: `1B84: land[4510h] × land_price[44CEh]` (RealMul 09A4) → push; `1BB3: oil[452Eh] × global_oil_price[44D4h]` (RealMul) → push; `1BE2: loans_sum[4018h]` push; `1C00: deposits_sum[3FFAh]` push; `1C1E: balance[44F2h]`; `1C2D: RealAdd(balance, deposits)` (0992); `1C35: RealSub(−loans)` (0998); `1C46: RealAdd(car_value[44C2h])`; `1C57: RealAdd(house_value[44C8h])`; `1C5F: RealAdd(oil×price)`; `1C67: RealAdd(land×price)`. |
| A3 | Ветка `R < 1.0` → `S := 1.0`; иначе `S := (√R/3)²` | **OK** | `1C7E: mov cx,81h; xor si; xor di` (1.0); `1C85: RealCompare(R, 1.0)` (09B4); `1C8A: jae 0F80Fh`. R<1.0: `1C9B: mov [di+44D4h],81h:0:0` (oil_price[active]:=1.0). R≥1.0: `1CB8: RealSqrt(R)` (0B66); `1CBD: mov cx,82h; mov di,4000h` (3.0); `1CC5: RealDiv(√R, 3.0)` (09AA); `1CCA: RealSqr` (099E) → S=(√R/3)². |
| A4 | `oil_price[active] := S` — anti-hoarding (не трогает global) | **OK** | `1CE4: mov [di+44D4h],ax; 1CE8: mov [di+44D6h],bx; 1CEC: mov [di+44D8h],dx` → oil_price[active] (di=active×6, [di+44D4h]=44D4h+active×6). global_oil_price `ds:[44D4h]` (DS-direct) НЕ записывается. |
| A5 | `factor := (N+1) × 100 / time_played + 1` | **OK** | `1D7E: mov al,ds:[3A3h]; inc ax` (N+1); `1D85: RealFromInt` (09B8) → push; `1D98: les ax,[di+4C6h]` (time_played dword); `1D9E: RealFromInt`; `1DA6: RealDiv(time_played, N+1)` (09AA) → time_played/(N+1); `1DAE: mov ax,87h; mov dx,4800h` (100.0); `1DB6: pop cx/si/di` (time_played/(N+1)); `1DB9: RealDiv(100.0, time_played/(N+1))` = 100×(N+1)/time_played; `1DBE: mov cx,81h` (1.0); `1DC5: RealAdd(+1.0)` (0992). |
| A6 | `score := trunc(S × 10 × factor + √(oil+1) + √(land+1) + rooms² + cars²)` | **OK** | `1CF7: al=[di+487Eh]` (rooms); `imul ax` → rooms²; `1D00: RealFromInt` → push; `1D0F: al=[di+4878h]` (cars); `imul` → cars²; `1D18: RealFromInt` → push; `1D2F: oil[452Eh]`; `1D3B: cx=81h` (1.0); `1D42: RealAdd(oil,1.0)`; `1D47: RealSqrt` → √(oil+1) push; `1D5E: land[4510h]`; `1D6A: cx=81h`; `1D71: RealAdd(land,1.0)`; `1D76: RealSqrt` → √(land+1) push; `1DCD: oil_price[active]` (=S); `1DE8: cx=84h,di=2000h` (10.0); `1DF0: RealMul(S,10.0)`; `1DF5: pop factor`; `1DF8: RealMul(S×10, factor)`; далее RealAdd ×4 (√land+1, √oil+1, cars², rooms²); `1E1D: RealTrunc` (09C4) → AX; `1E25: mov ax,[bp-2]` → return. |
| A7 | Таблица констант §11 (1.0/3.0/10.0/100.0/500.0) | **FIX** | 1.0 `81h:0:0` @1C7E/1D3B/1D6A/1DBE ✓; 3.0 `82h:0:4000h` @1CBD ✓; 10.0 `84h:0:2000h` @1DE8 ✓; 100.0 `87h:0:4800h` @1DAE ✓. **500.0 `89h:0:7A00h` — НЕ используется в Score** (нет в 1B34..1E2B). §11/§5.1 указывают «500.0 — Score (§11), E31 штраф» — 500.0 относится к E31, не к Score. |
| A8 | Возврат score (ret-конвенция) | **OK** | `1E1D: RealTrunc` (09C4) → AX=integer score; `1E22: mov [bp-2],ax`; `1E25: mov ax,[bp-2]`; `1E28: mov sp,bp`; `1E2A: pop bp`; `1E2B: retf`. Far return, 0 args (caller не push аргументов — StackAlloc 8 @1B3A-1B3F для локальных). |

### 17.69 — вердикт по числовой формуле
**OK (статразбор).** Формула §11 подтверждена побайтово:
```
R = balance + deposits_sum − loans_sum + car_value + house_value + oil×global_oil_price + land×land_price
if R < 1.0:  S = 1.0
else:        S = (√R / 3)²
oil_price[active] := S
factor = (N+1) × 100 / time_played + 1
score = trunc(S × 10 × factor + √(oil+1) + √(land+1) + rooms² + cars²)
return score (AX)
```
DOSBox-X-сверка опциональна (не блокирует). Индексация: `di = active × 6` (per-player массивы: 44D4h/44F2h/4510h/452Eh/4018h/3FFAh), `di = active × 4` (time_played 4C6h), `di = active` (rooms 487Eh, cars 4878h). `4695h` = active_player, `3A3h` = N (num_players).

---

## Фаза B — семантика `46Ah[P]` / `488h[P]` (17.123)

| # | Утверждение | Вердикт | Решающая цитата |
|---|---|---|---|
| B1 | grep «46ah»/«488h» по всем seg_*.txt — перечислить W/R | **OK** | 46Ah: R `0000:3C3B` (F3 buy land), `0000:4C90` (F4 sell land), `0000:571D` (display push); W `0000:3C6A` (F3), `0000:4CB9` (F4). 488h: R `0000:40F4` (F3 buy oil), `0000:50A4` (F4 sell oil), `0000:566B` (display push); W `0000:411D` (F3), `0000:50CD` (F4). |
| B2 | дизасм потребителей: «оборот» vs «чистая прибыль» | **OK** | F3 buy land `3C3B-3C6A`: `mov ax,[di+46Ah]` (load); `mov cx,[bp-6]; si=[bp-4]; di=[bp-2]` (cost=amount×land_price); `3C50: RealSub` (0998) → `land_turnover -= cost`. F4 sell land `4C90-4CB9`: `4C79: RealMul(448Ch, 44CEh)` (revenue=amount×land_price); `4C9F: RealAdd` (0992) → `land_turnover += revenue`. F3 buy oil `40F4-411D`: `40DD: RealMul(448Ch, 44D4h)` (cost=amount×global_oil_price); `4103: RealSub` → `oil_turnover -= cost`. F4 sell oil `50A4-50CD`: `508D: RealMul(448Ch, 44D4h)` (revenue); `50B3: RealAdd` → `oil_turnover += revenue`. **Вывод: оба = чистая прибыль (revenue − cost), НЕ оборот.** |
| B3 | если дизасм не разрешает — СПОРНО + план DOSBox-X | **OK** | Дизасм разрешает однозначно: F3=RealSub (вычитание cost), F4=RealAdd (добавление revenue). Читатели `571D`/`566B` — display only (push 3 words → RealToStr `0DB6:0B1E` в функции суда ~5294, не влияют на семантику). DOSBox-X не требуется. |

### 17.123 — вердикт
**OK (статразбор).** `46Ah[P]` = `land_net_profit[P]` (чистая прибыль по земле), `488h[P]` = `oil_net_profit[P]` (чистая прибыль по нефти). Имена `land_turnover`/`oil_turnover` в §8 вводят в заблуждение. Покупка (F3) вычитает cost, продажа (F4) добавляет revenue → net = Σ(revenue) − Σ(cost).

---

## Фаза C — ShowLeadersTable `0DB6:40CB..?` (Этап 27)

| # | Утверждение | Вердикт | Решающая цитата |
|---|---|---|---|
| C1 | Границы функции (prologue 40CB; терминал — до HandleBankruptcy 4796) | **OK** | Entry `0DB6:40CA` (`2e55` = cs:push bp; STATE говорит 40CB — фактический push bp @40CA с CS-prefix). `40CE: mov ax,306h; 40D1: StackAlloc(0x306)`. Терминал `0DB6:43EA: retf 2` (far return, 1 word arg = year_index). HandleBankruptcy @4796 — следующая функция. Тело: 40CA..43EA. |
| C2 | Вывод: чтение 3D34h (15×44), порядок, колонки §12, формула «ИТОГО» | **OK** | `418B: mov [468Ch],1` (counter i=1); цикл `4196..432C`: `41B9: al=[468Ch]; dx=2Ch; mul → di=i×44+3D34h` (запись); `4325: cmp [468Ch],0Fh; je → exit` (15 записей). Колонки: имя `41EC: WriteStr(es:[di],10)` (1462:1862); balance `4220: push es:[di+0Bh..0Fh] → RealToStr @0E67E`; land `4245: es:[di+11h..15h]`; oil `426A: es:[di+17h..1Bh]`; time `42AC: es:[di+1Dh..1Fh] → IntToStr @0F5E0`; date `42E1: di+=23h → WriteStr 9 bytes`; score `430A: ax=es:[di+21h] → IntToStr 6 digits @1462:18F8`. **Сортировки нет** — записи выводятся в порядке таблицы (уже отсортированы InsertLeaderboardRecord). Подсветка текущего года: `41A7: al=[bp+6] (year_index arg); cmp ax, year_index_max−1; je → [bp-1]=1` (color 4 highlight, иначе color 3). |
| C3 | InsertLeaderboardRecord `0DB6:1EF8..?`: вставка со сдвигом, сравнение score 3D55h | **OK** | `1EF8: push bp`; StackAlloc(0x106). `1F38: call 0F694` (near — compute Score → AX); `1F3B: mov [4876h],ax` (new score). `1F3E: inc [468Ch]; 1F42: cmp [468Ch],10h` (i=0..15). Поиск: `1F55: mov ax,[di+3D55h]` (score field +0x21); `1F59: cmp ax,[4876h]; 1F5D: jae → loop` (existing≥new → continue). Сдвиг: `1F74: [bp-1]:=0Fh`; `1F78-1FB2: while [bp-1]≠[468Ch]: Move 44 bytes from record[[bp-1]−1] to record[[bp-1]]` (1462:025D). Вставка: `1FCA: short_name[active] (4831h+active×11) → record+0, 10 bytes` (1462:0343); `1FF9: balance[44F2h+active×6] → es:[di+0Bh]`; `2023: land[4510h] → es:[di+11h]`; `204D: oil[452Eh] → es:[di+17h]`; `2073: time_played[4C6h+active×4] → es:[di+1Dh]` (dword); `2084: ax=[4876h] → es:[di+21h]` (score word); `2094: call 0F98E` (date); `209B: di+=23h → Move 8 bytes date`. `20AD: retf`. |
| C4 | BuildRecFileName `0DB6:1783..1916`: цепочка «Comers»+NN+«.rec» → 3CE0h; call far 1462:19FC @1800; цикл сброса полей 1860..1910 | **FIX** | `1783: push bp`; StackAlloc(0x400). `1798: copy «Comers» (cs:1763) → local` (1462:0329); `17A8: al=[bp+6] (year_index); call 0F250 (FormatYearIndex) → local`; `17B7: StrCat «.rec» (cs:176A)` (1462:03B6). `17C1: call 0DCB3 (CheckFileExists)`. **Если файл существует (al≠0):** `17CC-185D`: build filename → `1800: call far 1462:19FC` (OPEN); `180E: call far 1462:1A2A` (READ 44 bytes → 3CE0h); цикл `1823-184C`: `183A: call far 1462:1ADF` (Move 3CE0h → 3D34h+i×44), i=1..15; `1853: call far 1462:1AAB` (CLOSE). **Если файл не существует (al=0):** `1860-1910`: init 15 пустых записей: `1883: copy name from cs:176Fh → record+0 (10 bytes)`; `189B-18E7: zero balance/land/oil/time/score (+0Bh..+21h)`; `18F1: copy date from cs:177Ah → record+23h (8 bytes)`; цикл i=1..15. `1916: retf 2`. **FIX: §12 говорит «цикл 1860..1910 (сброс полей)» без разделения на read/init — на самом деле 1860..1910 = init-ветка (файл не существует), а 1800..185D = read-ветка (файл существует). §12 смешивает две ветки.** |

### Этап 27 — вердикт
**OK (статразбор) + 1 FIX.** Тело ShowLeadersTable `40CA..43EA` разобрано. InsertLeaderboardRecord `1EF8..20AD` — вставка со сдвигом + сортировка по убыванию score (поле +0x21 = 3D55h). BuildRecFileName `1783..1916` — load/init таблицы лидерборда. Формат записи 44 байта подтверждён (offsets: +0x00 name, +0x0B balance, +0x11 land, +0x17 oil, +0x1D time dword, +0x21 score word, +0x23 date 8B).

---

## Фаза D — файловая серия REC (17.108)

| # | Утверждение | Вердикт | Решающая цитата |
|---|---|---|---|
| D1 | `1462:19FC / 1462:1A2A / 1462:1AAB` — что делает каждая | **OK** | `1462:19FC` = **file OPEN** (TP RTL `Assign`/`Reset` — открывает файл по имени). `1462:1A2A` = **BlockRead** (читает N байт из файла в буфер; параметры: dest buffer ptr + count). `1462:1AAB` = **file CLOSE** (TP RTL `Close`). `1462:1ADF` = **RTL Move** (memcpy, не DOS). Параметры 1A2A: в CheckFileExists `0191: ax=0x80` (128 bytes); в BuildRecFileName `180E: ax=0x2C` (44 bytes); в CMR-check `54B7: ax=2` (2 bytes). |
| D2 | Все точки вызова 19FC/1A2A/1AAB — только 0DB6:1800 или ещё? | **OK** | `find_refs.js --call` по 4 дампам (с учётом дублей по физ. адресам): **19FC** — 3 уникальные точки: `0DB6:0182` (CheckFileExists), `0DB6:1800` (BuildRecFileName load REC), `0DB6:54A9` (CMR-файл check). **1A2A** — 3: `0DB6:0191`, `0DB6:180E`, `0DB6:54B7`. **1AAB** — 3: `0DB6:019C`, `0DB6:1853`, `0DB6:54??(CMR)`. (05D0:D309/D317/D373 и 0000:0A04/DCF1/DCFC/F360/F36E/F3B3 — физические дубли 0DB6-кода в других сегментных представлениях.) **Все 1A2A — READ, WRITE-вызовов нет.** |
| D3 | Чтение при старте; формат §12 сверить | **OK** | BuildRecFileName — единственная точка загрузки REC. При старте года (`0000:0B11` вызывает BuildRecFileName(year_index−1)): проверяет существование файла → если есть, OPEN+READ 15×44 байт → таблица 3D34h; если нет → init 15 пустых записей. Формат §12 (44 Б, offsets +0B/+11/+17/+1D/+21/+23) подтверждён дизасмом InsertLeaderboardRecord и ShowLeadersTable. **Запись REC на диск не найдена в сдампленных сегментах** — возможно через другой RTL-call (не 19FC/1A2A/1AAB) или в несдампленном seg 13F2/1400. |

### 17.108 — вердикт
**OK (статразбор) + СПОРНО (write-path).** 19FC=open, 1A2A=BlockRead, 1AAB=close — подтверждено дизасмом 3 точек вызова. BuildRecFileName = LOAD (read) при старте года, не save. **Write-path REC-файла не найден** в сдампленных сегментах (0000/05D0/0AB6/0DB6) — ни одного вызова write-функции в серии 19FC/1A2A/1AAB. Возможно запись через другой RTL-call или в несдампленном seg 13F2/1400. План: сдампить seg_13F2.txt/seg_1400.txt, grep `call far 1462:1A` — искать write-кандидаты (вероятно 1462:1A4x/1A5x = TP BlockWrite).

---

## Фаза E — xrefs RTL (17.152)

| # | Утверждение | Вердикт | Решающая цитата |
|---|---|---|---|
| E1 | Перечислить все вызовы `1462:03E2` (7) и `1462:042E` (3) | **СПОРНО** | `find_refs.js --call` по 4 дампам: **03E2 (ComparePChar)** — 2 найдено: `0000:EA3A` (сравнение cs:0B1Ch с [bp-1Eh], input parsing) и `05D0:AECB` (сравнение cs:2FE3h «$» с [bp-6], SlotMachine). **042E (ComparePrefix)** — 1 найдено: `05D0:AF0F` (сравнение [bp-6] с cs:2FE5h «$$$», SlotMachine 3-symbol). Ожидаемые 7+3 не достигнуты: **seg 13F2 и 1400 не сдамплены** — оставшиеся 5+2 xrefs предположительно там. |

### 17.152 — вердикт
**СПОРНО.** Найдено 2/7 (03E2) и 1/3 (042E) в сдампленных сегментах. Полный перечень требует дампа seg_13F2.txt и seg_1400.txt + re-run find_refs.js.

---

## Скретч-дампы `out/`

| Файл | Содержание |
|---|---|
| `out/r2-score-disasm.txt` | Полный разбор Score 0DB6:1B34..1E2B (A1–A8, формула, RTL-цепочка) |
| `out/r2-turnover-semantics.txt` | Разбор 46Ah/488h writers/readers (B1–B3, net profit vs turnover) |
| `out/r2-leaderboard-rec.txt` | ShowLeadersTable + InsertLeaderboardRecord + BuildRecFileName (C1–C4, D1–D3) |
| `out/r2-xrefs-rtl.txt` | Xrefs 03E2/042E (E1, partial) |

---

## Итог «было (§11/§12/§8/§18 v7.42) → стало»

| Раздел | Было (v7.42) | Стало (предложение для v7.43) |
|---|---|---|
| §11 Score | Формула без побайтовых цитат; 500.0 указан как константа Score | **Подтверждено побайтово (A1–A8).** FIX: 500.0 — не константа Score (используется в E31, не в 1B34..1E2B). Уточнить §5.1: «500.0 — E31 штраф» (убрать «Score (§11)»). |
| §8 46Ah/488h | `land_turnover[P]` / `oil_turnover[P]` — «оборот» | **FIX: переименовать** в `land_net_profit[P]` / `oil_net_profit[P]` — чистая прибыль (revenue − cost), не оборот. F3=RealSub (−cost), F4=RealAdd (+revenue). |
| §12 BuildRecFileName | «цикл 1860..1910 (сброс полей)» без разделения веток | **FIX:** 1800..185D = read-ветка (файл существует: OPEN/READ×15/CLOSE), 1860..1910 = init-ветка (файл не существует: zero 15 записей). §12 смешивает две ветки. |
| §12 REC write | «файловый вызов 1462:19FC на 0DB6:1800 (запись COMERS<NN>.REC)» | **FIX:** 19FC=OPEN, 1A2A=BlockRead, 1AAB=Close — это LOAD (чтение), не запись. Write-path не найден в сдампленных сегментах. |
| §18 17.69 | Score численно — открыт | **Закрыто (статразбор):** формула подтверждена побайтово. |
| §18 17.108 | Семантика 19FC/1A2A/1AAB | **Частично закрыто:** 19FC=open, 1A2A=BlockRead, 1AAB=close. Write-path — СПОРНО (не найден). |
| §18 17.123 | Семантика 46Ah/488h: оборот vs чистая прибыль | **Закрыто (статразбор):** чистая прибыль (revenue − cost). |
| §18 17.152 | Xrefs 03E2 (7) / 042E (3) | **СПОРНО:** 2/7 и 1/3 найдено в сдампленных сегментах; нужны дампы seg_13F2/1400. |
| §18 Этап 27 | ShowLeadersTable — тело ⏳ | **Закрыто (статразбор):** тело 40CA..43EA, InsertLeaderboardRecord 1EF8..20AD. |

---

*Документ подготовлен в рамках фазы R2. STATE не правился (read-only). Выпуск v7.43 — отдельный шаг (PROCESS §6).*