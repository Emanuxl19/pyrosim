package io.github.emanuxl19.pyrosim.vulkan;

/** Tamanhos de texto do atlas, em pixels de altura da fonte. */
public enum TextSize {
    SMALL(14f),
    BODY(17f),
    LABEL(19f),
    TITLE(23f);

    final float pixels;

    TextSize(float pixels) {
        this.pixels = pixels;
    }
}
