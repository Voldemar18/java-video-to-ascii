package ru.example.asciivideo.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * All conversion settings in one place: CLI defaults plus values supplied by the user.
 * Plain mutable bean on purpose - it keeps the CLI parser and the pipeline free of boilerplate.
 */
public final class ConversionConfig {

    /** Symbols ordered from the lightest (bright pixels) to the densest (dark pixels). */
    public static final String DEFAULT_CHARSET = " .:-=+*#%@";
    public static final int DEFAULT_WIDTH = 160;
    public static final String DEFAULT_FONT = "Monospaced";

    private Path input;
    private Path output;
    private int width = DEFAULT_WIDTH;
    private String charset = DEFAULT_CHARSET;
    private String fontName = DEFAULT_FONT;
    /** 0 means "pick a size that makes the grid fill the source resolution". */
    private int fontSize;
    /** 0 means "same frame rate as the source video". */
    private double fps;
    /**
     * Output resolution multiplier. 0 (default) picks the smallest scale that still gives every
     * glyph enough pixels to stay sharp; 1 keeps the source resolution exactly; 2 doubles it.
     */
    private double scale;
    private double contrast = 1.0;
    private boolean colorize = true;
    /**
     * Tints the whole character cell instead of only the glyph. Off by default: only the symbol
     * itself is painted, the background stays black. Kept as an option because a tinted cell
     * survives chroma subsampling better when a very thin font is used.
     */
    private boolean cellTint;
    /** Flips the character mapping: dense symbols in the shadows instead of in the highlights. */
    private boolean invert;
    /** Multiplier for the glyph brightness; 1.0 is the built-in level, higher makes symbols lighter. */
    private double brightness = 1.0;
    /** Glyph stroke thickness 1..4; thicker strokes keep their colour through chroma subsampling. */
    private int stroke = 2;
    private boolean keepAudio = true;
    private Path ffmpegPath;

    public Path getInput() {
        return input;
    }

    public void setInput(Path input) {
        this.input = input;
    }

    public Path getOutput() {
        return output;
    }

    public void setOutput(Path output) {
        this.output = output;
    }

    public int getWidth() {
        return width;
    }

    public void setWidth(int width) {
        this.width = width;
    }

    public String getCharset() {
        return charset;
    }

    public void setCharset(String charset) {
        this.charset = charset;
    }

    public String getFontName() {
        return fontName;
    }

    public void setFontName(String fontName) {
        this.fontName = fontName;
    }

    public int getFontSize() {
        return fontSize;
    }

    public void setFontSize(int fontSize) {
        this.fontSize = fontSize;
    }

    public double getFps() {
        return fps;
    }

    public void setFps(double fps) {
        this.fps = fps;
    }

    public double getScale() {
        return scale;
    }

    public void setScale(double scale) {
        this.scale = scale;
    }

    public double getContrast() {
        return contrast;
    }

    public void setContrast(double contrast) {
        this.contrast = contrast;
    }

    public boolean isColorize() {
        return colorize;
    }

    public void setColorize(boolean colorize) {
        this.colorize = colorize;
    }

    public boolean isCellTint() {
        return cellTint;
    }

    public void setCellTint(boolean cellTint) {
        this.cellTint = cellTint;
    }

    public boolean isInvert() {
        return invert;
    }

    public void setInvert(boolean invert) {
        this.invert = invert;
    }

    public double getBrightness() {
        return brightness;
    }

    public void setBrightness(double brightness) {
        this.brightness = brightness;
    }

    public int getStroke() {
        return stroke;
    }

    public void setStroke(int stroke) {
        this.stroke = stroke;
    }

    public boolean isKeepAudio() {
        return keepAudio;
    }
    public void setKeepAudio(boolean keepAudio) {
        this.keepAudio = keepAudio;
    }

    public Path getFfmpegPath() {
        return ffmpegPath;
    }

    public void setFfmpegPath(Path ffmpegPath) {
        this.ffmpegPath = ffmpegPath;
    }

    /**
     * Checks the user supplied values before any expensive work starts.
     *
     * @throws IllegalArgumentException with a user readable message
     */
    public void validate() {
        if (input == null) {
            throw new IllegalArgumentException("не указан входной файл");
        }
        if (!Files.exists(input)) {
            throw new IllegalArgumentException("входной файл не найден: " + input);
        }
        if (!Files.isRegularFile(input)) {
            throw new IllegalArgumentException("входной путь не является файлом: " + input);
        }
        if (!Files.isReadable(input)) {
            throw new IllegalArgumentException("входной файл недоступен для чтения: " + input);
        }
        if (output == null) {
            throw new IllegalArgumentException("не указан выходной файл");
        }
        if (Files.exists(output) && Files.isDirectory(output)) {
            throw new IllegalArgumentException("выходной путь указывает на каталог: " + output);
        }
        if (output.toAbsolutePath().normalize().equals(input.toAbsolutePath().normalize())) {
            throw new IllegalArgumentException("входной и выходной файлы не могут совпадать");
        }
        if (width < 10 || width > 400) {
            throw new IllegalArgumentException("ширина ASCII должна быть в диапазоне 10..400, получено " + width);
        }
        if (charset == null || charset.length() < 2) {
            throw new IllegalArgumentException("набор символов должен содержать минимум 2 символа");
        }
        if (fontName == null || fontName.isBlank()) {
            throw new IllegalArgumentException("имя шрифта не может быть пустым");
        }
        if (fontSize < 0 || fontSize > 200) {
            throw new IllegalArgumentException("размер шрифта должен быть 0 (авто) или в диапазоне 6..200, получено " + fontSize);
        }
        if (fontSize > 0 && fontSize < 6) {
            throw new IllegalArgumentException("размер шрифта должен быть 0 (авто) или в диапазоне 6..200, получено " + fontSize);
        }
        if (fps < 0 || (fps > 0 && (fps < 1 || fps > 120))) {
            throw new IllegalArgumentException("FPS должен быть 0 (как в исходнике) или в диапазоне 1..120, получено " + fps);
        }
        if (scale < 0 || (scale > 0 && (scale < 0.25 || scale > 4.0))) {
            throw new IllegalArgumentException("масштаб должен быть 0 (авто) или в диапазоне 0.25..4.0, получено " + scale);
        }
        if (contrast < 0.2 || contrast > 5.0) {
            throw new IllegalArgumentException("контраст должен быть в диапазоне 0.2..5.0, получено " + contrast);
        }
        if (brightness < 0.5 || brightness > 2.0) {
            throw new IllegalArgumentException("яркость должна быть в диапазоне 0.5..2.0, получено " + brightness);
        }
        if (stroke < 1 || stroke > 4) {
            throw new IllegalArgumentException("толщина штриха должна быть в диапазоне 1..4, получено " + stroke);
        }
        if (ffmpegPath != null && !Files.isRegularFile(ffmpegPath)) {
            throw new IllegalArgumentException("FFmpeg не найден по пути: " + ffmpegPath);
        }
        Path parent = output.toAbsolutePath().getParent();
        if (parent != null && !Files.isDirectory(parent)) {
            try {
                Files.createDirectories(parent);
            } catch (IOException e) {
                throw new IllegalArgumentException("не удалось создать каталог для результата: " + parent + " (" + e.getMessage() + ")");
            }
        }
    }
}
