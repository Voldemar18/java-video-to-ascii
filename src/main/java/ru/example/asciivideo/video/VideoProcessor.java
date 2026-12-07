package ru.example.asciivideo.video;

import ru.example.asciivideo.config.ConversionConfig;
import ru.example.asciivideo.exception.ConversionException;
import ru.example.asciivideo.image.AsciiConverter;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;

/** The conversion pipeline: grab frame -> ASCII -> render -> encode, one frame at a time. */
public final class VideoProcessor {

    private static final long MIN_FREE_SPACE_BYTES = 20L * 1024 * 1024;

    private VideoProcessor() {
    }

    public static void convert(ConversionConfig config) throws ConversionException {
        ensureFreeSpace(config.getOutput());
        String format = resolveFormat(config);

        try (VideoReader reader = new VideoReader(config.getInput())) {
            reader.open();

            int sourceWidth = reader.getWidth();
            int sourceHeight = reader.getHeight();
            if (sourceWidth <= 0 || sourceHeight <= 0) {
                throw new ConversionException("не удалось определить разрешение исходного видео");
            }
            double frameRate = config.getFps() > 0 ? config.getFps() : reader.getFrameRate();
            long totalFrames = reader.getFrameCount();
            double duration = reader.getDurationSeconds();

            System.out.printf("Вход: %s (%dx%d, %.2f fps, %.2f с%s)%n",
                    config.getInput().getFileName(), sourceWidth, sourceHeight, frameRate, duration,
                    totalFrames > 0 ? ", кадров: " + totalFrames : "");

            try (AsciiConverter ascii = new AsciiConverter(config, sourceWidth, sourceHeight);
                 VideoWriter writer = new VideoWriter(config.getOutput().toFile(), format,
                         ascii.getOutputWidth(), ascii.getOutputHeight(), frameRate)) {

                System.out.printf("ASCII-сетка: %d x %d символов, кадр %dx%d, контейнер %s, цвет: %s%n",
                        ascii.getColumns(), ascii.getRows(), ascii.getOutputWidth(), ascii.getOutputHeight(),
                        format, config.isColorize() ? "да" : "нет");

                long frames = 0;
                BufferedImage source;
                while ((source = reader.readImage()) != null) {
                    writer.write(ascii.convert(source));
                    frames++;
                    printProgress(frames, totalFrames, duration, frameRate);
                }
                if (frames == 0) {
                    throw new ConversionException("в видеофайле не найдено ни одного кадра");
                }
                System.out.printf("%nОбработано кадров: %d, длительность: %.2f с%n",
                        frames, frames / frameRate);
            }
        } catch (ConversionException | RuntimeException e) {
            deleteQuietly(config.getOutput());
            throw e;
        }
    }

    /**
     * The output container follows the extension the user typed; when it is not recognised the
     * source extension is used, so the result keeps the format of the original video.
     */
    private static String resolveFormat(ConversionConfig config) throws ConversionException {
        String extension = VideoWriter.extensionOf(config.getOutput().toFile());
        String format = VideoWriter.containerFormat(extension);
        if (format == null) {
            String sourceExtension = VideoWriter.extensionOf(config.getInput().toFile());
            format = VideoWriter.containerFormat(sourceExtension);
            if (format == null) {
                throw new ConversionException("неподдерживаемый формат выходного файла: "
                        + (extension.isEmpty() ? "без расширения" : "." + extension)
                        + ". Поддерживаются: mp4, mov, mkv, avi, webm, flv, wmv, ts");
            }
            System.out.println("Формат вывода не распознан, используется формат исходника: " + format);
        }
        return format;
    }

    private static void printProgress(long frames, long total, double durationSeconds, double frameRate) {
        if (total > 0) {
            long step = Math.max(1, total / 20);
            if (frames % step == 0 || frames == total) {
                System.out.printf("\r  кадр %d/%d (%d%%)", frames, total, frames * 100 / total);
                System.out.flush();
            }
        } else if (durationSeconds > 0) {
            double percent = Math.min(100.0, frames / frameRate * 100.0 / durationSeconds);
            if (frames % 25 == 0) {
                System.out.printf("\r  кадр %d (%.0f%%)", frames, percent);
                System.out.flush();
            }
        } else if (frames % 25 == 0) {
            System.out.printf("\r  кадр %d", frames);
            System.out.flush();
        }
    }

    private static void ensureFreeSpace(Path output) throws ConversionException {
        Path parent = output.toAbsolutePath().getParent();
        try {
            FileStore store = Files.getFileStore(parent != null ? parent : Path.of("."));
            long usable = store.getUsableSpace();
            if (usable < MIN_FREE_SPACE_BYTES) {
                throw new ConversionException("недостаточно места на диске: доступно " + (usable / (1024 * 1024)) + " МБ");
            }
        } catch (IOException e) {
            // A file store that cannot be queried must not block the conversion.
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // nothing to do: the caller already got the original failure
        }
    }
}
