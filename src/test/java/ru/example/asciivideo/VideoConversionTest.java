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
 * Integration test with real FFmpeg natives: a synthetic clip is encoded, converted to ASCII
 * video and then decoded again.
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
        config.setKeepAudio(false);
        config.validate();

        VideoProcessor.convert(config);

        assertTrue(Files.exists(output), "output file must be created");
        assertTrue(Files.size(output) > 5_000, "output file must contain data");

        try (VideoReader reader = new VideoReader(output)) {
            reader.open();

            assertEquals((double) WIDTH / HEIGHT, (double) reader.getWidth() / reader.getHeight(), 0.02,
                    "output must keep the source aspect ratio");
            assertTrue(reader.getWidth() >= WIDTH, "output must not be smaller than the source");

            long frames = 0;
            BufferedImage frame;
            while ((frame = reader.readImage()) != null) {
                frames++;
                if (frames == 20) {
                    assertAsciiContent(frame);
                }
                if (frames > 10_000) {
                    throw new AssertionError("output video seems to be endless");
                }
            }
            assertTrue(frames >= SECONDS * FPS - 5, "expected about " + SECONDS * FPS + " frames, got " + frames);
            assertEquals(SECONDS, frames / reader.getFrameRate(), 1.0, "output duration must match the source");
        }
    }

    @Test
    void coloredOutputKeepsSourceHue() throws Exception {
        Path input = tempDir.resolve("colored.mp4");
        Path output = tempDir.resolve("colored_ascii.mp4");
        createRedOnBlueVideo(input);

        ConversionConfig config = new ConversionConfig();
        config.setInput(input);
        config.setOutput(output);
        config.setWidth(40);
        config.setKeepAudio(false);
        config.validate();
        assertTrue(config.isColorize(), "colour is the default");

        VideoProcessor.convert(config);

        try (VideoReader reader = new VideoReader(output)) {
            reader.open();
            BufferedImage frame = reader.readImage();
            assertTrue(frame != null, "output must contain frames");

            // Chroma is stored at half resolution, so a thin stroke loses part of its colour.
            // The reliable check is relative: the red half must stay warmer than the blue half.
            double topWarmth = meanRedMinusBlue(frame, 0, frame.getHeight() / 2);
            double bottomWarmth = meanRedMinusBlue(frame, frame.getHeight() / 2, frame.getHeight());

            assertTrue(topWarmth > bottomWarmth + 3,
                    "the red source half must stay warmer than the blue one: "
                            + topWarmth + " vs " + bottomWarmth);
            assertTrue(coloredPixels(frame) > 0, "glyphs must carry colour, not just grey");
        }
    }

    private static double meanRedMinusBlue(BufferedImage frame, int fromY, int toY) {
        long sum = 0;
        long count = 0;
        for (int y = fromY; y < toY; y++) {
            for (int x = 0; x < frame.getWidth(); x++) {
                int rgb = frame.getRGB(x, y);
                sum += ((rgb >> 16) & 0xFF) - (rgb & 0xFF);
                count++;
            }
        }
        return count == 0 ? 0 : (double) sum / count;
    }

    private static int coloredPixels(BufferedImage frame) {
        int colored = 0;
        for (int y = 0; y < frame.getHeight(); y++) {
            for (int x = 0; x < frame.getWidth(); x++) {
                int rgb = frame.getRGB(x, y);
                int red = (rgb >> 16) & 0xFF;
                int green = (rgb >> 8) & 0xFF;
                int blue = rgb & 0xFF;
                int max = Math.max(red, Math.max(green, blue));
                int min = Math.min(red, Math.min(green, blue));
                if (max > 60 && max - min > 15) {
                    colored++;
                }
            }
        }
        return colored;
    }

    /**
     * The ASCII frame is characters on a black background, so it must contain dark pixels
     * and a meaningful amount of lit glyph pixels.
     */
    private static void assertAsciiContent(BufferedImage frame) {
        long dark = 0;
        long bright = 0;
        long total = 0;
        for (int y = 0; y < frame.getHeight(); y += 4) {
            for (int x = 0; x < frame.getWidth(); x += 4) {
                int rgb = frame.getRGB(x, y);
                int luma = (((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF)) / 3;
                if (luma < 60) {
                    dark++;
                } else if (luma > 100) {
                    bright++;
                }
                total++;
            }
        }
        assertTrue(dark > total / 2, "background of the ASCII frame must be dark, dark ratio=" + (double) dark / total);
        assertTrue(bright > total / 200, "ASCII frame must contain rendered characters, bright ratio=" + (double) bright / total);
    }

    /**
     * Chroma is subsampled by the encoder, so a thin coloured stroke fades into the black
     * background. A thicker stroke must light up noticeably more of the frame in colour.
     */
    @Test
    void thickStrokeMakesColourMoreVisible() throws Exception {
        Path input = tempDir.resolve("green.mp4");
        createSolidVideo(input, new Color(0x00FF00));

        long thin = coloredPixelsAfterEncoding(input, tempDir.resolve("thin.mp4"), 1);
        long thick = coloredPixelsAfterEncoding(input, tempDir.resolve("thick.mp4"), 4);

        assertTrue(thick > thin * 1.5,
                "a thick stroke must colour clearly more pixels: " + thin + " -> " + thick);
    }

    private long coloredPixelsAfterEncoding(Path input, Path output, int stroke) throws Exception {
        ConversionConfig config = new ConversionConfig();
        config.setInput(input);
        config.setOutput(output);
        config.setWidth(40);
        config.setStroke(stroke);
        config.setKeepAudio(false);
        VideoProcessor.convert(config);

        try (VideoReader reader = new VideoReader(output)) {
            reader.open();
            BufferedImage frame = reader.readImage();
            long colored = 0;
            for (int y = 0; y < frame.getHeight(); y++) {
                for (int x = 0; x < frame.getWidth(); x++) {
                    int rgb = frame.getRGB(x, y) & 0xFFFFFF;
                    int max = Math.max((rgb >> 16) & 0xFF, Math.max((rgb >> 8) & 0xFF, rgb & 0xFF));
                    int min = Math.min((rgb >> 16) & 0xFF, Math.min((rgb >> 8) & 0xFF, rgb & 0xFF));
                    if (max > 60 && (max - min) * 100 / max >= 50) {
                        colored++;
                    }
                }
            }
            return colored;
        }
    }

    private static void createSolidVideo(Path target, Color colour) throws Exception {
        try (VideoWriter writer = new VideoWriter(target.toFile(), "mp4", WIDTH, HEIGHT, FPS)) {
            BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            graphics.setColor(colour);
            graphics.fillRect(0, 0, WIDTH, HEIGHT);
            graphics.dispose();
            for (int index = 0; index < FPS; index++) {
                writer.write(image);
            }
        }
    }

    private static void createTestVideo(Path target) throws Exception {
        try (VideoWriter writer = new VideoWriter(target.toFile(), "mp4", WIDTH, HEIGHT, FPS)) {
            for (int index = 0; index < SECONDS * FPS; index++) {
                writer.write(frame(index));
            }
        }
    }

    private static void createRedOnBlueVideo(Path target) throws Exception {
        try (VideoWriter writer = new VideoWriter(target.toFile(), "mp4", WIDTH, HEIGHT, FPS)) {
            for (int index = 0; index < FPS; index++) {
                BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = image.createGraphics();
                graphics.setColor(new Color(0x0000FF));
                graphics.fillRect(0, 0, WIDTH, HEIGHT);
                graphics.setColor(new Color(0xFF0000));
                graphics.fillRect(0, 0, WIDTH, HEIGHT / 2);
                graphics.dispose();
                writer.write(image);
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
