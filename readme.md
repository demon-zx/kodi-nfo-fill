# Инструмент заполнения файлов nfo для медиатеки Kodi

Как источник используется апи https://api.kinopoisk.dev, либо csv(tsv) файлы (только для сериалов). 
Так же можно выгрузить информацию из апи в csv(tsv).

# todo

- [x] сделать выгрузку в tsv
- [x] сделать поддержку *.part
- [x] для команды movie проверять, что -f 'Папка', и если это так, то класть nfo и постеры в нее
- [ ] поддержка thetvdb
- [ ] смотреть movie.nfo и poster.nfo
- [x] при чтении из csv игнорировать кавычки у строк (подключить библиотеку работы с csv)
- [ ] разметка wiki в csv таблицу

# Требования

- maven 3.8
- jdk 11

# Сборка

mvn clean package

# Запуск

```
java -jar kodi-nfo-fill-1.0-SNAPSHOT-jar-with-dependencies.jar -t токен <command>
```

Общие опции (до подкоманды):

- `-t/--token` — токен api.kinopoisk.dev (обязателен, если `--source kp`);
- `--source kp|wiki` — источник данных, по умолчанию `kp`;
- `--wiki-uri` — адрес MediaWiki Action API (по умолчанию `https://ru.wikipedia.org/w/api.php`);
- `--wiki-user-agent` — User-Agent для Wikipedia (Wikimedia требует контакт в заголовке).