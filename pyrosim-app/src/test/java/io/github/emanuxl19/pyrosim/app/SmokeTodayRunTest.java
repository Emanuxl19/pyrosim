package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.smoke.WindField;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class SmokeTodayRunTest {

    @Test
    void oVentoPrevistoPassaParaORelogioDoModelo() {
        // o vento vale t (em segundos) no relógio dele; o modelo começa 10 dias antes do vento
        WindField relogio = (lat, lon, t, out) -> {
            out[0] = t;
            out[1] = 0;
        };
        WindField noModelo = SmokeTodayRun.shifted(relogio, LocalDate.of(2026, 10, 22), LocalDate.of(2026, 11, 1));
        double[] out = new double[2];

        noModelo.at(0, 0, 10 * 86_400.0 + 3600, out);

        assertThat(out[0]).isCloseTo(3600, within(1e-9));
    }

    @Test
    void aParteDeCadaSetorEDeCadaFaixaSomaOsDias() {
        int bandas = FarMapRun.BANDS.length;
        double[][] porEtiqueta = new double[2][SmokeSources.TAGS];
        // leste (setor 2), faixa de 500 a 750 km (3): 3 no 1º dia e 3 no 2º; nordeste (1), faixa 0: 2 no 2º dia
        porEtiqueta[0][2 * bandas + 3] = 3;
        porEtiqueta[1][2 * bandas + 3] = 3;
        porEtiqueta[1][bandas] = 2;

        double[] setores = SmokeTodayRun.sectorShares(porEtiqueta);
        double[] faixas = SmokeTodayRun.bandShares(porEtiqueta);

        assertThat(setores).hasSize(FociCompass.SECTORS.length);
        assertThat(setores[2]).isCloseTo(0.75, within(1e-12));
        assertThat(setores[1]).isCloseTo(0.25, within(1e-12));
        assertThat(faixas[3]).isCloseTo(0.75, within(1e-12));
        assertThat(faixas[0]).isCloseTo(0.25, within(1e-12));
    }

    @Test
    void oVentoAoVivoPrecisaCobrirOComecoDoGalho() {
        LocalDate hoje = LocalDate.of(2026, 11, 28);

        // o vento ao vivo começa em 26/11: o galho de quem tem focos até 25/11 começa em 26/11 e ainda cabe
        assertThat(SmokeTodayRun.windCovers(LocalDate.of(2026, 11, 26), hoje)).isTrue();
        assertThat(SmokeTodayRun.windCovers(LocalDate.of(2026, 11, 25), hoje)).isTrue();
        assertThat(SmokeTodayRun.windCovers(LocalDate.of(2026, 11, 24), hoje)).isFalse();
    }

    @Test
    void semFumacaNenhumaAsPartesFicamZeradas() {
        assertThat(SmokeTodayRun.sectorShares(new double[1][SmokeSources.TAGS])).containsOnly(0);
    }
}
