package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class MapBiomasFireTest {

    @Test
    void noMonitorQueimouOndeVale1() {
        byte[] valores = {1, (byte) -128, 0, 1, 2};

        assertThat(MapBiomasFire.mask(MapBiomasFire.Source.MONITOR, YearMonth.of(2026, 9), valores))
                .containsExactly(1, 0, 0, 1, 0);
    }

    @Test
    void naColecaoQueimouOndeVaiONumeroDoMes() {
        byte[] valores = {9, 10, 0, 9, 8};

        assertThat(MapBiomasFire.mask(MapBiomasFire.Source.COLLECTION, YearMonth.of(2023, 9), valores))
                .containsExactly(1, 0, 0, 1, 0);
    }

    @Test
    void oAcervoEABandaDeCadaFonte() {
        assertThat(MapBiomasFire.asset(MapBiomasFire.Source.COLLECTION, YearMonth.of(2023, 9)))
                .isEqualTo(MapBiomasFire.COLLECTION_ASSET);
        assertThat(MapBiomasFire.band(MapBiomasFire.Source.COLLECTION, YearMonth.of(2023, 9)))
                .isEqualTo("burned_monthly_2023");
        assertThat(MapBiomasFire.asset(MapBiomasFire.Source.MONITOR, YearMonth.of(2026, 9)))
                .isEqualTo(MapBiomasFire.MONITOR_COLLECTION + "/brazil-2026-9");
        assertThat(MapBiomasFire.band(MapBiomasFire.Source.MONITOR, YearMonth.of(2026, 9))).isEqualTo("FireMonth");
    }

    @Test
    void aColecaoSoVaiAte2025() {
        assertThatThrownBy(() -> MapBiomasFire.asset(MapBiomasFire.Source.COLLECTION, YearMonth.of(2026, 9)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2025");
    }

    @Test
    void cadaCelulaCaiNoSeuPixelComONorteNaPrimeiraLinha() {
        GeoGrid grade = new GeoGrid(-3.387f, -59.848f, 4, 3, 30f);
        // a primeira linha do raster é a do norte (y = 2 na grade)
        byte[] classes = {
            1, 0, 0, 0,
            0, 1, 0, 0,
            0, 0, 1, 1};

        LandCoverRaster r = MapBiomasFire.raster(grade, classes);

        for (int y = 0; y < grade.height(); y++) {
            for (int x = 0; x < grade.width(); x++) {
                assertThat(r.classAt(grade.latitudeOf(y), grade.longitudeOf(x))).as("x %d, y %d", x, y)
                        .isEqualTo(classes[(grade.height() - 1 - y) * grade.width() + x]);
                assertThat(r.pixelAt(grade.latitudeOf(y), grade.longitudeOf(x)))
                        .isEqualTo((grade.height() - 1 - y) * grade.width() + x);
            }
        }
    }

    @Test
    void oCacheSeparaFonteMesEGrade() {
        GeoGrid grade = new GeoGrid(-3.387f, -59.848f, 512, 512, 30f);

        String a = MapBiomasFire.cacheFile(grade, MapBiomasFire.Source.MONITOR, YearMonth.of(2026, 9))
                .getFileName().toString();
        String b = MapBiomasFire.cacheFile(grade, MapBiomasFire.Source.COLLECTION, YearMonth.of(2023, 9))
                .getFileName().toString();

        assertThat(a).contains("monitor", "2026-09", "512x512").endsWith(".npy");
        assertThat(b).contains("colecao", "2023-09");
        assertThat(MapBiomasFire.cacheFile(new GeoGrid(-3.0f, -60f, 512, 512, 30f), MapBiomasFire.Source.MONITOR,
                YearMonth.of(2026, 9)).getFileName().toString()).isNotEqualTo(a);
    }
}
