package ru.example.asciivideo.video;

import org.bytedeco.javacv.FFmpegFrameRecorder;
import org.bytedeco.javacv.Java2DFrameConverter;
import ru.example.asciivideo.exception.ConversionException;

import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Writes rendered ASCII frames into an MP4 file.
 * The codec is negotiated: libx264 when the bundled FFmpeg has it, plain mpeg4 otherwise.
 */
public final class VideoWriter implements AutoCloseable {

    private static final String[] CODECS = {"libx264", "mpeg4"};

    private final FFmpegFrameRecorder recorder;
    private final Java2DFrameConverter converter = new Java2DFrameConverter();
    private boolean stopped;

    public VideoWriter(File output, int width, int height, double frameRate) throws ConversionException {
        if (width <= 0 || height <= 0) {
            throw new ConversionException("некорректный размер выходного видео: " + width + "x" + height);
        }
        Exception lastFailure = null;
        FFmpegFrameRecorder startedRecorder = null;
        for (String codec : CODECS) {
            FFmpegFrameRecorder candidate = new FFmpegFrameRecorder(output, width, height, 0);
            candidate.setFormat("mp4");
            candidate.setVideoCodecName(codec);
            candidate.setFrameRate(frameRate);
            candidate.setVideoBitrate(Math.max(400_000, width * height * 3));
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
            throw new ConversionException("не удалось запустить видеокодер (libx264/mpeg4) для файла " + output, lastFailure);
        }
        this.recorder = startedRecorder;
    }

    public void write(BufferedImage image) throws ConversionException {
        try {
            recorder.record(converter.convert(image));
        } catch (Exception e) {
            throw new ConversionException("ошибка записи кадра в выходной файл: " + e.getMessage(), e);
        }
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
