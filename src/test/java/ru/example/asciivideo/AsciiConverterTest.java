package ru.example.asciivideo;

import org.junit.jupiter.api.Test;
import ru.example.asciivideo.config.ConversionConfig;
import ru.example.asciivideo.image.AsciiConverter;
import ru.example.asciivideo.image.GrayscaleConverter;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Unit tests for the ASCII core: no video, no native libraries. */
class AsciiConverterTest {

    private static ConversionConfig config(int width) {
        ConversionConfig config = new ConversionConfig();
        config.setWidth(width);
        config.setFontSize(10);
        return config;
    }

    private static BufferedImage solid(int width, int height, int rgb) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(rgb));
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        return image;
    }

    private static BufferedImage horizontalGradient(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < width; x++) {
            int level = x * 255 / (width - 1);
            int rgb = (level << 16) | (level << 8) | level;
            for (int y = 0; y < height; y++) {
                image.setRGB(x, y, rgb);
            }
        }
        return image;
    }

    @Test
    void blackImageMapsToDensestSymbol() {
        try (AsciiConverter ascii = new AsciiConverter(config(60), 320, 180)) {
            char[] chars = ascii.toAscii(solid(320, 180, 0x000000));
            assertEquals(ascii.getColumns() * ascii.getRows(), chars.length);
            for (char symbol : chars) {
                assertEquals('@', symbol, "black pixels must use the densest symbol");
            }
        }
    }

    @Test
    void whiteImageMapsToSparsestSymbol() {
        try (AsciiConverter ascii = new AsciiConverter(config(60), 320, 180)) {
            char[] chars = ascii.toAscii(solid(320, 180, 0xFFFFFF));
            for (char symbol : chars) {
                assertEquals(' ', symbol, "white pixels must use the sparsest symbol");
            }
        }
    }

    @Test
    void gradientIsMappedMonotonically() {
        String palette = ConversionConfig.DEFAULT_CHARSET;
        try (AsciiConverter ascii = new AsciiConverter(config(80), 640, 360)) {
            char[] chars = ascii.toAscii(horizontalGradient(640, 360));
            int columns = ascii.getColumns();
            int rows = ascii.getRows();

            assertEquals('@', chars[0], "leftmost (darkest) column must be dense");
            assertEquals(' ', chars[columns - 1], "rightmost (brightest) column must be sparse");

            for (int row = 0; row < rows; row++) {
                for (int column = 1; column < columns; column++) {
                    int previous = palette.indexOf(chars[row * columns + column - 1]);
                    int current = palette.indexOf(chars[row * columns + column]);
                    assertTrue(previous >= current,
                            "brightness grows to the right, so the palette index must not grow");
                }
            }
        }
    }

    @Test
    void outputKeepsSourceAspectRatio() {
        try (AsciiConverter ascii = new AsciiConverter(config(100), 640, 360)) {
            double sourceRatio = 640.0 / 360.0;
            double outputRatio = (double) ascii.getOutputWidth() / ascii.getOutputHeight();
            assertEquals(sourceRatio, outputRatio, sourceRatio * 0.10,
                    "ASCII cells are taller than wide, the rendered frame must compensate");
        }
    }

    @Test
    void customCharsetIsUsed() {
        ConversionConfig config = config(40);
        config.setCharset("01");
        try (AsciiConverter ascii = new AsciiConverter(config, 200, 100)) {
            char[] black = ascii.toAscii(solid(200, 100, 0x000000)).clone();
            char[] white = ascii.toAscii(solid(200, 100, 0xFFFFFF)).clone();
            for (char symbol : black) {
                assertEquals('1', symbol);
            }
            for (char symbol : white) {
                assertEquals('0', symbol);
            }
        }
    }

    @Test
    void renderedFrameHasRequestedSizeAndContent() {
        try (AsciiConverter ascii = new AsciiConverter(config(80), 640, 360)) {
            BufferedImage rendered = ascii.convert(horizontalGradient(640, 360));
            assertEquals(ascii.getOutputWidth(), rendered.getWidth());
            assertEquals(ascii.getOutputHeight(), rendered.getHeight());

            boolean hasBrightPixels = false;
            for (int x = 0; x < rendered.getWidth() && !hasBrightPixels; x++) {
                for (int y = 0; y < rendered.getHeight(); y++) {
                    int rgb = rendered.getRGB(x, y) & 0xFF;
                    if (rgb > 200) {
                        hasBrightPixels = true;
                        break;
                    }
                }
            }
            assertTrue(hasBrightPixels, "rendered ASCII frame must contain drawn characters");
        }
    }

    @Test
    void luminanceFollowsBt601() {
        assertEquals(0, GrayscaleConverter.luminance(0x000000));
        assertEquals(255, GrayscaleConverter.luminance(0xFFFFFF));
        assertEquals(76, GrayscaleConverter.luminance(0xFF0000));
        assertEquals(150, GrayscaleConverter.luminance(0x00FF00));
        assertEquals(29, GrayscaleConverter.luminance(0x0000FF));
    }
}
