package ru.example.asciivideo;

import org.junit.jupiter.api.Test;
import ru.example.asciivideo.config.ConversionConfig;
import ru.example.asciivideo.image.AsciiConverter;
import ru.example.asciivideo.image.GrayscaleConverter;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Unit tests for the ASCII core: no video, no native libraries. */
class AsciiConverterTest {

    private static ConversionConfig config(int width) {
        ConversionConfig config = new ConversionConfig();
        config.setWidth(width);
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
    void blackImageMapsToSparsestSymbol() {
        try (AsciiConverter ascii = new AsciiConverter(config(60), 320, 180)) {
            char[] chars = ascii.toAscii(solid(320, 180, 0x000000));
            assertEquals(ascii.getColumns() * ascii.getRows(), chars.length);
            for (char symbol : chars) {
                assertEquals(' ', symbol, "black pixels must stay empty, not turn into dense glyphs");
            }
        }
    }

    @Test
    void whiteImageMapsToDensestSymbol() {
        try (AsciiConverter ascii = new AsciiConverter(config(60), 320, 180)) {
            char[] chars = ascii.toAscii(solid(320, 180, 0xFFFFFF));
            for (char symbol : chars) {
                assertEquals('@', symbol, "white pixels must use the densest symbol");
            }
        }
    }

    @Test
    void invertFlagFlipsTheMapping() {
        ConversionConfig config = config(60);
        config.setInvert(true);
        try (AsciiConverter ascii = new AsciiConverter(config, 320, 180)) {
            for (char symbol : ascii.toAscii(solid(320, 180, 0x000000))) {
                assertEquals('@', symbol, "inverted mode puts dense symbols into the shadows");
            }
            for (char symbol : ascii.toAscii(solid(320, 180, 0xFFFFFF))) {
                assertEquals(' ', symbol, "inverted mode leaves bright areas empty");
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

            assertEquals(' ', chars[0], "leftmost (darkest) column must stay empty");
            assertEquals('@', chars[columns - 1], "rightmost (brightest) column must be dense");

            for (int row = 0; row < rows; row++) {
                for (int column = 1; column < columns; column++) {
                    int previous = palette.indexOf(chars[row * columns + column - 1]);
                    int current = palette.indexOf(chars[row * columns + column]);
                    assertTrue(previous <= current,
                            "brightness grows to the right, so the palette index must not shrink");
                }
            }
        }
    }

    /**
     * The frame keeps the source aspect ratio and is never smaller than the source: a dense grid
     * needs enough pixels per glyph, so the frame is upscaled instead of squeezing the characters.
     */
    @Test
    void outputKeepsAspectAndIsNotSmallerThanSource() {
        try (AsciiConverter ascii = new AsciiConverter(config(100), 848, 464)) {
            assertTrue(ascii.getOutputWidth() >= 848, "the frame must not shrink below the source width");
            assertTrue(ascii.getOutputHeight() >= 464, "the frame must not shrink below the source height");

            double sourceRatio = 848.0 / 464.0;
            double outputRatio = (double) ascii.getOutputWidth() / ascii.getOutputHeight();
            assertEquals(sourceRatio, outputRatio, 0.02, "the frame must keep the source aspect ratio");

            assertTrue(ascii.getColumns() * ascii.getCellWidth() <= ascii.getOutputWidth(),
                    "the glyph grid must fit into the frame");
            assertTrue(ascii.getRows() * ascii.getCellHeight() <= ascii.getOutputHeight(),
                    "the glyph grid must fit into the frame");
            assertTrue(ascii.getCellWidth() >= 12,
                    "a glyph must get enough pixels to stay legible, got " + ascii.getCellWidth());
        }
    }

    /** An explicit scale of 1 keeps exactly the source resolution. */
    @Test
    void explicitScaleOneKeepsSourceResolution() {
        ConversionConfig config = config(100);
        config.setScale(1.0);
        try (AsciiConverter ascii = new AsciiConverter(config, 848, 464)) {
            assertEquals(848, ascii.getOutputWidth());
            assertEquals(464, ascii.getOutputHeight());
        }
    }

    @Test
    void autoFontSizeFillsFrameWidth() {
        try (AsciiConverter small = new AsciiConverter(config(120), 320, 240);
             AsciiConverter large = new AsciiConverter(config(120), 1920, 1080)) {
            assertTrue(large.getCellWidth() > small.getCellWidth(),
                    "a bigger frame must use bigger glyphs for the same column count");
            for (AsciiConverter ascii : new AsciiConverter[]{small, large}) {
                double coverage = (double) ascii.getColumns() * ascii.getCellWidth() / ascii.getOutputWidth();
                assertTrue(coverage > 0.75, "glyphs must span the frame width, coverage was " + coverage);
            }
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
                assertEquals('0', symbol, "the first palette symbol belongs to the darkest pixels");
            }
            for (char symbol : white) {
                assertEquals('1', symbol, "the last palette symbol belongs to the brightest pixels");
            }
        }
    }

    /** The rendered picture must follow the source: a bright frame stays bright, a dark one stays dark. */
    @Test
    void renderedBrightnessFollowsSource() {
        try (AsciiConverter ascii = new AsciiConverter(config(40), 320, 180)) {
            double dark = meanLuma(ascii.convert(solid(320, 180, 0x000000)));
            double mid = meanLuma(ascii.convert(solid(320, 180, 0x808080)));
            double bright = meanLuma(ascii.convert(solid(320, 180, 0xFFFFFF)));

            assertTrue(dark < 12, "a black source must render almost black, got " + dark);
            // Glyphs cover only part of each cell, so a white source renders as bright text
            // on black rather than as a solid white frame.
            assertTrue(bright > 60, "a white source must render bright, got " + bright);
            assertTrue(dark < mid && mid < bright,
                    "brightness must grow with the source: " + dark + " < " + mid + " < " + bright);
        }
    }

    private static double meanLuma(BufferedImage image) {
        long sum = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                sum += (((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF)) / 3;
            }
        }
        return (double) sum / (image.getWidth() * image.getHeight());
    }

    @Test
    void renderedFrameMatchesConverterSizeAndHasContent() {
        try (AsciiConverter ascii = new AsciiConverter(config(80), 640, 360)) {
            BufferedImage rendered = ascii.convert(horizontalGradient(640, 360));
            assertEquals(ascii.getOutputWidth(), rendered.getWidth());
            assertEquals(ascii.getOutputHeight(), rendered.getHeight());

            int lit = 0;
            int dark = 0;
            for (int y = 0; y < rendered.getHeight(); y += 2) {
                for (int x = 0; x < rendered.getWidth(); x += 2) {
                    int luma = rendered.getRGB(x, y) & 0xFF;
                    if (luma > 110) {
                        lit++;
                    } else if (luma < 40) {
                        dark++;
                    }
                }
            }
            assertTrue(lit > 0, "rendered ASCII frame must contain drawn characters");
            assertTrue(dark > 0, "rendered ASCII frame must keep a black background");
        }
    }

    @Test
    void coloredGlyphsKeepSourceHue() {
        BufferedImage image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(0x008000));
        graphics.fillRect(0, 0, 200, 100);
        graphics.dispose();

        try (AsciiConverter ascii = new AsciiConverter(config(40), 200, 100)) {
            BufferedImage rendered = ascii.convert(image);
            int greenish = 0;
            for (int y = 0; y < rendered.getHeight(); y++) {
                for (int x = 0; x < rendered.getWidth(); x++) {
                    int rgb = rendered.getRGB(x, y);
                    int red = (rgb >> 16) & 0xFF;
                    int green = (rgb >> 8) & 0xFF;
                    int blue = rgb & 0xFF;
                    if (green > red + 40 && green > blue + 40) {
                        greenish++;
                    }
                }
            }
            assertTrue(greenish > 0, "green source must produce green glyphs");
        }
    }

    /**
     * Saturated sources must produce saturated glyphs. Pure blue has a low luminance by nature,
     * so the check is on saturation (how far the channels spread) rather than on brightness.
     */
    @Test
    void glyphsKeepStrongSaturation() {
        int[] colours = {0x00FF00, 0xFF0000, 0x0000FF, 0xFFFF00, 0x00FFFF};
        for (int colour : colours) {
            BufferedImage image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            graphics.setColor(new Color(colour));
            graphics.fillRect(0, 0, 200, 100);
            graphics.dispose();

            try (AsciiConverter ascii = new AsciiConverter(config(40), 200, 100)) {
                BufferedImage rendered = ascii.convert(image);
                int best = 0;
                for (int y = 0; y < rendered.getHeight(); y++) {
                    for (int x = 0; x < rendered.getWidth(); x++) {
                        int rgb = rendered.getRGB(x, y) & 0xFFFFFF;
                        int max = Math.max((rgb >> 16) & 0xFF, Math.max((rgb >> 8) & 0xFF, rgb & 0xFF));
                        int min = Math.min((rgb >> 16) & 0xFF, Math.min((rgb >> 8) & 0xFF, rgb & 0xFF));
                        if (max > 0) {
                            best = Math.max(best, (max - min) * 100 / max);
                        }
                    }
                }
                assertTrue(best >= 85,
                        String.format("glyphs for #%06X must stay saturated, saturation was %d%%", colour, best));
            }
        }
    }

    /** The brightness option must lighten the glyphs further. */
    @Test
    void brightnessOptionLightensGlyphs() {
        BufferedImage image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(0x00FF00));
        graphics.fillRect(0, 0, 200, 100);
        graphics.dispose();

        double normal;
        try (AsciiConverter ascii = new AsciiConverter(config(40), 200, 100)) {
            normal = brightestLuma(ascii.convert(image));
        }

        ConversionConfig brighter = config(40);
        brighter.setBrightness(1.8);
        try (AsciiConverter ascii = new AsciiConverter(brighter, 200, 100)) {
            double raised = brightestLuma(ascii.convert(image));
            assertTrue(raised > normal,
                    "brightness 1.8 must lighten glyphs: " + normal + " -> " + raised);
        }
    }

    /** Luminance of the brightest rendered pixel, i.e. of a glyph stroke (BT.601, like the core). */
    private static double brightestLuma(BufferedImage image) {
        return GrayscaleConverter.luminance(brightestRgb(image));
    }

    /** Packed RGB of the brightest rendered pixel, i.e. of a glyph stroke. */
    private static int brightestRgb(BufferedImage image) {
        int brightest = 0;
        int bestLuma = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y) & 0xFFFFFF;
                int luma = GrayscaleConverter.luminance(rgb);
                if (luma > bestLuma) {
                    bestLuma = luma;
                    brightest = rgb;
                }
            }
        }
        return brightest;
    }

    @Test
    void noColorProducesWhiteGlyphs() {
        ConversionConfig config = config(40);
        config.setColorize(false);
        BufferedImage image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(0x008000));
        graphics.fillRect(0, 0, 200, 100);
        graphics.dispose();

        try (AsciiConverter ascii = new AsciiConverter(config, 200, 100)) {
            BufferedImage rendered = ascii.convert(image);
            for (int y = 0; y < rendered.getHeight(); y++) {
                for (int x = 0; x < rendered.getWidth(); x++) {
                    int rgb = rendered.getRGB(x, y);
                    int red = (rgb >> 16) & 0xFF;
                    int green = (rgb >> 8) & 0xFF;
                    int blue = rgb & 0xFF;
                    assertEquals(red, green, "monochrome mode must not tint glyphs");
                    assertEquals(green, blue, "monochrome mode must not tint glyphs");
                }
            }
        }
    }

    /** Only the glyph is painted: the cell background must stay pure black. */
    @Test
    void cellBackgroundStaysBlack() {
        BufferedImage image = new BufferedImage(320, 180, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(0x00C000));
        graphics.fillRect(0, 0, 320, 180);
        graphics.dispose();

        try (AsciiConverter ascii = new AsciiConverter(config(40), 320, 180)) {
            BufferedImage rendered = ascii.convert(image);
            int black = 0;
            int colored = 0;
            for (int y = 0; y < rendered.getHeight(); y++) {
                for (int x = 0; x < rendered.getWidth(); x++) {
                    int rgb = rendered.getRGB(x, y) & 0xFFFFFF;
                    if (rgb == 0) {
                        black++;
                    } else if (rgb != 0xFFFFFF) {
                        int green = (rgb >> 8) & 0xFF;
                        if (green > ((rgb >> 16) & 0xFF) + 40) {
                            colored++;
                        }
                    }
                }
            }
            assertTrue(black > 0, "the space between glyphs must stay black");
            assertTrue(colored > 0, "the glyphs themselves must carry the source colour");
        }
    }

    /** The cell tint option is off by default and can be switched back on. */
    @Test
    void cellTintIsOptional() {
        BufferedImage image = new BufferedImage(320, 180, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(0x00C000));
        graphics.fillRect(0, 0, 320, 180);
        graphics.dispose();

        ConversionConfig config = config(40);
        assertFalse(config.isCellTint(), "tinting the whole cell must be opt-in");
        config.setCellTint(true);
        try (AsciiConverter ascii = new AsciiConverter(config, 320, 180)) {
            BufferedImage rendered = ascii.convert(image);
            int black = 0;
            for (int y = 0; y < rendered.getHeight(); y++) {
                for (int x = 0; x < rendered.getWidth(); x++) {
                    if ((rendered.getRGB(x, y) & 0xFFFFFF) == 0) {
                        black++;
                    }
                }
            }
            assertTrue(black < 20, "a tinted cell must leave almost no black background, got " + black);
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
