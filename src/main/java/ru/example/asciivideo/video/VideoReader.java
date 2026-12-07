package ru.example.asciivideo.video;

import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.Frame;
import org.bytedeco.javacv.Java2DFrameConverter;
import ru.example.asciivideo.exception.ConversionException;

import java.awt.image.BufferedImage;
import java.nio.file.Path;

/** Sequential, memory friendly access to the source video through FFmpeg. */
public final class VideoReader implements AutoCloseable {

    private static final double DEFAULT_FRAME_RATE = 25.0;

    private final Path file;
    private final FFmpegFrameGrabber grabber;
    private final Java2DFrameConverter converter = new Java2DFrameConverter();
    private boolean started;

    public VideoReader(Path file) {
        this.file = file;
        this.grabber = new FFmpegFrameGrabber(file.toFile());
    }

    public void open() throws ConversionException {
        try {
            grabber.start();
            started = true;
        } catch (Exception e) {
            throw new ConversionException(
                    "не удалось открыть видеофайл '" + file + "' (формат не поддерживается или файл повреждён)", e);
        }
    }

    public int getWidth() {
        return grabber.getImageWidth();
    }

    public int getHeight() {
        return grabber.getImageHeight();
    }

    public double getFrameRate() {
        double frameRate = grabber.getFrameRate();
        return frameRate > 0 ? frameRate : DEFAULT_FRAME_RATE;
    }

    /** @return number of frames reported by the container, or 0 when it is unknown */
    public long getFrameCount() {
        return Math.max(0, grabber.getLengthInFrames());
    }

    /** @return source duration in seconds, or 0 when the container does not report it */
    public double getDurationSeconds() {
        return Math.max(0, grabber.getLengthInTime() / 1_000_000.0);
    }

    /** @return next decoded image or {@code null} at the end of the stream */
    public BufferedImage readImage() throws ConversionException {
        try {
            Frame frame = grabber.grabImage();
            if (frame == null) {
                return null;
            }
            BufferedImage image = converter.convert(frame);
            if (image == null) {
                throw new ConversionException("не удалось декодировать кадр видео");
            }
            return image;
        } catch (ConversionException e) {
            throw e;
        } catch (Exception e) {
            throw new ConversionException("ошибка чтения кадра видео: " + e.getMessage(), e);
        }
    }

    @Override
    public void close() {
        if (started) {
            try {
                grabber.stop();
            } catch (Exception ignored) {
                // already broken or finished; nothing useful to do here
            }
        }
        try {
            grabber.close();
        } catch (Exception ignored) {
            // native resources are released by the grabber itself
        }
        converter.close();
    }
}
