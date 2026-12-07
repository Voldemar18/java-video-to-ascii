package ru.example.asciivideo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.example.asciivideo.config.ConversionConfig;
import ru.example.asciivideo.video.VideoProcessor;
import ru.example.asciivideo.video.VideoReader;
import ru.example.asciivideo.video.VideoWriter;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration test with real FFmpeg natives: a synthetic 3 second clip is encoded,
 * converted to ASCII video and then decoded again.
 */
class VideoConversionTest {

    private static final int WIDTH = 320;
    private static final int HEIGHT = 180;
    private static final int FPS = 25;
    private static final int SECONDS = 3;

    @TempDir
    Path tempDir;

    @Test
    void convertsShortVideoEndToEnd() throws Exception {
        Path input = tempDir.resolve("input.mp4");
        Path output = tempDir.resolve("output_ascii.mp4");
        createTestVideo(input);

        ConversionConfig config = new ConversionConfig();
        config.setInput(input);
        config.setOutput(output);
        config.setWidth(40);
        config.setFontSize(10);
        config.setKeepAudio(false);
        config.validate();

        VideoProcessor.convert(config);

        assertTrue(Files.exists(output), "output file must be created");
        assertTrue(Files.size(output) > 5_000, "output file must contain data");

        try (VideoReader reader = new VideoReader(output)) {
            reader.open();
            assertTrue(reader.getWidth() > 100, "output width must follow the ASCII grid");
            assertTrue(reader.getHeight() > 20, "output height must follow the ASCII grid");

            double aspect = (double) reader.getWidth() / reader.getHeight();
            assertEquals((double) WIDTH / HEIGHT, aspect, 0.15, "output must keep the source aspect ratio");

            long frames = 0;
            BufferedImage frame;
            while ((frame = reader.readImage()) != null) {
                frames++;
                if (frames == 20) {
                    assertGrayscaleContent(frame);
                }
                if (frames > 10_000) {
                    throw new AssertionError("output video seems to be endless");
                }
            }
            assertTrue(frames >= SECONDS * FPS - 5, "expected about " + SECONDS * FPS + " frames, got " + frames);
            assertEquals(SECONDS, frames / reader.getFrameRate(), 1.0, "output duration must match the source");
        }
    }

    /**
     * The ASCII frame is white characters on a black background, so the decoded video must be
     * neutral gray. A color cast means the encoder received the pixels in the wrong channel order.
     */
    private static void assertGrayscaleContent(BufferedImage frame) {
        long dark = 0;
        long bright = 0;
        long total = 0;
        int maxChannelSpread = 0;
        for (int y = 0; y < frame.getHeight(); y += 4) {
            for (int x = 0; x < frame.getWidth(); x += 4) {
                int rgb = frame.getRGB(x, y);
                int red = (rgb >> 16) & 0xFF;
                int green = (rgb >> 8) & 0xFF;
                int blue = rgb & 0xFF;
                maxChannelSpread = Math.max(maxChannelSpread,
                        Math.max(red, Math.max(green, blue)) - Math.min(red, Math.min(green, blue)));
                int luma = (red + green + blue) / 3;
                if (luma < 60) {
                    dark++;
                } else if (luma > 170) {
                    bright++;
                }
                total++;
            }
        }
        assertTrue(maxChannelSpread < 40, "decoded ASCII frame must stay grayscale, spread was " + maxChannelSpread);
        assertTrue(dark > total / 2, "background of the ASCII frame must be dark, dark ratio=" + (double) dark / total);
        assertTrue(bright > total / 100, "ASCII frame must contain rendered characters, bright ratio=" + (double) bright / total);
    }

    private static void createTestVideo(Path target) throws Exception {
        try (VideoWriter writer = new VideoWriter(target.toFile(), WIDTH, HEIGHT, FPS)) {
            for (int index = 0; index < SECONDS * FPS; index++) {
                writer.write(frame(index));
            }
        }
    }

    /** A moving bright bar on a dark background: enough structure to see ASCII changes frame by frame. */
    private static BufferedImage frame(int index) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.BLACK);
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        graphics.setColor(Color.WHITE);
        int x = (index * 8) % (WIDTH - 60);
        graphics.fillRect(x, 40, 60, 100);
        graphics.dispose();
        return image;
    }
}
