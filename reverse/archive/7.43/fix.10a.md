# fix.10a — пакет A1–A4 (E05 / ресторан / E30 / GenerateCarAndHouseAssets)

**Роль:** re-engineer. **Скоуп:** `reverse/REVISE_TASKS_7.43.md`, секция A, пункты A1–A4 (17.156–17.159). **Целевой выпуск:** v7.44.
**Скиллы:** `caveman` (ultra) — активирован. `re-engineer` — **недоступен** (skill not found), роль применена чтением канона `reverse/agents/roles/re-engineer.md`.
**Источник:** `disasm/seg_05D0.txt`, `disasm/seg_0DB6.txt` (read-only); скретч — `reverse/out/w2a1-*.txt`.
**Ловушка 1.23 учтена:** near-цели в дампе печатаются как image-offset `(cs<<4)+real`; для CS 05D0 реальный ofs = напечатанное − `0x5D00`. Все ветвления ниже приведены к реальным адресам (напр. `jmp 0AAEEh` = `4DEE`).

---

## A1 — E05: формула выкупа жены — вердикт **[FIX]**

**Ветка:** порог — `oil_price[P] × 4e-5`; при `RandomReal < порога` и `ransom_refused == 0` → диалог выкупа.
Решающие байты:

```
4BE1  803e... (cmp [di+501h],0)          ; wedding_pending
4BFA..4C02  mov ax/bx/dx,[di+44D4h..]    ; oil_price[P]  (di = active×6)
4C06  b9721b  mov cx,1B72h
4C09  be47ac  mov si,0AC47h
4C0C  bfc527  mov di,27C5h               ; 1B72h:AC47h:27C5h = 4e-5 (порог)
4C0F  call far 1462:09A4                 ; RealMul(oil_price, 4e-5)
4C17  call far 1462:0E65                 ; RandomReal
4C1F  call far 1462:09B4                 ; RealCompare
4C24  7203 jb →4C29                      ; R < 4e-5 → продолжить
4C29..4C35  cmp [di+4EFh],0 ; je →4C3A   ; ransom_refused == 0 → выкуп
```

**Формула (ветка 4C3A..4CEA):**

```
ransom[P] = (balance[P] + deposits_sum[P]) / 10 × RandomReal + balance[P] / 1000
```

С адресами всех переменных:

```
4C5B  mov ax/bx/dx,[di+3FFAh]  ; deposits_sum[P]  [3FFAh+P×6], di = active×6
4C67  mov cx=84h, si=0, di=2000h ; 10.0 (84h:0:2000h)
4C6F  call far 1462:09AA           ; RealDiv → deposits_sum/10
4C86  mov ax/bx/dx,[di+44F2h]  ; balance[P]  [44F2h+P×6]
4C92  mov cx=84h, si=0, di=2000h ; 10.0
4C9A  call far 1462:09AA           ; RealDiv → balance/10
4CA2  call far 1462:0992           ; RealAdd → (balance+deposits_sum)/10
4CAA  call far 1462:0E65           ; RandomReal
4CB2  call far 1462:09A4           ; RealMul → (balance+deposits_sum)/10 × R
4CC9  mov ax/bx/dx,[di+44F2h]  ; balance[P]
4CD5  mov cx=8Ah, si=0, di=7A00h ; 1000.0 (8Ah:0:7A00h)
4CDD  call far 1462:09AA           ; RealDiv → balance/1000
4CE5  call far 1462:0992           ; RealAdd → ransom
4CEA  mov ds:[448Ch..4490h],ax/bx/dx   ; ransom → [448Ch..4490h]
```

**Списание:** `4DAE..4DE8`: `balance[44F2h] := balance − [448Ch..4490h]` (`RealSub 1462:0998 @4DC6`).
**Источники:** `balance[P]` (`44F2h+P×6`) и `deposits_sum[P]` (`3FFAh+P×6`). **`oil_price` в начислении НЕ участвует** (только в пороге 4e-5).

**Закрытие 17.148:** формула делегирована сюда и теперь дана; 17.148 закрывается полностью.
**Битая ссылка §13.4** («формула — 17.138»): 17.138 — шаблоны реелов казино (закрыт v7.41). Заменить на **17.156**.

### S1 (fix.12a) — спор по строкам «Молодец!» — **решение: строки ВНУТРИ E05**

Ветка согласия проходит `4D83 cmp [di+4EFh],0; je →4D8D`; `4D8D bf9e19 mov di,199Eh` = `cs:199F` «Молодец!» (strings.txt: `X:05d0:4d8d`), `4D92 bfa719 mov di,19A7h` = «Ты себя спас от больших неприятностей!». Адреса `4D8D/4D92` лежат **внутри тела E05** `4BDA..4DEE`, безусловно исполняются на ветке успешного выкупа. **§13.1-утверждение «ошибочная привязка patch.3» — неверно**: строки действительно выводятся в E05 (как финальный аккорд диалога выкупа). Статус S1 → **снят (не спорно)**.

---

## A2 — ресторан: формула `oil_delivery[P]` — вердикт **[FIX]**

**Диапазон** `05D0:0584..076A`. `unit_price = [3AAh..3AEh]` (= `global_oil_price / (Random(3)+2)`, §13.3 @0550).

```
0584..0593  mov ax/bx/dx,[di+44D4h..]    ; oil_price[P]
059F  mov cx=8Bh, si=0, di=7A00h          ; 2000.0 (8Bh:0:7A00h)
05A7  call far 1462:09A4                   ; oil_price × 2000
05AF  call far 1462:0E65                   ; RandomReal R1
05B7  call far 1462:09A4                   ; oil_price × 2000 × R1
05CE  mov ax/bx/dx,[di+44D4h..]           ; oil_price[P]
05DA  mov cx=8Ah, si=0, di=7A00h          ; 1000.0 (8Ah:0:7A00h)
05E2  call far 1462:09A4                   ; oil_price × 1000
05EA  call far 1462:0992                   ; RealAdd → oil_price×(1000 + 2000×R1)
0604  store [di+3D4h..3D8h]                ; oil_delivery[P] := base
; проверка платёжеспособности:
061F  mov ax/bx/dx,[di+44F2h..]           ; balance[P]
063D  mov ax/bx/dx,[di+3D4h..]            ; oil_delivery[P]
0649  mov cx/si/di = ds:[3AAh..3AEh]      ; unit_price
0655  call far 1462:09A4                   ; oil_delivery × unit_price
065D  call far 1462:09B4                   ; RealCompare( oil_delivery×unit_price , balance )
0662  7703 ja →0667                        ; если > balance → пересчёт по балансу
0664  e99d00 jmp →0704                      ; иначе оставить base
; пересчёт (0667..0700):
0676  mov ax/bx/dx,[di+44F2h..]           ; balance[P]
0685  call far 1462:0E65                   ; RandomReal R2
0692  mov cx=82h, si=0, di=4000h           ; 3.0 (82h:0:4000h)
069A  call far 1462:09AA                   ; balance × R2 / 3
06B1  mov ax/bx/dx,[di+44F2h..]           ; balance[P]
06BD  mov cx=86h, si=0, di=4800h           ; 50.0 (86h:0:4800h)
06C5  call far 1462:09AA                   ; balance / 50
06CD  call far 1462:0992                   ; RealAdd → balance×(R2/3 + 1/50)
06D2  mov cx/si/di = ds:[3AAh..3AEh]       ; unit_price
06DE  call far 1462:09AA                   ; / unit_price
06F8  store [di+3D4h..3D8h]                ; oil_delivery[P] := …
; кламп нуля:
0713  mov ax/bx/dx,[di+3D4h..]            ; oil_delivery[P]
0725  call far 1462:09B4                   ; RealCompare(oil_delivery, 0.0)
072A  7521 jne →074D                        ; != 0 → дальше
073B  mov word [di+3D4h],81h; [di+3D6h]:=0; [di+3D8h]:=0   ; oil_delivery := 1.0
```

**Формула:**

```
unit_price = [3AAh..3AEh]                       ; = global_oil_price/(Random(3)+2)
base       = oil_price[P] × (1000 + 2000×RandomReal)
if base × unit_price > balance[P]:
    oil_delivery[P] = balance[P] × (RandomReal/3 + 1/50) / unit_price
else:
    oil_delivery[P] = base
if oil_delivery[P] == 0: oil_delivery[P] := 1.0
```

Адреса: `oil_price[P]` `[di+44D4h]`, `balance[P]` `[di+44F2h]`, `unit_price` `[3AAh..3AEh]`, `oil_delivery[P]` `[di+3D4h..3D8h]` (`di = active×6`), `penalty_sum` `[4492h..4496h]`.

**Связь с `penalty_sum` (`4492h`):** `@0914 RealMul(oil_delivery × unit_price)` → `@0919 mov ds:[4492h],ax` (W); read `@093F..0947` → `@094B RealSub` → `balance := balance − penalty_sum` (`@0965`). `penalty_sum = oil_delivery × unit_price` (fix.13/D6 подтверждён).

**Битая ссылка §13.3** («формула 17.136»): 17.136 = SlotMachine (закрыт v7.38). Заменить на **17.157**.

---

## A3 — E30: порог «Никого нет дома» — вердикт **[FIX]**

**Развилка — НЕ `RandomReal < ?`, а детерминированное условие.** Порога-вероятности нет.

```
44F6  803e8c4607  cmp byte ptr ds:[468Ch],7        ; счётчик введённых цифр == 7 ?
4500  b007        mov al,7 ; push ax
4503  call far 0DB6:19C0                            ; wrapper Random(7) → [1..7]
450A  050200      add ax,2                          ; slot ∈ [3..9]
450D  a28c46      mov ds:[468Ch],al                 ; [468Ch] := slot
...
4640  803e8c4607  cmp byte ptr ds:[468Ch],7
4645  7719        ja →4660                          ; slot > 7  → «Никого нет дома»
4647  mov ax/bx/dx,ds:[44B0h..]                     ; deal_total
4652  b98100 31f6 31ff  mov cx=81h, si=0, di=0      ; 1.0 (81h:0:0)
4659  call far 1462:09B4                            ; RealCompare(deal_total, 1.0)
465E  7315        jae →4675                          ; deal_total ≥ 1.0 → сделка идёт
4660  bfd10b      mov di,0BD1h                       ; «Секретарь»
4665  bfaf16      mov di,16AFh                       ; cs:16B0 «Никого нет дома»  (strings X:05d0:4665)
```

**Вердикт:** условие ветки = **`(slot > 7) OR (deal_total < 1.0)`**, где `slot = Random(7) + 2 ∈ [3..9]`, `deal_total ∈ [44B0h..44B4h]`.
**Единственный Random развилки — wrapper `0DB6:19C0` (диапазон `[1..7]`, push `7` @4500); RandomReal — нет.**
`P(slot > 7) = P(slot ∈ {8,9}) = 2/7 ≈ 0.286`; вторая ветвь вероятностна через `deal_total`.
Прочие Random в теле: `45E4 RandomReal` (partial сделки), `4A5E RandomReal < 0.1` (`CD7Dh:CCCC:CCCC` → больница, `[di+3BDh] := Random(7)+7`). К «Никого нет дома» не относятся.

**Реклассификация 17.85:** это **механика** (вероятность исхода сделки E30), не UI-эффект. Формулировка — в «Готовых фрагментах» (в).
**Обновления:** §5.1 (новая константа 1.0 для сравнения `deal_total` — либо указание «сравнение с 1.0, `81h:0:0`, `@4652`»); §13.1 (замена «`RandomReal < ?`» на детерминированное условие).

---

## A4 — GenerateCarAndHouseAssets — вердикт **[FIX]**

**Вход** `0DB6:0FD1..12F0`. `oil_price[P] = [di+44D4h]`.

```
threshold = trunc( oil_price[P] / 20.0 ) + 6        ; 20.0 = 85h:0:2000h @0FFA; +6 @100C
0DB6:1015..101C  if threshold > 11: threshold := 11  ; clamp ≤ 11
0DB6:1021..103D  if cars[P]  > threshold: threshold := cars[P]   ; [di+4878h]
0DB6:1040..105C  if rooms[P] > threshold: threshold := rooms[P]  ; [di+487Eh]
для i = 1 .. threshold:
    if i < 8:  K = 1.0                             ; 81h:0:0  @107F
    else:      K = 1.0 + RandomReal                ; @1090..109C
    car_value_by_level[i]   := trunc( K × ( 7000·i + 3000·(i−1)·R2 + 1500·R1·i ) )
    house_value_by_level[i] := trunc( K × 800·R3 × ( 1000·i + 800·(i−1)·(R4+1) ) / 3 )
    3FF3h + i := 0
car_value   := car_value_by_level[cars[P]]    ; 0DB6:127A..12AD
house_value := house_value_by_level[rooms[P]]  ; 0DB6:12B1..12E9
```

R1..R4 — независимые `RandomReal` (far `1462:0E65`); `trunc` — `1462:09C4`; `IntToReal` — `1462:09B8`.
Адреса и константы (точные `mov cx/si/di`):

| Величина | Адрес байтов | Значение |
|---|---|---|
| `K=1.0` (i<8) | `107F c746f48100` | `81h:0:0` |
| `K=1.0+R` (i≥8) | `1090 call 0E65; 1095 b98100 31f6 31ff; 109C call 0992` | 1.0 + RandomReal |
| 3000.0 | `10C4 b98c00… bf803b` / `1103` | `8Ch:0:3B80h` |
| 2.0 | `10DF b98200 31f6 31ff` | `82h:0:0` |
| 7000.0 | `1123 b88d00 31db bac05a` | `8Dh:0:5AC0h` |
| 800.0 | `11A5 b98a00 31f6 bf0048` / `11CA` | `8Ah:0:4800h` |
| 1000.0 | `11EA b88a00 31db ba007a` | `8Ah:0:7A00h` |
| 3.0 | `1218 b98200 31f6 bf0040` | `82h:0:4000h` |
| 20.0 (порог) | `0FFA b98500 31f6 bf0020` | `85h:0:2000h` |

**Было/стало:** прежняя запись §10 «`K = 129.0 + RandomReal() × …`» — **ошибка**: фактически `K = 1.0` (i<8) / `K = 1.0+RandomReal` (i≥8). Формулы `f(K,i)` восстановлены полностью (таблица уровень→формула; конкретные значения случайны, зависят от R1..R4).

**Связи:** `car_value_by_level` — `45E4h + i×6` (di = i×6), `house_value_by_level` — `4626h + i×6`; `3FF3h[idx]` — флаг «сломана модель» (сброс `@1265`); `DS:16F8 + cars×13` (проверка наличия машины, `0AB6:4616/78E2`) и пороги `0AB6:9E36..9EB8` — это `RealToStr`/формат (данные), не часть генератора.

**Этап 25** объявлен ✅ (v7.29) без этой формулы → **переоткрыть и закрыть заново** формулировкой в «Готовых фрагментах» (г).

---

## Готовые фрагменты для выпуска v7.44

### (а) §13.4 + §5.1 — формула выкупа E05

Замена строки в §13.4 (`### 13.4 E05-финал...`), блок `4C3A..4C4C`:

```diff
-4C3A..4C4C  диалог выкупа + баланс (формула — 17.138)
+4C3A..4CEA  диалог выкупа + начисление (формула — 17.156)
+  ransom[P] = (balance[P] + deposits_sum[P])/10 × RandomReal + balance[P]/1000
+  balance[P] := balance[P] − ransom[P]        ; [448Ch..4490h] → RealSub @4DC6 → @4DE0
+  ; deposits_sum[3FFAh+P×6] @4C5B; balance[44F2h+P×6] @4C86/@4CC9; 10.0=84h:0:2000h; 1000.0=8Ah:0:7A00h
+  ; порог входа: oil_price[P]×4e-5 @4C06..4C0C; диалог «Молодец!» cs:199F @4D8D — ВНУТРИ E05 (S1 снят)
```

В §5.1 (реестр констант) добавить строки (если 1000.0/10.0/3.0/50.0 отсутствуют):

```
| 1000.0 | `0x8A:0:0x7A00` | `05D0:4CD5` — делитель balance в выкупе E05 (17.156); также `0DB6:3DBA` |
| 10.0 | `0x84:0:0x2000` | `05D0:4C67`/`4C92` — делитель (balance+deposits_sum)/10 в выкупе E05 (17.156) |
| 4e-5 | `0x1B72:0xAC47:0x27C5` | `05D0:4C06` — порог выкупа E05 (уже есть; подтверждено) |
```

### (б) §13.3 + §8 — формула `oil_delivery`

Замена строки в §13.3:

```diff
-0584  oil_delivery[P] := f(balance, unit_price)        ; формула 17.136
+0584  base := oil_price[P] × (1000 + 2000×RandomReal)  ; 1000.0=8Ah:0:7A00h @05DA; 2000.0=8Bh:0:7A00h @059F
+      if base × unit_price > balance[P]:                ; unit_price = [3AAh..3AEh]; compare @065D
+          oil_delivery[P] := balance[P] × (RandomReal/3 + 1/50) / unit_price  ; 3.0=82h:0:4000h; 50.0=86h:0:4800h
+      else: oil_delivery[P] := base
+      if oil_delivery[P] == 0: oil_delivery[P] := 1.0   ; @073B
+      ; формула 17.157
```

В §8 строка `oil_delivery[P]`:

```
| `3D4h + P×6` | `oil_delivery[P]` | Real | объём нефти; W @05D4..060C/@06F8..0700/@073B, R @063D/@0713; penalty_sum = oil_delivery × unit_price @0914→[4492h]@0919 |
```

### (в) §13.1 + §5.1 — порог E30 + реклассификация 17.85

Замена строки в §13.1 (E30, «Развилка»):

```diff
-- Правильный, `RandomReal < ?` → `cs:16AF`/`cs:16B0` «Никого нет дома» → выход (17.85).
+- Правильный, `(slot > 7) || (deal_total < 1.0)` → `cs:16AF`/`cs:16B0` «Никого нет дома» → выход (17.158).
+  slot = Random(7)+2 ∈ [3..9] (wrapper 0DB6:19C0, push 7 @4500); `ja @4645`; deal_total=[44B0h..44B4h], cmp с 1.0 @4652..4659.
```

§5.1 — добавить:

```
| 1.0 | `0x81:0:0` | `05D0:4652` — порог «сделка идёт» в развилке E30 (deal_total ≥ 1.0); также `0DB6:2513` |
```

Реклассификация 17.85 (§18):

```diff
-| **17.85** | `05D0:4665` — развилка E30 | Вне скоупа выпуска v7.37 (триггер «Никого нет дома» — UI-эффект); остаётся плановым |
+| **17.85** | `05D0:4660..4672` — развилка E30 | **Механика** (не UI): вероятность исхода сделки — ветка «Никого нет дома» при `slot>7` (P=2/7) ИЛИ `deal_total<1.0`; закрыта v7.44 (17.158) |
```

### (г) §10 — генератор активов + правка Этапа 25

Подраздел `### GenerateCarAndHouseAssets [0DB6:0FD1..12F0]` заменить блок на:

```
threshold = trunc(oil_price[active] / 20.0) + 6      ; 20.0 = 85h:0:2000h @0FFA; +6 @100C
threshold = min(threshold, 11)                        ; @1015..101C
threshold = max(threshold, cars[active], rooms[active])
для i = 1..threshold:
   K = 1.0                    при i < 8                ; 81h:0:0 @107F
   K = 1.0 + RandomReal       при i ≥ 8                ; @1090..109C
   car_value_by_level[i]   := trunc( K × ( 7000·i + 3000·(i−1)·R2 + 1500·R1·i ) )
                             ; 7000.0=8Dh:0:5AC0h; 3000.0=8Ch:0:3B80h; 2.0=82h:0:0 (@10E6)
   house_value_by_level[i] := trunc( K × 800·R3 × ( 1000·i + 800·(i−1)·(R4+1) ) / 3 )
                             ; 800.0=8Ah:0:4800h; 1000.0=8Ah:0:7A00h; 3.0=82h:0:4000h
   3FF3h + i := 0                                     ; @1265
car_value   := car_value_by_level[cars[active]]        ; @127A..12AD
house_value := house_value_by_level[rooms[active]]     ; @12B1..12E9
```

Правка §1 (паспорт этапов):

```diff
-| 25. Пороги авто/домов | ✅ (v7.29: `GenerateCarAndHouseAssets`) |
+| 25. Пороги авто/домов | ✅ (v7.44, переоткрыт и закрыт заново: полные формулы `f(K,i)` для `car_value_by_level`/`house_value_by_level` — §10; было ошибочно «K = 129.0 + RandomReal») |
```

### (д) §18 — новые 17.156–17.159 и статусы старых

Новые записи (§18):

```
| **17.156** | В | `05D0:4C3A..4CEA` | E05: формула выкупа жены — закрыта v7.44: ransom[P] = (balance[P]+deposits_sum[P])/10 × RandomReal + balance[P]/1000; balance[44F2h], deposits_sum[3FFAh], 10.0=84h:0:2000h @4C67/@4C92, 1000.0=8Ah:0:7A00h @4CD5; списание balance @4DC6..4DE0 |
| **17.157** | В | `05D0:0584..076A` | Ресторан: oil_delivery[P] = oil_price[P]×(1000+2000×R1); при base×unit_price>balance[P] → balance×(R2/3+1/50)/unit_price; 0→1.0; unit_price=[3AAh..3AEh]; penalty_sum=oil_delivery×unit_price→[4492h]@0919 |
| **17.158** | В | `05D0:4500..4672` | E30 «Никого нет дома»: порога RandomReal нет; условие (slot>7)∨(deal_total<1.0); slot=Random(7)+2 (19C0), deal_total=[44B0h..44B4h] cmp 1.0 @4659 |
| **17.159** | В | `0DB6:0FD1..12F0` | GenerateCarAndHouseAssets: полные f(K,i) уровней; K=1.0 (i<8)/1.0+RandomReal (i≥8); car=trunc(K×(7000i+3000(i-1)R2+1500·R1·i)); house=trunc(K×800·R3×(1000i+800(i-1)(R4+1))/3) |
```

Статусы старых:

```diff
-| **17.148** | Н | `05D0:4BDA..4DEE` | E05: порог выкупа (0.0002 vs 4e-5), формула начисления | Дизасм — **закрыто v7.39 (fix.3/C8): порог = 4e-5 (1B72:AC47:27C5 @4C06..4C0F); формула выкупа — 17.138 остаётся** |
+| **17.148** | Н | `05D0:4BDA..4DEE` | E05: порог выкупа + формула | **Закрыто v7.44: порог = 4e-5 (@4C06..4C0C); формула выкупа — 17.156 (закрыта). Битая ссылка «17.138» снята.** |
```

```diff
-| **17.85** | `05D0:4665` — развилка E30 | Вне скоупа выпуска v7.37 (триггер «Никого нет дома» — UI-эффект); остаётся плановым |
+| **17.85** | `05D0:4660..4672` — развилка E30 | Закрыто v7.44 (см. 17.158); реклассифицировано из «UI-эффект» в механику |
```

Битые ссылки по всему тексту: «формула 17.138» (§13.4, стр. `4C3A..4C4C`, и сноска §13.4) → **17.156**; «формула 17.136» (§13.3, стр. 0584 и сноска) → **17.157**.

---

## Сводка вердиктов

| Пункт | Вопрос | Вердикт |
|---|---|---|
| A1 (17.156) | Формула выкупа E05 | **FIX** |
| A1 (S1) | «Молодец!» внутри E05? | **OK** (внутри; спор снят) |
| A1 (17.148) | Формула делегирована | **FIX** (закрыта) |
| A2 (17.157) | Формула `oil_delivery` | **FIX** |
| A3 (17.158) | Порог E30 | **FIX** (порога-вероятности нет; детерминированное условие) |
| A3 (17.85) | Реклассификация | **FIX** |
| A4 (17.159) | Формулы уровней активов | **FIX** |
| A4 | Этап 25 переоткрыть/закрыть | **FIX** |

**НЕТ ДАННЫХ / СПОРНО:** нет.
