package io.github.emanuxl19.pyrosim.vulkan;

import static org.lwjgl.stb.STBTruetype.stbtt_BakeFontBitmap;
import static org.lwjgl.stb.STBTruetype.stbtt_GetFontVMetrics;
import static org.lwjgl.stb.STBTruetype.stbtt_InitFont;
import static org.lwjgl.stb.STBTruetype.stbtt_ScaleForPixelHeight;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.lwjgl.stb.STBTTBakedChar;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Atlas de fonte para o texto por cima do 3D: os caracteres de 32 a 255 (Latin-1, com os acentos do português) de uma
 * fonte TrueType, rasterizados pelo stb_truetype em cada {@link TextSize}, numa imagem de um canal de
 * {@value #WIDTH} × {@value #HEIGHT}. No pé da imagem ficam um quadrado branco (retângulos e linhas) e um disco de
 * borda suave (marcadores).
 */
public final class FontAtlas {

    public static final int WIDTH = 1024;
    public static final int HEIGHT = 1024;
    static final int FIRST_CHAR = 32;
    static final int CHAR_COUNT = 224;
    /** Faixa do pé da imagem reservada ao quadrado branco e ao disco. */
    private static final int RESERVED_ROWS = 80;
    private static final int CIRCLE = 64;
    private static final List<Path> SYSTEM_FONTS = List.of(
            Path.of("C:/Windows/Fonts/segoeui.ttf"),
            Path.of("C:/Windows/Fonts/arial.ttf"),
            Path.of("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"),
            Path.of("/System/Library/Fonts/Supplemental/Arial.ttf"));

    /** Um caractere: posição no atlas (0 a 1) e desenho em pixels a partir da linha de base. */
    public record Glyph(float u0, float v0, float u1, float v1, float xOffset, float yOffset, float width,
                        float height, float advance) {
    }

    private final byte[] pixels;
    private final Glyph[][] glyphs;
    private final float[] ascent;
    private final float[] lineHeight;

    private FontAtlas(byte[] pixels, Glyph[][] glyphs, float[] ascent, float[] lineHeight) {
        this.pixels = pixels;
        this.glyphs = glyphs;
        this.ascent = ascent;
        this.lineHeight = lineHeight;
    }

    /** A primeira fonte do sistema que existir (Segoe UI ou Arial no Windows, DejaVu Sans no Linux). */
    public static Optional<FontAtlas> system() {
        for (Path font : SYSTEM_FONTS) {
            if (Files.isRegularFile(font)) {
                return Optional.of(load(font));
            }
        }
        return Optional.empty();
    }

    public static FontAtlas load(Path ttf) {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(ttf);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ByteBuffer data = MemoryUtil.memAlloc(bytes.length).put(bytes).flip();
        ByteBuffer bitmap = MemoryUtil.memCalloc(WIDTH * HEIGHT);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            STBTTFontinfo info = STBTTFontinfo.malloc(stack);
            if (!stbtt_InitFont(info, data)) {
                throw new IllegalArgumentException("fonte TrueType inválida: " + ttf);
            }
            IntBuffer fontAscent = stack.mallocInt(1);
            IntBuffer fontDescent = stack.mallocInt(1);
            IntBuffer fontGap = stack.mallocInt(1);
            stbtt_GetFontVMetrics(info, fontAscent, fontDescent, fontGap);

            TextSize[] sizes = TextSize.values();
            Glyph[][] glyphs = new Glyph[sizes.length][];
            float[] ascent = new float[sizes.length];
            float[] lineHeight = new float[sizes.length];
            int row = 0;
            for (TextSize size : sizes) {
                float scale = stbtt_ScaleForPixelHeight(info, size.pixels);
                ascent[size.ordinal()] = fontAscent.get(0) * scale;
                lineHeight[size.ordinal()] = (fontAscent.get(0) - fontDescent.get(0) + fontGap.get(0)) * scale;
                int available = HEIGHT - RESERVED_ROWS - row;
                ByteBuffer band = MemoryUtil.memSlice(bitmap, row * WIDTH, available * WIDTH);
                try (STBTTBakedChar.Buffer baked = STBTTBakedChar.malloc(CHAR_COUNT)) {
                    int used = stbtt_BakeFontBitmap(data, size.pixels, band, WIDTH, available, FIRST_CHAR, baked);
                    if (used <= 0) {
                        throw new IllegalStateException("a fonte não coube no atlas de " + WIDTH + " x " + HEIGHT);
                    }
                    Glyph[] faceGlyphs = new Glyph[CHAR_COUNT];
                    for (int c = 0; c < CHAR_COUNT; c++) {
                        STBTTBakedChar g = baked.get(c);
                        faceGlyphs[c] = new Glyph(g.x0() / (float) WIDTH, (g.y0() + row) / (float) HEIGHT,
                                g.x1() / (float) WIDTH, (g.y1() + row) / (float) HEIGHT, g.xoff(), g.yoff(),
                                g.x1() - g.x0(), g.y1() - g.y0(), g.xadvance());
                    }
                    glyphs[size.ordinal()] = faceGlyphs;
                    row += used + 1;
                }
            }
            byte[] pixels = new byte[WIDTH * HEIGHT];
            bitmap.get(0, pixels);
            paintReserved(pixels);
            return new FontAtlas(pixels, glyphs, ascent, lineHeight);
        } finally {
            MemoryUtil.memFree(bitmap);
            MemoryUtil.memFree(data);
        }
    }

    /** Quadrado branco de 8 × 8 e disco de 64 × 64 com borda suave de 1,5 pixel, no pé da imagem. */
    private static void paintReserved(byte[] pixels) {
        int top = HEIGHT - RESERVED_ROWS + 4;
        for (int y = top; y < top + 8; y++) {
            for (int x = 0; x < 8; x++) {
                pixels[y * WIDTH + x] = (byte) 255;
            }
        }
        float radius = CIRCLE / 2f - 1;
        for (int y = 0; y < CIRCLE; y++) {
            for (int x = 0; x < CIRCLE; x++) {
                double d = Math.hypot(x + 0.5 - CIRCLE / 2.0, y + 0.5 - CIRCLE / 2.0);
                double alpha = Math.max(0, Math.min(1, (radius - d) / 1.5));
                pixels[(top + y) * WIDTH + 16 + x] = (byte) Math.round(alpha * 255);
            }
        }
    }

    public Glyph glyph(char c, TextSize size) {
        int index = c - FIRST_CHAR;
        if (index < 0 || index >= CHAR_COUNT) {
            index = '?' - FIRST_CHAR;
        }
        return glyphs[size.ordinal()][index];
    }

    /** Largura do texto em pixels: a soma dos avanços (sem kerning). */
    public float width(String text, TextSize size) {
        float width = 0;
        for (int i = 0; i < text.length(); i++) {
            width += glyph(text.charAt(i), size).advance();
        }
        return width;
    }

    /** Distância do topo da linha à linha de base. */
    public float ascent(TextSize size) {
        return ascent[size.ordinal()];
    }

    public float lineHeight(TextSize size) {
        return lineHeight[size.ordinal()];
    }

    /** Centro do quadrado branco, em coordenadas do atlas (u, v). */
    public float[] whiteUv() {
        float top = HEIGHT - RESERVED_ROWS + 4;
        return new float[] {4f / WIDTH, (top + 4) / HEIGHT};
    }

    /** Cantos do disco no atlas: u0, v0, u1, v1. */
    public float[] circleUv() {
        float top = HEIGHT - RESERVED_ROWS + 4;
        return new float[] {16f / WIDTH, top / HEIGHT, (16f + CIRCLE) / WIDTH, (top + CIRCLE) / HEIGHT};
    }

    /** A imagem do atlas, um byte por pixel, linha a linha. */
    public byte[] pixels() {
        return pixels.clone();
    }
}
