package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WorldCoverTest {

    @Test
    void caixaQueCruzaOs3GrausSulEOs60OesteTocaQuatroBlocos() {
        // Manaus e Careiro: de 3,48° a 2,92° S e de 60,22° a 59,66° W
        assertThat(WorldCover.tileNames(-3.48, -2.92, -60.22, -59.66))
                .containsExactlyInAnyOrder("S03W063", "S03W060", "S06W063", "S06W060");
    }

    @Test
    void caixaDentroDeUmBlocoTocaSoEle() {
        assertThat(WorldCover.tileNames(-3.46, -3.32, -59.92, -59.78)).containsExactly("S06W060");
    }

    @Test
    void bordaDoBlocoNaoPuxaOVizinho() {
        // termina exatamente em 3° S e começa exatamente em 60° W: o bloco ao norte e o a oeste não entram
        assertThat(WorldCover.tileNames(-3.5, -3.0, -60.0, -59.5)).containsExactly("S06W060");
    }

    @Test
    void mosaicoUsaOBlocoQueContemOCentroDaCaixa() {
        LandCoverSource floresta = (s, n, w, e) -> 10;
        LandCoverSource agua = (s, n, w, e) -> 80;
        LandCoverSource mosaico = WorldCover.mosaic(Map.of("S06W063", floresta, "S06W060", agua));

        assertThat(mosaico.dominantClass(-3.2, -3.1, -60.05, -60.01)).isEqualTo(10);
        assertThat(mosaico.dominantClass(-3.2, -3.1, -59.99, -59.95)).isEqualTo(80);
        // caixas que atravessam a borda: vale o bloco do centro, não o do canto sudoeste (sempre a oeste)
        assertThat(mosaico.dominantClass(-3.2, -3.1, -60.02, -59.99)).isEqualTo(10);
        assertThat(mosaico.dominantClass(-3.2, -3.1, -60.01, -59.97)).isEqualTo(80);
        assertThatThrownBy(() -> mosaico.dominantClass(-2.9, -2.8, -59.99, -59.95))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("S03W060");
    }

    /** Um bloco inteiro de uma classe só, pequeno: 0,2° de lado com pixel de 0,001°, e um nível reduzido. */
    private static Path bloco(Path file, int classe, double oeste, double norte) throws IOException {
        int[][] classes = new int[200][200];
        for (int[] linha : classes) {
            java.util.Arrays.fill(linha, classe);
        }
        return GeoTiffs.writeWithOverviews(file, classes, oeste, norte, 0.001, 0.001, 1);
    }

    @Test
    void nivelReduzidoVemDoCacheDoArquivoLocalOuDosPedacosRemotosNessaOrdem() throws IOException {
        // a grade atravessa os 60° W: as duas células do oeste ficam no S03W063, que já está baixado inteiro; as do
        // leste, no S03W060, que só existe no servidor
        GeoGrid grade = new GeoGrid(-2.0, -60.0, 4, 2, 5000f);
        Path pasta = Files.createTempDirectory(temp, "worldcover");
        bloco(pasta.resolve("ESA_WorldCover_10m_2021_v200_S03W063_Map.tif"), 10, -60.1, -1.9);
        Path remoto = bloco(temp.resolve("remoto.tif"), 30, -60.0, -1.9);
        List<String> abertos = new ArrayList<>();
        WorldCover.Remote servidor = nome -> {
            abertos.add(nome);
            return new RangeImageInputStream(new RangeImageInputStreamTest.FakeRemote(Files.readAllBytes(remoto)),
                    4096);
        };

        LandCoverSource cobertura = WorldCover.overviewForGrid(grade, 1, pasta, servidor);

        assertThat(RealLandscape.classes(grade, cobertura)).containsExactly(10, 10, 30, 30, 10, 10, 30, 30);
        assertThat(abertos).containsExactly("S03W060");
        assertThat(pasta.resolve("nivel").resolve("S03W063_1.bin")).exists();
        assertThat(pasta.resolve("nivel").resolve("S03W060_1.bin")).exists();

        // da segunda vez, sem o arquivo local e sem servidor, tudo sai do cache dos níveis
        Files.delete(pasta.resolve("ESA_WorldCover_10m_2021_v200_S03W063_Map.tif"));
        LandCoverSource deNovo = WorldCover.overviewForGrid(grade, 1, pasta, nome -> {
            throw new IOException("sem rede");
        });
        assertThat(RealLandscape.classes(grade, deNovo)).containsExactly(10, 10, 30, 30, 10, 10, 30, 30);
    }

    @org.junit.jupiter.api.io.TempDir
    Path temp;
}
