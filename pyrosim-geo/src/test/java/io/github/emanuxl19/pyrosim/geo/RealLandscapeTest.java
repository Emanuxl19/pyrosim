package io.github.emanuxl19.pyrosim.geo;

import static io.github.emanuxl19.pyrosim.core.CellState.NON_BURNABLE;
import static io.github.emanuxl19.pyrosim.core.CellState.UNBURNED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.Landscape;
import org.junit.jupiter.api.Test;

class RealLandscapeTest {

    private final GeoGrid grade = new GeoGrid(-3.387, -59.848, 4, 3, 30f);

    @Test
    void nomeDoBlocoDoWorldCoverPeloCantoSudoeste() {
        assertThat(WorldCover.tileName(-3.387, -59.848)).isEqualTo("S06W060");
        assertThat(WorldCover.tileName(-3.119, -60.022)).isEqualTo("S06W063");
        assertThat(WorldCover.tileName(0.5, -50.2)).isEqualTo("N00W051");
        assertThat(WorldCover.url("S06W060")).isEqualTo(
                "https://esa-worldcover.s3.eu-central-1.amazonaws.com/v200/2021/map/ESA_WorldCover_10m_2021_v200_S06W060_Map.tif");
    }

    @Test
    void tabelaPadraoDoWorldCover() {
        var tabela = FuelTable.worldCover();

        assertThat(tabela.of(80).barrier()).as("água").isTrue();
        assertThat(tabela.of(50).barrier()).as("urbano").isTrue();
        assertThat(tabela.of(30).fuel()).as("pasto queima mais fácil que a floresta")
                .isGreaterThan(0f);
        float pasto = tabela.of(30).fuel() * (1 - tabela.of(30).moisture());
        float floresta = tabela.of(10).fuel() * (1 - tabela.of(10).moisture());
        assertThat(pasto).isGreaterThan(floresta);
        assertThat(tabela.of(0).fuel()).as("sem dado").isZero();
    }

    @Test
    void secaReduzAUmidadeDeTodasAsClasses() {
        var normal = FuelTable.worldCover();
        var seca = normal.withMoistureFactor(0.6f);

        assertThat(seca.of(10).moisture()).isCloseTo(normal.of(10).moisture() * 0.6f, within(1e-6f));
        assertThat(seca.of(30).moisture()).isCloseTo(normal.of(30).moisture() * 0.6f, within(1e-6f));
        assertThatThrownBy(() -> normal.withMoistureFactor(1.5f)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void montaOTerrenoComRelevoECoberturaDeCadaCelula() {
        // relevo: sobe 1 m a cada 0,001° para o norte; cobertura: oeste floresta, leste pasto, célula (3, 2) água
        ElevationSource relevo = (lat, lon) -> (lat - grade.south()) * 1000;
        LandCoverSource cobertura = (sul, norte, oeste, leste) -> {
            if ((oeste + leste) / 2 > grade.longitudeOf(2.5) && (sul + norte) / 2 > grade.latitudeOf(1.5)) {
                return 80;
            }
            return (oeste + leste) / 2 < grade.centerLongitude() ? 10 : 30;
        };
        var tabela = FuelTable.worldCover();

        Landscape terreno = RealLandscape.build(grade, relevo, cobertura, tabela);

        assertThat(terreno.width()).isEqualTo(4);
        assertThat(terreno.height()).isEqualTo(3);
        assertThat(terreno.cellSizeMeters()).isEqualTo(30f);
        float esperada = (float) ((grade.latitudeOf(2) - grade.south()) * 1000);
        assertThat(terreno.elevation()[terreno.index(1, 2)]).isCloseTo(esperada, within(1e-4f));
        assertThat(terreno.fuel()[terreno.index(0, 0)]).isEqualTo(tabela.of(10).fuel());
        assertThat(terreno.moisture()[terreno.index(3, 0)]).isEqualTo(tabela.of(30).moisture());
        assertThat(terreno.initialState()[terreno.index(3, 2)]).isEqualTo(NON_BURNABLE);
        assertThat(terreno.initialState()[terreno.index(0, 2)]).isEqualTo(UNBURNED);
    }
}
