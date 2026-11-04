# fix.10c — W2-A3 (ретрай): A10/A11/A12 → STATE v7.44

> Скоуп: A10 (17.165, E11 банкротство банка), A11 (17.108, REC write-path), A12 (500.0).
> База: `STATE_7.43.md` (read-only). Отчёт-источник; выпуск — `re:commit` → `STATE_7.44.md`.
> Метод: `search_for_text` SEG:XXXX → `read_file` узких диапазонов; новые дампы через `disasm_entry.js`.
> Дампы **сгенерированы** (в скретч, не в `disasm/`): `out/w2a3-seg13F2.txt` (433567 Б, 7819 instr),
> `out/w2a3-seg1400.txt` (426504 Б, 7683 instr), `out/w2a3-seg1462.txt` (389794 Б, 7016 instr).
> Скретч: `out/w2a3-p500.txt` (grep 500.0), `out/w2a3-evidence.txt` (сводка байтов).
> Скиллы: `caveman` — активирован; `re-engineer` — **skill недоступен**, роль применена чтением канона.
> §5.1/§8/§10/§11/§12/§13.3–§13.5/§16 — зоны A1/A2/C2, в отчёте только предложения вставок.

---

## A10 (17.165) — E11 «Банкротство банка» `05D0:266B..2810` — вердикт **FIX**

**Условие** (`05D0:26..`):
- `2670: 8bf8 / 2672: d1e7 / 2674: 8bf7 / 2676: d1e7 / 2678: 03fe` → `di := active × 6`.
- `267A: 8b85 fa3f` `mov ax,[di+3FFAh]` = **`deposits_sum[active]`**; `268C: 9a b409 6214` `call far 1462:09B4` (RealCompare с 0.0, `cx=si=di=0`); `2691: 7703 ja` → только **`deposits_sum[active] > 0`**.
- Порог: `26B1: b9 72e2` `mov cx,0E272h` / `26B4: be 5817` `mov si,1758h` / `26B7: bf b751` `mov di,51B7h` (**5e-5**); `26BA` RealMul (`oil_price[active]×5e-5`); `26C2: 9a 650e 6214` RandomReal (`1462:0E65`); `26CA` RealCompare; `26CF: 7203 jb 83D4h` → срабатывание при `RandomReal < oil_price[active] × 5e-5`.

**Формула** — применяется к **`deposits_sum[active]`** (агрегат ТЕКУЩЕГО игрока), НЕ ко всем `[m][P]`:
- `26F5: 8b85 fa3f` load `deposits_sum[active]`; `2701: b9 8400 / 2706: bf 0020` (**10.0**) → `2709` RealDiv → `d/10`.
- `2711` load again; `272C: b9 8300 / 2731: bf 0020` (**5.0**) → `2734` RealDiv → `d/5`; `273C` RandomReal → **R1**; `2744: 9a a409 6214` RealMul → `(d/5)·R1`.
- `274C` load again; `2767: b9 8200 / 276C: bf 0040` (**3.0**) → `276F` RealDiv → `d/3`; `2777` RandomReal → **R2**; `277F` RealMul → `(d/3)·R2`.
- `2787: 9a 9209 6214` RealAdd + `278F: 9a 9209 6214` RealAdd → `d/10 + (d/5)·R1 + (d/3)·R2`.
- `27A9: 8985 fa3f` `mov [di+3FFAh],ax` → **`deposits_sum[active] := d × (0.1 + R1/5 + R2/3)`**.

**Обновления и потери:**
- `280F..282D` load `deposits_sum[active]` (уже уменьшенный) и `balance[active]` (`44F2h`); `283C: 9a 9209 6214` RealAdd; `2856: 8985 f244` `mov [di+44F2h],ax` → **`balance[active] += deposits_sum[active]` (уменьшенный)**.
- `2871: c785 fa3f 0000` → **`deposits_sum[active] := 0`**.
- Цикл `m=1..12` (`2883: c606 8e46 01` `[468Eh]:=1`; `28AB: c785 1e40 0000` `mov [di+401Eh],0`; `28BD: 803e 8e46 0c` `cmp [468Eh],0Ch`; `28C2: 75c6 jne`) → **`deposits[m][active] := 0` для всех m** (адрес `401Eh + M×30 + P×6`, P=active).
- **Игрок теряет остаток**: получает в balance лишь долю `(0.1+R1/5+R2/3)·d`, остаток `deposits_sum` и все `deposits[m][active]` обнуляются. Другие игроки не затронуты (индексация строго по `active`).

**Решающая цитата:** `05D0:27A9  8985fa3f  mov [di+3FFAh],ax` (reduced sum ← результат трёх RealMul/RealDiv/RealAdd) + `05D0:2871 c785fa3f0000 mov word ptr [di+3FFAh],0`.

**Правка §13.1 E11** — было `deposits_new = deposits × (0.1 + R1/5 + R2/3)` (массив не указан) → стало (см. фрагменты).

---

## A11 (17.108) — Сохранение REC: **write-path НАЙДЕН** — вердикт **OK**

**Дамп-кандидаты (grep write INT 21h в 13F2/1400):** `13F2:1C83 b43c` (AH=3Ch) — это RTL-примитив `1462:1A33`; в `1400` — `b440` (AH=40h) ×5, все — CRT (сегмент 1400 = CRT, вызовы `1400:00*`/`1400:02*`). **REC-запись в 13F2/1400 НЕТ.**

**REC write-path — `0000:09CE..0A59`** (в годовой переход `0000:0968..0B4B`):
- `09CE: bf e03c` `mov di,3CE0h` — буфер имени; `09DE: 9a 2903 6214` StrCopy (`1462:0329`, «Comers» `cs:0202`); `09F0: 9a 7b16 b60d` `FormatYearIndex([3A3h]−1)` (`0DB6:167B`); `09FF: 9a b603 6214` StrCat (`1462:03B6`, `.rec` `cs:0209`).
- `0A04: 9a fc19 6214` `call far 1462:19FC` (**Assign**); `0A0E: b8 2c00` `mov ax,2Ch` (44); `0A12: 9a 331a 6214` `call far 1462:1A33` → **Rewrite/Create** (`1462:1A33: b8003c` `mov ax,3C00h`; `ba0100` `mov dx,1` → **AH=3Ch**).
- `0A25: bfe03c` `di=3CE0h`; `0A36: 81c7 343d` `add di,3D34h`; `0A3C: 9a e61a 6214` `call far 1462:1AE6` → **BlockWrite** (`1462:1AE6: b440` `mov ah,40h`; `ba6500` `mov dx,65h` → **AH=40h**); `0A49: 807e ff0f` `cmp [bp-1],0Fh` → цикл 1..15 (44 байта/запись).
- `0A54: 9a ab1a 6214` `call far 1462:1AAB` → **Close** (`1462:1AAB: b43e` `mov ah,3Eh`).

**RTL-семантика (уточнение §12, 1462 — dump `w2a3-seg1462.txt`):**
| Вызов | Байты | DOS-функция |
|---|---|---|
| `1462:19FC` | `8bdc` / `36c47f08` | **Assign** (TFHandle, state `0D7B0h`) |
| `1462:1A2A` | `b43d` + `a00c1d` | **Reset/Open** (AH=3Dh) |
| `1462:1A33` | `b8003c ba0100` | **Rewrite/Create** (AH=3Ch) |
| `1462:1ADF` | `b43f ba6400` | **BlockRead** (AH=3Fh) |
| `1462:1AE6` | `b440 ba6500` | **BlockWrite** (AH=40h) |
| `1462:1AAB` | `b43e` | **Close** (AH=3Eh) |

**Формат записи:** 15 записей × 44 байта из таблицы `3D34h` (DS), шаг 44 (та же структура, что §12 — offsets +0x00 name, +0x0B balance, +0x11 land, +0x17 oil, +0x1D time dword, +0x21 score word, +0x23 date 8 B).

**Момент записи (триггер):** **конец года** — `0000:0968: 833e a603 0d` `cmp word ptr [3A6h],0Dh` (month==13) в годовом переходе. Последовательность: `0972` YearGreeting (`0AB6:191C`) → `0981` GetElapsedSeconds (`0DB6:19E6`), `time_played +=` → `09BD` InsertLeaderboardRecord (`0DB6:1EF8`) → `09C9` ShowLeadersTable(`3A3h`−1) (`0DB6:40CB`) → **`09CE..0A59` запись REC** → `0B01` `year_index := year − 1999` → `0B11` BuildRecFileName(`year_index`−1) (Load/init). Это **не** конец-месяца и не выход — именно **годовой переход**.

**Решающая цитата:** `0000:0A12  9a331a6214  call far 1462:1A33h` (+ `0000:0A3C 9ae61a6214 call far 1462:1AE6h`) — оба **write** (AH=3Ch/AH=40h), внутри ветки `month==13`.

---

## A12 — Атрибуция 500.0 `89h:0:7A00h` — вердикт **FIX**

**Grep триплета `b98900`** (mov cx,89h) по всем дампам (`0000/05D0/0AB6/0DB6/13F2/1400/1462`): **единственное вхождение** —
```
05D0:0346  b98900   mov cx,89h
05D0:0349  31f6     xor si,si
05D0:034B  bf007a   mov di,7A00h           ; 500.0
```
(физически дублируется как `0000:6046` — тот же байт `0x6046`, алиас сегментного представления). **Больше нигде** (`0DB6` — нет; Score `0DB6:1B34..1E2B` — нет, согласуется с fix.8/A7).

**Фактическое использование — E01 («День рождения», `PartyEveningHandler`)**, `05D0:0314..034E`:
- `0323: 8b85 d444` `mov ax,[di+44D4h]` = **`oil_price[active]`**;
- `0332: a0 a303` `mov al,ds:[3A3h]` = **N**; `0339: 9ab8096214` RealFromInt;
- `0341: 9aa4096214` RealMul → `oil_price[active] × N`;
- `0346..034E` → `× 500.0` → **`база = oil_price[active] × N × 500.0`** (формула E01 §13.1).

**Вывод:** 500.0 — константа **E01** (гift-ветка `PartyEveningHandler`), **НЕ Score (§11)**, **НЕ E31**. §5.1 («Score (§11)») и вердикт §11 («относится к E31») — **оба неверны**; §13.1 (`база = S × N × 500`, E01) — **верен**.

**Решающая цитата:** `05D0:0346  b98900  mov cx,89h` … `05D0:034B  bf007a  mov di,7A00h` — единственная загрузка; контекст `05D0:0341 call far 1462:09A4h` (× на `oil_price[active]×N`).

---

## Сводка вердиктов

| Пункт | Вердикт |
|---|---|
| A10 (17.165) E11 | **FIX** |
| A11 (17.108) REC write-path | **OK** |
| A12 500.0 | **FIX** |

Счетчики: **OK — 1, FIX — 2, СПОРНО — 0, НЕТ ДАННЫХ — 0.**

---

## Готовые фрагменты для выпуска v7.44

### (а) §13.1 — E11 (замена формулы) + §8-карточки

```
#### E11 `05D0:266B..2810` — Банкротство банка

**Условие:** `deposits_sum[active] > 0 && RandomReal < oil_price[active] × 5e-5`
(`0xE272:0x1758:0x51B7`; RealCompare `268C`, порог `26B1`; срабатывание `26CF jb`).

d := deposits_sum[active]                              ; 267A
deposits_sum[active] := d × (0.1 + R1/5 + R2/3)        ; /10.0 @2706, /5.0 @2731 ×R1 @2744,
                                                       ;   /3.0 @276C ×R2 @277F, RealAdd @2787/278F
                                                       ;   store @27A9 [3FFAh+active×6]
balance[active] += deposits_sum[active]                ; 280F..2856 [44F2h+active×6]
deposits_sum[active] := 0                              ; 2871
for m := 1 to 12: deposits[m][active] := 0             ; 28AB [401Eh + m×30 + active×6]  (цикл 2883..28C2)
```
Массив: **только текущий игрок** (`active`). `R1`, `R2` — два независимых `RandomReal` (`1462:0E65`).
Игрок получает в `balance` лишь долю `(0.1+R1/5+R2/3)·d` — **остаток теряется**; все `deposits[m][active]` и
`deposits_sum[active]` **обнуляются**. Другие игроки **не затронуты**.

**Строки:** `cs:0F01`, `cs:0F12`, `cs:0F31`, `cs:0F43` — §16.
```

§8 — уточнить карточку `deposits_sum[P]` (`3FFAh + P×6`): `W: банк (§15), EndOfMonth §10 (проценты), **E11 (уменьшение + обнуление)**, день цикл фаза 10`; карточку `deposits[m][P]` (`401Eh + M×30 + P×6`): `W: банк (§15), EndOfMonth §10, **E11 (обнуление deposits[m][active], m=1..12)**`.

### (б) §9 / §12 — формат записи REC и момент записи

```
§12. Лидерборд — запись на диск
Write-path REC найден (close 17.108): `0000:09CE..0A59` — внутри годового перехода `0000:0968..0B4B`.
Семантика файловых вызовов RTL (1462): 19FC=Assign, 1A2A=Open(AH=3Dh), **1A33=Rewrite/Create(AH=3Ch)**,
1ADF=BlockRead(AH=3Fh), **1AE6=BlockWrite(AH=40h)**, 1AAB=Close(AH=3Eh).
Момент: **конец года** — `0000:0968 cmp [3A6h],0Dh` (month==13) → YearGreeting → GetElapsedSeconds
→ InsertLeaderboardRecord (0DB6:1EF8) → ShowLeadersTable([3A3h]−1) (0DB6:40CB)
→ **запись REC**: имя «Comers»+FormatYearIndex([3A3h]−1)+«.rec» → `0A04 Assign` → `0A12 Rewrite(1462:1A33)`
→ цикл i=1..15: `0A3C BlockWrite(1462:1AE6)` 44 байта из `3D34h+i×44` → `0A54 Close(1462:1AAB)`.
Формат записи = §12 (15 × 44 Б). Read/init-ветка BuildRecFileName (`0DB6:1783..1916`) — на `0000:0B11`.
```

### (в) §5.1 / §11 / §13.1 — единая атрибуция 500.0

```
§5.1:  | 500.0 | `0x0089:0:0x7A00` | E01 база подарка `oil_price[active] × N × 500` (`05D0:0346`, PartyEveningHandler) |
§11:   `500.0` — НЕ константа Score (в `0DB6:1B34..1E2B` отсутствует). Уточнение v7.44: используется в **E01**
       (`05D0:0346: b98900/31f6/bf007a`), не в E31.
§13.1: `база = oil_price[active] × N × 500` — константа `89h:0:7A00h` @`05D0:0346` (подтверждено).
```

### (г) §18 — закрытие записей

```
| **17.108** | **Закрыт (v7.44, fix.10c/A11, статразбор).** Write-path REC найден: `0000:09CE..0A59`
  (годовой переход, триггер month==13): Assign/Create(`1462:1A33`, AH=3Ch)/BlockWrite(`1462:1AE6`, AH=40h)/Close.
  Формат — 15 × 44 Б из `3D34h`; момент — конец года. Read-ветка BuildRecFileName `0DB6:1783..1916` — Load/init. |
| **17.165** | **Закрыт (v7.44, fix.10c/A10, статразбор).** E11: формула применяется к `deposits_sum[active]`
  (не ко всем [m][P]); `deposits_sum` обновляется (уменьшается), затем `+= balance`, затем := 0;
  `deposits[m][active]` (m=1..12) := 0; игрок теряет остаток. |
| **A12 (500.0)** | **Закрыт (v7.44, fix.10c/A12):** 500.0 `89h:0:7A00h` — единственная загрузка `05D0:0346`
  = E01 (`oil_price[active]×N×500`), не Score и не E31. |
```

---

*Документ подготовлен в рамках W2-A3. STATE read-only; выпуск v7.44 — отдельный шаг (`re:commit`).*
