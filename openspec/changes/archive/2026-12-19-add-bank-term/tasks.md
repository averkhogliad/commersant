# Tasks: add-bank-term

## 1. Ядро

- [ ] 1.1. `core/domain/session/BankOperation.kt`: параметр `term` у `OpenDeposit`/`TakeLoan`
  (по умолчанию — заглушечные 3/2), константы `STUB_*_TERM_MONTHS`, `MIN/MAX_TERM_MONTHS`,
  причина отказа `TERM_OUT_OF_BOUNDS`.
- [ ] 1.2. `core/application/bank/BankOperation.kt`: слот месяца получает
  `operation.term.toDouble()`; отказ вне 1..11; прокси-константы сроков сохранены.
- [ ] 1.3. Тесты ядра: срок в слот, границы, отказ вне диапазона.

## 2. Общий UI-слой

- [ ] 2.1. `ui/shared/content/BankMessages.kt`: `ASK_TERM` (§14.3).
- [ ] 2.2. `ui/shared/party/BankPanelState.kt`: срок `Int?` в состоянии, гейт целой суммы,
  построение интента.
- [ ] 2.3. `ui/shared/party/BankPanelComponent.kt`: выбор и шаг срока, сбросы шага.
- [ ] 2.4. `ui/shared/party/PartyComponent.kt`: релей ввода срока.
- [ ] 2.5. `ui/shared/party/BankOperationMessages.kt`: маппинг `TERM_OUT_OF_BOUNDS`.
- [ ] 2.6. Тесты общего слоя: состояние, компонент, сообщения, контент.

## 3. GUI

- [ ] 3.1. `ui/gui/screens/BankPanel.kt`: степпер срока + вопрос, карточка «Условия» со
  ставками мира, фильтр целых цифр поля суммы, теги и подсказки.
- [ ] 3.2. `ui/gui/screens/PartyScreen.kt`: цвет выходного дня недели; клавиши Z/N биржи;
  стрелки ↑/↓ контрола срока.
- [ ] 3.3. `ui/gui/screens/EstatePanel.kt`, `ExchangeWindow.kt`: канонические единицы
  запасов; фильтр целых цифр полей количества.
- [ ] 3.4. `widgets/AppStepper.kt`, `widgets/InputFilters.kt`: степпер и фильтры ввода.
- [ ] 3.5. Тесты GUI: банк (степпер, стрелки, ставки, фильтр), биржа (Z/N, фильтр),
  имущество (единицы, фильтр).

## 4. Спеки и проверка

- [ ] 4.1. Дельты: `game/bank-operations`, `game/bank-ui` (этот каталог).
- [ ] 4.2. `openspec validate --all --strict`.
- [ ] 4.3. `:core:test`, `:ui:shared:test`, `:ui:gui:test`.
