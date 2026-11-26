# Задачи

## 1. Денежная модель

- [ ] 1.1 Ввести `MoneyMath` в `core/domain/money` (scale 2, `HALF_UP`, `normalize`, `of`, `ofCents`, `multiplyBy`, `min`) по требованию «Денежные величины представлены BigDecimal»; проверить `:core:test --tests "*MoneyMathTest"`.
- [ ] 1.2 Перевести денежные поля `World`, `AssetPrices`, `Player` (кроме банковских сумм), `MonthlyStructures` (кроме банковских массивов) на `BigDecimal`, обновить `startNewGame` и core-фикстуры `TestGameSessions`/`StartNewGameTest` по требованиям «Денежные величины представлены BigDecimal» и «Граница денежных и не-денежных величин»; проверить `:core:test`.
- [ ] 1.3 Перевести банковские суммы на `BigDecimal`: `Player.depositsTotal`, `Player.loansTotal`, `MonthlyStructures.deposits`, `MonthlyStructures.loans`; обновить нули `startNewGame`, `TestGameSessions` и связанные тесты по требованию «Граница денежных и не-денежных величин»; проверить `:core:test`.
- [ ] 1.4 Адаптировать `PartyScreen` (баланс, вклады, кредиты, стоимости активов) и GUI-фикстуры `TestSessions`/`PartyScreenTest` к `BigDecimal` без изменения отображаемых целых значений по требованию «Денежные величины представлены BigDecimal»; проверить `:ui:gui:test` и `build` (после 1.2 и 1.3).

## 2. Событийная модель

- [ ] 2.1 Ввести типы `GameEvent`, `MonthClosed`, `TaxCharge`, `TaxKind`, `PriceUpdate`, `PriceAsset` в `core/domain/event` по требованию «Структурированный payload без текстов»; проверить `:core:test --tests "*GameEventTest"`.
- [ ] 2.2 Ввести `MonthClose` — заглушечный расчёт налога и цен земли/нефти с обновлением историй — по требованиям «Налоговое начисление заглушки», «Изменение цен заглушки», «Оригинальные формулы не применяются»; выполнять после 1.2, 1.3 и 2.1; проверить `:core:test --tests "*MonthCloseTest"`.
- [ ] 2.3 Расширить `GameEngine`: `RandomSource`, `Flow<GameEvent>`, граница месяца, публикация `MonthClosed` ровно один раз, порядок «снапшот → событие», at-most-once, детерминизм — по требованиям «Поток событий движка», «Публикация MonthClosed на границе месяца», «Вне границы месяца месячных изменений нет», «Снимок — источник истины, событие at-most-once», «Единый поток случайности»; выполнять после 2.2; проверить `:core:test`.

## 3. Точка сборки

- [ ] 3.1 Передать единый `RandomSource` из `RootComponent` в `startGame` и `GameEngine`, обновить `RootComponentTest` проверкой продолжения потока по требованию «Единый поток случайности»; выполнять после 1.2, 1.3 и 2.3; проверить `:ui:shared:test` и `build`.

## 4. Интеграция

- [ ] 4.1 Техническая: прогнать `.\gradlew.bat :core:test` и `.\gradlew.bat build`, подтвердить отсутствие регрессий и архитектурный тест; приложить код возврата и фрагмент вывода.
