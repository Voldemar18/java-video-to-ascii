package ru.example.asciivideo.image;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * Scales a video frame down to the ASCII grid size.
 * One instance owns one target image and one Graphics2D context, so the pipeline
 * does not allocate anything per frame.
 */
public final class ImageResizer implements AutoCloseable {

    private final BufferedImage target;
    private final Graphics2D graphics;

    public ImageResizer(BufferedImage target) {
        this.target = target;
        this.graphics = target.createGraphics();
        this.graphics.setComposite(AlphaComposite.Src);
        this.graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        this.graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
    }

    /** Draws {@code source} scaled into the reusable target image and returns that target. */
    public BufferedImage resize(BufferedImage source) {
        graphics.drawImage(source, 0, 0, target.getWidth(), target.getHeight(), null);
        return target;
    }

    @Override
    public void close() {
        graphics.dispose();
    }
}
