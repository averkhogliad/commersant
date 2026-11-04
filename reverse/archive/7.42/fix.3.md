# Фаза C — верификация хвостов 05D0 (C1–C9) → исполнено в v7.39

Отчёт: `fix.3.md` (формат `task.verify-gaps.md` §4). Применён при выпуске `STATE_7.39.md` (v7.39): §13.3 переписан (CMR slot×60, пороги 0.3/0.005, unit_price [2..4], счёт arr/×10/−1.0 — ×0.1 снят, penalty global), §13.1/§13.4 — порог выкупа 4e-5, §8 — 469F/46A0 + per-player/global oil_price, §18 — закрыты 17.139–17.149 (17.144 — UI, помечена); хроника §22 и плашка — v7.39. Снимок v7.38 — `archive/7.38/`. Решающие байты отчёта сверены с дампом при выпуске (эпилог 0BC1..0BCE, 44F2h, гейт 0B73).

---

# Этап B — анализ `seg_05D0.txt`

Файл получен, приступаю к верификации C1–C9. Ниже — черновик `fix.2.md` по формату из `task.verify-gaps.md` §4.

---


## C1 (17.141) — `penalty_sum` [OK, но фиксирую источник]

**Адрес формулы:** `05D0:0914..0965`.

```asm
0914  call 1462:09A4              ; RealMul
0919  mov ds:[4492h],ax           ; penalty_sum = Real-mul
091C  mov ds:[4494h],bx
0920  mov ds:[4496h],dx
...                                ; balance[active] -= penalty_sum
094B  call 1462:0998              ; RealSub (balance - penalty_sum)
0965  mov [di+44F2h],ax           ; balance[active] := результат
```

**Решающие цитаты:**
- `05D0:08FC..08FC` — `mov ax,[di+3D4h]` (`oil_delivery[P]`), `05D0:0908..0910` — `cx/si/di := ds:[3AAh..3AEh]` (`unit_price`), `0914 RealMul`.
- `05D0:0933..093B` — `ax:bx:dx := balance[P]`, `093F..0947` — `cx:si:di := penalty_sum`, `094B RealSub`.

**Формула (проверено дизасмом):**
```
penalty_sum[active] := oil_delivery[active] × unit_price
balance[active]    -= penalty_sum[active]
```

**Источник oil_price для `unit_price`:** `unit_price` устанавливается **выше** по коду, в `05D0:0550..0580`:
```asm
0566  a1d444       mov ax, ds:[44D4h]      ; ВНИМАНИЕ: DS-direct, не [di+44D4h]
0569  8b1ed644     mov bx, ds:[44D6h]
056D  8b16d844     mov dx, ds:[44D8h]
...
0574  call 1462:09AA                       ; RealDiv
0579  mov ds:[3AAh], ax                    ; unit_price = <result>
```

То есть **`unit_price = global_oil_price / (Random(3)+2)`**. Источник — **глобальная** `global_oil_price` (`DS:44D4h`), **не** per-player. Это прямо противоречит ожиданию из формулировки вопроса (там подразумевался per-player `44D4h + active×6`), но соответствует прочтению дизасма: на 0566 загрузка идёт без индексной адресации `[di+44D4h]`, а напрямую `ds:[44D4h]`.

> ⚠️ Контраст с блоком `05D0:0584+` (формула `oil_delivery`), где используется `[di+44D4h]` (per-player `oil_price[active]`). То есть **два места в одном обработчике используют разные источники** — `unit_price` — глобальная, `oil_delivery` — персональная.

**Итог C1: [OK]**
- `penalty_sum := oil_delivery[active] × unit_price`.
- Формула вычета: `balance[active] -= penalty_sum`.
- Источник oil_price **в `unit_price` — глобальный `44D4h`** (не per-player).
- Семантика `unit_price` подтверждена §8 (Real, `3AAh..3AEh`).

---

## C2 (17.142) — Random в делителе `(Random(3)+2)` [OK, но уточнение]

**Адрес:** `05D0:0550..055C`.

```asm
0550  b80300        mov ax,3
0553  50            push ax
0554  9a4f0e6214    call far 1462:0E4F        ; raw Random(3) = [0, 2]
0559  050200        add ax,2                  ; → [2, 4]
055C  31d2          xor dx,dx
055E  9ab8096214    call far 1462:09B8        ; RealFromInt
```

**Решающая цитата:** вызов `1462:0E4F` (raw), а не `0DB6:19C0` (wrapper).

**Фактический диапазон делителя: [2..4]** (не [3..5]).

**Следствие для формулы `unit_price`:** `unit_price ∈ [global_oil_price / 4, global_oil_price / 2]`.

**Итог C2: [FIX]**
- **Было в §13.3 / §5.1:** «`unit_price := global_oil_price / (Random(3) + 2)`; `[oil/5, oil/3]`» — вторая часть неверна.
- **Стало:** raw `1462:0E4F` → [2..4]; `unit_price ∈ [oil/4, oil/2]`.

---

## C3 (17.143) — порог 0.3 @0440 и порог 0.005 @0502 [FIX]

**Адрес @0440 (порог «странного типа»):**
```asm
0440  9a650e6214    call far 1462:0E65          ; RandomReal [0,1)
0445  b97f9a        mov cx, 9A7Fh
0448  be9999        mov si, 9999h
044B  bf9919        mov di, 1999h               ; 9A7Fh:9999h:1999h = 0.3
044E  9ab4096214    call far 1462:09B4          ; RealCompare
0453  7203          jb short 6158h              ; if R < 0.3 → 05D0:0458
0455  e9a205        jmp near ptr 66FAh          ; else → 0x66FA (image) = 05D0:09FA
```

**Адрес @0502 (сравнение с `oil_price × 0.005`):**
```asm
0502  ...                                        ; load active
0511  8b85d444      mov ax,[di+44D4h]           ; oil_price[active] — PER-PLAYER
0515  8b9dd644      mov bx,[di+44D6h]
0519  8b95d844      mov dx,[di+44D8h]
051D  b97971        mov cx, 7179h
0520  be3d0a        mov si, 0A3Dh
0523  bfd723        mov di, 23D7h               ; 7179h:0A3Dh:23D7h = 0.005
0526  call 1462:09A4                            ; RealMul: oil_price × 0.005
052E  call 1462:0E65                            ; RandomReal
0536  call 1462:09B4                            ; RealCompare
053B  7204          jb short 6241h              ; if R < oil × 0.005 → al=1 (deal_active=1)
053D  b000          mov al,0                    ; else al=0
```

**Решающие цитаты:**
- `@0445`: `mov cx, 9A7Fh` + `mov si, 9999h` + `mov di, 1999h` → **0.3**.
- `@051D`: `mov cx, 7179h` + `mov si, 0A3Dh` + `mov di, 23D7h` → **0.005**.

**Итог C3: [FIX]**
- **Было (формулировка задачи):** «константа порога 0.3 — байты (`9A7Fh`?) на обоих адресах».
- **Стало:** `@0440` — константа **0.3** (`9A7Fh:9999h:1999h`), **порог «странного типа»**; `@0502` — константа **0.005** (`7179h:0A3Dh:23D7h`), сравнение `RandomReal < oil_price[active] × 0.005` (устанавливает `deal_active`). Это две разные константы, не 0.3 дважды.
- **RandomReal в обоих случаях** — raw `1462:0E65`.

---

## C4 (17.139) — CMR-цикл [OK]

**Адрес:** `05D0:03FA..0440`.

**Ветка A: CMR загружен (`[46A1h] != 0`)**

```asm
03FA  mov al, ds:[468Dh]           ; slot
03FF  mov cx, 3Ch
0402  imul cx                       ; ax = slot × 60
0404  mov [bp-1], al                ; счётчик цикла = (slot × 60) mod 256
040E  mov ds:[468Ch], 1
0417  call far 0DB6:54D3            ; MusicLoop
041C  mov al, ds:[468Ch]
041F  cmp al, [bp-1]
0422  jne short 6113h               ; inc [468Ch], повтор
```

**Ветка B: CMR не загружен**

```asm
0426  mov byte ptr ds:[468Ch], 3
0431  mov al, ds:[468Ch]
0434  push ax
0436  call 5E00h                    ; = 05D0:0100 = BeepFallback
0439  cmp byte ptr ds:[468Ch], 6
043D  jne short 612Dh               ; inc [468Ch]
```

**Решающие цитаты:**
- 03FA–0422: счётчик цикла = `[468Dh] × 60`, итерации `[468Ch] = 1..N`, вызов `0DB6:54D3` (MusicLoop).
- 0426–043D: `[468Ch] = 3..6`, вызов `5E00h` (= `05D0:0100`, BeepFallback, per §13.3).

**Итог C4: [OK + уточнение]**
- Источник счётчика — `[468Dh]`, умноженный на **60** (`slot × 60`), не «до 60»: значение 60..240 для `slot = 1..4`.
- Итерации MusicLoop — ровно `[468Dh] × 60`.
- **Fallback без CMR**: фиксированные `[468Ch] = 3..6` (4 итерации), вызов `05D0:0100` (`BeepFallback`).

---

## C5 (17.145) — `Random(10)+6` [OK]

**Адрес:** `05D0:086F..0887`.

```asm
086F  b00a          mov al, 0Ah
0871  50            push ax
0872  9ac019b60d    call far 0DB6:19C0        ; wrapper Random(10) = [1, 10]
0877  30e4          xor ah, ah
0879  050600        add ax, 6                  ; → [7, 16]
087C  8bd0          mov dx, ax
...
0887  8995ce03      mov [di+3CEh], dx         ; trigger_counter[P] = [7, 16]
```

**Решающая цитата:** `call far 0DB6:19C0` — wrapper.

**Итог C5: [OK]**
- **Wrapper** `0DB6:19C0` (алиас `0AB6:49C0`, см. ниже этап C).
- `Random(10) = [1..10]`; после `+6` → **[7..16]**.

---

## C6 (17.146) — формула счёта + множитель при `[469Fh]`/`[46A0h]` [FIX]

**Адрес:** `05D0:09FA..0A85` (image `0x66FA..0x6785`).

**Формула `add_random_result` (09FA..0A7A):**

```asm
09FA  load active player offset
0A09  ax:bx:dx = oil_price[active]
0A15  cx:si:di = 2.0  (82h:0:0)
0A1C  call 1462:09AA         ; RealDiv → oil_price / 2.0
0A21  call 1462:099E         ; RealSquare → (oil_price/2)²
0A26  cx:si:di = 10.0 (84h:0:2000h)
0A2E  call 1462:09A4         ; RealMul → ×10
0A36  call 1462:0E65         ; RandomReal
0A3E  call 1462:09A4         ; RealMul → ×R
0A55  ax:bx:dx = oil_price[active] (again)
0A68  RealDiv by 2.0, RealSquare → (oil_price/2)²
0A75  call 1462:0992         ; RealAdd → (oil_price/2)² + 10·(oil_price/2)²·R
0A7A  mov ds:[448Ch], ax     ; add_random_result := результат
0A7D  ...
```

**Итог C6-часть 1:**
```
add_random_result := (oil_price[active] / 2.0)² × (1 + 10.0 × RandomReal)
```
Константы: `82h:0:0` = 2.0 (делитель), `84h:0:2000h` = 10.0 (множитель).

**Развилка 0A85..0AEA по `[469Fh]`/`[46A0h]`:**

```asm
0A85  cmp byte ptr ds:[469Fh], 0            ; celebration_today?
0A8A  jne short 6793h                      ; if != 0 → 0A93 (path A)
0A8C  cmp byte ptr ds:[46A0h], 0            ; lottery_on?
0A91  je short 67EAh                       ; if == 0 → 0AEA (path B)

; --- path A: celebration_today || lottery_on ---
0A93  ax:bx:dx = add_random_result
0AA6  cx:si:di = 10.0 (84h:0:2000h)
0AAE  RealMul → add_random_result × 10.0
0AC9  cx:si:di = 1000.0 (8Ah:0:7A00h)
0ACC  ax:bx:dx = balance[active]
0AD1  RealDiv → balance / 1000.0
0AD9  ax:bx:dx = -1.0 (81h:0:8000h)
0AE5  call 05D0:0000                       ; AddRandomToBalance(A=10·add_random_result,
                                            ;                       B=balance/1000, C=-1.0)

; --- path B: оба выключены ---
0AEA  ax:bx:dx = balance[active]
0B05  cx:si:di = add_random_result
0B11  call 1462:0998                       ; RealSub: balance - add_random_result
0B2B  mov [di+44F2h],ax                    ; balance[active] := результат
```

**Решающие цитаты:**
- Множитель **10.0** (`84h:0:2000h`), а не 0.1 (`CD7Dh:CCCCh:4CCCh`). В `05D0:09FA..0B2B` байтов `CD7Dh:CCCCh:4CCCh` нет.
- Порог «×0.1» из §13.3 **не подтверждён** дизасмом.

**Итог C6: [FIX]**
- **Было:** «`if celebration_today || lottery_on: cost *= 0.1`».
- **Стало:** при `[469Fh]` или `[46A0h]` != 0 выполняется `AddRandomToBalance(A=10·add_random_result, B=balance/1000, C=-1.0)`; при обоих нулях — `balance[active] -= add_random_result`. Никакого ×0.1 в дизасме нет.
- Формула `add_random_result` (если она нужна — открытый вопрос 17.146): `(oil_price[active]/2)² × (1 + 10 × RandomReal)`, с константами 2.0 и 10.0.

---

## C7-часть (17.140) — семантика `[469Fh]` vs `[46A0h]` [OK]

**Все вхождения в CS 05D0:**

| Адрес | Инструкция | Роль |
|---|---|---|
| `05D0:030A` | `cmp byte ptr ds:[469Fh], 0` | читатель — ветка «подарок» |
| `05D0:0A85` | `cmp byte ptr ds:[469Fh], 0` | читатель — ветка счёта (см. C6) |
| `05D0:0BC1` | `mov byte ptr ds:[469Fh], 0` | писатель — сброс в конце PartyEveningHandler |
| `05D0:0A8C` | `cmp byte ptr ds:[46A0h], 0` | читатель — ветка счёта |

**Писателей `[46A0h]` внутри CS 05D0 нет** (только читатель 0A8C; запись — в годовом переходе, §13.Y).

**Итог C7-часть: [OK]**
- `[469Fh]` = `celebration_today`: R @030A, @0A85; W @0BC1 (=0).
- `[46A0h]` = `lottery_on`: R @0A8C; W вне CS 05D0.

---

## C8 (17.148) — порог выкупа E05 [FIX]

**Адрес:** `05D0:4BE1..4C24`.

```asm
4BE1  80bd010500     cmp byte ptr [di+501h], 0     ; wedding_pending[P]
4BE6  7403           je short 68EBh                ; если 0 → идти дальше
4BE8  e90302         jmp near ptr 6AEEh            ; иначе → 4DEE (final)
4BEB  load active
4BFA  8b85d444       mov ax,[di+44D4h]             ; oil_price[active]
4BFE  8b9dd644       mov bx,[di+44D6h]
4C02  8b95d844       mov dx,[di+44D8h]
4C06  b9721b         mov cx, 1B72h
4C09  be47ac         mov si, 0AC47h
4C0C  bfc527         mov di, 27C5h                 ; 1B72h:AC47h:27C5h
4C0F  call 1462:09A4                               ; RealMul → oil_price × K
4C17  call 1462:0E65                               ; RandomReal
4C1F  call 1462:09B4                               ; RealCompare
4C24  7203           jb short 6929h                ; if R < oil×K → продолжить
4C26  e9c501         jmp near ptr 6AEEh            ; иначе → 4DEE (final)
4C29  ...
```

**Решающая цитата:** `mov cx, 1B72h` + `mov si, 0AC47h` + `mov di, 27C5h`.

**Пересчёт по §5:** `1B72h:AC47h:27C5h` = **4e-5**, не 0.0002.

**Итог C8: [FIX]**
- **Было (формулировка + §13.1):** «порог выкупа — 0.0002».
- **Стало:** константа `1B72h:AC47h:27C5h` = **4e-5**. Условие: `RandomReal < oil_price[active] × 4e-5`.
- Порог **не 0.0002**. Значение 0.0002 в §13.1 — ошибка (несоответствие §5.1, где для этих же байтов указано 4e-5).

---

## C9 (17.149) — финал E05 [OK]

**Адрес:** `05D0:4DEE..4E5C`.

```asm
4DEE  call 1462:0E65                               ; RandomReal
4DF3  b9788d         mov cx, 8D78h
4DF6  be976e         mov si, 6E97h
4DF9  bf1203         mov di, 312h                  ; 8D78h:6E97h:0312h = 0.002
4DFC  call 1462:09B4
4E01  7307           jae short 6B0Ah               ; if R >= 0.002 → 4E0A
4E03  call far 0DB6:225Bh                          ; PlayHippodrome
4E08  eb4f           jmp short 6B59h               ; exit
4E0A  803ea20305     cmp byte ptr ds:[3A2h], 5     ; dow <= 5?
4E0F  7648           jbe short 6B59h               ; exit if dow ≤ 5
4E11  load active
4E2C  b87ccd         mov ax, 0CD7Ch
4E2F  ...            mov bx, 0CCCCh
4E32  ...            mov dx, 4CCCh                 ; CD7Ch:CCCCh:4CCCh = 0.05
4E3B  call 1462:09AA                               ; RealMul → oil_price × 0.05
4E43  call 1462:0E65                               ; RandomReal
4E4B  call 1462:09B4
4E50  7307           jae short 6B59h               ; if R >= oil×0.05 → exit
4E52  call far 0DB6:34CCh                          ; Casino
4E57  eb00           jmp short 6B59h
4E59  89ec           mov sp,bp; pop bp; retf
```

**Решающие цитаты:**
- `4DF3`: `mov cx,8D78h` + `mov si,6E97h` + `mov di,312h` → **0.002**.
- `4E2F`: `mov ax,CD7Ch` + `mov bx,CCCCh` + `mov dx,4CCCh` → **0.05**.

**Итог C9: [OK]**
- Порог ипподрома **0.002** (не 0.004), подтверждён.
- Множитель казино **0.05** (не 0.1), подтверждён.
- Условие `dow > 5` (cmp `[3A2h],5; jbe`) перед казино подтверждено (4E0A).
- Порядок: проверка `dow` идёт **после** ветки ипподрома; если `R ≥ 0.002`, но `dow ≤ 5`, — выход.

---

## Итоговая таблица «было (v7.37) → стало»

| # | Было | Стало | Статус |
|---|---|---|---|
| **C1** | «penalty_sum := …; источник oil_price — …» | `penalty_sum := oil_delivery × unit_price`; источник `unit_price` — **global_oil_price** (DS-direct, не `[di+44D4h]`) | OK |
| **C2** | `unit_price := global_oil_price / (Random(3)+2)`, `[oil/5, oil/3]` | raw `1462:0E4F`, диапазон делителя **[2..4]**, `unit_price ∈ [oil/4, oil/2]` | **FIX** |
| **C3** | «порог 0.3 @0440 и @0502 — одни байты `9A7Fh`» | @0440 = **0.3** (`9A7F:9999:1999`); @0502 = **0.005** (`7179:0A3D:23D7`), сравнение `RandomReal < oil_price[active] × 0.005` | **FIX** |
| **C4** | «цикл до 60 / 3..6» | CMR: `[468Ch] = 1..([468Dh]×60)` (60..240 итераций MusicLoop); no-CMR: `[468Ch] = 3..6`, `BeepFallback` | OK |
| **C5** | `Random(10)+6` wrapper vs raw | wrapper `0DB6:19C0`, диапазон **[7..16]** | OK |
| **C6** | `if celebration_today \|\| lottery_on: cost *= 0.1` | **×10** (`84h:0:2000h`) — не ×0.1; path A вызывает `AddRandomToBalance(A=10·arr, B=balance/1000, C=-1.0)`, path B — `balance -= arr`; `arr = (oil/2)² × (1 + 10·R)` | **FIX** |
| **C7** | — | `[469Fh]`: R @030A/@0A85, W @0BC1; `[46A0h]`: R @0A8C | OK |
| **C8** | порог выкупа E05 = 0.0002 | **4e-5** (`1B72:AC47:27C5`) | **FIX** |
| **C9** | порог ипподрома 0.002, множитель казино 0.05, `dow > 5` | подтверждено дизасмом | OK |

---

## Открытые вопросы, требующие решения

1. **17.141** — C1 закрыт (penalty_sum = oil_delivery × unit_price; источник — global_oil_price).
2. **17.142** — C2 закрыт; диапазон `[2..4]`, STATE нужно поправить.
3. **17.143** — C3 закрыт; константы **разные** (0.3 и 0.005), не одни и те же.
4. **17.139** — C4 закрыт.
5. **17.145** — C5 закрыт.
6. **17.146** — C6 закрыт с **FIX** (×10, не ×0.1).
7. **17.140** — C7 закрыт.
8. **17.148** — C8 закрыт с **FIX** (4e-5, не 0.0002).
9. **17.149** — C9 закрыт без изменений.

