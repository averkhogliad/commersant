# fix.7 — R1 (EndOfMonth/годовой, PROCESS 1.23) → STATE v7.43 (единый выпуск)

> Фазы R1/R2/R3 — фазы работы, а не отдельные релизы. Метки v7.43/v7.44/v7.45
> из closing-plan перекрыты: все три фазы сливаются в один выпуск v7.43.
> STATE_7.42.md — read-only, не правился. Дампы — скретч `out/r1-*`.

## P0 — PROCESS 1.23

**Внесено.** `reverse/PROCESS.md` §1: вводная строка обновлена («Правила 1.18–1.22» → «1.18–1.23», строка 35), правило 1.23 добавлено после 1.22 (строки 56–58), перед `---`/§2.

> **1.23. Near-цели в out-дампах — image & 0xFFFF.**
> В скретч-дампах `out/*.txt` цели near-call/jmp печатаются усечённо (модуль 0x10000): реальный ofs = напечатанное − 0xDB60 (mod 0x10000, при отрицательном значении +0x10000). Far-цели корректны. Верификацию целей выполнять по `disasm/seg_*.txt` — там цели полные.
> *Причина: систематические ошибки адресов в patch.3/fix.1 (casino-адреса 0DB6); повторные пересчёты в fix.2–fix.6.*

---

## Фаза A — EndOfMonth `0000:020E..0930`

Дамп: `out/r1-endomonth-A.txt` (638 instr, 020E..0930).

P-индекс: `al = ds:[4695h]` (active player), `di = al×6` (shl,shl,add @023D..0243). Все per-player Real-массивы: base + P×6.

### A1 — months_played == 0 → выход

**[OK]** `0000:021D 833ec40300 cmp word ptr ds:[3C4h],0` → `0222 7703 ja short 0227h` → `0224 e90c07 jmp near 0933h`. Если `[3C4h]` (months_played) == 0, выход на 0933 (переход месяца, минуя тело).

### A2 — monthly_profit = balance[P] − baseline[447Ah]; затем baseline := balance

**[OK]** `0245 8b85f244 mov ax,[di+44F2h]` (balance[P]); `0251 8b0e7a44 mov cx,ds:[447Ah]` (baseline); `025D 9a98096214 call far 1462:0998` (RealSub) → monthly_profit → `[4498h]` @0262. P-индекс: ×6 (active player 4695h). `baseline := balance`: `0331 8b85f244 mov ax,[di+44F2h]` → `033D a37a44 mov ds:[447Ah],ax` @033D..0344.

### A3 — мафия: player_pays[P] && mafia_debt[P] > 0 → диалог 0189

**[OK]** `0274 80bdfb0400 cmp byte ptr [di+4FBh],0` (player_pays[P], di=P без ×6) → `0279 7503 jne 027E` → `027B e9a400 jmp 0322` (skip). `028D 8b85a604 mov ax,[di+4A6h]` (mafia_debt[P], di=P×6) → `029F 9ab4096214 call 1462:09B4` (RealCompare с 0) → `02A4 767c jbe 0322` (skip если ≤0). Диалог: `02E2 bf8901 mov di,189h` → `02E7 call 1462:0329` (concat) → `031A call 0DB6:0909` (show) → `031F a20f1d mov [1D0Fh],al`.

### A4 — налог: monthly_profit × income_tax_rate / 100; только при profit > 0; диалоги 01A3/01B7

**[OK]** `0348 a19844 mov ax,ds:[4498h]` (profit) → `0359 9ab4096214 call 1462:09B4` (cmp 0) → `035E 7703 ja 0363` (только если >0), иначе `0360 jmp 04A3`. `036E 8b0e9e44 mov cx,ds:[449Eh]` (income_tax_rate, Real @449Eh) → `037A 9aa4096214 call 1462:09A4` (RealMul: profit × rate) → `037F b98700 mov cx,87h; 0384 bf0048 mov di,4800h` (100.0) → `0387 9aaa096214 call 1462:09AA` (RealDiv: ÷100.0) → `[44A4h]` @038C. Диалоги: `0397 bfa301 mov di,1A3h`; `03A2 bfb701 mov di,1B7h`. Аккумулятор: `03D3..03F3 call 1462:0992` (RealAdd [bp-8] += tax).

### A5 — мафия: monthly_profit × mafia_percent / 100; диалоги 01CF/01D5

**[OK]** `03FD 80bd3b4000 cmp byte ptr [di+403Bh],0` (mafia_percent[P], di=P без ×6) → `0402 7703 ja 0407`, иначе `0404 jmp 04A3`. `040E 8a853b40 mov al,[di+403Bh]` → `0416 9ab8096214 call 1462:09B8` (IntToReal) → `041B 8b0e9844 mov cx,ds:[4498h]` (profit) → `0427 9aa4096214 call 1462:09A4` (RealMul) → `042C b98700 mov cx,87h; 0431 bf0048 mov di,4800h` (100.0) → `0434 9aaa096214 call 1462:09AA` (RealDiv) → `[44A4h]` @0439. Диалоги: `0444 bfcf01 mov di,1CFh`; `044F bfd501 mov di,1D5h`. Аккумулятор: `0480..04A0 call 1462:0992` (RealAdd).

### A6 — отопление: oil[P] -= heating_oil_cost[44B6h]; clamp 0 при < 0

**[OK]** `04B2 8b852e45 mov ax,[di+452Eh]` (oil[P]) → `04BE 8b0eb644 mov cx,ds:[44B6h]` (heating_oil_cost) → `04CA 9a98096214 call 1462:0998` (RealSub) → `[di+452Eh]` @04E4. Clamp: `04FF 8b852e45 mov ax,[di+452Eh]` → `0511 9ab4096214 call 1462:09B4` (cmp 0) → `0516 7321 jae 0539` (skip если ≥0) → `0527 c7852e450000 mov word ptr [di+452Eh],0` (×3 слова, @0527..0533) — clamp oil[P] := 0.

### A7 — дом: month % 3 == 0; house_tax = house_value × house_tax_mult; mult = Real(Random(15)+7)/100.0 → [0.07..0.21]; диалоги 01DD/01E9

**[OK]** `06BD a1a603 mov ax,ds:[3A6h]` (month) → `06C2 b90300 mov cx,3; 06C5 f7f1 div cx` → `06C7 92 xchg dx,ax` (remainder) → `06C8 09c0 or ax,ax` → `06CA 7403 je 06CF` (если month%3==0), иначе `06CC jmp 07AB`. `06CF a1c844 mov ax,ds:[44C8h]` (house_value) → cmp 0 → `06E5 ja 06EA`. `06F5 8b0e8044 mov cx,ds:[4480h]` (house_tax_mult) → `0701 9aa4096214 call 1462:09A4` (RealMul) → `070F 9a92096214 call 1462:0992` (RealAdd [bp-8]). Random: `071D b80f00 mov ax,0Fh; 0720 50 push ax; 0721 9a4f0e6214 call far 1462:0E4F` (Random raw [0..15)) → `0726 050700 add ax,7` → [7..21] → `072B 9ab8096214 call 1462:09B8` (IntToReal) → `0730 b98700 mov cx,87h; 0735 bf0048 mov di,4800h` (100.0) → `0738 9aaa096214 call 1462:09AA` (RealDiv) → `[4480h]` @073D. Диалоги: `076F bfdd01 mov di,1DDh`; `077A bfe901 mov di,1E9h`. house_tax → `[448Ch]` @0764.

### A8 — земля: month % 4 == 0; land × land_price × land_tax_mult; mult = Real(Random(7)+1)/100.0 → [0.01..0.07]; 01F4/01E9

**[OK]** `07AB a1a603 mov ax,ds:[3A6h]` (month) → `07B0 b90400 mov cx,4; 07B3 f7f1 div cx` → `07B5 92 xchg dx,ax` → `07B8 7403 je 07BD` (если month%4==0), иначе `07BA jmp 08E9`. `07CC 8b851045 mov ax,[di+4510h]` (land[P]) → cmp 0 → `07E3 ja 07E8`. `07F7 8b851045 mov ax,[di+4510h]` → `0803 8b0ece44 mov cx,ds:[44CEh]` (land_price) → `080F 9aa4096214 call 1462:09A4` (RealMul) → `0814 8b0e8644 mov cx,ds:[4486h]` (land_tax_mult) → `0820 9aa4096214 call 1462:09A4` (RealMul) → `082E 9a92096214 call 1462:0992` (RealAdd [bp-8]). Random: `083C b80700 mov ax,7; 083F 50 push ax; 0840 9a4f0e6214 call far 1462:0E4F` (Random raw [0..7)) → `0845 40 inc ax` → [1..7] → `0848 9ab8096214 call 1462:09B8` (IntToReal) → `084D b98700 mov cx,87h; 0852 bf0048 mov di,4800h` (100.0) → `0855 9aaa096214 call 1462:09AA` (RealDiv) → `[4486h]` @085A. Диалоги: `08AD bff401 mov di,1F4h`; `08B8 bfe901 mov di,1E9h`. land_tax → `[448Ch]` @08A2.

### A9 — финал: balance[P] -= [bp-8] (аккумулятор)

**[OK]** `08F8 8b85f244 mov ax,[di+44F2h]` (balance[P]) → `0904 8b4ef8 mov cx,[bp-8]` (аккумулятор) → `090D 9a98096214 call 1462:0998` (RealSub) → `0927 8985f244 mov [di+44F2h],ax` (balance[P] := balance[P] − accumulator) @0927..092F.

### A10 — порядок блоков по дампу

**[OK]** Последовательность: profit calc (0227..025D) → mafia debt/dialog 0189 (0274..0321) → baseline := balance (0322..0344) → tax/dialog 01A3/01B7 (0348..03D3) → mafia payment/dialog 01CF/01D5 (03F6..04A0) → heating subtraction+clamp (04A3..0538) → heating cost calc (0539..06BD) → house/dialog 01DD/01E9 (06BD..07AB) → land/dialog 01F4/01E9 (07AB..08E9) → final deduction (08E9..0930). Диалоги: дом 01DD→01E9, земля 01F4→01E9 — совпадает с §10 (порядок v7.32).

---

## Фаза B — переход месяца `0000:0933..093E`

Дамп: `out/r1-endomonth-BC.txt`.

### B1 — day := 1; [469Bh] := 0; month++

**[OK]** `0933 c706a4030100 mov word ptr ds:[3A4h],1` (day := 1) → `0939 c6069b4600 mov byte ptr ds:[469Bh],0` (сброс 469Bh) → `093E ff06a603 inc word ptr ds:[3A6h]` (month++). Адрес сброса 469Bh = **0939** (не 0936/0933). Паттерн `c6069b4600` подтверждён.

---

## Фаза C — переход года `0000:0968..0B4B`

Дамп: `out/r1-endomonth-BC.txt`.

### C1 — читатели 46A0h (флаг «год кратен 5»)

**[OK]** Писатель: `0AEE a2a046 mov ds:[46A0h],al` (в годовом переходе: `0AD1 cmp [3A8h],7D0h` (2000) → `0ADE b90500 mov cx,5; 0AE1 f7f1 div cx` → `0AE3 92 xchg dx,ax` → `0AE6 7404 je 0AEC` → `0AEC b001 mov al,1` если год%5==0, иначе `0AE8 b000 mov al,0`). Читатели (2): `678C 803ea04600 cmp byte ptr ds:[46A0h],0` (блок расчёта цен/ставок, в seg_0000 и seg_05D0 как 05D0:0A8C) и `771E 803ea04600 cmp byte ptr ds:[46A0h],0` (второй блок, 05D0:1A1E). Оба — `cmp ... ,0; je ...` (пропуск если 0). Лотерейной ветки начисления/выплаты **нет** — 46A0h используется только как условие модификации расчётов (ставки/цены). Поиск: `out/r1-46A0-all.txt`.

### C2 — time_played[active] += elapsed; переинициализация time_ref

**[OK]** `0998 c485c604 les ax,[di+4C6h]` (time_played[active], di=active×4 — shl,shl без add) → `099C 8cc2 mov dx,es` → `099E 03065645 add ax,ds:[4556h]` (elapsed из 0DB6:19E6) → `09A2 13165845 adc dx,ds:[4558h]` → `09A6 8bc8 mov cx,ax; 09A8 8bda mov bx,dx` → `09B5 898dc604 mov [di+4C6h],cx; 09B9 899dc804 mov [di+4C8h],bx` (запись time_played). Переинициализация time_ref @0A88..0ABA: `0A88 a1101d mov ax,ds:[1D10h]` → `0A8D a35245 mov ds:[4552h],ax` (time_ref) → `0A94 c4065245 les ax,ds:[4552h]` → `0A9A b9100e mov cx,0E10h; 0A9D 31db xor bx,bx` → `0A9F 9a79026214 call 1462:0279` (Timer init) → `0AA6 a1121d mov ax,ds:[1D12h]; 0AA9 b93c00 mov cx,3Ch; 0AAC f7e1 mul cx` (×60) → `0AAE 0306161d add ax,ds:[1D16h]` (+seconds) → `0ABA a35245 mov ds:[4552h],ax` (новый time_ref).

### C3 — лотерейная ветка

**[OK]** (закрыто в C1). Лотерейной ветки начисления/выплаты не существует. 46A0h — флаг «год кратен 5», читается только для условного выполнения блоков расчёта (ставки @678C, цены @771E). Не используется для выплат.

---

## Фаза D — точечные расхождения

### D1 (17.114) — формула 4691h/4692h

Дамп: `out/r1-D1-4691.txt` (2F34..30AE).

**[OK]** Для 4691h @2F34..2FC0:
1. `2F3F b98300 mov cx,83h; 2F44 31ff xor di,di` (4.0) → `2F46 call 1462:09AA` (RealDiv: house_value[44C2h] / 4.0)
2. `2F4E 9a650e6214 call 1462:0E65` (RealRandom) → `2F56 call 1462:09A4` (RealMul: × R)
3. `2F69 b98400 mov cx,84h; 2F6E bf0020 mov di,2000h` (10.0) → `2F71 call 1462:09AA` (RealDiv: house_value / 10.0)
4. `2F79 call 1462:0992` (RealAdd: house_value/4 × R + house_value/10)
5. `2F87 b88700 mov ax,87h; 2F8C ba0048 mov dx,4800h` (100.0) → `2F98 call 1462:09A4` (RealMul: × 100.0)
6. `2F9D 8b0ec244 mov cx,ds:[44C2h]` → `2FA9 call 1462:09AA` (RealDiv: ÷ house_value)
7. `2FAE b98700 mov cx,87h; 2FB3 bf000c mov di,0C00h` (**70.0**) → `2FB6 call 1462:0992` (RealAdd: + 70.0)
8. `2FBB 9ac4096214 call 1462:09C4` (trunc) → `2FC0 a29146 mov ds:[4691h],al`

Формула: `trunc((house_value/4 × R + house_value/10) × 100 / house_value + 70)` = `trunc(25R + 10 + 70)` = **`trunc(80 + 25R)`** → [80..104] (R ∈ [0,1) от RealRandom 1462:0E65).
Константы: 4.0 (`83h:0:0`), 10.0 (`84h:0:2000h`), 100.0 (`87h:0:4800h`), **70.0** (`87h:0:0C00h`). Для 4692h @3022..30AE — идентично с land_value (44C8h) вместо house_value. Результат → [4692h].

### D2 (17.113) — семантика 1D0Eh

Дамп: `out/r1-1D0E-refs.txt` (7 вхождений).

**[OK]** Все W/R:
- `0953 803e0e1d00 cmp byte ptr ds:[1D0Eh],0` — проверка в переходе месяца
- `095A a00e1d mov al,ds:[1D0Eh]` — чтение
- `0960 b90200 mov cx,2; 0963 f7f9 idiv cx` → `0965 a20e1d mov ds:[1D0Eh],al` — **затухание /2** (арифметический сдвиг вправо)
- `25DD a00e1d mov al,ds:[1D0Eh]` — чтение (банк: `25E2 f7268846 mul [4688h]` — × oil_price)
- `25FA a00e1d mov al,ds:[1D0Eh]` — чтение (банк: второй операнд в формуле)
- `261C fe060e1d inc byte ptr ds:[1D0Eh]` — **инкремент** (банк: при взятии кредита)
- `5ADA c6060e1d00 mov byte ptr ds:[1D0Eh],0` — сброс (инициализация)

**Вывод:** `1D0Eh` — **счётчик взятий кредита**, затухающий /2 каждый месяц (0965). В банке (25DD..261C) используется как множитель для расчёта цены залога/выкупа: `oil_price × 1D0Eh` и `(oil_price/2) × 1D0Eh + oil_price` → `[4688h]`. Инкрементируется при каждом взятии кредита (261C). Не «просто затухание /2» — это счётчик с затуханием.

### D3 (17.110) — порог бедности банка

Дамп: `out/r1-D3-context.txt` (2340..239A).

**[FIX]** `236A 8b85f244 mov ax,[di+44F2h]` (balance[P], di=P×6) → `2376 b99000 mov cx,90h; 2379 31f6 xor si,si; 237B bf5043 mov di,4350h` → `237E 9ab4096214 call 1462:09B4` (RealCompare) → `2383 7615 jbe 239A` (skip если balance ≤ порог).
Константа `90h:0:4350h`: E=0x90=144, M=(0x4350<<16)|0=0x43500000, M'=0xC3500000, value=0xC3500000×2^(144−160)=0xC3500000/65536=**50000.0**.
Сравнение: **balance[P] > 50000.0** → если да, показать диалог 1EC1/1ECA (богатство). ТЗ утверждает «0.263 (17232×2⁻¹⁶)» — **ошибка**: 17232=0x4350 — это младшие 16 бит, но полная константа `90h:0:4350h` = 50000.0 (контрольная проверка: `82h:0:4000h`=3.0, `87h:0:4800h`=100.0 — формула верна). §5.1/§15 должны указать порог = **50000.0**, не 0.263.

### D4 (17.117) — сброс 469Bh

**[OK]** `0939 c6069b4600 mov byte ptr ds:[469Bh],0` — адрес записи **0939** (подтверждено в B1). Паттерн `c6069b4600` верен.

### D5 (17.109) — отопление

Дамп: `out/r1-endomonth-A.txt` (0539..06BD).

**[FIX]** Расчёт heating_oil_cost по сезонам:
- **Зима** (месяцы 1,2,11,12 — `053C cmp ax,1; 0541 cmp ax,2; 0546 cmp ax,0Bh; 054B cmp ax,0Ch` → `0550`): `oil_price[P] / 2.0` (RealDiv `cx=82h,di=0` @056B) → RealRandom @057A → `× R` (RealMul @0582) → `oil_price / 2.0` (RealDiv `cx=82h,di=0` @05A5) → RealAdd @05B4 → = `oil_price × (1+R) / 2.0` → `[44B6h]`
- **Осень/весна** (месяцы 3,10 — `05C7 cmp ax,3; 05CC cmp ax,0Ah` → `05D1`): `oil_price / 3.0` (RealDiv `cx=82h,di=4000h` @05EC) → RealRandom → `× R` → `oil_price / 3.0` (RealDiv `cx=82h,di=4000h` @0627) → RealAdd → = `oil_price × (1+R) / 3.0` → `[44B6h]`
- **Лето** (остальные — `0649`): `oil_price / 4.0` (RealDiv `cx=83h,di=0` @0664) → RealRandom → `× R` → `oil_price / 4.0` (RealDiv `cx=83h,di=0` @069E) → RealAdd → = `oil_price × (1+R) / 4.0` → `[44B6h]`

Константы: 2.0 (`82h:0:0`), 3.0 (`82h:0:4000h`), 4.0 (`83h:0:0`). RealDiv: 1462:09AA; RealRandom: 1462:0E65; RealMul: 1462:09A4; RealAdd: 1462:0992.
**Вердикт:** дамп = `oil_price × (1+R) / K` (K=2/3/4), **деление** на K, а не умножение. §10 «× {2,3,4}» — **FIX**: привести к `÷ {2,3,4}` (или `oil_price × (1+R) / {2,3,4}`).

---

## Фаза E — блоки 4–7 §10

Дамп: `out/r1-E-blocks4567.txt` (0B4C..1099).

### E1 — блок 4 (проценты 0B4C..0E7E)

**[OK]** Цикл m=1..12: `0B8E c6068e4601 mov byte ptr [468Eh],1` (m:=1) → `0B95 fe068e46 inc [468Eh]` (m++) → `0E77 803e8e460c cmp byte ptr [468Eh],0Ch` (12) → `0E7C 7403 je 0E81` (exit) → `0E7E e914fd jmp 0B95` (loop).
Тип 1 (кредит 4186h, rate 430Ch): `0BE7 8a850c43 mov al,[di+430Ch]` (rate = `430Ch[m][P]`, di=P×6 + m×1Eh, stride m=30) → `0BEF call 1462:09B8` (IntToReal) → `0C23 call 1462:09A4` (RealMul: loans[m][P] × rate) → `0C28 b98700 mov cx,87h; 0C2D bf0048 mov di,4800h` (100.0) → `0C30 call 1462:09AA` (RealDiv: ÷100.0) → RealAdd @0C64: `loans[m][P] += loans[m][P] × rate / 100.0`. Запись: `[di+4186h]` @0C8C (stride m×30 + P×6).
Тип 2 (кредит 401Eh, rate 4348h): `0D56 8a854843 mov al,[di+4348h]` (rate = `4348h[m][P]`) → аналогично → `loans[m][P] += loans[m][P] × rate / 100.0`, запись `[di+401Eh]` @0DFB. Paid_interest: `[di+4018h] += result` (тип 1) @0CFC; `[di+3FFAh] += result` (тип 2) @0E6B.

### E2 — блок 5 (ставки 0E81..100A)

**[OK]** Для 468Ah @0E81..0F44:
1. `0E81 a1a603 mov ax,ds:[3A6h]; 0E84 050200 add ax,2` (month+2) → `0E89 call 1462:09B8` (IntToReal)
2. `0EA0 8b85d444 mov ax,[di+44D4h]` (oil_price[active]) → `0EAF call 1462:09AA` (RealDiv: oil_price / (month+2))
3. `0EB7 call 1462:0E65` (RealRandom) → `0EBF call 1462:09A4` (RealMul: × R1)
4. `0EE2 b98400 mov cx,84h; 0EE7 31ff xor di,di` (**8.0**) → `0EE9 call 1462:09AA` (RealDiv: oil_price / 8.0)
5. `0EF1 call 1462:0E65` (RealRandom) → `0EF9 call 1462:09A4` (RealMul: × R2)
6. `0F1C b98400 mov cx,84h; 0F21 bf0020 mov di,2000h` (**10.0**) → `0F24 call 1462:09AA` (RealDiv: oil_price / 10.0)
7. `0F2C call 1462:0992` (RealAdd: R1/(month+2)×oil + R2/8×oil + oil/10)
8. `0F34 call 1462:0992` (RealAdd) → `0F39 call 1462:09C4` (trunc) → `0F3E 050300 add ax,3` (+3) → `[468Ah]` @0F44

Для 4688h @0F47..100A — идентично (второй рынок), результат → `[4688h]` @100A.
Формула: `trunc(oil_price × (R1/(month+2) + R2/8.0 + 1/10.0)) + 3`. Константы: K1=**8.0** (`84h:0:0`), K2=**10.0** (`84h:0:2000h`). Random: RealRandom (1462:0E65) — [0,1), вызовы @0EB7 и @0EF1.

### E3 — блоки 6–7 (100D..1099)

**[OK]** Блок 6a (anti-hoarding 468Ah): `100D 833e8a4628 cmp word ptr [468Ah],28h` (40) → `1012 7610 jbe 1024` (skip если ≤40) → `1014 b009 mov al,9; 1017 9ac019b60d call far 0DB6:19C0` (Random wrapper [1..9]) → `101E 051e00 add ax,1Eh` (+30) → `[468Ah]` @1021 = [31..39].
Блок 6b (событие 0.7): `1024 9a650e6214 call 1462:0E65` (RealRandom) → `1029 b98033 mov cx,3380h; 102C be3333 mov si,3333h; 102F bf3333 mov di,3333h` (**0.7**) → `1032 call 1462:09B4` (RealCompare) → `1037 7305 jae 103E` (skip если R ≥ 0.7) → `1039 9ad10fb60d call far 0DB6:0FD1` (событие).
Блок 7 (событие 0.75): `103E 9a650e6214 call 1462:0E65` (RealRandom) → `1043 b98000 mov cx,80h; 1046 31f6 xor si,si; 1048 bf0040 mov di,4000h` (**0.75**) → `104B call 1462:09B4` (RealCompare) → `1050 7305 jae 1057` (skip если R ≥ 0.75) → `1052 9af112b60d call far 0DB6:12F1` (событие).
Запись истории цен: `1057 a1ce44 mov ax,ds:[44CEh]` (land_price) → `1062 8b3ea603 mov di,ds:[3A6h]` (month) → `106E 89859c45 mov [di+459Ch],ax` (land_price_history[month]) @106E..1076. `107A a1d444 mov ax,ds:[44D4h]` (oil_price) → `1091 89855445 mov [di+4554h],ax` (oil_price_history[month]) @1091..1099.
Константы: 0.7 = `3380h:3333h:3333h` (E=0x80, M=0x33333333, M'=0xB3333333, value=0xB3333333×2^(-32)=0.7), 0.75 = `80h:0:4000h` (E=0x80, M=0x40000000, M'=0xC0000000, value=0xC0000000×2^(-32)=0.75). Вызовы: `0DB6:0FD1` @1039, `0DB6:12F1` @1052.

---

## Итоговая таблица «было → стало»

| Пункт | Было (§10/§8/§15 v7.42) | Стало (дамп) | Вердикт |
|---|---|---|---|
| A1–A10 | §10 EndOfMonth | Подтверждено побайтово | OK (×10) |
| B1 | 0936/0933 для сброса 469Bh | **0939** (`c6069b4600`) | OK (адрес уточнён) |
| C1 | Лотерейная ветка? | 46A0h — флаг «год%5», 2 читателя, **нет лотереи** | OK |
| C2 | time_played += elapsed | Подтверждено @0998, time_ref @0A88..0ABA | OK |
| C3 | — | Закрыто в C1: лотереи нет | OK |
| D1 | `trunc(80+25R)` или `[46..70] mod 256`? | `trunc(80+25R)` → [80..104], константа 70.0 (`87h:0:0C00h`) | OK |
| D2 | «затухание /2» vs «счётчик взятий» | **Счётчик взятий кредита** с затуханием /2/мес, inc @261C | OK |
| D3 | Порог = 0.263 (17232×2⁻¹⁶) | **50000.0** (`90h:0:4350h`), сравнение balance[P] > 50000.0 | **FIX** |
| D4 | Адрес сброса 469Bh | **0939** (`c6069b4600`) | OK |
| D5 | §10 «× {2,3,4}» | **`÷ {2,3,4}`**: `oil_price × (1+R) / K` | **FIX** |
| E1 | loans[m][P] += loans × rate/100, m=1..12 | rate = `430Ch[m][P]` / `4348h[m][P]`, stride m=30, цикл 1..12 | OK |
| E2 | trunc(oil×(1/10 + R2/8 + R1/(month+2)))+3 | K1=**8.0** (`84h:0:0`), K2=**10.0** (`84h:0:2000h`) | OK |
| E3 | 0.7/0.5, вызовы 0DB6:0FD1/12F1 | **0.7** (`3380h:3333h:3333h`) и **0.75** (`80h:0:4000h`), не 0.5 | **FIX** |

---

## Скретч-дампы `out/`

| Файл | Назначение | Команда перегенерации |
|---|---|---|
| `out/r1-endomonth-A.txt` | EndOfMonth фаза A (020E..0930) | `node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x0 --ip 0x020E --until 0x0931 --out out/r1-endomonth-A.txt` |
| `out/r1-endomonth-BC.txt` | Фазы B+C (0933..0B4B) | `node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x0 --ip 0x0933 --until 0x0B4C --out out/r1-endomonth-BC.txt` |
| `out/r1-D1-4691.txt` | D1 формула 4691h/4692h (2F34..30AE) | `node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x0 --ip 0x2F34 --until 0x30AF --out out/r1-D1-4691.txt` |
| `out/r1-D3-bank-threshold.txt` | D3 порог банка (2370..2390) | `node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x0 --ip 0x2370 --until 0x2390 --out out/r1-D3-bank-threshold.txt` |
| `out/r1-D3-context.txt` | D3 контекст (2340..239A) | `node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x0 --ip 0x2340 --until 0x239B --out out/r1-D3-context.txt` |
| `out/r1-E-blocks4567.txt` | E1–E3 блоки 4–7 (0B4C..1099) | `node scripts/disasm_entry.js game/COMERSNT.EXE --cs 0x0 --ip 0x0B4C --until 0x109A --out out/r1-E-blocks4567.txt` |
| `out/r1-1D0E-refs.txt` | D2: все обращения к 1D0Eh | `node scripts/find_refs.js --byte 0e1d --src disasm --out out/r1-1D0E-refs.txt` |
| `out/r1-46A0-all.txt` | C1: все обращения к 46A0h | `node scripts/find_refs.js --byte a046 --src disasm --out out/r1-46A0-all.txt` |
| `out/r1-46A0-write.txt` | C1: запись в 46A0h | `node scripts/find_refs.js --byte a2a046 --src disasm --out out/r1-46A0-write.txt` |
| `out/r1-46A0-read-a.txt` | C1: чтение a0a046 (0 hits) | `node scripts/find_refs.js --byte a0a046 --src disasm --out out/r1-46A0-read-a.txt` |