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
        try (VideoReader reader = new VideoReader(config.getInput())) {
            reader.open();

            int sourceWidth = reader.getWidth();
            int sourceHeight = reader.getHeight();
            if (sourceWidth <= 0 || sourceHeight <= 0) {
                throw new ConversionException("не удалось определить разрешение исходного видео");
            }
            double frameRate = config.getFps() > 0 ? config.getFps() : reader.getFrameRate();
            long totalFrames = reader.getFrameCount();

            System.out.printf("Вход: %s (%dx%d, %.2f fps%s)%n",
                    config.getInput().getFileName(), sourceWidth, sourceHeight, frameRate,
                    totalFrames > 0 ? ", кадров: " + totalFrames : "");

            try (AsciiConverter ascii = new AsciiConverter(config, sourceWidth, sourceHeight);
                 VideoWriter writer = new VideoWriter(config.getOutput().toFile(),
                         ascii.getOutputWidth(), ascii.getOutputHeight(), frameRate)) {

                System.out.printf("ASCII-сетка: %d x %d символов, кадр %dx%d%n",
                        ascii.getColumns(), ascii.getRows(), ascii.getOutputWidth(), ascii.getOutputHeight());

                long frames = 0;
                BufferedImage source;
                while ((source = reader.readImage()) != null) {
                    writer.write(ascii.convert(source));
                    frames++;
                    printProgress(frames, totalFrames);
                }
                if (frames == 0) {
                    throw new ConversionException("в видеофайле не найдено ни одного кадра");
                }
                System.out.printf("%nОбработано кадров: %d%n", frames);
            }
        } catch (ConversionException | RuntimeException e) {
            deleteQuietly(config.getOutput());
            throw e;
        }
    }

    private static void printProgress(long frames, long total) {
        if (total > 0) {
            long step = Math.max(1, total / 20);
            if (frames % step == 0 || frames == total) {
                System.out.printf("\r  кадр %d/%d (%d%%)", frames, total, frames * 100 / total);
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
