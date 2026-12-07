package ru.example.asciivideo.video;

import org.bytedeco.javacv.FFmpegFrameRecorder;
import org.bytedeco.javacv.Java2DFrameConverter;
import ru.example.asciivideo.exception.ConversionException;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Locale;

/**
 * Writes rendered ASCII frames into a video file.
 * The container follows the output file extension, the codec is negotiated:
 * H.264 when the bundled FFmpeg provides an encoder, plain mpeg4 otherwise.
 */
public final class VideoWriter implements AutoCloseable {

    private static final String[] CODECS = {"libopenh264", "libx264", "mpeg4"};

    private final FFmpegFrameRecorder recorder;
    private final Java2DFrameConverter converter = new Java2DFrameConverter();
    private final int width;
    private final int height;
    /** Reusable conversion buffer; JavaCV must receive a 3 channel BGR image. */
    private BufferedImage bgrBuffer;
    private boolean stopped;

    public VideoWriter(File output, String format, int width, int height, double frameRate) throws ConversionException {
        if (width <= 0 || height <= 0) {
            throw new ConversionException("некорректный размер выходного видео: " + width + "x" + height);
        }
        Exception lastFailure = null;
        FFmpegFrameRecorder startedRecorder = null;
        for (String codec : CODECS) {
            FFmpegFrameRecorder candidate = new FFmpegFrameRecorder(output, width, height, 0);
            candidate.setFormat(format);
            candidate.setVideoCodecName(codec);
            candidate.setFrameRate(frameRate);
            candidate.setVideoBitrate(bitrateFor(width, height, frameRate));
            candidate.setGopSize((int) Math.max(1, Math.round(frameRate * 2)));
            try {
                candidate.start();
                startedRecorder = candidate;
                break;
            } catch (Exception e) {
                lastFailure = e;
                try {
                    candidate.close();
                } catch (Exception ignored) {
                    // the recorder failed to start, nothing to release
                }
            }
        }
        if (startedRecorder == null) {
            throw new ConversionException("не удалось запустить видеокодер (h264/mpeg4) для файла " + output, lastFailure);
        }
        this.recorder = startedRecorder;
        this.width = width;
        this.height = height;
    }

    /**
     * Text is high frequency content: thin glyph strokes smear at the bitrate that suits
     * ordinary video, so the result gets roughly 0.35 bit per pixel and frame, with a floor
     * that keeps small frames sharp as well.
     */
    private static int bitrateFor(int width, int height, double frameRate) {
        long bitsPerSecond = (long) (width * (double) height * frameRate * 0.35);
        return (int) Math.max(4_000_000L, Math.min(60_000_000L, bitsPerSecond));
    }

    public void write(BufferedImage image) throws ConversionException {
        try {
            recorder.record(converter.convert(toBgr(image)));
        } catch (Exception e) {
            throw new ConversionException("ошибка записи кадра в выходной файл: " + e.getMessage(), e);
        }
    }

    /**
     * JavaCV maps an {@code INT_RGB} image to a 4 channel frame and the encoder then reads it as
     * RGBA, which scrambles the colours. Normalising to 3BYTE_BGR keeps the channels correct.
     */
    private BufferedImage toBgr(BufferedImage image) {
        if (image.getType() == BufferedImage.TYPE_3BYTE_BGR) {
            return image;
        }
        if (bgrBuffer == null || bgrBuffer.getWidth() != width || bgrBuffer.getHeight() != height) {
            bgrBuffer = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        }
        Graphics2D graphics = bgrBuffer.createGraphics();
        try {
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return bgrBuffer;
    }

    /**
     * Maps a file extension to the FFmpeg muxer name, so the result keeps the container
     * of the source video.
     *
     * @return muxer name, or {@code null} when the extension is unknown
     */
    public static String containerFormat(String extension) {
        if (extension == null) {
            return null;
        }
        return switch (extension.toLowerCase(Locale.ROOT)) {
            case "mp4", "m4v" -> "mp4";
            case "mov" -> "mov";
            case "mkv" -> "matroska";
            case "avi" -> "avi";
            case "webm" -> "webm";
            case "flv" -> "flv";
            case "wmv", "asf" -> "asf";
            case "ts" -> "mpegts";
            default -> null;
        };
    }

    /** @return file extension without the dot, or an empty string when there is none */
    public static String extensionOf(File file) {
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        return dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1) : "";
    }

    @Override
    public void close() {
        if (!stopped) {
            try {
                recorder.stop();
            } catch (Exception ignored) {
                // best effort: the file is still flushed by close()
            }
            stopped = true;
        }
        try {
            recorder.close();
        } catch (Exception ignored) {
            // native resources are released by the recorder itself
        }
        converter.close();
    }
}
