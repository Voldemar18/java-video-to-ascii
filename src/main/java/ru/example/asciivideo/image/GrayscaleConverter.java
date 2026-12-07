package ru.example.asciivideo.image;

/** Converts a packed RGB pixel into an 8-bit luminance value (ITU-R BT.601). */
public final class GrayscaleConverter {

    private GrayscaleConverter() {
    }

    /**
     * @param rgb packed 0xRRGGBB pixel
     * @return luminance in the range 0 (black) .. 255 (white)
     */
    public static int luminance(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return (int) Math.round(0.299 * red + 0.587 * green + 0.114 * blue);
    }
}
