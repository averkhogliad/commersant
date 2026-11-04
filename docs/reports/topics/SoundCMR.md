# Topic SoundCMR

## Subagent 1 (постановщик)

## Источники-якоря
- Бэклог: docs/8_RE_tasks_backlog.md, §3, строка «Звук и CMR» — архитектурный/продуктовый вопрос, отдельного RE-task ID нет; ссылки [STATE §7, §14.9], [UI/UX-REMAKE §4.3].
- Реестр дефектов: docs/5_defects_registry.md пункт 14.9 = [НЕ ПРИНЯТО].
- Манифест: docs/0_manifesto.md §6.3 отмечает звук как открытый вопрос и баг octave_id == 9 как то, что «не копируется, а переосмысляется».
- STATE: §7, §13.3, §14.9, §18 (17.139, 17.150).

## Дизасм: CMR и PC Speaker

Ресурс COMCASE.CMR: 1580 байт = 790 пар (byte0, byte1).
Формула из STATE §7:
- octave_id = byte0 % 10 -> table1 (Real[10], DS:1C4Eh)
- interval_id = byte0 / 10 -> table2 (Real[13], DS:1C84h)
- freq = table1[octave_id] * table2[interval_id]
Table1: 0, 5.63, …, 1441.51 Гц; table2 длиной 13.
byte1 используется как DTO/задержка/параметр; в корпусе чаще всего 0x37 (256/790).

Баг 14.9: при octave_id == 9 индексация выходит на table2[0] = 1441.5 вместо ожидаемого значения. Влияет только на звук; игровая логика/экономика не затронуты. В шипнутом COMCASE.CMR ноты покрывают только octave 2–5 (17, 226, 414, 133 пар); octave 9 не встречается.

PC Speaker / fallback:
- BeepFallback(n) по 05D0:0100..01A6, повторяет 3..6 вызовов 0DB6:194F (PlaySoundNote).
- PartyEveningHandler: 0300 color_music_on := 1; 0305 vibro_counter := 0; если [46A1h] != 0 (CMR загружен): loop i=1..([468Dh]×60) -> 0DB6:54D3 MusicLoop; иначе fallback.
- CRT TP 5.0 примитивы: Sound = 1400:02C6, Delay = 1400:029E, NoSound = 1400:02F3.
- Флаг звука sound_enabled [469Eh], стартовое значение 0.

CMR-загрузка: PlayMusicInit = 0DB6:5488..54D0, ищет Comcase.cmr/comcase.cmr. [46A1h] = 1 если файл открыт/загружен.
MusicLoop: 0DB6:54D3 — основной цикл проигрывания.

analyze_cmr.js results: size 1580, sizeOk true, 790 pairs, 0x37 как второй байт: 256 / 790. Оctave distribution: only 2=17, 3=226, 4=414, 5=133; octave 9 absent.

Strings: Color Music, Comcase.cmr, comcase.cmr.

## Назначение/assignment
- Тема согласована как открытый архитектурный вопрос backlog §3; решений по всем вариантам нет.
- Bug 14.9 вынесен как Minor и вне скоупа ремейка pending решения заказчика.
- Рекомендация: CMR не часть обязательного gameplay; звуковое сопровождение ремейка можно описывать как отдельную подсистему с опциональным адаптером CMR, definitive решение остаётся за заказчиком.

## Subagent 2 (исполнитель)\n\nVerified CMR tables and octave invalid path (read-only):\n- game/COMCASE.CMR: 1580 bytes, 790 pairs; sizeOk=true; second byte 0x37 occurs 256/790.\n- Shipped octave distribution (byte0 % 10): only 2=17, 3=226, 4=414, 5=133; octave 9 absent in actual data.\n- DS tables decoded as TP 5.0 Real:\n  * DS:1C4Eh: 9 entries 0..8: 0, 32.703, 65.406, 130.813, 261.626, 523.251, 1046.502, 2093.005, 4186.009.\n  * DS:1C84h: 13 entries 0..12: 8372.018, 1.000, 1.059, 1.122, 1.189, 1.260, 1.335, 1.414, 1.498, 1.587, 1.682, 1.782, 1.888.\n- Invalid path proof: octave_id = byte0 % 10 (0..9) indexes table DS:1C4Eh with *6. Valid table has only indices 0..8; index 9 address becomes DS:1C4Eh + 9*6 = DS:1C84h, i.e. it reads table2[0] = 8372.018... Thus octave_id == 9 is out-of-bounds read.\n