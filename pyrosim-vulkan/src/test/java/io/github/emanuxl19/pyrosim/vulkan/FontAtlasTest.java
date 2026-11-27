package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class FontAtlasTest {

    private static FontAtlas fonte;

    @BeforeAll
    static void carregar() {
        fonte = FontAtlas.system().orElseThrow(() -> new AssertionError("nenhuma fonte do sistema encontrada"));
    }

    @Test
    void temAsLetrasDoPortugues() {
        for (char c : "ãõçáéíóúâêôàÃÇÉ".toCharArray()) {
            assertThat(fonte.glyph(c, TextSize.BODY).advance()).as(String.valueOf(c)).isPositive();
            assertThat(fonte.glyph(c, TextSize.BODY).width()).as(String.valueOf(c)).isPositive();
        }
    }

    @Test
    void larguraEhASomaDosAvancosSemKerning() {
        float manaus = fonte.width("Manaus", TextSize.BODY);

        assertThat(manaus).isPositive();
        assertThat(fonte.width("Manaus ", TextSize.BODY)).isGreaterThan(manaus);
        assertThat(fonte.width("Ma", TextSize.BODY))
                .isCloseTo(fonte.width("M", TextSize.BODY) + fonte.width("a", TextSize.BODY), within(1e-4f));
    }

    @Test
    void tamanhoMaiorDaTextoMaisLargoEMaisAlto() {
        assertThat(fonte.width("Manaus", TextSize.TITLE)).isGreaterThan(fonte.width("Manaus", TextSize.BODY));
        assertThat(fonte.width("Manaus", TextSize.BODY)).isGreaterThan(fonte.width("Manaus", TextSize.SMALL));
        assertThat(fonte.lineHeight(TextSize.TITLE)).isGreaterThan(fonte.lineHeight(TextSize.SMALL));
        assertThat(fonte.ascent(TextSize.BODY)).isPositive().isLessThan(fonte.lineHeight(TextSize.BODY));
    }

    @Test
    void caractereForaDoLatin1ViraInterrogacao() {
        assertThat(fonte.width("→", TextSize.BODY)).isEqualTo(fonte.width("?", TextSize.BODY));
    }

    @Test
    void regiaoBrancaECirculoReservadosNoAtlas() {
        byte[] pixels = fonte.pixels();
        float[] branco = fonte.whiteUv();
        int bx = (int) (branco[0] * FontAtlas.WIDTH);
        int by = (int) (branco[1] * FontAtlas.HEIGHT);
        assertThat(pixels[by * FontAtlas.WIDTH + bx] & 0xFF).isEqualTo(255);

        float[] circulo = fonte.circleUv();
        int cx = (int) ((circulo[0] + circulo[2]) / 2 * FontAtlas.WIDTH);
        int cy = (int) ((circulo[1] + circulo[3]) / 2 * FontAtlas.HEIGHT);
        int canto = (int) (circulo[1] * FontAtlas.HEIGHT) * FontAtlas.WIDTH + (int) (circulo[0] * FontAtlas.WIDTH);
        assertThat(pixels[cy * FontAtlas.WIDTH + cx] & 0xFF).isEqualTo(255);
        assertThat(pixels[canto] & 0xFF).isZero();
    }
}
