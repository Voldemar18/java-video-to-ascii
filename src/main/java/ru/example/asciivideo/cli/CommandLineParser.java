package ru.example.asciivideo.cli;

import ru.example.asciivideo.config.ConversionConfig;

import java.nio.file.Paths;

/**
 * Minimal hand written parser: the application has fewer than ten options,
 * so an extra dependency (Picocli) is not justified.
 */
public final class CommandLineParser {

    public static final String USAGE = String.join(System.lineSeparator(),
            "Использование:",
            "  java -jar java-video-to-ascii.jar <вход.mp4> <выход.mp4> [параметры]",
            "",
            "Параметры:",
            "  -w, --width <N>      ширина ASCII-сетки в символах (по умолчанию " + ConversionConfig.DEFAULT_WIDTH + ")",
            "      --chars <S>      набор символов от светлого к тёмному (по умолчанию \"" + ConversionConfig.DEFAULT_CHARSET + "\")",
            "      --font <NAME>    шрифт отрисовки (по умолчанию " + ConversionConfig.DEFAULT_FONT + ")",
            "      --font-size <N>  размер шрифта, 0 = подобрать под разрешение видео (по умолчанию 0)",
            "      --scale <F>      масштаб кадра результата, 0 = авто (по умолчанию 0)",
            "      --fps <F>        FPS результата, 0 = как в исходнике (по умолчанию 0)",
            "      --contrast <C>   контраст, 1.0 = без изменений (по умолчанию 1.0)",
            "      --brightness <B> яркость символов, 1.0 = обычная, больше = светлее (по умолчанию 1.0)",
            "      --stroke <N>     толщина штриха 1..4, толще = насыщеннее цвет (по умолчанию 3)",
            "      --no-color       чёрно-белые символы вместо цветных",
            "      --cell-tint      красить не только символ, но и всю ячейку под ним",
            "      --invert         инвертировать символы: плотные в тенях, а не в светлых местах",
            "      --no-audio       не добавлять аудиодорожку исходного видео",
            "      --ffmpeg <PATH>  путь к ffmpeg для добавления аудио",
            "  -h, --help           показать эту справку");

    public static boolean isHelpRequested(String[] args) {
        for (String arg : args) {
            if ("--help".equals(arg) || "-h".equals(arg)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return filled configuration; the caller is responsible for {@link ConversionConfig#validate()}
     * @throws IllegalArgumentException on malformed arguments
     */
    public ConversionConfig parse(String[] args) {
        if (args.length < 2) {
            throw new IllegalArgumentException("требуются входной и выходной файлы");
        }
        ConversionConfig config = new ConversionConfig();
        int positional = 0;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "-w", "--width" -> config.setWidth(parseInt(arg, value(args, ++i, arg)));
                case "--chars" -> config.setCharset(value(args, ++i, arg));
                case "--font" -> config.setFontName(value(args, ++i, arg));
                case "--font-size" -> config.setFontSize(parseInt(arg, value(args, ++i, arg)));
                case "--fps" -> config.setFps(parseDouble(arg, value(args, ++i, arg)));
                case "--scale" -> config.setScale(parseDouble(arg, value(args, ++i, arg)));
                case "--contrast" -> config.setContrast(parseDouble(arg, value(args, ++i, arg)));
                case "--brightness" -> config.setBrightness(parseDouble(arg, value(args, ++i, arg)));
                case "--stroke" -> config.setStroke(parseInt(arg, value(args, ++i, arg)));
                case "--no-audio" -> config.setKeepAudio(false);
                case "--no-color" -> config.setColorize(false);
                case "--cell-tint" -> config.setCellTint(true);
                case "--invert" -> config.setInvert(true);
                case "--ffmpeg" -> config.setFfmpegPath(Paths.get(value(args, ++i, arg)));
                default -> {
                    if (arg.startsWith("-")) {
                        throw new IllegalArgumentException("неизвестный параметр: " + arg);
                    }
                    if (positional == 0) {
                        config.setInput(Paths.get(arg));
                    } else if (positional == 1) {
                        config.setOutput(Paths.get(arg));
                    } else {
                        throw new IllegalArgumentException("лишний аргумент: " + arg);
                    }
                    positional++;
                }
            }
        }
        if (positional < 2) {
            throw new IllegalArgumentException("требуются входной и выходной файлы");
        }
        return config;
    }

    private static String value(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException("для параметра " + option + " не указано значение");
        }
        return args[index];
    }

    private static int parseInt(String option, String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("параметр " + option + " ожидает целое число, получено: " + raw);
        }
    }

    private static double parseDouble(String option, String raw) {
        try {
            return Double.parseDouble(raw.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("параметр " + option + " ожидает число, получено: " + raw);
        }
    }
}
