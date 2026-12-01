package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AirQualityTest {

    @Test
    void asFaixasDaEpaComOLimiteDeBaixoDentroDeCadaUma() {
        assertThat(AirQuality.of(0)).isEqualTo(AirQuality.GOOD);
        assertThat(AirQuality.of(9.0)).isEqualTo(AirQuality.GOOD);
        assertThat(AirQuality.of(9.09)).isEqualTo(AirQuality.GOOD);
        assertThat(AirQuality.of(9.1)).isEqualTo(AirQuality.MODERATE);
        assertThat(AirQuality.of(35.4)).isEqualTo(AirQuality.MODERATE);
        assertThat(AirQuality.of(35.5)).isEqualTo(AirQuality.SENSITIVE);
        assertThat(AirQuality.of(55.4)).isEqualTo(AirQuality.SENSITIVE);
        assertThat(AirQuality.of(55.5)).isEqualTo(AirQuality.UNHEALTHY);
        assertThat(AirQuality.of(124)).isEqualTo(AirQuality.UNHEALTHY);
        assertThat(AirQuality.of(Double.NaN)).isEqualTo(AirQuality.NO_DATA);
    }

    @Test
    void oDiaDeFumacaDaFase28ComecaNaFaixaDosGruposSensiveis() {
        assertThat(AirQuality.of(SmokeSkill.SMOKY)).isEqualTo(AirQuality.SENSITIVE);
    }

    @Test
    void oPadraoBrasileiroDe24HorasEm50() {
        assertThat(AirQuality.aboveBrazilStandard(50)).isFalse();
        assertThat(AirQuality.aboveBrazilStandard(50.1)).isTrue();
        assertThat(AirQuality.aboveBrazilStandard(Double.NaN)).isFalse();
    }

    @Test
    void cadaFaixaTemNomeECor() {
        for (AirQuality q : AirQuality.values()) {
            assertThat(q.label).isNotBlank();
            assertThat(q.color).matches("#[0-9a-f]{6}");
        }
        assertThat(AirQuality.SENSITIVE.label).isEqualTo("Ruim para grupos sensíveis");
    }
}
