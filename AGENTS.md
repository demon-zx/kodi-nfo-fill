# AGENTS.md

Инструкции для AI-агентов, работающих в этом репозитории.

## Что это за проект

CLI-утилита на Java, которая собирает информацию о фильмах и сериалах через внешнее API
и генерирует `.nfo`-файлы и постеры для медиатеки
Kodi. Дополнительно умеет работать с промежуточным TSV/CSV-файлом списка эпизодов
(выгружать из API и читать обратно), а также генерировать «фейковые» NFO для
локальных сериалов без интернета.

Документация проекта — `readme.md` (на русском, там же список TODO).

## Стек и требования

- Java 11 (source/target в `pom.xml`); на машине может быть установлен JDK 21 — сборка проходит.
- Maven 3.8+ (`mvn`).
- Зависимости: picocli (CLI), Jackson (JSON), JAXB (XML/NFO), MapStruct (маппинг),
  commons-io / commons-lang3 / commons-text / commons-csv, Apache HttpClient 4.5
  (HTTP для wiki-источника, прозрачная gzip-декомпрессия), JUnit 5 (тесты).
- Maven настроен на корпоративный Nexus (`nexus.ticketland.ru`) через пользовательский
  `settings.xml`; при первом запуске offline-сборка может падать — нужен доступ к сети.

## Команды

```bash
mvn clean package     # сборка + тесты, на выходе fat jar
mvn test              # только тесты
mvn -q compile        # быстрая проверка компиляции / генерации MapStruct
```

Артефакты:

- `target/kodi-nfo-fill-1.0-SNAPSHOT-jar-with-dependencies.jar` — основной запускаемый jar;
- `target/kodi-nfo-fill-1.0-SNAPSHOT.jar` — тонкий jar.

Запуск:

```bash
java -jar target/kodi-nfo-fill-1.0-SNAPSHOT-jar-with-dependencies.jar -t <token> <command> [options]
```

`deploy.bat` копирует fat jar в `C:\Box\System\tools\kodi-nfo-fill\` (личный путь,
не трогать без необходимости).

## Структура

```
src/main/java/
  WikiToCSV.java                     # dev-утилита (default package), конвертер wiki -> TSV
  ru/java/fun/
    Main.java                        # точка входа: picocli CommandLine(new Root())
    Input.java                       # устаревшая модель входных данных
    ExecutionException.java          # runtime-ошибка выполнения команды
    command/                         # CLI-команды picocli
      Root.java                      # корневые опции (-u/--uri, -t/--token) и список subcommands
      AbstractCommand.java           # ParentCommand, -v, ленивые Logger и ApiClient, api()
      AbstractMediaCommand.java      # общая опция -e/--extensions
      MovieCommand.java              # movie / mv
      SerialCommand.java             # serial / sr
      FakeSerialCommand.java         # fake-serial / fsr
      TsvToSerialCommand.java        # tsv-serial (aliases: csv, tsv, csv-serial)
      SerialToTsvCommand.java        # serial-tsv / sr-tsv
      Command.java                   # старый интерфейс, командой не используется
    service/
      DataService.java               # абстракция источника данных
      KPDDataService.java            # реализация поверх ApiClient + MapStruct-мапперов
      NfoService.java                # сценарии: заполнение movie/serial, fake serial, lock.txt
      NfoMapper.java                 # service.model -> nfo.*
      NfoFiles.java                  # сохранение/чтение XML через JAXB
      TSVLoader.java / TSVSaver.java # чтение/запись TSV с эпизодами
      EpisodeIdDetector.java         # SxxEyy из имени файла
      SeasonIdDetector.java          # Sxx (для lock.txt)
      Logger.java / PrintStreamLogger.java
      model/                         # доменные модели (Movie, Season, Episode, Person, ...)
      mapper/                        # MapStruct: Api.* -> service.model.*
    kinopoisk/dev/
      Api.java                       # DTO ответов api.kinopoisk.dev (вложенные классы)
      ApiClient.java                 # HttpClient, X-API-KEY, поиск/сезоны/картинки
      AirDateTimeDeserializer.java   # парсинг дат вида yyyy-MM-dd и ISO offset
      Named.java
    nfo/                             # JAXB-модели NFO Kodi
      BaseNfo, MovieNfo, TVShowNfo, EpisodeNfo,
      ActorNfo, RatingNfo, ThumbNfo, UniqueIdNfo, LocalDateAdapter
    util/
      FileUtil.java                  # расширения файлов, поддержка *.part
      Lazy.java
src/test/java/                       # JUnit 5: детекторы, TSVLoader, FileUtil
requests/                            # .http-примеры запросов к Kinopoisk API
```

## Как устроен поток данных

1. Picocli вызывает команду (`*Command.call()`).
2. Команда создаёт `NfoService(log, api())`; `api()` — `KPDDataService` поверх ленивого `ApiClient`.
3. `NfoService` ищет фильм/сериал, запрашивает детали и сезоны через `DataService`.
4. `ApiClient` ходит в `api.kinopoisk.dev` (`X-API-KEY`, v1.4), MapStruct-мапперы
   (`MovieMapper`, `SeasonMapper`, `EpisodeMapper`, `PageMapper`) превращают `Api.*`
   в `service.model.*`.
5. `NfoMapper` превращает домен в JAXB-модели `nfo.*`, `NfoFiles` пишет XML.
6. Постеры скачиваются `ApiClient.saveImage` в файлы рядом с медиа.

Куда пишутся файлы:

- фильм: `<имя файла>.nfo` рядом с видео, постеры `<имя>-poster.jpg` и т.п.;
- сериал: `tvshow.nfo` в каталоге сериала, постеры `poster.jpg` / `poster1.jpg` ...;
- эпизод: `<имя видео>.nfo` рядом с видео.

## Ключевые особенности домена

- **Определение эпизода**: регулярка `S(?<season>\d+).*?E(?<episode>\d+)` (регистронезависимо)
  по имени файла. Не распознанные файлы просто логируются.
- **`.part`-файлы**: `FileUtil` игнорирует хвостовое расширение `.part` при определении
  расширения и при замене расширения на `.nfo`.
- **`lock.txt`** в каталоге сериала: по строке на сезон (например `S02`), строки с `#` —
  комментарии. Эпизоды «залоченных» сезонов не перезаписываются.
- **Повторный запуск**: `movie` без `--update` не трогает существующий `.nfo`, а берёт имя
  из него; `--force` заставляет перезаписать.
- **TSV-формат** (tab-separated, заголовок обязателен):
  `Episode id` (`s2e3`), `Episode name`, `Original episode name`,
  `Premiere <java time pattern>`, `Description`.
  `TSVSaver` сам выбирает, какие необязательные колонки писать; `TSVLoader` ищет колонку
  премьеры по префиксу `Premiere ` и парсит дату указанным в заголовке паттерном
  (с fallback на `dd.MM.yy`, `dd.MM.yyyy`, `dd MMM yyyy`, `dd MMMM yyyy`).
- **Кинопоиск**: поиск идёт через `movie/search`, сезоны — через `season?movieId=...`
  с постраничной догрузкой (`PAGE_SIZE = 25`). Токен обязателен.
- **NFO-форматы** описаны в Javadoc классов пакета `nfo` со ссылками на kodi.wiki.

## Соглашения кода

- Пакет `ru.java.fun`; имена классов/методов — на английском, сообщения CLI и комментарии —
  на русском.
- Стиль из `.editorconfig`: 4 пробела, LF, UTF-8, максимальная длина строки 120,
  без пустой строки в конце файла.
- Без Lombok. Доменные модели — иммутабельные классы с `final`-полями, конструктором и
  геттерами. Сервисы — обычные классы с constructor injection; фабрики/утилиты — статические.
- MapStruct-мапперы — абстрактные классы с `public static XxxMapper mapper = Mappers.getMapper(...)`.
  У мапперов `unmappedTargetPolicy = ReportingPolicy.ERROR`: при добавлении поля в целевую
  модель компиляция упадёт, пока не добавлен `@Mapping` или `@Mapping(target = "...", ignore = true)`.
- DTO в `Api.java` — вложенные `static`-классы с `final`-полями и `@JsonCreator`-конструкторами;
  имена параметров сохраняются благодаря `-parameters` в компиляторе. Не ломать это.
- Новые команды: наследовать `AbstractMediaCommand` (если нужны расширения) или
  `AbstractCommand`, реализовать `call()`, зарегистрировать в `Root.subcommands`.
- Логирование — только через `Logger`/`log()` уровнями `INFO`/`DEBUG`/`TRACE`
  (`-v`, `-vv` повышают детализацию); `System.out` в командах не использовать.
- В `main` не добавлять `System.exit`; picocli возвращает код из `call()`.
- Не редактировать `target/` и не коммитить сгенерированные файлы.

## Тесты

- JUnit 5 (`org.junit.jupiter`), без Mockito и тестовых контейнеров.
- Покрыты: `EpisodeIdDetector`, `SeasonIdDetector`, `TSVLoader`, `FileUtil`.
- Новую логику парсинга/определения ID стоит покрывать unit-тестами в
  `src/test/java/ru/java/fun/...`; сетевые вызовы в тестах не используются.
- Перед завершением задачи запускать `mvn test` и убеждаться, что сборка зелёная.

## Правила работы с репозиторием

- Ветка по умолчанию — `master`; история — короткие коммиты на английском.
- Не коммитить токены и приватные окружения: `requests/http-client.private.env.json`
  в `.gitignore`, токен передаётся только через `-t`.
- В рабочем дереве могут быть незакоммиченные правки пользователя (например, `readme.md`) —
  не откатывать и не перезаписывать их без спроса.
- При изменении поведения обновлять `readme.md` (раздел TODO/запуск) и, при необходимости,
  этот файл.
- `WikiToCSV` — вспомогательная dev-утилита в default package, к основной CLI не относится;
  не переносить её в `ru.java.fun` без запроса.
