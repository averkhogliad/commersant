# Задачи

## 1. Payload-сверка по паре «имя → тип» (`core`)

- [ ] 1.1 В `YearClosedEngineTest` заменить helper `declaredFieldNames` на helper типовой проекции `declaredFieldTypes(type): Map<String, Class<*>>` над `declaredFields.associate { it.name to it.type }` и убедиться, что других потребителей именного helper'а не осталось (design §1)
- [ ] 1.2 Перевести кейс `december month closed payload keeps month semantics` на сравнение с картой `closedMonth → YearMonth::class.java`, `taxes → List::class.java`, `bankUpdate → BankUpdate::class.java`, `priceUpdates → List::class.java` и убедиться, что кейс проходит (design §1; `design.md` §5 change `harden-events-minors`)
- [ ] 1.3 Привести к той же форме проверки `YearClosed`: кейс `year divisible by five closes without anniversary or lottery in payload and state` в `YearClosedEngineTest` и кейс `year closed payload declares only closed year` в `GameEventTest` — карта `closedYear → Int::class.javaPrimitiveType` (design §1)
- [ ] 1.4 Сохранить без изменения `GameEventTest.payload types carry no text fields` и упорядоченное сравнение `YearClosedEngineTest.kt:436`; убедиться, что индексной адресации `declaredFields[...]` в затронутых файлах нет (design §1, «Последствия»)
- [ ] 1.5 Мутационно доказать различающую силу: временно сменить тип поля `MonthClosed`, временно добавить поле с запрещённым типом (`String`), временно переименовать поле — каждый раз целевой кейс красный; временно переставить объявление полей — кейс зелёный; каждую мутацию откатить и убедиться, что `git diff` не содержит правок `core/src/main` (design §1, «Стратегия проверки»)
- [ ] 1.6 Запустить `.\gradlew.bat :core:test` и убедиться, что прогон зелёный; зафиксировать команду, код возврата и фрагмент вывода

## 2. Class-KDoc `YearPanelTest` соответствует проверкам

- [ ] 2.1 Переписать финальную фразу class-KDoc `YearPanelTest` (строки 31-33): удалить утверждение «поэтому тест не зависит от кода оверлея», описать фактическую зависимость — поздравление передаётся production-параметром `message` экрана `PartyScreen`, узлы оверлея тест не собирает, но утверждает отрендеренные оверлеем строки баннера и не зависит от вёрстки оверлея (design §2)
- [ ] 2.2 Сверить новый текст с кейсом `open year greeting does not change panel values` (`:186-219`, ассерты баннера `:210-211`) и убедиться, что KDoc не утверждает большую независимость, чем проверяет тест (design §2)
- [ ] 2.3 Убедиться, что изменён только текст комментария: тело класса, кейсы, снапшоты, импорты и число утверждений не изменились (design §2, «Последствия»)
- [ ] 2.4 Запустить `.\gradlew.bat :ui:gui:test` и убедиться, что прогон зелёный; зафиксировать команду, код возврата и фрагмент вывода

## 3. Интеграционные проверки

- [ ] 3.1 Запустить на интегрированном состоянии `.\gradlew.bat :core:test`, `.\gradlew.bat :ui:gui:test`, `.\gradlew.bat build`; убедиться, что все три команды возвращают код `0`, и зафиксировать вывод
- [ ] 3.2 Проверить дифф цикла: содержит только `core/src/test/**` и комментарий `ui/gui/src/test/**`; `core/src/main`, `ui/shared/src/main`, `ui/gui/src/main`, `openspec/**/specs/**` и артефакты прошлых changes не изменены; мутации отсутствуют
- [ ] 3.3 Убедиться, что число уникальных утверждений затронутых кейсов не уменьшено и набор запретов payload не ослаблен (четыре поля `MonthClosed` с типами, `closedYear` с типом, проверка текстовых полей сохранена)
