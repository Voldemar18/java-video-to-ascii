package ru.example.asciivideo.audio;

import org.bytedeco.javacpp.Loader;
import ru.example.asciivideo.config.ConversionConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Optional second stage: copies the audio track of the source video into the rendered ASCII video.
 * Uses the FFmpeg command line tool: an explicit path, the system PATH, or the executable
 * bundled inside the JavaCV FFmpeg artifact. When none of them is usable the video simply
 * stays silent - audio never blocks the main conversion.
 */
public final class AudioMerger {

    private static final int TIMEOUT_MINUTES = 30;
    private static final int MAX_LOG_LINES = 10;

    private AudioMerger() {
    }

    public static void attachAudio(ConversionConfig config) {
        Path video = config.getOutput();
        String ffmpeg = findFfmpeg(config.getFfmpegPath());
        if (ffmpeg == null) {
            System.err.println("FFmpeg не найден: выходное видео останется без аудио. "
                    + "Укажите путь к ffmpeg через --ffmpeg <path>.");
            return;
        }

        Path merged = video.resolveSibling(video.getFileName() + ".audio" + extensionWithDot(video));
        List<String> command = List.of(
                ffmpeg, "-y", "-hide_banner", "-loglevel", "error",
                "-i", video.toString(),
                "-i", config.getInput().toString(),
                "-map", "0:v:0",
                "-map", "1:a:0?",
                "-c:v", "copy",
                "-c:a", "aac",
                "-b:a", "192k",
                merged.toString());

        Path log = null;
        try {
            log = Files.createTempFile("ascii-video-ffmpeg-", ".log");
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile())
                    .start();
            boolean finished = process.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES);
            if (!finished) {
                process.destroyForcibly();
                System.err.println("FFmpeg не завершился за " + TIMEOUT_MINUTES + " минут, аудио не добавлено.");
                Files.deleteIfExists(merged);
                return;
            }
            if (process.exitValue() != 0) {
                System.err.println("FFmpeg не смог добавить аудиодорожку:");
                printLogTail(log);
                Files.deleteIfExists(merged);
                return;
            }
            Files.move(merged, video, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("Аудиодорожка исходного видео добавлена.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Добавление аудио прервано.");
            deleteQuietly(merged);
        } catch (Exception e) {
            System.err.println("Не удалось добавить аудиодорожку: " + e.getMessage());
            deleteQuietly(merged);
        } finally {
            if (log != null) {
                deleteQuietly(log);
            }
        }
    }

    private static String extensionWithDot(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot) : ".mp4";
    }

    private static String findFfmpeg(Path configured) {
        if (configured != null) {
            return configured.toString();
        }
        if (isRunnable("ffmpeg")) {
            return "ffmpeg";
        }
        try {
            String bundled = Loader.load(org.bytedeco.ffmpeg.ffmpeg.class);
            if (bundled != null && Files.isRegularFile(Path.of(bundled))) {
                return bundled;
            }
        } catch (Throwable ignored) {
            // no bundled executable (for example a Java-only ffmpeg artifact)
        }
        return null;
    }

    private static boolean isRunnable(String command) {
        try {
            Process process = new ProcessBuilder(command, "-version")
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            return process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private static void printLogTail(Path log) {
        try {
            List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8);
            int from = Math.max(0, lines.size() - MAX_LOG_LINES);
            for (int i = from; i < lines.size(); i++) {
                System.err.println("  " + lines.get(i));
            }
        } catch (IOException ignored) {
            // the log is only diagnostics
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // temporary artifacts are not critical
        }
    }
}
