# План реализации `DataService` на базе Википедии

Статус: черновик. Источник примеров — `https://ru.wikipedia.org/wiki/Список_эпизодов_мультсериала_«Гриффины»`
(викитекст через MediaWiki Action API, а не `action=edit`).

## 0. TODO

- [ ] поменять HttpServer на mock server

## 1. Ключевые решения

1. **`DataService` не меняем** — меняется только смысл `id`: для `KPDDataService` это числовой id
   Кинопоиска, для `WikiDataService` — **канонический заголовок страницы**
   (`Список эпизодов мультсериала «Гриффины»`). Контракт: id, который вернул `findByQuery`, обязан
   приниматься `findMovieById`/`findSeasonsById`. Это фиксируем в Javadoc интерфейса.
2. **Источник — MediaWiki Action API** (`https://ru.wikipedia.org/w/api.php`). Работаем с викитекстом.
3. **Данные о сериале и данные об эпизодах — с разных страниц**:
   - страница-список (`Список эпизодов …`) → сезоны и эпизоды;
   - карточка сериала (`{{Мультсериал}}` / `{{Телесериал}}`) → `tvshow.nfo` (название, оригинал,
     постер, жанры, страны, студия, персонал, статус). Ссылка на список есть прямо в карточке —
     параметр `список серий`.
4. **Парсинг викитекста — отдельный слой**, без сети, полностью покрываемый unit-тестами. Существующий
   `WikiToCSV` (построчный) для этого не годится: в реальной странице 438 шаблонов
   `{{Список серий/sublist}}` с вложенными `{{…}}`, `[[…|…]]` и `<ref>` внутри значений. Его переводим
   на новый парсер (это закроет TODO «разметка wiki в csv таблицу»).
5. **MapStruct не используем** — источник не DTO, а текст. Маппинг руками в `WikiMapper`;
   Jackson — только для JSON API.

## 2. Структура классов

```
ru.java.fun.wiki.dev
  WikiApi.java           — DTO ответов API (search/page/revisions/pageimages/imageinfo)
  WikiClient.java        — HTTP, User-Agent, кэш страниц, батч-запросы, download()

ru.java.fun.wiki
  WikiTemplate.java      — имя шаблона + именованные/позиционные параметры
  Wikitext.java          — сканер `{{…}}`/`[[…]]`, сплит параметров, clean()
  WikiDate.java          — парсинг дат («31 января 1999», {{Start date}}, {{Date}}, ISO, год)
  EpisodeListParser.java — викитекст → List<Season>
  InfoboxParser.java     — {{Мультсериал}}/{{Телесериал}}/{{Фильм}} → карта параметров
  WikiMapper.java        — Page + инфобокс → Movie / MovieBase

ru.java.fun.service
  WikiDataService.java   — implements DataService
```

## 3. Этапы

### Этап 0. Подготовка (0.5 ч)

- [x] Javadoc к `DataService`: `id` — идентификатор в терминах источника.
- [x] `NfoMapper.fill`: тип `uniqueid` выбирать по формату id — `^\d+$` → `kp`, иначе `wiki`
      (сейчас жёстко `kp`, а в id окажется заголовок страницы).
- [x] `Root`: `-t/--token` → `required = false`; добавить `--source {kp,wiki}` (default `kp`),
      `--wiki-uri` (default `https://ru.wikipedia.org/w/api.php`), `--wiki-user-agent`.
- [x] Валидация: `source=kp` + пустой токен → `CommandLine.ParameterException`.

### Этап 1. HTTP-слой `WikiClient` (1 день)

Методы:

```java
SearchResult search(String query, int page, int limit) throws IOException;
WikiPage page(String title) throws IOException;                    // кэш по title/pageid
List<WikiPage> pages(Collection<String> titles) throws IOException; // батч ≤ 20
void download(Path target, URI uri) throws IOException;
```

**Поиск** (даёт `totalhits` для `Page.total/pages`):

```
GET api.php?action=query&list=search&srsearch=<q>&srnamespace=0
    &srlimit=<limit>&sroffset=<(page-1)*limit>&format=json&formatversion=2
```

**Контент + постер** (вторым запросом по заголовкам, батчем):

```
GET api.php?action=query&prop=revisions|pageimages&rvprop=content&rvslots=main
    &piprop=thumbnail&pithumbsize=600&redirects=1&titles=A|B|C&format=json&formatversion=2
```

- Текст: `query.pages[].revisions[0].slots.main.content`.
- `missing` → `ExecutionException("Wiki page not found: …")`.
- `HttpClient` как в `ApiClient`; обязательный `User-Agent` (Wikimedia требует контакт),
  `Accept-Encoding: gzip`.
- 429/503 + `Retry-After` → 1–2 ретрая, иначе `IOException` со статусом и URI.
- Кэш `Map<String, WikiPage>` на инстанс: `findByQuery` уже скачал текст, `findMovieById`/
  `findSeasonsById` не должны ходить в сеть повторно.

### Этап 2. Ядро парсинга викитекста (1–1.5 дня)

- [x] `WikiText.templates(text)` — поиск **сбалансированных** `{{…}}` с учётом вложенности;
      `{{!}}`, `<nowiki>`, комментарии `<!-- -->` не ломают счётчик.
- [x] `WikiTemplate.parse(content)` — сплит по `|` только на верхнем уровне: глубина `{{ }}`,
      `[[ ]]`, блоков `<ref>…</ref>`; ключ/значение по первому `=`, позиционные параметры — по индексу.
- [x] `WikiText.clean(value)`:
  - `<ref …>…</ref>`, `<ref …/>`, `<!-- -->` — удалить;
  - `{{lang-en|Family Guy}}`, `{{lang|en|…}}`, `{{nowrap|…}}` → содержимое;
  - `{{нп3|Рус|…}}` → первый параметр; `{{N/A}}`/`{{n/a}}` → `null`; `{{efn|…}}`,
    `{{ref+|…}}` → удалить; `{{н.в.}}` → «настоящее время»;
  - `[[A|B]]` → `B`, `[[B]]` → `B`; `[[Файл:…]]`, `[[File:…]]`, `[[Категория:…]]` → удалить;
  - `'''`/`''`, `<br>`, `<small>`, `<center>`, внешние ссылки `[http://… текст]`,
    `&nbsp;`/`&#124;` (unescapeHtml4).
- [x] `WikiDate.parse`: `d MMMM yyyy` (`Locale "ru"`), `d MMM yyyy`, `dd.MM.yyyy`, ISO,
      `{{Start date|1999|1|31}}`, `{{Date|31|1|1999|4}}`; только год (`1998`) → `null`
      (это дата производства, а не эфира — пишем в DEBUG).
- [x] Рефакторинг `WikiToCSV.toCSV` на этих примитивах (поведение сохранить).

### Этап 3. `findSeasonsById` — эпизоды (1 день)

1. Если `id` — страница-список, берём её; если карточка сериала — достаём `список серий` из инфобокса,
   иначе ищем в тексте `[[Список эпизодов…]]`/`{{main|Список эпизодов…}}`, иначе
   `list=search&srsearch=intitle:Список эпизодов <название>`.
2. Идём по викитексту сверху вниз, ведём текущий сезон по заголовкам:
   - `=== Сезон 1 (1999) ===`, `===Сезон 11 (2012—2013)===` → `Сезон\s*(\d+)`;
   - `=== Пилот (1998) ===` → сезон **0** (тогда `SerialCommand` отфильтрует его без `--with-special`,
     а с флагом — покажет);
   - нет заголовков → сезон 1 + WARN.
3. Шаблоны эпизодов: `Список серий/sublist`, `Episode list` (на странице «Гриффины» — 438 + 1).
4. Маппинг:

| параметр | `Episode` |
|---|---|
| `EpisodeNumber2` | `number` (номер в сезоне) |
| `EpisodeNumber` | общий номер — только сортировка/лог (в модели поля нет) |
| `Title` | `title` |
| `AltTitle` | `originalTitle` |
| `ShortSummary` | `description` |
| `OriginalAirDate` | `premiere` |

5. Пропускать `{{Таблица эпизодов/шапка}}`, `{{Таблица эпизодов/конец}}`, строки без `Title`/номера;
   номер по порядку — fallback.
6. Группировка `Map<Integer, List<Episode>>`, сортировка эпизодов по номеру, сезонов — по номеру.
7. Кэш `pageid → List<Season>` в сервисе: `findSerial` + `findSeasonsById` не парсят страницу дважды.

### Этап 4. `findMovieById` — карточка сериала (1 день)

1. Определяем тип страницы:
   - есть `{{Список эпизодов…`/`{{Episode list…` → это список: берём заголовок сериала из первого
     `[[…]]` преамбулы (`… мультсериала «[[Гриффины]]» …`) или `{{main|…}}`; fallback — из заголовка
     страницы (`Список эпизодов мультсериала «Гриффины»` → `Гриффины`);
   - иначе страница считается карточкой сериала/фильма.
2. Парсим инфобокс (`{{Мультсериал}}`, `{{Телесериал}}`, `{{Фильм}}`), ключи русские и английские:

| инфобокс | `Movie` |
|---|---|
| `название` / `name` | `name` |
| `оригинал названия` / `original` (в т.ч. `{{lang-en|Family Guy}}`) | `originalName` |
| `изображение` → `prop=imageinfo&iiurlwidth=600`; fallback `pageimages.thumbnail.source` | `poster` (абсолютный https URL) |
| `жанр` / `genre` | `genres` (split `,`, `<br>`) |
| `страна` / `country` | `countries` |
| `студия` / `company` | `productions` |
| `режиссёр` / `director` | `staff`, `Profession.DIRECTOR` |
| `сценарист` / `writer` | `staff`, `Profession.WRITER` |
| `роли` / `в ролях` / `starring` | `staff`, `Profession.ACTOR`, `photo=null`, `order` по порядку |
| `дата начала` / `first_aired`, иначе дата премьеры из преамбулы | `premiere`, `year` |
| `дата окончания` = дата/`{{н.в.}}` | `status` `ENDED`/`CONTINUING` |
| преамбула | `outline` (1-е предложение), `plot` |
| — | `tagline=null`, `top250=null`, `ratings=List.of()` |
| `id` | заголовок страницы |

3. **Все коллекции возвращать не-null** (`List.of()`): `NfoMapper.movie` вызывает
   `movie.getCountries().stream()` без проверки на null.
4. Постер: `//upload.wikimedia.org/…` → `https://…`; пробелы/кириллицу кодировать через `URI`.

### Этап 5. `findByQuery` (0.5 дня)

1. `list=search` (namespace 0) → `totalhits`, `pages = ceil(total/limit)`.
2. Батчем тянем викитекст кандидатов и строим `MovieBase`:
   - `id` = заголовок страницы;
   - `name` = название сериала/фильма (для списка — из преамбулы/заголовка);
   - `year` = год из `дата начала`/преамбулы/заголовка `(1999)`;
   - `serial` = `true`, если страница содержит `{{Мультсериал`/`{{Телесериал` **или** начинается с
     `Список эпизодов`/`Список серий`; страницы вида `Гриффины (сезон N)` — `false`, чтобы
     `NfoService.findSerial` не взял сезон.
3. `Page(total, limit, page, pages, data)`; `page` 1-based как в `ApiClient`.

### Этап 6. `saveImage` (0.25 дня)

- [x] Нормализация `http:`/protocol-relative URL → `https:`.
- [x] Скачивание как в `ApiClient.saveImage`; по возможности вынести общий код в
      `ru.java.fun.util.HttpFiles` и переиспользовать в обоих клиентах.
- [x] Жёсткий `User-Agent` (иначе Wikimedia отдаёт 403).

### Этап 7. Интеграция с CLI (0.5 дня)

- [x] `AbstractCommand`: `protected DataService data()` с фабрикой по `root.getSource()`;
      `api()` заменить на `data()` в `MovieCommand`, `SerialCommand`, `SerialToTsvCommand`,
      `TsvToSerialCommand`.
- [x] (Опционально) `-i/--id` для `serial`/`movie` — прямой заголовок страницы, минуя поиск
      (удобно для wiki).
- [x] Обновить `readme.md`: источник `--source wiki`, пример запуска, ограничения, отметить TODO
      «разметка wiki в csv таблицу».

### Этап 8. Тесты (1 день)

Фикстуры в `src/test/resources/wiki/`:

- `family-guy-episodes.wikitext` — сокращённая реальная выборка: пилот (`Episode list`, только год),
  2–3 шаблона `Список серий/sublist` из сезона 1 и один из сезона 2 (регрессия на сброс
  `EpisodeNumber2`), вложенный `<ref>{{cite web|…}}</ref>`;
- `family-guy.wikitext` — карточка `{{Мультсериал}}`;
- JSON-фикстуры ответов `list=search` и `prop=revisions|pageimages`.

Тесты (JUnit 5, без сети):

- `WikiTextTest` — вложенные шаблоны, `[[A|B]]`, позиционные параметры, `|` внутри ссылок/ref,
  `<nowiki>`;
- `WikiDateTest` — русские месяцы, `{{Start date}}`, ISO, только год → `null`;
- `EpisodeListParserTest` — сезоны по заголовкам, пилот → сезон 0, оба стиля шаблонов, сортировка,
  отсутствующие номера, шапка/конец не создают эпизодов;
- `WikiMapperTest` — инфобокс → `Movie` (коллекции не-null, статус, постер);
- `WikiApiTest` — Jackson-десериализация фикстур;
- golden-тест: `EpisodeListParser` → `TSVSaver` → ожидаемый TSV (сверка с `WikiToCSV`).

## 4. Риски и границы первой итерации

| Риск | Решение |
|---|---|
| Разметка на разных страницах разная (`{{Список серий}}` vs `{{Episode list}}`, разные инфобоксы) | В v1 гарантируем «Гриффинов» и похожие страницы; неизвестные шаблоны логируем DEBUG и пропускаем, не падаем |
| Сезоны вынесены на отдельные страницы `Гриффины (сезон N)` | В v1 — одна страница-список; если эпизодов 0 — fallback: собрать ссылки на сезонные страницы из карточки/навигации |
| Постер из `pageimages` — логотип/кадр, а не постер | Приоритет: `изображение` инфобокса → `pageimages` → `null` |
| Рейтинги на Википедии не в том формате | `ratings` пустой, `top250=null` (NfoMapper это допускает) |
| Лимиты/этикет Wikimedia | Батч ≤ 20, кэш, User-Agent с контактом, ретраи по `Retry-After` |
| `uniqueid type="kp"` с заголовком страницы | Этап 0: тип по формату id (`kp`/`wiki`) |
| Контент под CC BY-SA | При необходимости добавить в NFO ссылку на страницу-источник (не блокер) |

**Не входит в v1:** фильмы через `{{Фильм}}` (структура маппинга закладывается, но приоритет —
сериалы), постеры актёров, `thetvdb`, запись wiki-ссылок в NFO.

## 5. Порядок работ и критерии готовности

1. Этап 0 → 1 (сеть + кэш).
2. Этап 2 + тесты парсера (можно параллельно с 1).
3. Этап 3 (`findSeasonsById`) + тесты на фикстуре «Гриффинов».
4. Этап 4 (`findMovieById`) + Этап 5 (`findByQuery`).
5. Этап 6–7 (CLI, readme).
6. Этап 8 (полный прогон `mvn test`).

**DoD:**

- `mvn test` зелёный, сетевых вызовов в тестах нет;
- `--source wiki serial -d <папка>` на локальной папке «Гриффинов» создаёт `tvshow.nfo`, постер и
  `.nfo` для эпизодов, пилот корректно попадает в сезон 0;
- `--source wiki serial-tsv` выдаёт TSV, читаемый `TSVLoader` обратно;
- `--source kp` работает как раньше (регрессии нет);
- `WikiToCSV` использует общий парсер и не ломает текущий вывод.