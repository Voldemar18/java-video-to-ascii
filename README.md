# java-video-to-ascii

Консольное Java-приложение: преобразует обычное видео в ASCII-видео.
Каждый кадр уменьшается до сетки символов, символы отрисовываются шрифтом в новое
изображение, которое кодируется в видео. Исходная аудиодорожка при наличии FFmpeg CLI
переносится в результат отдельным этапом.

Результат сохраняет **длительность, разрешение, контейнер и звук** исходного видео,
а символы по умолчанию окрашиваются в цвета оригинала.

```
input.mp4  ->  [FFmpegFrameGrabber] -> BufferedImage -> ASCII-сетка -> отрисовка -> [FFmpegFrameRecorder] -> output_ascii.mp4
```

## Требования

* JDK 17 или новее (проект компилируется с `maven.compiler.release=17`).
* Maven 3.8+ — либо Maven, встроенный в IntelliJ IDEA (см. ниже).
* FFmpeg CLI — только для переноса аудио. Без него видео всё равно создаётся, но без звука.
  Если ffmpeg есть в `PATH` или его можно указать через `--ffmpeg`, аудио добавляется.

## Открытие в IntelliJ IDEA

IDEA должна видеть корень Maven-проекта, иначе Java-файлы показываются оранжевыми
«чашками» (не source root), не компилируются и не запускаются.

* Откройте **папку `java-video-to-ascii`** (там, где `pom.xml`) — IDEA импортирует Maven
  автоматически.
* Если открыт весь рабочий каталог (папка уровнем выше), Maven-проект подхватывается через
  корневой `pom.xml`-агрегатор. Если импорт не произошёл: правый клик по `pom.xml` →
  **Add as Maven Project**, либо значок обновления в окне **Maven**.
* Project SDK: любой JDK 17+ (подойдёт и JDK 21/23 — целевая версия задаётся `release 17`).
* Запуск: класс `ru.example.asciivideo.Main`, Program arguments:
  `input\video.mp4 output\video_ascii.mp4 --width 120`.

Системный `mvn` в `PATH` не обязателен: IDEA использует собственный Maven.

## Сборка

```bash
mvn clean package
```

Если `mvn` не установлен в `PATH`, используйте Maven из IDEA напрямую, например:

```bat
"D:\Program Files\JetBrains\IntelliJ IDEA 2025.2.1\plugins\maven\lib\maven3\bin\mvn.cmd" package
```

Или скрипт `run.cmd`, который сам находит JDK и Maven (PATH, `MAVEN_HOME`, встроенный в IDEA,
`%USERPROFILE%\.jdks`), собирает проект при необходимости и запускает конвертацию:

```bat
run.cmd input\video.mp4 output\video_ascii.mp4 --width 120
```

Получается исполняемый fat-jar `target/java-video-to-ascii.jar` со встроенными нативными
библиотеками FFmpeg. Нативные библиотеки включаются для платформы сборки: она задаётся
свойством `javacpp.platform` в `.mvn/maven.config` (`windows-x86_64`). Для другой платформы
запустите сборку с явным значением, например:

```bash
mvn -Djavacpp.platform=linux-x86_64 clean package
mvn -Djavacpp.platform=macosx-arm64 clean package
```

Тесты:

```bash
mvn test
```

## Запуск

```bash
java -jar target/java-video-to-ascii.jar input.mp4 output_ascii.mp4 --width 120
```

Полный набор параметров:

| Параметр | По умолчанию | Описание |
| --- | --- | --- |
| `<вход>` | — | исходный видеофайл (обязателен) |
| `<выход>` | — | выходной файл (обязателен); контейнер берётся из расширения |
| `-w`, `--width <N>` | `120` | ширина ASCII-сетки в символах (10..400) |
| `--chars <S>` | ` .:-=+*#%@` | набор символов от светлого к тёмному |
| `--font <NAME>` | `Monospaced` | шрифт отрисовки |
| `--font-size <N>` | `0` | размер шрифта; `0` — подобрать, чтобы сетка заполнила кадр |
| `--fps <F>` | `0` | FPS результата, `0` — как в исходнике |
| `--contrast <C>` | `1.0` | контраст (0.2..5.0) |
| `--no-color` | выкл. | чёрно-белые символы вместо цветных |
| `--no-audio` | выкл. | не добавлять аудиодорожку |
| `--ffmpeg <PATH>` | поиск в `PATH` | путь к ffmpeg |
| `-h`, `--help` | — | справка |

Коды возврата: `0` — успех, `2` — неверные параметры, `3` — ошибка конвертации.

Примеры:

```bash
# минимальный запуск
java -jar target/java-video-to-ascii.jar input.mp4 output_ascii.mp4

# крупная сетка, свой набор символов, 30 fps
java -jar target/java-video-to-ascii.jar input.mp4 output_ascii.mp4 -w 160 --chars " .:-=+*#%@" --fps 30

# без аудио и с указанием ffmpeg
java -jar target/java-video-to-ascii.jar input.mp4 output_ascii.mp4 --no-audio
java -jar target/java-video-to-ascii.jar input.mp4 output_ascii.mp4 --ffmpeg "C:\ffmpeg\bin\ffmpeg.exe"

# чёрно-белые символы
java -jar target/java-video-to-ascii.jar input.mp4 output_ascii.mp4 --no-color
```

Если вывод перенаправляется в файл и в консоли вместо русского текста появляются
нечитаемые символы, добавьте `-Dstdout.encoding=UTF-8` (и `chcp 65001` в Windows).

## Что сохраняется от исходника

| Свойство | Поведение |
| --- | --- |
| Длительность | совпадает с исходником (кадры обрабатываются все, без обрезки) |
| Разрешение | совпадает с исходником; сетка символов масштабируется под него |
| Контейнер | берётся из расширения выходного файла (`mp4`, `mkv`, `mov`, `avi`, `webm`, ...), при неизвестном — как у исходника |
| Видеокодек | H.264 (`libopenh264`), при его отсутствии — mpeg4 |
| Частота кадров | как в исходнике (или `--fps`) |
| Аудио | дорожка исходника переносится через FFmpeg CLI с сохранением каналов |

## Как это работает

1. `VideoReader` открывает файл через `FFmpegFrameGrabber` и отдаёт кадры по одному
   (`grabImage()`); весь фильм в памяти не держится.
2. `AsciiConverter` уменьшает кадр до сетки `columns x rows`, считает яркость
   (BT.601), выбирает символ по предвычисленной таблице `яркость -> индекс символа`
   и рисует символы через `Graphics2D.drawChars`.
3. Размер шрифта подбирается автоматически так, чтобы сетка занимала всю ширину кадра:
   кадр результата имеет то же разрешение, что и исходный.
4. Каждая ячейка получает затемнённый оттенок своего цвета, а сам символ рисуется ярким
   цветом исходного пикселя. Подложка нужна потому, что H.264 хранит цвет с половинным
   разрешением и цвет тонких штрихов иначе теряется.
5. `VideoWriter` пишет кадры выбранным кодеком, размеры кадра выравниваются до чётных
   значений, как требует YUV 4:2:0.
6. `AudioMerger` после записи склеивает результат с аудио исходника через FFmpeg CLI
   (`-map 0:v:0 -map 1:a:0? -c:v copy -c:a aac`). Если FFmpeg не найден,
   выводится предупреждение, а видео остаётся без звука.

Все буферы (сетка, выходное изображение, `Graphics2D`, массивы пикселей и символов)
создаются один раз и переиспользуются; на кадр не приходится лишних аллокаций.
`FFmpegFrameGrabber` и `FFmpegFrameRecorder` закрываются в `try-with-resources`.

## Структура проекта

```
java-video-to-ascii/
├── pom.xml
├── README.md
├── run.cmd                    # сборка и запуск без установленного Maven
├── .gitignore
├── .mvn/maven.config          # javacpp.platform для сборки
├── input/                     # исходные видео (не коммитятся)
├── output/                    # результат (не коммитится)
└── src/
    ├── main/java/ru/example/asciivideo/
    │   ├── Main.java
    │   ├── cli/CommandLineParser.java
    │   ├── config/ConversionConfig.java
    │   ├── audio/AudioMerger.java
    │   ├── exception/ConversionException.java
    │   ├── image/AsciiConverter.java
    │   ├── image/GrayscaleConverter.java
    │   ├── image/ImageResizer.java
    │   ├── video/VideoReader.java
    │   ├── video/VideoWriter.java
    │   └── video/VideoProcessor.java
    └── test/java/ru/example/asciivideo/
        ├── AsciiConverterTest.java
        └── VideoConversionTest.java
```

## Тесты

`AsciiConverterTest` (без нативных библиотек): чёрное изображение -> `@`, белое -> пробел,
градиент -> монотонное изменение символов, длина буфера символов, сохранение пропорций,
свой набор символов, формула яркости.

`VideoConversionTest` (реальные нативные FFmpeg): синтетический клип 3 с кодируется,
конвертируется в ASCII, затем читается обратно — проверяются размеры, пропорции,
количество кадров, длительность и отсутствие цветового сдвига (кадр должен быть серым).

## Библиотеки

| Библиотека | Версия | Назначение |
| --- | --- | --- |
| `org.bytedeco:javacv-platform` | 1.5.14 | `FFmpegFrameGrabber`, `FFmpegFrameRecorder`, `Java2DFrameConverter` |
| `org.bytedeco:ffmpeg` (natives `windows-x86_64`) | 8.1.2-1.5.14 | нативный FFmpeg |
| `org.junit.jupiter:junit-jupiter` | 5.11.4 | тесты |

Остальные пресеты JavaCV (OpenCV, OpenBLAS, Tesseract и т. д.) исключены из зависимостей:
они не используются и весят сотни мегабайт.

## Ограничения

* Аудио добавляется только при доступном FFmpeg CLI; встроенный в JavaCV `ffmpeg.exe`
  используется как резервный вариант.
* Видео перекодируется в MP4 (libx264/mpeg4), другие контейнеры не поддерживаются.
* Только изображение, без субтитров и метаданных.
* Обработка однопоточная: конвертация 5-секундного клипа 480x270 в сетку 120x27 занимает
  около 1 секунды.
* Светлые области исходника дают редкие символы и выглядят тёмными на чёрном фоне —
  это обычное поведение ASCII-графики (светлые символы на тёмном фоне).
