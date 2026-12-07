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
 * back into a plain RGB image that the video encoder can consume.
 *
 * <p>All buffers are allocated once in the constructor and reused for every frame.</p>
 */
public final class AsciiConverter implements AutoCloseable {

    private final char[] palette;
    /** Precomputed palette index for every possible luminance value. */
    private final int[] paletteIndexByLuma = new int[256];

    private final int columns;
    private final int rows;
    private final int cellWidth;
    private final int cellHeight;
    private final int ascent;
    private final int outputWidth;
    private final int outputHeight;

    private final BufferedImage grid;
    private final BufferedImage output;
    private final Graphics2D outputGraphics;
    private final ImageResizer resizer;
    private final int[] pixels;
    private final char[] chars;

    public AsciiConverter(ConversionConfig config, int sourceWidth, int sourceHeight) {
        if (sourceWidth <= 0 || sourceHeight <= 0) {
            throw new IllegalArgumentException("некорректное разрешение кадра: " + sourceWidth + "x" + sourceHeight);
        }
        this.palette = config.getCharset().toCharArray();

        Font font = new Font(config.getFontName(), Font.BOLD, config.getFontSize());
        if (!font.getFamily().equalsIgnoreCase(config.getFontName())) {
            System.err.println("Предупреждение: шрифт '" + config.getFontName() + "' не найден, используется '" + font.getFamily() + "'");
        }
        FontMetrics metrics = measure(font);
        this.cellWidth = Math.max(1, metrics.charWidth('M'));
        this.cellHeight = Math.max(1, metrics.getHeight());
        this.ascent = metrics.getAscent();

        this.columns = config.getWidth();
        // Characters are taller than wide, so the grid has to be compressed vertically
        // by the cell aspect ratio to keep the original picture proportions.
        double cellAspect = (double) cellWidth / cellHeight;
        this.rows = Math.max(1, (int) Math.round(columns * cellAspect * sourceHeight / (double) sourceWidth));

        int rawWidth = columns * cellWidth;
        int rawHeight = rows * cellHeight;
        // YUV 4:2:0 (H.264/mpeg4) requires even dimensions.
        this.outputWidth = rawWidth + (rawWidth & 1);
        this.outputHeight = rawHeight + (rawHeight & 1);

        buildPaletteTable(config.getContrast());

        this.grid = new BufferedImage(columns, rows, BufferedImage.TYPE_INT_RGB);
        this.resizer = new ImageResizer(grid);
        // 3BYTE_BGR is the layout JavaCV expects for a 3 channel frame; an INT_RGB image
        // would be converted to a 4 channel ARGB frame and the encoder would read it as RGBA.
        this.output = new BufferedImage(outputWidth, outputHeight, BufferedImage.TYPE_3BYTE_BGR);
        this.outputGraphics = output.createGraphics();
        this.outputGraphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        this.pixels = new int[columns * rows];
        this.chars = new char[columns * rows];
    }

    /**
     * Maps luminance to palette entries. 0 = brightest symbol (' '), last index = darkest ('@').
     * Bright areas get sparse characters, dark areas dense ones.
     */
    private void buildPaletteTable(double contrast) {
        int lastIndex = palette.length - 1;
        for (int luma = 0; luma < 256; luma++) {
            double brightness = luma / 255.0;
            double adjusted = 0.5 + (brightness - 0.5) * contrast;
            adjusted = Math.max(0.0, Math.min(1.0, adjusted));
            paletteIndexByLuma[luma] = (int) Math.round((1.0 - adjusted) * lastIndex);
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
     * Converts one frame into characters.
     *
     * @return internal character buffer of size {@code columns * rows} (reused on the next call)
     */
    public char[] toAscii(BufferedImage source) {
        BufferedImage scaled = resizer.resize(source);
        scaled.getRGB(0, 0, columns, rows, pixels, 0, columns);
        for (int i = 0; i < pixels.length; i++) {
            chars[i] = palette[paletteIndexByLuma[GrayscaleConverter.luminance(pixels[i])]];
        }
        return chars;
    }

    /** Draws the characters produced by {@link #toAscii(BufferedImage)} into the reusable output image. */
    public BufferedImage render() {
        outputGraphics.setColor(Color.BLACK);
        outputGraphics.fillRect(0, 0, outputWidth, outputHeight);
        outputGraphics.setColor(Color.WHITE);
        for (int row = 0; row < rows; row++) {
            outputGraphics.drawChars(chars, row * columns, columns, 0, row * cellHeight + ascent);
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
