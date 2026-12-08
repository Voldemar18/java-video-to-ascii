package ru.example.asciivideo.image;

import ru.example.asciivideo.config.ConversionConfig;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * ASCII core: turns a video frame into characters and renders those characters
 * back into an RGB image that the video encoder can consume.
 *
 * <p>The rendered image has exactly the resolution of the source video, so the result keeps
 * the original picture size. All buffers are allocated once in the constructor and reused
 * for every frame.</p>
 */
public final class AsciiConverter implements AutoCloseable {

    /** Reference size used to measure the font and scale it to the requested cell width. */
    private static final int REFERENCE_FONT_SIZE = 100;
    private static final int MIN_FONT_SIZE = 6;
    private static final int MAX_FONT_SIZE = 200;
    /**
     * Every glyph should get at least this many pixels of width. Below roughly a dozen pixels
     * the character shapes stop being distinguishable and the frame turns into grey mush,
     * which is what "the video gets eaten" looks like.
     */
    private static final double MIN_CELL_PIXELS = 12.0;
    private static final double MAX_AUTO_SCALE = 4.0;
    /**
     * Glyphs are painted at full colour value: a stroke covers only a small part of its cell,
     * so dim glyphs make the whole frame look muddy.
     */
    private static final float GLYPH_VALUE = 1.0f;
    /** Saturated colours get their saturation lifted so they read as colour, not grey. */
    private static final float SATURATION_BOOST = 1.45f;
    /**
     * Every glyph is mixed towards white by this fraction, which lightens the strokes without
     * washing the hue out. Colours differ a lot in perceived brightness (pure blue is 0.11 of
     * white, green 0.59), and a heavier mix would make the chroma disappear after the encoder's
     * colour subsampling. The user brightness option scales this value.
     */
    private static final float GLYPH_WHITEN = 0.10f;
    private static final float MAX_GLYPH_WHITEN = 0.85f;
    /**
     * Pixel offsets used to thicken a stroke. H.264 stores colour at half resolution, so the
     * colour of a one pixel stroke is averaged with the black background and the symbol looks
     * washed out; a thicker stroke keeps the chroma of a whole 2x2 block. Values are x,y pairs,
     * the first pair (0,0) is always drawn.
     */
    private static final int[] STROKE_OFFSETS = {
            0, 0,                       // weight 1: single pass
            1, 0,                       // weight 2: + right
            0, 1, 1, 1,                 // weight 3: + bottom, bottom-right
            0, -1, 1, -1, -1, 0, -1, 1, // weight 4: full 3x3 block
    };
    /**
     * Every cell gets a dark tint of its own colour. H.264 stores colour at half resolution,
     * so the colour of one-pixel glyph strokes alone would be lost; the tinted cell keeps it.
     * The tint follows the source brightness: black stays black, bright areas show their colour
     * in the sparse cell background.
     */
    private static final float CELL_TINT_RANGE = 0.80f;

    private final char[] palette;
    /** Precomputed palette index for every possible luminance value. */
    private final int[] paletteIndexByLuma = new int[256];

    private final int columns;
    private final int rows;
    private final int cellWidth;
    private final int cellHeight;
    private final int ascent;
    private final int offsetX;
    private final int offsetY;
    private final int outputWidth;
    private final int outputHeight;
    private final boolean colorize;
    private final boolean cellTint;
    private final float brightnessBoost;
    /** Number of int entries used from {@link #STROKE_OFFSETS}; two entries form one x,y pair. */
    private final int strokeOffsets;

    private final BufferedImage grid;
    private final BufferedImage output;
    private final Graphics2D outputGraphics;
    private final ImageResizer resizer;
    private final int[] pixels;
    private final char[] chars;
    private final int[] colors;
    private final int[] cellTints;
    private final float[] hsb = new float[3];

    public AsciiConverter(ConversionConfig config, int sourceWidth, int sourceHeight) {
        if (sourceWidth <= 0 || sourceHeight <= 0) {
            throw new IllegalArgumentException("некорректное разрешение кадра: " + sourceWidth + "x" + sourceHeight);
        }
        this.palette = config.getCharset().toCharArray();
        this.colorize = config.isColorize();
        this.cellTint = config.isCellTint();
        this.brightnessBoost = (float) config.getBrightness();
        this.strokeOffsets = Math.min(4, Math.max(1, config.getStroke())) * 2;

        // H.264 and YUV 4:2:0 need even dimensions; normal videos already are.
        double scale = config.getScale() > 0 ? config.getScale() : autoScale(sourceWidth, config.getWidth());
        this.outputWidth = even((int) Math.round(sourceWidth * scale));
        this.outputHeight = even((int) Math.round(sourceHeight * scale));

        int fontSize = config.getFontSize() > 0
                ? config.getFontSize()
                : autoFontSize(config.getFontName(), outputWidth, config.getWidth());
        Font font = new Font(config.getFontName(), Font.BOLD, fontSize);
        if (!font.getFamily().equalsIgnoreCase(config.getFontName())) {
            System.err.println("Предупреждение: шрифт '" + config.getFontName() + "' не найден, используется '" + font.getFamily() + "'");
        }
        FontMetrics metrics = measure(font);
        this.cellWidth = Math.max(1, metrics.charWidth('M'));
        // Ascent + descent instead of getHeight(): the default line spacing adds empty rows
        // between the glyphs, which makes the characters look oversized and the picture sparse.
        this.cellHeight = Math.max(1, metrics.getAscent() + metrics.getDescent());
        this.ascent = metrics.getAscent();

        // A tiny frame with a big font cannot hold the requested column count; shrink the grid
        // instead of drawing glyphs outside the image.
        this.columns = Math.max(1, Math.min(config.getWidth(), outputWidth / cellWidth));
        // The glyph grid covers the frame; any leftover pixels are split evenly as black margins.
        this.rows = Math.max(1, outputHeight / cellHeight);
        this.offsetX = Math.max(0, (outputWidth - columns * cellWidth) / 2);
        this.offsetY = Math.max(0, (outputHeight - rows * cellHeight) / 2);

        buildPaletteTable(config.getContrast(), config.isInvert());

        this.grid = new BufferedImage(columns, rows, BufferedImage.TYPE_INT_RGB);
        this.resizer = new ImageResizer(grid);
        // 3BYTE_BGR is the layout JavaCV expects for a 3 channel frame; an INT_RGB image
        // would be converted to a 4 channel ARGB frame and the encoder would read it as RGBA.
        this.output = new BufferedImage(outputWidth, outputHeight, BufferedImage.TYPE_3BYTE_BGR);
        this.outputGraphics = output.createGraphics();
        // Crisp glyphs: antialiasing turns thin strokes grey and the encoder blurs them further.
        this.outputGraphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        this.pixels = new int[columns * rows];
        this.chars = new char[columns * rows];
        this.colors = new int[columns * rows];
        this.cellTints = new int[columns * rows];
    }

    /** H.264 with YUV 4:2:0 requires even frame dimensions. */
    private static int even(int value) {
        return Math.max(2, value + (value & 1));
    }

    /**
     * Chooses the frame scale that keeps glyphs legible. A dense grid on a small frame gives
     * every character only a few pixels, and the video looks blurred; upscaling the frame
     * (never downscaling it) gives the same character count enough pixels to stay sharp.
     */
    private static double autoScale(int sourceWidth, int columns) {
        double cellPixels = (double) sourceWidth / columns;
        if (cellPixels >= MIN_CELL_PIXELS) {
            return 1.0;
        }
        double scale = MIN_CELL_PIXELS / cellPixels;
        return Math.min(MAX_AUTO_SCALE, scale);
    }

    /**
     * Picks the font size whose glyph advance best fills {@code targetWidth / columns} pixels,
     * so the ASCII grid always spans the whole frame regardless of the video resolution.
     */
    private static int autoFontSize(String fontName, int targetWidth, int columns) {
        Font reference = new Font(fontName, Font.BOLD, REFERENCE_FONT_SIZE);
        int referenceWidth = Math.max(1, measure(reference).charWidth('M'));
        double cellWidth = (double) targetWidth / columns;
        long size = Math.round(REFERENCE_FONT_SIZE * cellWidth / referenceWidth);
        return (int) Math.max(MIN_FONT_SIZE, Math.min(MAX_FONT_SIZE, size));
    }

    /**
     * Maps luminance to palette entries. Index 0 is the sparsest symbol (' '), the last index is
     * the densest ('@').
     *
     * <p>By default the mapping follows the picture: bright areas get dense symbols, so a bright
     * scene stays bright and a dark scene stays dark. {@code invert} flips it, which turns the
     * result into a negative-looking picture with dense symbols in the shadows.</p>
     */
    private void buildPaletteTable(double contrast, boolean invert) {
        int lastIndex = palette.length - 1;
        for (int luma = 0; luma < 256; luma++) {
            double brightness = luma / 255.0;
            double adjusted = 0.5 + (brightness - 0.5) * contrast;
            adjusted = Math.max(0.0, Math.min(1.0, adjusted));
            double density = invert ? 1.0 - adjusted : adjusted;
            paletteIndexByLuma[luma] = (int) Math.round(density * lastIndex);
        }
    }

    private static FontMetrics measure(Font font) {
        BufferedImage scratch = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = scratch.createGraphics();
        try {
            graphics.setFont(font);
            return graphics.getFontMetrics(font);
        } finally {
            graphics.dispose();
        }
    }

    /**
     * Converts one frame into characters and glyph colours.
     *
     * @return internal character buffer of size {@code columns * rows} (reused on the next call)
     */
    public char[] toAscii(BufferedImage source) {
        BufferedImage scaled = resizer.resize(source);
        scaled.getRGB(0, 0, columns, rows, pixels, 0, columns);
        for (int i = 0; i < pixels.length; i++) {
            int rgb = pixels[i];
            int luma = GrayscaleConverter.luminance(rgb);
            // Character density follows perceived brightness...
            chars[i] = palette[paletteIndexByLuma[luma]];
            if (colorize) {
                int red = (rgb >> 16) & 0xFF;
                int green = (rgb >> 8) & 0xFF;
                int blue = rgb & 0xFF;
                Color.RGBtoHSB(red, green, blue, hsb);
                colors[i] = glyphColor();
                // The cell tint keeps the source intensity, the glyph itself is always bright.
                cellTints[i] = tinted(CELL_TINT_RANGE * (Math.max(red, Math.max(green, blue)) / 255.0f));
            } else {
                colors[i] = Color.WHITE.getRGB();
                cellTints[i] = Color.BLACK.getRGB();
            }
        }
        return chars;
    }

    /**
     * Builds a colour from the hue and saturation currently stored in {@link #hsb} and an explicit
     * brightness, used for the optional cell tint.
     */
    private int tinted(float brightness) {
        float saturation = Math.min(1.0f, hsb[1] * SATURATION_BOOST);
        return Color.HSBtoRGB(hsb[0], saturation, Math.max(0.0f, Math.min(1.0f, brightness))) | 0xFF000000;
    }

    /**
     * Colour of the character stroke: full colour value, lifted saturation, then mixed towards
     * white to lighten the stroke. The mix keeps the hue recognisable, and stays moderate because
     * a heavier one would remove the chroma that the encoder's colour subsampling needs.
     */
    private int glyphColor() {
        float saturation = Math.min(1.0f, hsb[1] * SATURATION_BOOST);
        int vivid = Color.HSBtoRGB(hsb[0], saturation, GLYPH_VALUE);
        int red = (vivid >> 16) & 0xFF;
        int green = (vivid >> 8) & 0xFF;
        int blue = vivid & 0xFF;

        float whiten = Math.min(MAX_GLYPH_WHITEN, GLYPH_WHITEN * brightnessBoost);
        red = Math.round(red + (255 - red) * whiten);
        green = Math.round(green + (255 - green) * whiten);
        blue = Math.round(blue + (255 - blue) * whiten);
        return (red << 16) | (green << 8) | blue | 0xFF000000;
    }

    /** Draws the characters produced by {@link #toAscii(BufferedImage)} into the reusable output image. */
    public BufferedImage render() {
        outputGraphics.setColor(Color.BLACK);
        outputGraphics.fillRect(0, 0, outputWidth, outputHeight);
        char space = palette[0];
        for (int row = 0; row < rows; row++) {
            int y = offsetY + row * cellHeight + ascent;
            int rowStart = row * columns;
            for (int column = 0; column < columns; column++) {
                int index = rowStart + column;
                if (colorize && cellTint) {
                    outputGraphics.setColor(new Color(cellTints[index]));
                    outputGraphics.fillRect(offsetX + column * cellWidth, offsetY + row * cellHeight,
                            cellWidth, cellHeight);
                }
                char symbol = chars[index];
                if (symbol == space) {
                    continue;
                }
                outputGraphics.setColor(new Color(colors[index]));
                int x = offsetX + column * cellWidth;
                for (int step = 0; step < strokeOffsets; step += 2) {
                    outputGraphics.drawChars(chars, index, 1, x + STROKE_OFFSETS[step], y + STROKE_OFFSETS[step + 1]);
                }
            }
        }
        return output;
    }

    /** Convenience method for tests and single shot conversions: convert + render. */
    public BufferedImage convert(BufferedImage source) {
        toAscii(source);
        return render();
    }

    public int getColumns() {
        return columns;
    }

    public int getRows() {
        return rows;
    }

    public int getCellWidth() {
        return cellWidth;
    }

    public int getCellHeight() {
        return cellHeight;
    }

    public int getOutputWidth() {
        return outputWidth;
    }

    public int getOutputHeight() {
        return outputHeight;
    }

    @Override
    public void close() {
        outputGraphics.dispose();
        resizer.close();
    }
}
