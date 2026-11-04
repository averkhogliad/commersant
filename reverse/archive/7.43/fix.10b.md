# fix.10b — волна 2, пакет A: блок 4 (проценты) + казино/ипподром (A5, A6, A7, A8, A9)

> Источник правок для выпуска **v7.44**. `STATE_7.43.md` — read-only. §16 не трогается.
> Скретч — `reverse/out/w2a2-*.txt` (перегенерация: § «Скретч»).
> Пункты плана — `reverse/REVISE_TASKS_7.43.md` (A5–A9). Контекст — `draft/fix.7.md` (E1),
> `draft/fix.13.md` (D8), `draft/fix.2.md` (A1–A3, D1).
> Скиллы: `caveman` — доступен (ultra). `re-engineer` — **недоступен** (skill not found);
> роль применена чтением канона `reverse/agents/roles/re-engineer.md` + `reverse/AGENTS.md` + `PROCESS.md`.
> Статусы: весь материал — **статразбор** (дизасм линейный, байты приведены).

Все адреса — проектные. Дизасм 1462-стабов: near-цель печатается как `image&0xFFFF` (PROCESS 1.23);
для CS 0000/0DB6 реальный ofs = напечатанное − 0xDB60 (mod 0x10000, при CS 1462 — минус 0x14620).

---

## A5 (17.160) — EndOfMonth, блок 4, проценты `0000:0B4C..0E7E` — вердикт **FIX**

**Решающие цитаты (байты, `out/w2a2-A5-block4.txt`):**

```
; цикл m = 1..12 ([468Eh] = m):
0B8E c6068e4601            mov byte ptr ds:[468Eh],1          ; m := 1
0B95 fe068e46              inc byte ptr ds:[468Eh]            ; m++
0E77 803e8e460c            cmp byte ptr ds:[468Eh],0Ch        ; == 12 ?
0E7C 7403                  je 0E81h                           ; exit
0E7E e914fd                jmp 0B95h                          ; loop

; ТИП 1 — КРЕДИТ (loans):
0BB6 8b858641              mov ax,[di+4186h]   ; loans[m][P]   (di = m*30 + P*6)
0BC8 9ab4096214            call far 1462:09B4  ; RealCompare(loans, 0.0)
0BCD 7703 / 0BCF e93601    ja 0BD2h / else jmp 0D08h          ; if loans > 0
0BE7 8a850c43              mov al,[di+430Ch]   ; rate = 430Ch[m][P]  (di = m*5 + P)
0BEF 9ab8096214            call far 1462:09B8  ; IntToReal(rate)
0C23 9aa4096214            call far 1462:09A4  ; RealMul: loans * rate
0C28 b98700 / 0C2D bf0048  mov cx,87h ; mov di,4800h   ; 100.0 (87h:0:4800h)
0C30 9aaa096214            call far 1462:09AA  ; RealDiv: (loans*rate) / 100.0
0C64 9a92096214            call far 1462:0992  ; RealAdd: loans + (loans*rate/100)
0C8C 89858641              mov [di+4186h],ax   ; loans[m][P] := result
0CFC 89851840              mov [di+4018h],ax   ; loans_sum[P] += result
; ТИП 2 — ВКЛАД (deposits): идентично
0D25 8b851e40              mov ax,[di+401Eh]   ; deposits[m][P]
0D56 8a854843              mov al,[di+4348h]   ; rate = 4348h[m][P]
0D92 9aa4096214            call far 1462:09A4  ; RealMul: deposits * rate
0D9F 9aaa096214            call far 1462:09AA  ; RealDiv: / 100.0 (87h:0:4800h)
0DD3 9a92096214            call far 1462:0992  ; RealAdd
0DFB 89851e40              mov [di+401Eh],ax   ; deposits[m][P] := result
0E6B 8985fa3f              mov [di+3FFAh],ax   ; deposits_sum[P] += result
```

**Семантика таблиц (по точкам записи §15):** банк `0000:284B` пишет
`430Ch[m][P] := credit_interest` (§15, `261C`-район) и `4348h[m][P] := debt_interest`.
Блок 4 умножает `430Ch` на `loans` (4186h), `4348h` — на `deposits` (401Eh). Отсюда:

- **`430Ch + M×5 + P` = `loan_rate[M][P]`** — ставка начисления на **кредит** (= `credit_interest`),
  byte[12][5]; R: блок 4 `@0BE7`; W: банк §15.
- **`4348h + M×5 + P` = `deposit_rate[M][P]`** — ставка начисления на **вклад** (= `debt_interest`),
  byte[12][5]; R: блок 4 `@0D56`; W: банк §15.
- **`43F6h + M×10 + P×2`** остаётся **`loan_due[M][P]`** (word, СРОК платежа) — ставкой НЕ является
  (в блоке 4 не читается; читается в фазе 8 §9 как сравнение с `day`). Имя `rate_43F6` в §10 — снять.

**Формула (подтверждена):** `loans[m][P] += loans[m][P] × loan_rate[m][P] / 100.0` и
`deposits[m][P] += deposits[m][P] × deposit_rate[m][P] / 100.0` — **умножение, затем деление на 100.0**
(`87h:0:4800h` @0C28/0D97, не умножение на 0.01). Цикл **m = 1..12** (`cmp [468Eh],0Ch` @0E77).
Условия: проценты начисляются, только если соответствующая сумма > 0 (`ja` @0BCD для loans, `ja` @0D3C
для deposits). После начисления — накопление сумм: `loans_sum[P] += loans[m][P]` (`4018h` @0CFC),
`deposits_sum[P] += deposits[m][P]` (`3FFAh` @0E6B).

### Порядок операндов `RealDiv` — **установлен байтами (снят спор волны 1)**

Стаб `1462:09AA` (файл `out/w2a2-realdiv-stub.txt`): `call 4E76h` → истинная реализация
**`1462:0856`** (`out/w2a2-realdiv-true.txt`; `0856 0ac0 or al,al / 0858 74f5 je / …`).
Регистровая конвенция RTL TP 5.0 (одинакова для RealMul/RealDiv) в этом блоке:

**`a = AX:BX:DX`, `b = CX:SI:DI`; результат — в `AX:BX:DX`.**
Для `RealDiv`: `AX:BX:DX / CX:SI:DI` (делимое — `AX:BX:DX`, делитель — `CX:SI:DI`).

**Доказательство из блоков 4 и 5 (обе формулы — с уже зафиксированной семантикой):**

```
Блок 4: 0C14 mov ax,[di+4186h] / 0C18 mov bx,… / 0C1C mov dx,…   ; AX:BX:DX := loans
        0C20 59 pop cx / 0C21 5e pop si / 0C22 5f pop di          ; CX:SI:DI := rate
        0C23 RealMul                                              ; → loans*rate (в AX:BX:DX)
        0C28 mov cx,87h / 0C2D mov di,4800h                       ; CX:SI:DI := 100.0
        0C30 RealDiv  ⇒ (loans*rate) / 100.0     ✓ (не 100/(loans*rate))
Блок 5: 0E89 IntToReal(month+2) → 0E8E..90 push                   ; push Real(month+2)
        0EA0 mov ax,[di+44D4h] … 0EA8 mov dx,…                    ; AX:BX:DX := oil_price
        0EAC 59 pop cx / 5e pop si / 5f pop di                    ; CX:SI:DI := Real(month+2)
        0EAF RealDiv  ⇒ oil_price / (month+2)    ✓ (§10 блок 5)
```

Оба независимых случая дают делимое = `AX:BX:DX`. Спор снят: во всех формулах ×/÷ проекта
**первый операнд (загружаемый `mov ax/bx/dx` перед `pop cx/si/di`) — делимое, второй — делитель**.

---

## A6 (17.161) — E07 «Детектив» `05D0:1C27..2089` — вердикт **FIX**

**Какая `oil_price`:** во всех фазах — **per-player `oil_price[active_player]`** (`44D4h + active×6`),
НЕ `global_oil_price` (`ds:[44D4h]`). Решающие байты:

```
1C86 mov di,ax / d1e7 / 8bf7 / d1e7 / 03fe   ; di := active×6
1CC4 8b85d444              mov ax,[di+44D4h] ; oil_price[active]   (фаза A)
1FBA 8b85d444              mov ax,[di+44D4h] ; oil_price[active]   (фаза C)
```

**Точные константы (триплеты `E:M`, пересчёт TP5.0 Real = `M'×2^(E−160)`):**

| Порог | Триплет | Адрес загрузки | Значение |
|---|---|---|---|
| Фаза A — вход | `717Bh:0A3Dh:23D7h` | `1C4E b97b71 / 1C51 be3d0a / 1C54 bfd723` | **0.02** |
| Фаза A — развилка (10 %) | `CD7Dh:CCCCh:4CCCh` | `1C66 b97dcd / 1C69 becccc / 1C6C bfcc4c` | **0.1** |
| Фаза B — вход | `717Ch:0A3Dh:23D7h` | `1ECA b97c71 / 1ECD be3d0a / 1ED0 bfd723` | **0.04** |
| Фаза C | `7179h:0A3Dh:23D7h` | `1FC9 b87971 / 1FCC bb3d0a / 1FCF bad723` | **0.005** |
| Плата — множитель | `8Bh:0:7A00h` | `1CE0 b98b00 / 1CE3 31f6 / 1CE5 bf007a` | **2000.0** |
| Плата — сдвиг | `8Ah:0:7A00h` | `1D0B b98a00 / 1D0E 31f6 / 1D10 bf007a` | **1000.0** |

Ключевой пересчёт: `717B:0A3D:23D7` → E=0x7B=123, M'=0x80000000|0x23D70A3D=0xA3D70A3D=2748779069,
`2748779069×2^(123−160)=2.0e-2`. `717C` → 0.04, `7179` → 0.005, `CD7D:CCCC:4CCC`:
E=0x7D=125, M'=0xCCCCCCCC, `3435973836×2^(125−160)=0.1`.

**Формулы (с адресами):**

```
Фаза A (вход): mafia_active!=0 && player_pays==0 && RandomReal < 0.02      ; 1C49 RandomReal, 1C57 RealCompare, jb @1C5C
  развилка: RandomReal(1C61) < 0.1 (CD7Dh @1C66/1C6F) → jae @1C74:
     10 % (RandomReal < 0.1):  mafia_debt[active] := 0                     ; 1C90/1C96/1C9C ([di+4A6h]=0); npc_idx := Random(4) ∈[1..4]  @1C76..1C7E
     90 % (иначе, jmp @1CA2):  npc_idx := Random(7)+4 ∈[5..11]             ; 1CA5 al=7 → 0DB6:19C0 → +4 @1CAF
        mafia_debt[active] := oil_price[active] × (1000.0 + 2000.0 × RandomReal)
           ; 1CC4 oil; 1CDB RealMul(oil,R1); 1CE8 ×2000.0; 1D13 ×1000.0; 1D1B RealAdd(oil×R1×2000 + oil×1000); запись [di+4A6h] @1D35
Фаза B (вход): player_pays!=0 && RandomReal < 0.04                        ; 1EC5 RandomReal, 1ED3 RealCompare, jb @1ED8
  npc_idx := Random(0x0A) ∈[1..10]  @1EDD al=0A → 19C0 → [468Eh]
  показать отчёт детектива: база 116Eh + [468Eh]×0x3E (0DB6:0909 @1F92)
  **detective_attempts++** : 1F1B fe85b103  inc byte ptr [di+3B1h]         ; di = active (НЕ ×6)
Фаза C (вход): RandomReal < 0.005/OIL ИЛИ detective_attempts == 7
  ; 1FDD RandomReal; 1FD5 RealDiv(0.005, oil) ⇒ 0.005/oil_price[active]  (делимое AX:BX:DX=0.005, делитель=oil)
  ; 1FE5 RealCompare(R, 0.005/oil); jb @1FEA → reset; иначе 1FF3 cmp [di+3B1h],7 / je @1FF8 → reset
  reset: mafia_percent:=0 (@2028), player_pays:=0 (@2060), detective_attempts:=0 (@206C),
         mafia_active:=0 (@2078), ransom_refused:=0 (@2084)
```

**Адрес счётчика `detective_attempts`:** **`3B1h + P`** (byte, индекс = `active_player`; P = 1..N) —
`inc [di+3B1h]` @1F1B, `cmp [di+3B1h],7` @1FF3, сброс @206C (`c685b10300`), где `di = active` (1..N).
Это тот же байт-регион, что и wrap-around flag NextPlayerTurn (`0DB6:1540 mov ds:[3B1h],al` — индекс 0;
17.91 снял имя, но адрес не завёл). Практического пересечения нет: игроки индексируются P=1..N, флаг — 0.

**Замечание (уточнение к §13.1):** порог фазы C — не «0.005», а **`0.005 / oil_price[active]`**
(деление подтверждено порядком операндов RealDiv, см. A5). Множители платы 2000.0/1000.0 и пороги
0.02/0.04/0.1/0.005 в §5.1 отсутствуют — добавить.

---

## A7 (17.162) — Казино, слот «base» `0DB6:2FE9..3201` — вердикт **FIX**

**Дизасм эпилога `ComputeMultiplier` (`out/w2a2-A7-slot.txt`).** Установлена переменная base и её запись
в слот множителя вызывающего (`ss:[di-20h..-1Ch]`, `di = [bp+4]`):

```
; base := "$" присутствует в строке реелов (ComparePChar 1462:03E2, шаблон cs:2FE3=«$»):
3061 bfe32f / bf…  mov di,2FE3h ; 306B call 1462:03E2
3070 8846ff         mov [bp-1],al                       ; [bp-1] = флаг «есть $»
3073 807eff00       cmp byte [bp-1],0
3077 7517           jne 0BF0h
3079 … 307C/3082/3088  ss:[di-20h/-1Eh/-1Ch] := 0,0,0   ; base := 0.0   (нет «$»)      → 308E jmp 0C05h
3090 … 3093 ss:[di-20h]:=82h / ss:[di-1Eh]:=0 / ss:[di-1Ch]:=0   ; base := 2.0 (82h:0:0, есть «$»)
; далее уточнения перезаписывают слот:
30B6 ($ $ $ → все три == 10):  8Ah:0:7A00h → 1000.0
30EE (три равных ≠ спец.):     86h:0:4800h → 50.0
313F.. (есть пара):
    есть «$»:  пара(10,10) → 50.0 (31D0); иначе → 10.0 (31E9)
    нет  «$»:  пара(3,3)   → 10.0 (317E); иначе → **0.0** (0CF0, `3190 eb6c jmp 0D5Eh`)
нет пары (все три проверки пар провалены, `3136 e9c500 jmp near 0D5Eh`): base НЕ изменяется (эпилог 31FE)
```

**Однозначный итог:** base = **0.0** при отсутствии «$» в строке реелов, **2.0** при наличии «$» («$» —
значение реела 10, `DS:349h[10]=24h`). Строка «есть пара, $ нет, иначе» → **0.0** (не «base не изменяется»).
Строка «пары нет» → множитель = base в зависимости от «$»: **0.0** (нет «$»), **2.0** (есть «$»).
Путь `0CF0` (пара без «$», иначе) — это `31E7/3190 jmp 0D5Eh` → эпилог, слот уже содержит 0.0 (записан @307C).

Версия «пары нет → base (0 или 2.0)» и версия «есть пара, $ нет, иначе → 0» — **обе верны**
(это разные пути); неоднозначность снята таблицей ниже (§ «Готовые фрагменты», п. г).

---

## A8 (17.163) — Казино, рулетка — `acc` `0DB6:3A06..3FB1` — вердикт **FIX**

**Что такое `i`:** `[bp-0Eh]` — **номер итерации прокрутки поля** (счётчик цикла отрисовки ячеек),
`i` пробегает **1..N**, где `N = Random(0xC8)+0xC8 = [200..399]` (`3CF2 b8c800 / 3CF6 call 1462:0E4F /
3CFB 05c800 / 3CFE mov [bp-8],ax`). `[bp-5]` — номер текущей ячейки 0..35 (инкремент с переносом по 36).

**Накопление `acc` (Real, `[bp-1Ah..-16h]`, инициализация 0 @3D01..3D0B):**

```
; цикл i = 1..N:   ([bp-24h] = N ; 3D16 ax=1 ; 3D19 cmp ax,[bp-24h] ; 3D1C jbe 1881h ; … 3DA6 cmp ax,[bp-24h] / 3DAC je 1911h / 3DAE jmp 1886h)
3D21 8946f2           mov [bp-0Eh],ax                  ; i := 1
3D26 ff46f2           inc word [bp-0Eh]                ; i++   (петля)
3D29 fe46fb           inc byte [bp-5]                  ; ячейка++
3D2C 807efb24         cmp byte [bp-5],24h (36); 3D32 сброс в 0
3D36.. call 0818h (=0DB6:2CB8 CasinoShowCell)          ; показать ячейку
3D45..  Sound(100)/Delay(2)/NoSound                     ; анимация (если sound_enabled)
3D61 b90200 / 3D64 f7f1  mov cx,2 ; div cx              ; AX := trunc(i/2)  (i>>1)
3D67 call 1400:029E      Delay(trunc(i/2))              ; задержка пропорц. i
3D78 call 1462:09B8      RealFromInt(trunc(i/2))
3D80 8b46e6…             ax/bx/dx := acc
3D89 b98200 / 3D8C/8E    cx,82h / si,0 / di,0 → RealAdd(acc, 2.0)   ; 82h:0:0 = 2.0
3D95.. 5e/5f             pop  → RealAdd(…, Real(trunc(i/2)))
3D9D 8946e6/…            acc := acc + 2.0 + trunc(i/2)   ; [bp-1Ah..-16h]
```

Итого: **`acc := Σ_{i=1..N} (2.0 + trunc(i/2))`** (в STATE было «acc += trunc(i/2)» — упущено слагаемое 2.0).

**Списание игрового времени (эпилог, после прокрутки):**

```
3DB1 8b46e6…            ax/bx/dx := acc
3DBA b98a00 / 3DBD/3DBF mov cx,8Ah / si,0 / di,7A00h   ; 1000.0 (8Ah:0:7A00h)
3DC2 9aaa096214         call far 1462:09AA             ; RealDiv: acc / 1000.0
3DC7 9ac4096214         call far 1462:09C4             ; RealTrunc
3DCC 8bc8 / 3DCE 8bda   cx:=ax ; bx:=dx
3DD0 c4065245           les ax,ds:[4552h]              ; time_ref (32-бит: 4552h:4554h)
3DD6 2bc1 / 3DD8 1bd3   sub ax,cx ; sbb dx,bx
3DDA a35245 / 3DDD 89165445  time_ref := time_ref − trunc(acc/1000.0)
```

**Семантика списания:** суммарная задержка анимации прокрутки (`acc` мс) переводится в секунды
(`/1000.0`, RealTrunc) и **вычитается из `time_ref`** (`4552h:4554h`) — то есть длительность прокрутки
списывается из игрового таймера (день наступает по `delta(time_ref)`, см. §9). Обратная компенсация
для забега на ипподроме — ADD в `time_ref` (см. A9). Статус — статразбор (знак эффекта по дампу;
игровая интерпретация «списание времени прокрутки» — из направления `sub`).

Служебное подтверждение (near-цели из `out/w2a2-A8-roulette.txt`, PROCESS 1.23):
`call 0818h`→0DB6:2CB8 CasinoShowCell, `call 0904h`→0DB6:2DA4 CasinoPlaceBet,
`call 0A89h`→0DB6:2F29 CasinoEndDialog, `call 0DC49h`→0DB6:00E9 InputInt (F3, 0..35),
`call 0F479h`→0DB6:1919 DelayAndAdvanceTime.

---

## A9 (17.164) — Ипподром, odds `0DB6:225B..2A88` (init `22DC..231B`) — вердикт **FIX**

**Что такое `slot`:** `slot` = **индекс лошади `i = [468Ch]` ∈ [1..4]** — тот же счётчик-переменная,
что позже хранит выбранную игроком лошадь (ввод клавишей `sub ax,30h` @`24C6` → `mov ds:[468Ch],al` @`24C9`).
Это НЕ `global_oil_price` и не число лошадей. Формула:

```
22DC a08c46 / 22E1 add ax,2 / 22E5 RealFromInt   ; al := [468Ch]=i ; AX := i+2 → Real(i+2)
22ED call 1462:0E65   ; RandomReal [0,1)
22F5 call 1462:09A4   ; RealMul: RandomReal × (i+2)
22FA b98100/31f6/31ff ; 1.0 (81h:0:0)
2301 call 1462:0992   ; RealAdd: RandomReal×(i+2) + 1.0
231B 8943c0/…         ; odds[i] := результат   (слот [bp+di-40h..-3Ch], di = i×6)
```

**`odds[i] := 1.0 + RandomReal × (i + 2)`**, где `i` = слот/номер лошади 1..4; при ставке игрока `i`
совпадает с его слотом `[468Ch]`.

**Число лошадей забега: 4.** Решающие байты: init-цикл `[468Ch] = 1..4`
(`22A8 c6068c4601` … `2429 803e8c4604 cmp [468Ch],4` / `242E je`); цикл забега `[468Dh] = 1..4`
(`264A c6068d4601` … `2937 803e8d4604 cmp [468Dh],4` / `293C je`). Массивы: `pos[h]` = `[bp+di-26h]` (Real, 6 Б,
старт 3.0 `82h:0:4000h` @`22CD`/`27B4`), `active[h]` = `[bp+di-3Fh]` (byte, init 1 @`241A`),
`laps[h]` = `[bp+di-9]` (byte, init 0 @`22BA`), имя — `272h + [bp+di-5]×0x0C` (`[bp+di-5]` — номер из `Random(12)`).

**Правило победителя:** шаг лошади `step := (RandomReal / odds[h]) × 0.3`
(`26C2 RandomReal / 26CA RealDiv / 26CF 0.3 = 9A7Fh:9999h:1999h / 26D8 RealMul`); выбытие/старт такта —
`RandomReal < 3e-4 (AA75h:5182h:1D49h)` @`273E` → флаг=0 (`ja` @274C: R > 3e-4 → движется, иначе пропуск такта).
Финиш круга — `trunc(pos) ≥ 70` (`2778 RealTrunc / 277D cmp dx,0 … 2787 cmp ax,46h / 278A jae`), после чего
**`pos := 3.0` и `laps[h]++`** (`27C3 fe43f7 inc byte ptr [bp+di-9]`). Победитель —
**первая лошадь, у которой `laps[h] == 4`** (`287E 807bf704 cmp byte ptr [bp+di-9],4 / 2882 je`):
флаг `[bp-43h] := 1` (забег завершён), победитель `[bp-44h] := [468Dh]` (`288D a08d46 / 2890 8846bc`).
Смысл «4 финиша per-horse»: забег = **4 круга на лошадь**; счётчик `[bp+di-9]` — номер круга/финиша (1..4).

**Выплата:** `bet := InputReal(1.0, ≈1.7e37)` → `add_random_result[448Ch]` (`2513..252D`);
при `[bp-44h] == [468Ch]` (победила лошадь игрока, `29AE 3a068c46`) → `payout := odds[win] × bet`
(`29C7 8b43c0 / 29DB call 1462:09A4`) → `[448Ch]` (`29E0`) → `balance[active] += payout`
(`2A4C RealAdd / 2A66 [di+44F2h]`). Иначе — проигрышный диалог (`2A74`).

**Компенсация времени:** после забега `GetElapsedSeconds − start` **прибавляется** к `time_ref`
(`294B call 0F546h(=0DB6:19E6) / 294E sub ax,[bp-48h] / 2954 add ax,ds:[4552h] / 295C mov ds:[4552h],ax`);
`start` снят в `2641`. Т.е. время забега НЕ засчитывается в игровой день.

**Связь `468Ch`/`468Dh` (fix.13/D8):** код цел — `468Ch` = слот/номер лошади (игрок + init-цикл),
`468Dh` = счётчик-индекс цикла забега (1..4) и индекс per-horse массивов; в рулетке `468Ch` — итерация
отрисовки поля (`3A25 c6068c4600` … `3A38 cmp [468Ch],23h`, 0..0x23).

---

## Счётчики вердиктов

| Вердикт | Пункты |
|---|---|
| FIX | **5** — A5, A6, A7, A8, A9 |
| OK | 0 |
| СПОРНО | 0 |
| НЕТ ДАННЫХ | 0 |

---

## Готовые фрагменты для выпуска v7.44

### (а) §8 — `430Ch` / `4348h` (имена и семантика); правка карточки `43F6h`

Было (`STATE_7.43.md:764`,`:765`,`:766`):
```
| `430Ch + M×5 + P` | — | byte[12][5] | — |
| `4348h + M×5 + P` | — | byte[12][5] | — |
| `43F6h + M×10 + P×2` | **`loan_due[M][P]`** | word[12][5] | W: банк (§15); R: фаза 8 §9 (сравнение с day) |
```
Стало:
```
| `430Ch + M×5 + P` | **`loan_rate[M][P]`** | byte[12][5] | **ставка начисления на КРЕДИТ** (= `credit_interest`): R: EndOfMonth блок 4 `@0BE7` (`8a850c43`); W: банк §15 (`430Ch[m][P] := credit_interest`). Статразбор (fix.10b/A5) |
| `4348h + M×5 + P` | **`deposit_rate[M][P]`** | byte[12][5] | **ставка начисления на ВКЛАД** (= `debt_interest`): R: EndOfMonth блок 4 `@0D56` (`8a854843`); W: банк §15 (`4348h[m][P] := debt_interest`). Статразбор (fix.10b/A5) |
| `43F6h + M×10 + P×2` | **`loan_due[M][P]`** | word[12][5] | **срок платежа по кредиту** (НЕ ставка): W: банк (§15); R: фаза 8 §9 (сравнение с `day`). Ставка кредита — `430Ch[M][P]` |
```
Плюс в адресном индексе §8 (`:873`,`:874`) заменить `(byte массив)` на `loan_rate`/`deposit_rate`.

### (б) §10 блок 4 — формула процентов с адресами

Было (`STATE_7.43.md:1276..1290`):
```
### Блок 4 — начисление процентов (`0B4C..0E7E`)

loans_sum[P] := 0
deposits_sum[P] := 0
для m = 1..12:
   if loans[m][P] > 0:
       loans[m][P] += loans[m][P] × rate_43F6[m][P] / 100
       loans_sum[P] += loans[m][P]
   if deposits[m][P] > 0:
       deposits[m][P] += deposits[m][P] × rate[m][P] / 100
       deposits_sum[P] += deposits[m][P]
```
Стало:
```
### Блок 4 — начисление процентов (`0B4C..0E7E`)

loans_sum[P] := 0                                        ; 0B53..0B5B ([di+4018h])
deposits_sum[P] := 0                                     ; 0B72..0B7C ([di+3FFAh])
для m = 1..12:                                           ; [468Eh]: 0B8E :=1 ; 0B95 inc ; 0E77 cmp 0Ch ; 0E7E jmp
   if loans[m][P] > 0:                                   ; RealCompare(loans,0) @0BC8, ja @0BCD
       loans[m][P] += loans[m][P] × loan_rate[m][P] / 100.0
       ; rate = 430Ch[m][P] @0BE7 ; IntToReal @0BEF ; RealMul(loans×rate) @0C23 ;
       ; ÷100.0 (87h:0:4800h) @0C28/0C30 ; RealAdd @0C64 ; запись [di+4186h] @0C8C
       loans_sum[P] += loans[m][P]                       ; [di+4018h] @0CFC
   if deposits[m][P] > 0:                                ; RealCompare(deposits,0) @0D37, ja @0D3C
       deposits[m][P] += deposits[m][P] × deposit_rate[m][P] / 100.0
       ; rate = 4348h[m][P] @0D56 ; RealMul @0D92 ; ÷100.0 @0D97/0D9F ; RealAdd @0DD3 ; запись [di+401Eh] @0DFB
       deposits_sum[P] += deposits[m][P]                 ; [di+3FFAh] @0E6B

; индексация: m×30 + P×6 для loans/deposits и сумм; m×5 + P для loan_rate/deposit_rate (di = m*5 + P)
; порядок операндов Real: делимое = AX:BX:DX, делитель = CX:SI:DI (доказано блоками 4/5, fix.10b/A5)
```

### (в) §5.1 + §8 — константы и счётчик E07

В §5.1 (реестр Real-констант) добавить строки:
```
| 0.02 | `0x717B:0x0A3D:0x23D7` | E07 фаза A — порог входа (fix.10b/A6) |
| 0.04 | `0x717C:0x0A3D:0x23D7` | E07 фаза B — порог входа (fix.10b/A6) |
| 0.1  | `0xCD7D:0xCCCC:0x4CCC` | E07 фаза A — развилка 10 %/90 % (fix.10b/A6) |
| 2000.0 | `0x008B:0:0x7A00` | E07 фаза A — множитель платы мафии (fix.10b/A6) |
| 1000.0 | `0x008A:0:0x7A00` | E07 фаза A — сдвиг платы мафии; делитель acc рулетки; множитель ComputeMultiplier (fix.10b/A6/A8/A7) |
```
В §8 (карта переменных) добавить:
```
| `3B1h + P` | **`detective_attempts[P]`** | byte | E07-счётчик попыток «детектива» (per-player, P = active = 1..N): `inc [di+3B1h]` @05D0:1F1B, `cmp [di+3B1h],7` @05D0:1FF3, сброс @05D0:206C. Примечание: индекс 0 (`ds:[3B1h]`) — wrap-around flag NextPlayerTurn (`0DB6:1540`); практического пересечения нет (игроки P=1..N). Статразбор (fix.10b/A6) |
```
В §13.1 E07 (при желании) уточнить:
```
#### E07 `05D0:1C27..2089` — Детектив
**oil_price:** во всех фазах — per-player `oil_price[active]` (`44D4h + active×6`).
**Фаза A:** `mafia_active != 0 && player_pays == 0 && RandomReal < 0.02` (`717Bh:0A3Dh:23D7h`).
   Развилка: `RandomReal < 0.1` (`CD7Dh`) → 10 %: `mafia_debt[active] := 0` (бесплатно);
   иначе 90 %: `mafia_debt[active] := oil_price[active] × (1000.0 + 2000.0 × RandomReal)`.
**Фаза B:** `player_pays != 0 && RandomReal < 0.04` (`717Ch`). Отчёт `Random(10)` (таблица `116Eh`),
   `detective_attempts[P]++` (`3B1h + active`).
**Фаза C:** `RandomReal < 0.005 / oil_price[active]` (`7179h:0A3Dh:23D7h`) **или** `detective_attempts == 7`.
   Все флаги обнуляются (`mafia_percent`, `player_pays`, `detective_attempts`, `mafia_active`, `ransom_refused`).
```

### (г) §13.5.1 — однозначная таблица base (слот)

Было (`STATE_7.43.md:2097..2114`, столбец «Множитель» с неоднозначностями):
```
| в строке есть «$» (некоторый реел == 10) | 2.0 (базовый) | 3090 |
| префикс «$$$» (все три реела == 10) | 1000.0 | 30B6 |
| три равных реела | 50.0 | 30EE |
| есть пара; в строке есть «$»: пара (10, 10) | 50.0 | 31D0 |
| есть пара; в строке есть «$»: иначе | 10.0 | 31E9 |
| есть пара; «$» нет: пара (3, 3) | 10.0 | 317E |
| есть пара; «$» нет: иначе | 0 (base не изменяется) | 0CF0 |
| пары нет | base (0 или 2.0) | эпилог 31FE |
```
Стало (значение base вычисляется ПЕРВЫМ и записывается в слот `ss:[di-20h..-1Ch]`; далее уточнения перезаписывают слот):
```
base := 0.0, если в строке реелов нет «$»          ; 307C/3082/3088 c745e0/e2/e40000
base := 2.0, если в строке есть «$» (реел == 10)   ; 3093 c745e08200 (82h:0:0)

| Условие | Итоговый множитель | Запись (адрес) |
|---|---|---|
| все три реела == 10 («$$$», префикс cs:2FE5) | 1000.0 (8Ah:0:7A00h) | 30B6 (jmp 0D5Eh) |
| три равных реела (не «$$$») | 50.0 (86h:0:4800h) | 30EE (jmp 0D5Eh) |
| есть пара; есть «$»; пара (10,10) | 50.0 | 31D0 |
| есть пара; есть «$»; иначе | 10.0 (84h:0:2000h) | 31E9 |
| есть пара; «$» нет; пара (3,3) | 10.0 | 317E |
| есть пара; «$» нет; иначе | **0.0** | 3190 (jmp 0D5Eh; слот уже = 0.0 из base) |
| пары нет; «$» нет | **base = 0.0** | 3136 (jmp 0D5Eh) / эпилог 31FE |
| пары нет; есть «$» | **base = 2.0** | 3136 (jmp 0D5Eh) / эпилог 31FE |
```
Псевдокод эпилога (с адресами):
```
base := (ComparePChar(reel_str, cs:2FE3«$») != 0) ? 2.0 : 0.0    ; 3061..309F ([bp-1] @3070)
if reel_str == "$$$" (ComparePrefix cs:2FE5) : mult := 1000.0     ; 30A5..30CB
elif r1==r2 && r2==r3                       : mult := 50.0       ; 30CE..3103
elif r1==r2 || r2==r3 || r1==r3:                                  ; 3106..3136
     if base != 0.0 (есть «$»):
         if (r1,r2)==(10,10) или любая пара с 10 : mult := 50.0    ; 3194..31E5
         else                                   : mult := 10.0    ; 31E9
     else (нет «$»):
         if (r1,r2)==(3,3) или любая пара с 3   : mult := 10.0    ; 313F..317E
         else                                   : mult := 0.0     ; 3190
else (пары нет)                             : mult := base       ; 3136 / эпилог 31FE
```

### (д) §13.5.2 — псевдокод рулетки с `i` и списанием времени

Заменить строку «acc-механика: `acc += trunc(i/2)` …» на:
```
; прокрутка поля: N = Random(0xC8)+0xC8 = [200..399]      (3CF2..3CFE; Random raw 1462:0E4F)
; i — номер итерации прокрутки, 1..N ; ячейка [bp-5] = 0..35 (3D29/3D2C)
acc := 0.0                                               ; 3D01..3D0B
for i := 1 to N:                                         ; 3D16..3DAE
    CasinoShowCell(bp, cell)                             ; call 0818h → 0DB6:2CB8 @3D3B
    if sound_enabled: Sound(100); Delay(2); NoSound      ; 3D45..3D57
    Delay(trunc(i/2))                                    ; div cx,2 @3D61/3D64 ; 1400:029E @3D67
    acc := acc + 2.0 + Real(trunc(i/2))                  ; 2.0 = 82h:0:0 @3D89 ; RealAdd @3D90/3D98 ; запись @3D9D
; списание игрового времени:
time_ref := time_ref − trunc(acc / 1000.0)               ; ÷1000.0 (8Ah:0:7A00h) @3DBA ; RealTrunc @3DC7 ;
                                                         ; les ds:[4552h] @3DD0 ; sub @3DD6/3DD8 ; запись @3DDA/3DDD
; (time_ref = 4552h:4554h — 32-бит) — длительность прокрутки вычитается из игрового таймера
```

### (е) §13.4.1 — формула odds, число лошадей, правило победителя, «4 финиша»

Было (`STATE_7.43.md:2053..2091` + `:3016`): `odds (init 22DC..231B) = 1.0 + RandomReal × (slot + 2)`
(без раскрытия `slot`); «счётчик финишей = 4».
Стало (фрагмент):
```
; init odds (22DC..231B): i = [468Ch] (слот/номер лошади, 1..4)
odds[i] := 1.0 + RandomReal × (i + 2)      ; i+2 @22E1 ; RealFromInt @22E5 ; RandomReal @22ED ;
                                           ; RealMul @22F5 ; +1.0 (81h:0:0) @22FA/2301 ; запись @231B
; slot в формуле = индекс лошади i = [468Ch] (совпадает со слотом игрока после выбора клавишей: 24C6 sub ax,30h / 24C9 mov [468Ch],al)
; число лошадей забега = 4 : init-цикл cmp [468Ch],4 @2429 ; цикл забега cmp [468Dh],4 @2937
; шаг = (RandomReal / odds[i]) × 0.3 (26CA RealDiv, 26CF 0.3=9A7Fh:9999h:1999h, 26D8 RealMul)
; финиш круга: trunc(pos) >= 70 (2787 cmp ax,46h / 278A jae); после финиша pos := 3.0 (27B4) и laps[i]++ (27C3 inc [bp+di-9])
; ПОБЕДИТЕЛЬ: первая лошадь с laps[i] == 4 (287E cmp byte ptr [bp+di-9],4 / 2882 je):
;   [bp-43h] := 1 (забег завершён), победитель [bp-44h] := [468Dh] (288D/2890)
; «4 финиша per-horse» = 4 круга на лошадь: счётчик [bp+di-9] — номер круга/финиша (1..4), init 0 @22BA
; выплата: payout := odds[win] × bet (29DB RealMul) → [448Ch] → balance[active] += payout (2A4C/2A66)
; компенсация времени: time_ref += GetElapsedSeconds − start (294B call 0F546h→0DB6:19E6; 2954 add)
```

### (ж) §18 — закрытие / новые записи

В блок «Закрыты в v7.44»:
```
| **17.160** | EndOfMonth блок 4 — ставки/проценты | **Закрыто (v7.44, fix.10b/A5, статразбор):** `430Ch[m][P]` = `loan_rate` (кредит), `4348h[m][P]` = `deposit_rate` (вклад); `43F6h` = `loan_due` (срок, не ставка). Формула: `loans[m][P] += loans[m][P] × loan_rate[m][P] / 100.0` (умножение, затем ÷100.0 `87h:0:4800h`), цикл m=1..12. Порядок операндов RealDiv снят (делимое = AX:BX:DX) |
| **17.161** | E07 детектив | **Закрыто (v7.44, fix.10b/A6, статразбор):** oil_price = per-player `44D4h+active×6`; пороги 0.02/0.04/0.1/0.005 (`717B`/`717C`/`CD7D`/`7179`), множители 2000.0/1000.0 (`8Bh`/`8Ah:0:7A00h`); счётчик `detective_attempts` = `3B1h + P`. Фаза C: `RandomReal < 0.005/oil_price` |
| **17.162** | Казино слот «base» | **Закрыто (v7.44, fix.10b/A7, статразбор):** base := 0.0 (нет «$») / 2.0 (есть «$», @307C/3093); пара без «$» иначе → 0.0; пары нет → base; таблица §13.5.1 переписана однозначно |
| **17.163** | Казино рулетка acc | **Закрыто (v7.44, fix.10b/A8, статразбор):** `i` = номер итерации прокрутки 1..N (`N=Random(200)+200`); `acc += 2.0 + trunc(i/2)`; `time_ref -= trunc(acc/1000.0)` (@3DBA..3DDD) |
| **17.164** | Ипподром odds | **Закрыто (v7.44, fix.10b/A9, статразбор):** `odds[i] = 1.0 + RandomReal × (i+2)`, `i` = слот/номер лошади `[468Ch]`; лошадей 4; победитель — первая с `laps==4` (@287E); «4 финиша» = 4 круга |
```

---

## Скретч (`reverse/out/`, регенерация — `disasm_entry.js`, cwd = `reverse/`)

| Файл | Диапазон / команда |
|---|---|
| `w2a2-A5-block4.txt` | `--cs 0x0 --ip 0x0B4C --until 0x0E81` |
| `w2a2-A5-block5.txt` | `--cs 0x0 --ip 0x0E81 --until 0x0F47` |
| `w2a2-realdiv-true.txt` | `--cs 0x1462 --ip 0x0856 --count 90` (истинная реализация RealDiv) |
| `w2a2-realdiv-stub.txt` | `--cs 0x1462 --ip 0x09AA --count 12` (стаб → `call 4E76h`) |
| `w2a2-realmul-stub.txt` | `--cs 0x1462 --ip 0x09A4 --count 14` |
| `w2a2-A6-E07.txt` | `--cs 0x05D0 --ip 0x1C27 --until 0x7D89` |
| `w2a2-A7-slot.txt` | `--cs 0x0DB6 --ip 0x2FE9 --until 0x10D61` |
| `w2a2-A8-roulette.txt` | `--cs 0x0DB6 --ip 0x3A06 --until 0x11B11` |
| `w2a2-A9-hippo.txt` | `--cs 0x0DB6 --ip 0x225B --until 0x105E8` |
| `w2a2-3B1-nextplayer.txt` | `--cs 0x0DB6 --ip 0x148B --until 0x0FB5B` |

## Блокеры / вне скоупа

- **Нет блокеров.** Все пункты A5–A9 закрыты.
- **Замечание (вне A5–A9):** `0F479h`/`0F546h` в near-целях CS 0DB6 — это `0DB6:1919` (DelayAndAdvanceTime)
  и `0DB6:19E6` (GetElapsedSeconds) после снятия `−0xDB60` (PROCESS 1.23); учтено при разборе рулетки/ипподрома.
- **Смежное (не правил):** §10 блок 5 помечает порядок операндов RealDiv как «подтверждён Score (§11: R/3.0)» —
  теперь подтверждено байтами блоков 4/5 (fix.10b/A5); ссылку на §11 можно оставить как дополнительную.
