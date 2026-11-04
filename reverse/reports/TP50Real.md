# Topic TP50Real

## Subagent 1 (постановщик)

## Что есть в дизасме/RTL
Специальных конвертеров TP 5.0 Real <-> IEEE-754 double или отдельного byte converter не обнаружено. Формат TP Real работает как нативный арифметический тип Turbo Pascal 5.0:
- арифметика: 1462:0992 RealAdd, :0998 RealSub, :099E RealSquare, :09A4 RealMul, :09AA RealDiv, :09B4 RealCompare, :09B8 RealFromInt, :09BC RealRound, :09C4 RealTrunc, :0B66 RealSqrt;
- случайные числа: 1462:0E4F Random, :0E65 RandomReal, :0E9E LCG (×0x8405);
- строковое представление: 1462:13B8 FormatFloat, 0DB6:0B1E RealToString, 0DB6:0F69 вывод Real в панель;
- файловые операции REC: 1462:19FC OPEN, :1A2A BlockRead, :1A33 Rewrite, :1ADF BlockWrite, :1AAB Close (v7.44: write-path также привязан к 0000:09CE..0A59);
- поддержка рекордов: 0DB6:1783..1916 BuildRecFileName, 0DB6:1EF8 InsertLeaderboardRecord, 0DB6:40CB ShowLeadersTable.

Формула:
E = CX & 0xFF
M = (DI << 16) | SI
value = sign ? -(M' × 2^(E-160)) : (M' × 2^(E-160))

## Формат REC
15 записей по 44 байта, Real поля по +0x0B..0x10 balance, +0x11..0x16 land, +0x17..0x1C oil.

## Нужна ли эмуляция
- Для 100% совместимости сейвов/лидерборда - да, нужен codec TPReal 6 bytes <-> runtime number в I/O слое.
- Для внутренней модели данных строго эмулировать все TP операции не обязательно, но значения точно помещаются в f64.
- Для побайтового воспроизведения оригинала лучше либо эмулировать TP Real-арифметику/сравнения, либо зафиксировать canonicalization в кодеке и добавить тесты на граничные значения.

## Практический вывод
Нет готового RTL-helper, который переводит TP Real в IEEE. Источник истины - формула из STATE §5 плюс INIT/REC-семантика из STATE §12 и docs/7 §6. В ремейке разумно выделить тип TPReal/value object с encode6()/decode6() для REC и использовать его в слое совместимости.
