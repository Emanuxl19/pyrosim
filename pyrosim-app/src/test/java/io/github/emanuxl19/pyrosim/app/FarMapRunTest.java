package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.OpenMeteoWind;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class FarMapRunTest {

    private static final double LAT = MapPlaces.MANAUS.latitude();
    private static final double LON = MapPlaces.MANAUS.longitude();

    private static FireDetection foco(double dLat, double dLon) {
        return new FireDetection(LAT + dLat, LON + dLon, LocalDateTime.of(2026, 11, 24, 17, 0), "NOAA-21", "", null);
    }

    @Test
    void faixaDeDistanciaVaiDeZeroAoCantoDoMapa() {
        assertThat(FarMapRun.band(10)).isZero();
        assertThat(FarMapRun.band(149.9)).isZero();
        assertThat(FarMapRun.band(150)).isEqualTo(1);
        assertThat(FarMapRun.band(499)).isEqualTo(2);
        assertThat(FarMapRun.band(500)).isEqualTo(3);
        assertThat(FarMapRun.band(999)).isEqualTo(4);
        assertThat(FarMapRun.band(1200)).as("os cantos do quadrado passam de 1.000 km").isEqualTo(5);
        assertThat(FarMapRun.BANDS).hasSize(6);
    }

    @Test
    void fracaoDoLadoDeOndeVemOVentoContaUmaCunhaDeNoventaGraus() {
        // vento de leste (90°): os focos a leste e a 40° do leste contam; o do norte e o do oeste, não
        List<FireDetection> dia = List.of(foco(0, 3), foco(0, 5), foco(-1.6, 2), foco(3, 0), foco(0, -3));

        assertThat(FarMapRun.upwindShare(dia, 90)).isCloseTo(3 / 5.0, within(1e-9));
        assertThat(FarMapRun.upwindShare(dia, 270)).isCloseTo(1 / 5.0, within(1e-9));
        assertThat(FarMapRun.upwindShare(List.of(), 90)).isNaN();
        assertThat(FarMapRun.upwindShare(dia, Double.NaN)).isNaN();
    }

    @Test
    void ventoDoDiaEAMediaVetorialDeOndeEleVem() {
        LocalDate dia = LocalDate.of(2026, 11, 24);
        var horas = List.of(new OpenMeteoWind.Hour(dia.atTime(1, 0), 2, 80),
                new OpenMeteoWind.Hour(dia.atTime(2, 0), 2, 100),
                new OpenMeteoWind.Hour(dia.atTime(3, 0), 4, 90),
                new OpenMeteoWind.Hour(dia.plusDays(1).atTime(1, 0), 5, 270),
                new OpenMeteoWind.Hour(dia.plusDays(2).atTime(1, 0), 3, 350),
                new OpenMeteoWind.Hour(dia.plusDays(2).atTime(2, 0), 3, 10));

        assertThat(FarMapRun.dailyFrom(horas, dia)).isCloseTo(90, within(1e-6));
        assertThat(FarMapRun.dailyFrom(horas, dia.plusDays(1))).isCloseTo(270, within(1e-6));
        double norte = FarMapRun.dailyFrom(horas, dia.plusDays(2));
        assertThat(Math.min(norte, 360 - norte)).as("de 350° e 10°: do norte, não do sul").isCloseTo(0, within(1e-6));
        assertThat(FarMapRun.dailyFrom(horas, dia.plusDays(3))).as("sem horas").isNaN();
    }
}
