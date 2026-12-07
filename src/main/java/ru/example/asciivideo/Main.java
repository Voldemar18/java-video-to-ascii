package ru.example.asciivideo;

import org.bytedeco.ffmpeg.global.avutil;
import org.bytedeco.javacv.FFmpegLogCallback;
import ru.example.asciivideo.audio.AudioMerger;
import ru.example.asciivideo.cli.CommandLineParser;
import ru.example.asciivideo.config.ConversionConfig;
import ru.example.asciivideo.exception.ConversionException;
import ru.example.asciivideo.video.VideoProcessor;

/** Console entry point: {@code java -jar java-video-to-ascii.jar <input> <output> [options]}. */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        if (args.length == 0 || CommandLineParser.isHelpRequested(args)) {
            System.out.println(CommandLineParser.USAGE);
            if (args.length == 0) {
                System.exit(2);
            }
            return;
        }
        int exitCode = run(args);        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    private static int run(String[] args) {
        try {
            // FFmpeg prints a banner and every stream detail at INFO level; only real errors matter here.
            FFmpegLogCallback.setLevel(avutil.AV_LOG_ERROR);
            ConversionConfig config = new CommandLineParser().parse(args);
            config.validate();
            VideoProcessor.convert(config);
            if (config.isKeepAudio()) {
                AudioMerger.attachAudio(config);
            }
            System.out.println("Готово: " + config.getOutput().toAbsolutePath());
            return 0;
        } catch (IllegalArgumentException e) {
            System.err.println("Ошибка параметров: " + e.getMessage());
            System.err.println();
            System.err.println(CommandLineParser.USAGE);
            return 2;
        } catch (ConversionException e) {
            System.err.println("Ошибка конвертации: " + e.getMessage());
            if (e.getCause() != null && e.getCause().getMessage() != null) {
                System.err.println("Причина: " + e.getCause().getMessage());
            }
            return 3;
        }
    }
}
