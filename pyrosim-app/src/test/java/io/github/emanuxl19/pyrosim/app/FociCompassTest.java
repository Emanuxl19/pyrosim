package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FociCompassTest {

    private static final double LAT = MapPlaces.MANAUS.latitude();
    private static final double LON = MapPlaces.MANAUS.longitude();
    /** Um grau de latitude em km, perto do equador. */
    private static final double KM = 110.6;

    private static FireDetection foco(int dia, double kmLeste, double kmNorte, String pais) {
        double lon = LON + kmLeste / (KM * Math.cos(Math.toRadians(LAT)));
        return new FireDetection(LAT + kmNorte / KM, lon, LocalDateTime.of(2026, 11, dia, 17, 0), "NOAA-20", "",
                null, null, null, pais);
    }

    private static boolean[] dias(int... ligados) {
        boolean[] d = new boolean[30];
        for (int i : ligados) {
            d[i] = true;
        }
        return d;
    }

    @Test
    void setorEOParaOndeOFocoFicaVistoDeManaus() {
        assertThat(FociCompass.sector(LAT + 1, LON)).isEqualTo("N");
        assertThat(FociCompass.sector(LAT, LON + 1)).isEqualTo("L");
        assertThat(FociCompass.sector(LAT - 1, LON)).isEqualTo("S");
        assertThat(FociCompass.sector(LAT, LON - 1)).isEqualTo("O");
        assertThat(FociCompass.sector(LAT + 1, LON + 1)).isEqualTo("NE");
        assertThat(FociCompass.sector(LAT - 1, LON + 1)).isEqualTo("SE");
        assertThat(FociCompass.sector(LAT - 1, LON - 1)).isEqualTo("SO");
        assertThat(FociCompass.sector(LAT + 1, LON - 1)).isEqualTo("NO");
        // a 20° do norte para o leste ainda é norte; a 25°, nordeste
        assertThat(FociCompass.sector(foco(1, Math.sin(Math.toRadians(20)) * 500, Math.cos(Math.toRadians(20)) * 500,
                "Brasil"))).isEqualTo("N");
        assertThat(FociCompass.sector(foco(1, Math.sin(Math.toRadians(25)) * 500, Math.cos(Math.toRadians(25)) * 500,
                "Brasil"))).isEqualTo("NE");
    }

    @Test
    void resumoContaSetoresPaisesEDistanciaSoNosDiasDoFiltro() {
        List<FireDetection> focos = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            focos.add(foco(2, 600 + i, 10, "Brasil"));           // leste, a ~600 km
        }
        for (int i = 0; i < 3; i++) {
            focos.add(foco(2, 300, 300 + i, "Brasil"));          // nordeste, a ~425 km
        }
        focos.add(foco(2, -10, 900, "Guyana"));                  // norte, a ~900 km
        focos.add(foco(5, 0, -100, "Brasil"));                   // sul, noutro dia
        var compass = new FociCompass(focos, 30);

        FociCompass.Summary dia2 = compass.summary(dias(1));

        assertThat(dia2.total()).isEqualTo(10);
        assertThat(dia2.outsideBrazil()).isEqualTo(1);
        assertThat(dia2.sectors()).extracting(FociCompass.Share::sector).startsWith("L", "NE", "N");
        assertThat(dia2.sectors().get(0).count()).isEqualTo(6);
        assertThat(dia2.medianKm()).as("metade dos 10 a menos de ~600 km").isBetween(575.0, 625.0);
        assertThat(dia2.describe()).isEqualTo("L 60% · NE 30% · N 10%");
        assertThat(compass.summary(dias(4)).sectors()).extracting(FociCompass.Share::sector).containsExactly("S");
        assertThat(compass.summary(dias()).total()).isZero();
        assertThat(compass.summary(dias()).describe()).isEqualTo("sem focos");
    }

    @Test
    void comOsFocosEmColunasOResumoSaiIgual() {
        List<FireDetection> focos = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            focos.add(foco(2, 600 + i, 10, "Brasil"));
        }
        focos.add(foco(2, -10, 900, "Guyana"));
        focos.add(foco(5, 0, -100, "Brasil"));
        var daLista = new FociCompass(focos, 30);
        var dasColunas = new FociCompass(io.github.emanuxl19.pyrosim.geo.DetectionColumns.of(focos), 30);
        // em duas partes, sem juntar (o quadro e o anel de longe, no painel)
        var emPartes = new FociCompass(30, io.github.emanuxl19.pyrosim.geo.DetectionColumns.of(focos.subList(0, 3)),
                io.github.emanuxl19.pyrosim.geo.DetectionColumns.of(focos.subList(3, focos.size())));

        for (boolean[] filtro : List.of(dias(1), dias(4), dias(1, 4), dias())) {
            assertThat(dasColunas.summary(filtro)).isEqualTo(daLista.summary(filtro));
            assertThat(emPartes.summary(filtro)).isEqualTo(daLista.summary(filtro));
        }
    }
}
