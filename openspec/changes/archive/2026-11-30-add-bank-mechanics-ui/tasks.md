# Задачи

## 1. Контент банка и модель сообщений

- [ ] 1.1 Добавить `core/domain/content/BankMessages.kt`: константы `BANK_TITLE` («Банк Ivanov & Co.», `0000:1DC7`), `ASK_LOAN_AMOUNT` («Какую сумму вы хотели бы взять:», `0000:1EFE`), `ASK_DEPOSIT_AMOUNT` («Какую сумму вы хотели бы дать:», `0000:1F2D`), `SORRY` («Извините», `0000:1EC1`), `TOO_MUCH` («Это многовато!», `0000:1F1E`) с KDoc-ссылками на `docs/original/9_content_catalog.md` §14.3. Проверить `.\gradlew.bat :core:test`.
- [ ] 1.2 Переименовать `MonthMessage` в `PartyMessage` (поля `title`, `line`, `yearGreeting` без изменений), вынести тип в отдельный файл, переименовать свойство компонента `monthMessage` в `message` и тестовый класс `MonthMessageOverlayTest` в `PartyMessageOverlayTest`, обновить ссылки в `ui/shared`, `ui/gui` и тестах; убедиться, что `grep -w MonthMessage` ничего не находит, а `:ui:shared:test` и `:ui:gui:test` зелёные.
- [ ] 1.3 Добавить `ui/shared/.../startup/BankOperationMessages.kt`: `accepted` — хром-строка «Вклад открыт: N» / «Заём получен: N» с суммой целым числом гроблей; `rejected` — исчерпывающий `when` без `else` по всем `BankOperationRejectionReason` с каноническими `SORRY`/`TOO_MUCH`. Добавить `PartyMoneyFormat.formatGrobels(BigDecimal)` (scale 0, `HALF_UP`) и перевести на него `formatAmount(BigDecimal)` в `PartyScreen`. Проверить юнит-тестами: точные тексты, формат `400.00` → `400`, `1000.50` → `1001`, перебор всех причин отказа; `.\gradlew.bat :ui:shared:test`.

## 2. Панель и пауза в компоненте партии

- [ ] 2.1 Добавить `ui/shared/.../startup/BankPanelState.kt`: `BankOperationKind` (`DEPOSIT`, `LOAN`) и `BankPanelState` с полями `operation`/`amount`, вычисляемыми `parsedAmount` и `canConfirm`; разбор без локали (`trim`, `,` → `.`, `BigDecimal`), нормализация к scale 2, положительность по нормализованному значению. Тест: пусто, `abc`, `0`, `-5`, `0.001`, `400,50`.
- [ ] 2.2 Расширить `PartyComponent`: `bankPanel: StateFlow<BankPanelState?>`, intents `openBankPanel`, `closeBankPanel`, `selectBankOperation`, `updateBankAmount`, `confirmBankOperation`; обобщить интервал `messagesOpen` до `holdOpen` (сообщения или панель) с сохранением `manualPauseIntent`; подтверждение вызывает `engine.bank`, кладёт сообщение в общую очередь и очищает поле; панель не открывается при открытом сообщении. Тест: пауза/возобновление, ручное намерение, вклад и заём, отказы сверх баланса и лимита, границы (`= баланс`, `= 2 × баланс`), неактивное подтверждение не вызывает движок (снапшот тот же, сообщения нет), очередь и приоритет сообщений, панель удерживает паузу после последнего сообщения. Проверить `.\gradlew.bat :ui:shared:test`.

## 3. Верстка банковской панели в GUI

- [ ] 3.1 Добавить `ui/gui/.../screens/BankPanel.kt` — модальный оверлей панели: заголовок и вопросы суммы из `BankMessages`, баланс/вклады/кредиты из снапшота, переключатель «Вклад»/«Заём», поле суммы, подтверждение (неактивно при `canConfirm == false`), закрытие, подсказка «Введите сумму»; теги для тестов.
- [ ] 3.2 Подключить панель в `PartyScreen` и `RootView`: параметры состояния и колбэки, кнопка «Банк», клавиши F1/Esc/Enter с приоритетом сообщения, Space внутри панели не ставит паузу; оверлей сообщений рисуется поверх панели. Compose-тесты: вход/выход, канонические тексты, значения из снапшота, неактивное подтверждение и отсутствие интента, ввод и подтверждение, границы `0`/`-5`/`50000`, приоритет Enter над панелью, сохранение Space-паузы вне панели. Проверить `.\gradlew.bat :ui:gui:test`.

## 4. ADR и реестр решений

- [ ] 4.1 Создать `docs/adr/009_bank_ui_messages.md` по структуре ADR 0007: контекст, ограничения, решения (модальная панель, единый интервал удержания, сообщения операций в очереди ADR 0007, канонические тексты §14.3 и хром, клавиатурная карта), обоснование, последствия/риски, провенанс. Добавить запись ADR 0009 в `docs/2_decision_log.md` (предмет, выбор, дата 2026-11-30, автор, статус «принято», ссылка на полный ADR, источник). Проверить инспекцией: ADR 0004/0007/0008 не изменены, номер 009 следующий свободный.

## 5. Интеграционные проверки

- [ ] 5.1 Прогнать обязательные проверки и приложить доказательства: `.\gradlew.bat :ui:gui:test`, `.\gradlew.bat :ui:shared:test`, `.\gradlew.bat :core:test`, `.\gradlew.bat build` — exit 0, `BUILD SUCCESSFUL`, 0 failed; `openspec validate add-bank-mechanics-ui --strict` — exit 0, `Change 'add-bank-mechanics-ui' is valid`.
- [ ] 5.2 Подтвердить negative scope: `git diff --name-only c8067d0..HEAD` не содержит `core/.../application`, `core/.../domain/event`, `core/.../domain/session/BankOperation.kt`, `ui/tui`, `app/tui`, `openspec/specs`, `openspec/changes/archive`; в `core/src` нет хрома («Вклад открыт», «Заём получен»), в `ui/gui/src` нет вызовов движка; `grep -w MonthMessage` пуст; новых зависимостей нет.
