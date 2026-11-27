package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.emanuxl19.pyrosim.core.Landscape;
import java.util.ArrayDeque;
import org.junit.jupiter.api.Test;

class FirebreaksTest {

    // grade de 10 x 10 células de 30 m
    private final GeoGrid grade = new GeoGrid(-3.3, -59.9, 10, 10, 30f);

    private Landscape terreno() {
        return Landscape.flat(10, 10, 30f, 0.8f, 0.2f);
    }

    private static byte[] mapa() {
        return new byte[100];
    }

    private static void marca(byte[] mapa, int x, int y, byte codigo) {
        mapa[y * 10 + x] = codigo;
    }

    @Test
    void soAsViasPrincipaisOuTodasAsRuasViramAceiro() {
        byte[] osm = mapa();
        marca(osm, 1, 1, OsmMap.ZONE);
        marca(osm, 2, 2, OsmMap.AIRPORT);
        marca(osm, 5, 5, OsmMap.ROAD);
        marca(osm, 7, 7, OsmMap.MAJOR_ROAD);

        Firebreaks nenhum = Firebreaks.of(grade, terreno(), osm, Firebreaks.Roads.NONE);
        Firebreaks principais = Firebreaks.of(grade, terreno(), osm, Firebreaks.Roads.MAJOR);
        Firebreaks todas = Firebreaks.of(grade, terreno(), osm, Firebreaks.Roads.ALL);

        assertThat(nenhum.cells()).isZero();
        assertThat(principais.cells()).isEqualTo(1);
        assertThat(principais.isFirebreak(77)).isTrue();
        assertThat(principais.isFirebreak(55)).isFalse();
        assertThat(todas.cells()).isEqualTo(2);
        assertThat(todas.isFirebreak(55)).isTrue();
        assertThat(todas.isFirebreak(11)).isFalse();
        assertThat(todas.isFirebreak(22)).isFalse();
        assertThat(todas.landscape().isBarrier(55)).isTrue();
        assertThat(todas.landscape().isBarrier(77)).isTrue();
        assertThat(todas.landscape().isBarrier(11)).isFalse();
    }

    @Test
    void viaSobreAAguaContinuaAguaENaoContaComoAceiro() {
        Landscape comRio = terreno();
        comRio.setBarrier(4, 4);
        byte[] osm = mapa();
        marca(osm, 4, 4, OsmMap.MAJOR_ROAD);

        Firebreaks aceiro = Firebreaks.of(grade, comRio, osm, Firebreaks.Roads.ALL);

        assertThat(aceiro.cells()).isZero();
        assertThat(aceiro.isFirebreak(44)).isFalse();
        assertThat(aceiro.landscape().isBarrier(44)).isTrue();
    }

    @Test
    void fogoComVizinhancaDe8NaoAtravessaAViaNaDiagonal() {
        byte[] osm = mapa();
        for (int k = 0; k < 10; k++) {
            marca(osm, k, k, OsmMap.ROAD);
        }

        Firebreaks aceiro = Firebreaks.of(grade, terreno(), osm, Firebreaks.Roads.ALL);

        // sem fechar as passagens, o fogo iria de (1, 0) para (0, 1) pela diagonal
        assertThat(alcanca(aceiro.landscape(), 9, 0, 0, 9)).isFalse();
        // fecha com uma célula por degrau, não engrossa a via inteira
        assertThat(aceiro.cells()).isEqualTo(19);
    }

    @Test
    void passagemEntreViaEAguaNaDiagonalTambemFecha() {
        Landscape comRio = terreno();
        // rio na metade de cima até a coluna 4; a via desce na diagonal até tocar o rio pela quina
        for (int y = 5; y < 10; y++) {
            for (int x = 0; x < 5; x++) {
                comRio.setBarrier(x, y);
            }
        }
        byte[] osm = mapa();
        for (int k = 0; k < 5; k++) {
            marca(osm, 5 + k, 4 - k, OsmMap.ROAD);
        }

        Firebreaks aceiro = Firebreaks.of(grade, comRio, osm, Firebreaks.Roads.ALL);

        // de baixo à esquerda (0, 0) para cima à direita (9, 9): o rio e a via fecham o caminho
        assertThat(alcanca(comRio, 0, 0, 9, 9)).isTrue();
        assertThat(alcanca(aceiro.landscape(), 0, 0, 9, 9)).isFalse();
    }

    @Test
    void passagemSoDeAguaNaoMuda() {
        Landscape comRio = terreno();
        comRio.setBarrier(3, 3);
        comRio.setBarrier(4, 4);

        Firebreaks aceiro = Firebreaks.of(grade, comRio, mapa(), Firebreaks.Roads.ALL);

        assertThat(aceiro.cells()).isZero();
        assertThat(aceiro.landscape().isBarrier(43)).isFalse();
        assertThat(aceiro.landscape().isBarrier(34)).isFalse();
    }

    @Test
    void focoEmCimaDaViaAcendeACelulaLivreMaisPertoDoPonto() {
        byte[] osm = mapa();
        for (int y = 0; y < 10; y++) {
            marca(osm, 5, y, OsmMap.MAJOR_ROAD);
        }
        Firebreaks aceiro = Firebreaks.of(grade, terreno(), osm, Firebreaks.Roads.MAJOR);
        double latitude = grade.latitudeOf(3);

        assertThat(aceiro.ignitionCell(latitude, grade.longitudeOf(5.3))).isEqualTo(3 * 10 + 6);
        assertThat(aceiro.ignitionCell(latitude, grade.longitudeOf(4.8))).isEqualTo(3 * 10 + 4);
        assertThat(aceiro.ignitionCell(latitude, grade.longitudeOf(2))).isEqualTo(3 * 10 + 2);
        assertThat(aceiro.ignitionCell(latitude, grade.longitudeOf(12))).isEqualTo(-1);
        assertThat(aceiro.onFirebreak(latitude, grade.longitudeOf(5.3))).isTrue();
        assertThat(aceiro.onFirebreak(latitude, grade.longitudeOf(2))).isFalse();
    }

    @Test
    void focoNaViaDaBeiraDoRioAcendeOLadoDaTerra() {
        Landscape comRio = terreno();
        for (int y = 0; y < 10; y++) {
            comRio.setBarrier(6, y);
        }
        byte[] osm = mapa();
        for (int y = 0; y < 10; y++) {
            marca(osm, 5, y, OsmMap.ROAD);
        }
        Firebreaks aceiro = Firebreaks.of(grade, comRio, osm, Firebreaks.Roads.ALL);

        // o ponto está mais perto do rio (6, 3), mas a água não acende: vai para a terra, em (4, 3)
        assertThat(aceiro.ignitionCell(grade.latitudeOf(3), grade.longitudeOf(5.3))).isEqualTo(3 * 10 + 4);
    }

    @Test
    void focoNaAguaContinuaNaAgua() {
        Landscape comRio = terreno();
        comRio.setBarrier(2, 3);

        Firebreaks aceiro = Firebreaks.of(grade, comRio, mapa(), Firebreaks.Roads.ALL);

        // a água já recusava o foco antes do aceiro; continua assim
        assertThat(aceiro.ignitionCell(grade.latitudeOf(3), grade.longitudeOf(2))).isEqualTo(3 * 10 + 2);
    }

    @Test
    void mapaComTamanhoErradoEhRecusado() {
        assertThatThrownBy(() -> Firebreaks.of(grade, terreno(), new byte[99], Firebreaks.Roads.ALL))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Firebreaks.of(new GeoGrid(-3.3, -59.9, 10, 9, 30f), terreno(), mapa(),
                Firebreaks.Roads.ALL)).isInstanceOf(IllegalArgumentException.class);
    }

    /** Se o fogo, passando para os 8 vizinhos, vai de (x0, y0) até (x1, y1) sem pisar em barreira. */
    private static boolean alcanca(Landscape terreno, int x0, int y0, int x1, int y1) {
        int w = terreno.width();
        int h = terreno.height();
        boolean[] visto = new boolean[w * h];
        ArrayDeque<Integer> fila = new ArrayDeque<>();
        fila.add(y0 * w + x0);
        visto[y0 * w + x0] = true;
        while (!fila.isEmpty()) {
            int c = fila.poll();
            if (c == y1 * w + x1) {
                return true;
            }
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int x = c % w + dx;
                    int y = c / w + dy;
                    if (x < 0 || y < 0 || x >= w || y >= h || visto[y * w + x] || terreno.isBarrier(y * w + x)) {
                        continue;
                    }
                    visto[y * w + x] = true;
                    fila.add(y * w + x);
                }
            }
        }
        return false;
    }
}
