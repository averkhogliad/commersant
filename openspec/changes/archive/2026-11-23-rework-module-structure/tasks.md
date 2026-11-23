# Задачи

## 1. Baseline и подготовка

- [x] 1.1 Техническая: выполнить `gradlew :ui-tui:dependencies --configuration runtimeClasspath` и сохранить фрагмент с `decompose-compose`, `compose.foundation`, `skiko` как baseline для сверки после изменения; результат — отчёт содержит указанные координаты

## 2. Зонтичная группа приложений (решение 1)

- [x] 2.1 Техническая: перенести каталог `app-desktop` в `app/desktop`, заменить в `settings.gradle.kts` объявление `:app-desktop` на `:app:desktop`; результат — `gradlew projects` перечисляет `:app:desktop` и не содержит `:app-desktop`
- [x] 2.2 Техническая: переименовать пакет точки входа GUI на `net.averkhoglyad.commersant.app.desktop` и обновить `mainClass` в блоке `compose.desktop`; результат — `gradlew :app:desktop:classes` успешен, файл `app/desktop/build/classes/kotlin/main/net/averkhoglyad/commersant/app/desktop/MainKt.class` существует, строка `mainClass` совпадает с этим пакетом

## 3. Терминальное приложение и точка входа (решение 2)

- [x] 3.1 Техническая: добавить в `:ui-tui` публичную функцию запуска, инкапсулирующую `runBlocking { runMosaic { … } }`, и удалить файл точки входа из адаптера; результат — `gradlew :ui-tui:compileKotlin` успешен, в `:ui-tui` не остаётся `fun main`, функция запуска присутствует в скомпилированных классах адаптера
- [x] 3.2 Техническая: создать модуль `app/tui` с применением `commersant.kotlin-jvm` и `application`, `mainClass = net.averkhoglyad.commersant.app.tui.MainKt`, зависимостью только от `:ui-tui`, и включить `:app:tui` в `settings.gradle.kts`; результат — `gradlew :app:tui:classes` успешен и `app/tui/build/classes/kotlin/main/net/averkhoglyad/commersant/app/tui/MainKt.class` существует
- [x] 3.3 Техническая: подтвердить изоляцию хоста от рендеринга — выполнить `gradlew :app:tui:dependencies --configuration compileClasspath` и убедиться, что в графе нет `mosaic-runtime`, `compose.runtime` и плагинов Compose; результат — отчёт без указанных координат

## 4. Изоляция терминального адаптера от графики (решение 3)

- [x] 4.1 Техническая: удалить `implementation(libs.decompose.compose)` из `ui-tui/build.gradle.kts`, сохранив `libs.decompose`; результат — `gradlew :app:tui:dependencies --configuration runtimeClasspath` не содержит `extensions-compose`, `skiko`, `compose.ui`, `compose.foundation`, `compose.material3`, при этом `decompose` присутствует, а baseline из 1.1 больше не воспроизводится

## 5. Машинная проверка отсутствия графики (решение 4)

- [x] 5.1 Техническая: добавить в `build-logic` чистую функцию-предикат `forbiddenCoordinates`, отклоняющую группы `org.jetbrains.skiko` и запрещённые `org.jetbrains.compose.*`, и unit-тест на неё; результат — тест в `build-logic` проходит, кейсы с `skiko`/`compose.ui`/`compose.foundation` отклоняются, кейсы с `compose.runtime`/`compose.annotation-internal`/пустым списком проходят
- [x] 5.2 Техническая: добавить в `build-logic` precompiled-скрипт `commersant.tui-application` (применяет `commersant.kotlin-jvm` и `application`), регистрирующий задачу `verifyNoGraphicsClasspath` по `runtimeClasspath` и подключающий её к `check`, с сообщением, перечисляющим найденные координаты; результат — `gradlew -p build-logic build` успешен, задача зарегистрирована в скрипте
- [x] 5.3 Техническая: применить `commersant.tui-application` в `app/tui/build.gradle.kts` вместо прямого применения плагинов; результат — `gradlew :app:tui:verifyNoGraphicsClasspath` успешен и задача `:app:tui:check` включает её (`gradlew :app:tui:check` выполняется без ошибок)

## 6. Документация и архитектурное решение

- [x] 6.1 Техническая: создать `docs/adr/005_module_umbrella.md` (ID 0005) с решениями о зонтике `app`, изоляции терминального адаптера от графики, резерве Android и ссылкой на уточняемые пункты ADR 0003; результат — файл существует, содержит разделы ADR-формата проекта и ссылку на ADR 0003
- [x] 6.2 Техническая: внести запись об ADR 0005 в `docs/2_decision_log.md` в формате существующих записей; результат — запись присутствует и совпадает по заголовку с файлом из 6.1
- [x] 6.3 Вспомогательная: обновить таблицу модулей и команды запуска в `README.md` (`:app:desktop:run`, `:app:tui:run`, `app/` в структуре); результат — в `README.md` нет упоминаний `app-desktop`
- [x] 6.4 Вспомогательная: обновить таблицу структуры и команды запуска в `AGENTS.md`, включая зеркало ADR 0005; результат — в `AGENTS.md` нет упоминаний `app-desktop`, новая структура перечислена
- [x] 6.5 Вспомогательная: обновить упоминание модуля точки входа в `openspec/changes/add-gui-layout/design.md` на новую координату; результат — в этом файле нет упоминаний `app-desktop`

## 7. Интеграционные проверки

- [x] 7.1 Техническая: выполнить полную сборку `gradlew build` и убедиться, что компиляция всех модулей и тесты проходят, включая ArchUnit-тест направления зависимостей ядра
- [x] 7.2 Техническая: выполнить `gradlew check` и убедиться, что задача `verifyNoGraphicsClasspath` отрабатывает в общей проверке, а `gradlew :app:tui:dependencies --configuration runtimeClasspath` не содержит графических координат из решения 3
- [x] 7.3 Техническая: выполнить `gradlew :app:desktop:createDistributable` и убедиться, что конфигурация дистрибутива разрешается (форматы, `packageName`, `mainClass`); при недоступности `jpackage` в окружении зафиксировать это в описании реализации и проверить конфигурацию через `gradlew :app:desktop:tasks`
