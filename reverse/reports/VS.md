# Topic VS

## Subagent 1 (постановщик)

## Known
- Status panel routine 0000:14F6..0000:1957; the extra field block is 0000:1923..0000:1964, immediately after "Подоходный налог:" (0000:11B3).
- Label is the TP string at 0000:11C5; length prefix 03, text bytes 42 43 3A = "BC:"; pushed at 0000:1929 through 0DB6:0458.
- Displayed value read at 0000:1938..0000:1954: active player from DS:[4695h], DI = active × 6, value from DS:[44D4h + DI] = oil_price[active].
- oil_price[active] already documented in STATE: per-player "заметность"/anti-hoarding score ~ wealth/9, used as event-probability multiplier.

## Unknown
- Exact semantic name/acronym for label: disasm has "BC:"; UI concept calls it "VS"; no comment explains acronym. Whether screenshot's "%" suffix is actually attached remains unconfirmed because this block does not push 0x25 "1%" after number.
- 0000:11C5 not in STATE §16 status-panel table; 17.70 remains open.

## Search assignment
- Run find_refs.js --mov-di 0x11C5 --seg 0000 and collect entry points.
- Scan panel/disasm for other active × 6 + DS:[44D4h] display paths and undetected strings after 0000:11B3..11D0.
- Reconcile UI concept VS 27% with dump field and document alias/name decision.

## Verdict
Viable for fact recovery; only naming/abbreviation and percent-suffix context remain unresolved.

## Subagent 2 (исполнитель)

Verified (read-only):
- 0000:1923..1964: prints label 0000:11C5 = TP-string BC:, then formats/pushes oil_price[active] from [di+44D4h], where di = [4695h] * 6 (active player, 1..N indexing).
- 0000:11C5 label bytes: 03 42 43 3A -> BC
