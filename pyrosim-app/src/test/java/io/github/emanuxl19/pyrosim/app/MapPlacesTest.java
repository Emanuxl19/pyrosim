package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import org.junit.jupiter.api.Test;

class MapPlacesTest {

    // grade de 101 x 101 células de 30 m com o centro em Manaus
    private final GeoGrid grade = new GeoGrid(-3.119, -60.022, 101, 101, 30f);

    @Test
    void cidadeVaiParaACelulaUrbanaMaisProximaDentroDoRaio() {
        byte[] classes = new byte[101 * 101];
        // área urbana só na célula (70, 50): 600 m a leste do ponto pedido (o centro, 50, 50)
        classes[50 * 101 + 70] = 50;
        var manaus = new MapPlaces.Place("Manaus", -3.119, -60.022, MapPlaces.Kind.CITY);

        MapPlaces.Placed colocado = MapPlaces.place(manaus, grade, classes);

        assertThat(colocado.cellX()).isEqualTo(70);
        assertThat(colocado.cellY()).isEqualTo(50);
    }

    @Test
    void rioVaiParaAAguaESemAlvoNoRaioFicaOndeEsta() {
        byte[] classes = new byte[101 * 101];
        classes[10 * 101 + 50] = 80;
        var rio = new MapPlaces.Place("Rio Negro", -3.119, -60.022, MapPlaces.Kind.RIVER);
        var marco = new MapPlaces.Place("Aeroporto", -3.119, -60.022, MapPlaces.Kind.LANDMARK);

        assertThat(MapPlaces.place(rio, grade, classes).cellY()).isEqualTo(10);
        // marco não procura nada; e uma cidade sem área urbana no raio fica no ponto pedido
        assertThat(MapPlaces.place(marco, grade, classes).cellY()).isEqualTo(50);
        var semCidade = new MapPlaces.Place("Vila", -3.119, -60.022, MapPlaces.Kind.CITY);
        assertThat(MapPlaces.place(semCidade, grade, classes).cellX()).isEqualTo(50);
    }

    @Test
    void lugaresForaDaGradeFicamDeFora() {
        var careiro = MapArea.CAREIRO.grid;
        var lugares = MapPlaces.inside(careiro, new byte[careiro.width() * careiro.height()]);

        // o quadro de Careiro não tem Manaus nem Iranduba
        assertThat(lugares).extracting(p -> p.place().name()).doesNotContain("Manaus", "Iranduba");
    }

    @Test
    void quadroDeManausTemACidadeEOsRios() {
        var manaus = MapArea.MANAUS.grid;
        var lugares = MapPlaces.inside(manaus, new byte[manaus.width() * manaus.height()]);

        assertThat(lugares).extracting(p -> p.place().name())
                .contains("Manaus", "Iranduba", "Careiro da Várzea", "Encontro das Águas", "Rio Negro",
                        "Rio Solimões", "Rio Amazonas");
    }

    @Test
    void zonasDeManausEPontosConhecidosFicamNoQuadroSemProcurarCelula() {
        var manaus = MapArea.MANAUS.grid;
        byte[] classes = new byte[manaus.width() * manaus.height()];
        // uma célula urbana 5 células a leste do ponto da Zona Norte: a zona não pode ir para ela
        var pontoNorte = manaus.cellOf(-3.020, -60.005).orElseThrow();
        classes[pontoNorte.y() * manaus.width() + pontoNorte.x() + 5] = 50;
        var lugares = MapPlaces.inside(manaus, classes);

        assertThat(lugares).extracting(p -> p.place().name())
                .contains("Zona Norte", "Zona Sul", "Zona Leste", "Zona Oeste", "Zona Centro-Sul", "Zona Centro-Oeste",
                        "Teatro Amazonas", "Ponte Rio Negro", "Distrito Industrial");
        // as teclas de 1 a 8 continuam nos mesmos lugares
        assertThat(lugares.subList(0, 8)).extracting(p -> p.place().name()).containsExactly("Manaus", "Iranduba",
                "Careiro da Várzea", "Encontro das Águas", "Aeroporto Eduardo Gomes", "Rio Negro", "Rio Solimões",
                "Rio Amazonas");
        // zona não procura célula de cidade: fica no ponto dado
        var norte = lugares.stream().filter(p -> p.place().name().equals("Zona Norte")).findFirst().orElseThrow();
        assertThat(norte.place().kind()).isEqualTo(MapPlaces.Kind.ZONE);
        assertThat(manaus.cellOf(norte.place().latitude(), norte.place().longitude()).orElseThrow().x())
                .isEqualTo(norte.cellX());
    }

    @Test
    void distanciaEmQuilometrosPeloWgs84() {
        // um grau de latitude no equador tem ~110,6 km
        assertThat(MapPlaces.distanceKm(0, -60, 1, -60)).isCloseTo(110.6, within(0.3));
        assertThat(MapPlaces.distanceKm(-3.119, -60.022, -3.119, -60.022)).isZero();
    }
}
