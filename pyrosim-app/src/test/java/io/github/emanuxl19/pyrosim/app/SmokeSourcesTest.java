package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class SmokeSourcesTest {

    private static final double LAT = MapPlaces.MANAUS.latitude();
    private static final double LON = MapPlaces.MANAUS.longitude();

    private static FireDetection foco(int dia, int hora, double dLat, double dLon, Float frp) {
        return new FireDetection(LAT + dLat, LON + dLon, LocalDateTime.of(2026, 11, dia, hora, 0), "NOAA-21", "", frp);
    }

    @Test
    void cadaFocoViraUmPuffComAMassaDeUmaHoraNoFrp() {
        LocalDateTime inicio = LocalDateTime.of(2026, 11, 20, 0, 0);

        var puffs = SmokeSources.of(List.of(foco(24, 17, 0, 6, 10f), foco(21, 5, 0, -2, 2f)), inicio);

        // em ordem de hora; 0,368 kg/MJ × 9,1 g/kg × 10 MW × 3.600 s
        assertThat(puffs).hasSize(2);
        assertThat(puffs.get(0).seconds()).isEqualTo((24 + 5) * 3600.0);
        assertThat(puffs.get(1).seconds()).isEqualTo((4 * 24 + 17) * 3600.0);
        assertThat(puffs.get(1).grams()).isCloseTo(0.368 * 9.1 * 10 * 3600, within(1e-6));
        assertThat(puffs.get(1).longitude()).isEqualTo(LON + 6);
        assertThat(SmokeSources.GRAMS_PER_MJ).isCloseTo(3.3488, within(1e-9));
    }

    @Test
    void focoSemFrpUsaAMedianaDoPeriodo() {
        LocalDateTime inicio = LocalDateTime.of(2026, 11, 1, 0, 0);
        var focos = List.of(foco(2, 0, 0, 1, 1f), foco(2, 1, 0, 1, 3f), foco(2, 2, 0, 1, 100f), foco(2, 3, 0, 1, null));

        var puffs = SmokeSources.of(focos, inicio);

        assertThat(puffs.get(3).grams()).isCloseTo(SmokeSources.GRAMS_PER_MJ * 3 * 3600, within(1e-6));
    }

    @Test
    void focoAntesDoInicioFicaDeFora() {
        var puffs = SmokeSources.of(List.of(foco(19, 23, 0, 1, 5f), foco(20, 0, 0, 1, 5f)),
                LocalDateTime.of(2026, 11, 20, 0, 0));

        assertThat(puffs).hasSize(1);
        assertThat(puffs.get(0).seconds()).isZero();
    }

    @Test
    void etiquetaJuntaOSetorEAFaixaDeDistancia() {
        // a leste (L = 2) e a uns 660 km (faixa 3, de 500 a 750 km)
        int etiqueta = SmokeSources.tag(LAT, LON + 6);

        assertThat(SmokeSources.sector(etiqueta)).isEqualTo("L");
        assertThat(SmokeSources.band(etiqueta)).isEqualTo(3);
        assertThat(SmokeSources.TAGS).isEqualTo(8 * FarMapRun.BANDS.length);
        assertThat(SmokeSources.sector(SmokeSources.tag(LAT + 2, LON))).isEqualTo("N");
        assertThat(SmokeSources.band(SmokeSources.tag(LAT + 0.5, LON))).isZero();
    }

    @Test
    void oPesoDoCicloDoDiaTemPicoAs15HLocais() {
        assertThat(SmokeSources.diurnalWeight(15)).isCloseTo(1.1, within(1e-12));
        assertThat(SmokeSources.diurnalWeight(18)).isCloseTo(0.1 + Math.exp(-0.5), within(1e-12));
        assertThat(SmokeSources.diurnalWeight(3)).isCloseTo(0.1 + Math.exp(-144 / 18.0), within(1e-12));
    }

    @Test
    void naQueimaPeloCicloDoDiaCadaFocoSoltaQuatroPuffsDeSeisHoras() {
        // 17:30 UTC no dia 2 desde o início (meia-noite UTC) = 13:30 em Manaus
        double t = (24 + 17.5) * 3600;
        SmokeSources.Release foco = new SmokeSources.Release(t, -3, -58, 100, 7);

        List<SmokeSources.Release> puffs = SmokeSources.diurnal(List.of(foco));

        assertThat(puffs).hasSize(4);
        double[] horasLocais = {13.5, 19.5, 1.5, 7.5};
        for (int k = 0; k < 4; k++) {
            SmokeSources.Release p = puffs.get(k);
            assertThat(p.seconds()).isEqualTo(t + k * 6 * 3600.0);
            assertThat(p.grams()).as("puff %d", k).isCloseTo(100 * 6 * SmokeSources.diurnalWeight(horasLocais[k])
                    / SmokeSources.diurnalWeight(13.5), within(1e-9));
            assertThat(p.latitude()).isEqualTo(-3);
            assertThat(p.longitude()).isEqualTo(-58);
            assertThat(p.tag()).isEqualTo(7);
        }
    }

    @Test
    void osPuffsDoCicloDoDiaSaemEmOrdemDeHora() {
        SmokeSources.Release cedo = new SmokeSources.Release(3600, 0, 0, 1, 0);
        SmokeSources.Release depois = new SmokeSources.Release(4 * 3600, 0, 0, 1, 1);

        List<SmokeSources.Release> puffs = SmokeSources.diurnal(List.of(cedo, depois));

        // 1, 4, 7, 10, 13, 16, 19 e 22 h: os dos dois focos intercalados
        assertThat(puffs).extracting(SmokeSources.Release::seconds).containsExactly(3600.0, 4 * 3600.0, 7 * 3600.0,
                10 * 3600.0, 13 * 3600.0, 16 * 3600.0, 19 * 3600.0, 22 * 3600.0);
        assertThat(puffs).extracting(SmokeSources.Release::tag).containsExactly(0, 1, 0, 1, 0, 1, 0, 1);
    }
}
