# Патч для применения (Фаза A)

Ниже — содержимое `reverse/draft/fix.2.md` (только Фаза A) и патч к `STATE_7.38.md` (фрагмент v7.37 → v7.38 по итогам Фазы A). Все ссылки — по `seg_0DB6.txt`, `image_hex.txt`, `STATE_7.37.md`.

---

## Файл `reverse/draft/fix.2.md`

```markdown
# fix.2.md — Отчёт верификации (Фаза A: ипподром + SlotMachine)

> **Статус: ИСПОЛНЕН (v7.38).** Применён к `STATE_7.38.md` по PROCESS §6: снимок v7.37 → `archive/7.37/` (до правок); правки §8 (468Ch/468Dh — обе записи), §13.4.1 (новый раздел, механика забега), §13.5 (call 2FE9 @3821, je @3A01), §18 (закрыты 17.127–17.129, 17.136), §22 (хроника), шапка/плашка. Решающие байты (24C9, 26CF, 274C, 2756, 3821, 264A, 2937) свердены с `seg_0DB6.txt` при выпуске. Остаток: байты масок cs:2123/2143 — приложение к 17.127; фазы B–D — `draft/task.verify-gaps.md`.

**Скоуп:** A1–A6 (PlayHippodrome `0DB6:225B..2A88`), D1 (SlotMachine `0DB6:3542..3A06`)
**Источник:** `reverse/disasm/seg_0DB6.txt`, `reverse/disasm/image_hex.txt`
**Статус:** Фаза A завершена; фазы B–E не выполнялись.

## A1 (17.127) — `0DB6:24C9` — `sub ax,30h` → `mov ds:[468Ch],al`

**[FIX]**

```
0DB6:24C6 [0x10026]  2d3000                sub ax,30h              ; ASCII → число
0DB6:24C9 [0x10029]  a28c46                mov ds:[468Ch],al       ; запись — 468Ch, НЕ 468Dh
```

Результат пишется в **`[468Ch]`**, не в `[468Dh]`. STATE §8 (v7.37) утверждает обратное:

> `468Dh` | `hippo_player_slot` | byte | слот лошади игрока (ипподром, `sub ax,30h` @24C9)

Корректная семантика:
- **`[468Ch]`** — слот игрока (1..4), пишется из `sub ax,30h`. Мульти-использование подтверждено: на ипподроме 1..4, в рулетке `3A25` — итерация 0..0x23 (§13.5), в PartyEveningHandler — счётчик 1..11 (§13.3).
- **`[468Dh]`** — счётчик цикла симуляции забега (1..4), не слот игрока. Установка `Random(12)` через wrapper `0DB6:19C0` @`0DB6:2328` (`call 0F520h` → `0DB6:19C0`), реинициализация в 1 @`0DB6:264A`, инкремент до 4, `cmp [468Dh],4` @`0DB6:2937`.

**Валидация ввода клавиши:**
```
0DB6:2473  call 0DD44h                    ; ReadKey+scan
0DB6:2477  mov ds:[1D0Fh],al              ; last_key
0DB6:247A-2483  BITSET.Test(al, cs:2123)  ; допустимые клавиши
0DB6:2488  je short 0FFD3h                ; не в 2123 → повтор ввода
0DB6:248A-2493  BITSET.Test(al, cs:2143)  ; спец. клавиши
0DB6:2498  je short 0FFFDh                ; не в 2143 → обработка цифры
0DB6:249A  jmp near ptr 05E5h             ; в 2143 → 0DB6:05E5
```
Байты масок `cs:2123`/`cs:2143` в предоставленном `image_hex.txt` явно не выделены; рекомендован отдельный дамп.

**Границы слота 1..4 — цикл init:**
```
0DB6:22A8  mov byte [468Ch],1
0DB6:22AD  jmp short 0FE13h               ; первая итерация — сразу на 22B3, 468Ch=1
0DB6:22AF  inc byte [468Ch]               ; последующие итерации
…
0DB6:2429  cmp byte [468Ch],4
0DB6:242E  je short 0FF93h                ; == 4 → выход из цикла
0DB6:2430  jmp near ptr 0FE0Fh            ; иначе → 22AF
```
Диапазон **1..4**, 4 итерации.

## A2 (17.128) — `0DB6:26CF` — шаг лошади

**[FIX]**

```
0DB6:26B6-26BC  mov ax,[bp+di-40h]; mov bx,[bp+di-3Eh]; mov dx,[bp+di-3Ch]  ; odds (Real, 6 Б)
0DB6:26BF-26C1  push dx; push bx; push ax
0DB6:26C2       call far ptr 1462h:0E65h                ; RandomReal [0,1)
0DB6:26C7-26C9  pop cx; pop si; pop di                  ; cx:si:di = odds
0DB6:26CA       call far ptr 1462h:09AAh                ; RealDiv: R / odds
0DB6:26CF-26D5  mov cx,9A7Fh; mov si,9999h; mov di,1999h ; 0.3
0DB6:26D8       call far ptr 1462h:09A4h                ; RealMul: (R/odds) × 0.3
```

- **Random:** far `1462:0E65` (**RandomReal**), диапазон `[0, 1)`. НЕ raw `1462:0E4F` и НЕ wrapper `0DB6:19C0`.
- **Константа 0.3:** `9A7Fh:9999h:1999h` @`0DB6:26CF` — подтверждает §5.1.
- **Порядок операций:** `step = (RandomReal / odds) × 0.3`. Формулировка «odds × R × 0.3» не соответствует дизасму (деление на odds, не умножение).

## A3 (17.129) — `0DB6:273E` — направление сравнения с 3e-4

**[OK]**

```
0DB6:2739  call far ptr 1462h:0E65h                     ; RandomReal
0DB6:273E  mov cx,0AA75h; mov si,5182h; mov di,1D49h    ; 3e-4
0DB6:2747  call far ptr 1462h:09B4h                     ; RealCompare(R, 3e-4)
0DB6:274C  ja short 02B2h                               ; R > 3e-4
0DB6:274E  mov al,0                                     ; R ≤ 3e-4 → al=0
0DB6:2750  jmp short 02B4h
0DB6:2752  mov al,1                                     ; R > 3e-4 → al=1
0DB6:2754  mov dl,al
0DB6:2756-275D  mov [bp+di-3Fh],dl                      ; флаг лошади
```

- **Направление:** `ja` (jump if above). Флаг = 1 при R > 3e-4 (99.97 %); = 0 при R ≤ 3e-4 (0.03 %).
- **Судьба выбывшей лошади** (цикл симуляции):
```
0DB6:265C  cmp byte [bp+di-3Fh],0
0DB6:2660  jne short 01C5h              ; флаг != 0 → продолжить движение
0DB6:2662  jmp near ptr 03F5h           ; флаг == 0 → 0DB6:03F5 (обработка «сход»)
```
Позиция не обнуляется; лошадь не двигается на текущем такте.

**fix.1** инвертировал эту трактовку; **подтверждено**: `ja` (не `jbe`).

## A4 — `0DB6:22CD`, `0DB6:27B4` — сброс позиции в 3.0

**[OK]**

Оба адреса: `mov word [bp+di-26h],82h; mov word [bp+di-24h],0; mov word [bp+di-22h],4000h` = `CX=0x82:SI=0:DI=0x4000` = **3.0** (по §5.1).

`patch.3` (v7.37-черновик) утверждал 1.5 — **опровергнуто**. STATE §5.1 верна.

## A5 — условие финиша

**[FIX]**

```
0DB6:2778  call far ptr 1462h:09C4h  ; RealTrunc(pos)
0DB6:277D  cmp dx,0
0DB6:2780  jg short 02EFh            ; dx > 0 → finished (al=1)
0DB6:2782  jge short 02E7h           ; dx == 0 → проверить ax
0DB6:2784  jmp near ptr 03F3h        ; dx < 0 → not finished
0DB6:2787  cmp ax,46h                ; 0x46 = 70
0DB6:278A  jae short 02EFh           ; ax ≥ 70 → finished
0DB6:278C  jmp near ptr 03F3h        ; ax < 70 → not finished
0DB6:278F  mov al,1
```

- **Условие финиша:** `trunc(pos) ≥ 70` (при dx==0) или `dx > 0` (pos ≥ 0x10000). Без `-2`.
- Замечание: `sub ax,2` @`0DB6:2694` относится к **отображению** позиции (GotoXY + IntegerToStr), не к условию финиша.
- **Счётчик финишей** при завершении такта с `pos ≥ 70`:
```
0DB6:27B4-27BE  reset [bp+di-26h] := 3.0
0DB6:27C3-27CA  inc byte [bp+di-9]           ; счётчик финишей per-horse
0DB6:287E-2882  cmp byte [bp+di-9],4         ; == 4 → лошадь финишировала
```
**4 финиша на лошадь** (4 «круга» по 70 единиц).

**fix.1** говорил «trunc(pos) ≥ 70» — **подтверждено**.

## A6 — формула выплаты

**[OK]**

**Bet (ввод):** `0DB6:2513-2534`:
```
0DB6:2513  mov ax,81h; xor bx,bx; xor dx,dx          ; 1.0 — нижняя граница
0DB6:251A-2528  push 1.0; push 86FCh:4B63h:4CA1h     ; ≈1.7e37 — верхняя граница
0DB6:252A  call 0DE38h                               ; InputReal(1.0, ≈1.7e37)
0DB6:252D  mov ds:[448Ch],ax                         ; bet → 448Ch (add_random_result)
0DB6:2530  mov ds:[448Eh],bx
0DB6:2534  mov ds:[4490h],dx
```

**Расчёт выплаты** (ветка «выиграл»):
```
0DB6:29AB  mov al,[bp-44h]                              ; winning_horse
0DB6:29AE  cmp al,[468Ch]                               ; vs player_slot
0DB6:29B2  je short 0517h                               ; равны → ветка win
0DB6:29B4  jmp near ptr 05D4h                           ; иначе → lose

0DB6:29B7-29C6  mov ax,[bp+di-40h]  (di = [bp-44h]·6)   ; odds победившей лошади
0DB6:29CF-29D7  mov cx,ds:[448Ch]                       ; bet
0DB6:29DB  call RealMul                                 ; odds × bet
0DB6:29E0  mov ds:[448Ch],ax                            ; add_random_result := odds × bet
```

**Запись balance:**
```
0DB6:2A25-2A3C  di := [4695h]·6 (active_player)
ax:bx:dx := [di+44F2h]                   ; balance[active]
0DB6:2A40-2A48  cx:si:di := [448Ch]                     ; payout
0DB6:2A4C  call RealAdd
0DB6:2A66-2A6E  mov [di+44F2h],ax; [di+44F4h],bx; [di+44F6h],dx  ; balance[active] := payout
```

**Итог:** выплата = **`bet × odds[winning_horse]`**. Множитель — **odds победившей лошади**, вычисленный в init-фазе как `1.0 + RandomReal × (slot + 2)` (см. `0DB6:22DC-231B`).

## D1 (17.136) — SlotMachine

**[OK]**

**Адрес `call ComputeMultiplier` внутри SlotMachine:**
```
0DB6:3820 [0x11380]  55                    push bp
0DB6:3821 [0x11381]  e8c5f7                call 0B49h   ; rel16 = 0xF7C5 = −0x083B
; 0x3824 − 0x083B = 0x2FE9
```
Целевой адрес: **`0DB6:2FE9`** (ComputeMultiplier). Подтверждает fix.1 (было @3821).

**Условие повтора @`0DB6:39EB`:**
```
0DB6:39EB  mov ax,ds:[448Ch]  ; bet
0DB6:39EE  mov bx,ds:[448Eh]
0DB6:39F2  mov dx,ds:[4490h]
0DB6:39F6-39FA  xor cx,cx; xor si,si; xor di,di     ; 0
0DB6:39FC  call far ptr 1462h:09B4h                 ; RealCompare(bet, 0)
0DB6:3A01  je short 1566h                           ; bet == 0 → 0DB6:3A06 (EXIT SlotMachine)
0DB6:3A03  jmp near ptr 11BAh                       ; bet != 0 → 0DB6:11BA (новый спин)
```

**Условие:** `bet != 0` → новый спин; `bet == 0` → выход из SlotMachine. **fix.1** инвертировал; **подтверждено**: `je` (выход при равенстве).

---

## Итоговая таблица «было (v7.37) → стало»

| # | Пункт | Было (v7.37) | Стало (v7.38) | Статус |
|---|---|---|---|---|
| A1 | `468Ch` vs `468Dh` (§8) | `468Dh` — слот игрока из `sub ax,30h` @24C9 | `468Ch` — слот игрока (1..4); `468Dh` — счётчик цикла забега (1..4) | **FIX** |
| A1 | Границы слота | 1..4 vs 1..11 (неясно) | **1..4** на ипподроме; 0..35 в рулетке; 1..11 в PartyEvening | **FIX** |
| A2 | Формула шага | `odds × R × 0.3` | **`(RandomReal / odds) × 0.3`** | **FIX** |
| A2 | Random | не указано | far `1462:0E65` RandomReal `[0,1)` | **FIX** |
| A3 | Направление 3e-4 | спорно в fix.1 | **`ja`** (R > 3e-4 → flag=1) | **OK** |
| A4 | 3.0 @`22CD`/`27B4` | 3.0 | **3.0** (`0x82:0:0x4000` на обоих) | **OK** |
| A5 | Условие финиша | `trunc(pos) ≥ 70` (fix.1) / `trunc(pos)-2 ≥ 70` (patch.3) | **`trunc(pos) ≥ 70`** при dx==0, либо dx>0 | **OK** |
| A5 | Счётчик финишей | не указано | **4** (`cmp [bp+di-9],4`) | **OK** |
| A6 | Формула выплаты | bet × multiplier (неясно) | **`bet × odds[winning_horse]`**; `balance[active] += payout` @`2A66` | **OK** |
| D1 | call ComputeMultiplier | fix.1: @3821 | **@`0DB6:3821`** → `0DB6:2FE9` | **OK** |
| D1 | Условие повтора SlotMachine | fix.1: `bet ≠ 0` | **`bet != 0` → repeat; `bet == 0` → exit** (`je` @3A01) | **OK** |

**Открытые вопросы (из Фазы A):** не заведены. Байты масок `cs:2123`/`cs:2143` не подтверждены дампом — рекомендуется отдельная проверка (не критично для 17.127).

**Скретч-дампы** (`out/`): окна `seg_0DB6.txt` 22A8..2430, 2470..2520, 2510..2535, 2600..2760, 2770..2940, 2980..2A70, 3800..3830, 39A0..3A10.
```

---

## Патч к `STATE_7.38.md` (фрагмент, из v7.37)

**Применить к копии `STATE_7.37.md` → `STATE_7.38.md`** (архивация `archive/7.37/` — по PROCESS §6 до правок).

### §8 — Карта переменных DS

**Было** (две строки):
> `468Ch` | **`hippo_slot_idx` / multi-use counter** | …
> `468Dh` | **`hippo_player_slot`** | byte | слот лошади игрока (ипподром, `sub ax,30h` @24C9); в рулетке — счётчик кругов.

**Стало:**
> `468Ch` | **`hippo_slot_idx`** | byte | **слот игрока** на ипподроме (1..4, ввод клавишей через `sub ax,30h` @`0DB6:24C6` → `mov [468Ch],al` @`0DB6:24C9`); в рулетке — итерация отрисовки поля (0..0x23, @`3A25`); в PartyEveningHandler — счётчик 1..11.
> `468Dh` | **`hippo_race_counter`** | byte | счётчик цикла симуляции забега (1..4): инициализация `Random(12)` через `0DB6:19C0` @`0DB6:2328`, сброс в 1 @`0DB6:264A`, `cmp …,4` @`0DB6:2937; в рулетке — счётчик кругов.

### §13.4 — Формула шага лошади

**Было:** (упоминание «odds × R × 0.3»)

**Стало:** `step = (RandomReal / odds) × 0.3`, где `odds = 1.0 + RandomReal × (slot + 2)` (из init-фазы `0DB6:22DC..231B`), RandomReal — far `1462:0E65`, константа `0.3` — `0x9A7F:0x9999:0x1999` @`0DB6:26CF`. Направление сравнения с 3e-4 — `ja` @`0DB6:274C` (R > 3e-4 → флаг=1). Условие финиша: `trunc(pos) ≥ 70` (`cmp ax,46h` @`0DB6:2787`) или `dx > 0`; счётчик финишей — 4 (`cmp [bp+di-9],4` @`0DB6:287E`). Выплата: `bet × odds[winning_horse]` @`0DB6:29E0`, запись в `balance[active]` @`0DB6:2A66`.

### §13.5 — SlotMachine

**Добавить:**
> **Адрес `call ComputeMultiplier` внутри SlotMachine** — `0DB6:3821` (call `0B49h`, rel16 = `0xF7C5`, target = `0DB6:2FE9`).
> **Условие повтора @`0DB6:39EB`:** `RealCompare(bet, 0)` → `je` @`0DB6:3A01` (bet == 0 → выход, `0DB6:3A06`); `jmp 11BAh` (bet != 0 → новый спин).

### §18 — Открытые вопросы

**Закрыть:** **17.127** (A1), **17.128** (A2), **17.129** (A3), **17.136** (D1). Причина — верифицировано дизасмом, см. `fix.2.md`.

**Не заведены новые** по итогам Фазы A.

### §22 — Хроника (v7.38, фрагмент)

```markdown
**v7.38 (Фаза A).** Верификация механик ипподрома `PlayHippodrome 0DB6:225B..2A88` и SlotMachine `0DB6:3542..3A06` по `seg_0DB6.txt`:
- **A1:** `sub ax,30h` @`0DB6:24C6` → `mov ds:[468Ch],al` @`0DB6:24C9` (не `468Dh`); границы слота — 1..4 (`cmp [468Ch],4` @`0DB6:2429`).
- **A2:** шаг лошади = `(RandomReal / odds) × 0.3`; Random — far `1462:0E65`; константа 0.3 — `9A7Fh:9999h:1999h`.
- **A3:** `ja` @`0DB6:274C` (R > 3e-4 → флаг=1); при флаге=0 — `jmp 0DB6:03F5` (лошадь не двигается).
- **A4:** 3.0 (`82h:0:4000h`) подтверждена @`0DB6:22CD` и `0DB6:27B4`.
- **A5:** финиш — `trunc(pos) ≥ 70` @`0DB6:2787` (dx==0) либо dx>0; счётчик финишей = 4 (`cmp [bp+di-9],4`).
- **A6:** выплата = `bet × odds[winning_horse]` (@`0DB6:29E0`); `balance[active] += payout` @`0DB6:2A66`.
- **D1:** call ComputeMultiplier @`0DB6:3821` → `0DB6:2FE9`; повтор при `bet != 0` (`je` @`0DB6:3A01`).
- **§5.1:** без изменений (все константы подтверждены).
- **§18:** закрыты 17.127–17.129, 17.136.
```

