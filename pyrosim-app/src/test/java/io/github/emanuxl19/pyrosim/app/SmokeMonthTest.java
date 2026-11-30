package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.core.smoke.WindField;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SmokeMonthTest {

    private static final WindField PARADO = (lat, lon, t, out) -> {
        out[0] = 0;
        out[1] = 0;
    };
    /** Puff parado que não cresce nem decai: a fumaça é a mesma em toda hora depois de solto. */
    private static final PuffModel.Parameters FIXO = new PuffModel.Parameters(20_000, 0, Double.POSITIVE_INFINITY,
            1500, 30 * 86_400);

    private static final YearMonth NOV = YearMonth.of(2026, 11);

    /** Um mês sintético de {@code dias} dias, com puffs a leste de Manaus soprados para oeste. */
    private static SmokeRun.MonthData mesSintetico(int dias) {
        List<SmokeSources.Release> solturas = new java.util.ArrayList<>();
        for (int k = 0; k < (10 + dias) * 4; k++) {
            solturas.add(new SmokeSources.Release(k * 6 * 3600.0, -3 + (k % 5) * 0.3, -56 + (k % 3) * 0.5, 1e5, 0));
        }
        WindField oeste = (lat, lon, t, out) -> {
            out[0] = -5;
            out[1] = 0.5;
        };
        return new SmokeRun.MonthData(NOV, dias, solturas, oeste, new double[dias], new int[dias], List.of());
    }

    /** Fontes de mentira: os focos dizem o último dia; o resto do mês sai de {@link #mesSintetico}. */
    private static SmokeMonth.Sources fontes(int ultimoDia, int[] leiturasDoResto) {
        return new SmokeMonth.Sources() {
            @Override
            public SmokeRun.Detections detections(YearMonth month, LocalDate today) {
                return new SmokeRun.Detections(List.of(), month.atDay(ultimoDia));
            }

            @Override
            public SmokeRun.MonthData data(YearMonth month, SmokeRun.Detections focos) {
                leiturasDoResto[0]++;
                return mesSintetico(focos.last().getDayOfMonth());
            }
        };
    }

    @Test
    void comOCacheDoDiaNoDiscoAFumacaSaiSemLerOVentoNemOCams(@TempDir Path pasta) throws IOException {
        int[] leituras = {0};
        SmokeMonth.load(pasta, NOV, LocalDate.of(2026, 11, 3), false, fontes(2, leituras));
        assertThat(leituras[0]).isEqualTo(1);

        SmokeMonth deNovo = SmokeMonth.load(pasta, NOV, LocalDate.of(2026, 11, 3), false, fontes(2, leituras));

        assertThat(leituras[0]).as("a segunda vez não lê o vento nem o CAMS").isEqualTo(1);
        assertThat(deNovo.lastDay).isEqualTo(LocalDate.of(2026, 11, 2));
    }

    @Test
    void oMesCalculadoGuardaOPontoEApagaOsCachesDeOutrosDiasDoMes(@TempDir Path pasta) throws IOException {
        Files.writeString(pasta.resolve("fumaca_2026-11_ate_01.bin"), "velho");
        Files.writeString(pasta.resolve("fumaca_2026-10_ate_31.bin"), "outro mes");

        SmokeMonth.load(pasta, NOV, LocalDate.of(2026, 11, 3), false, fontes(2, new int[1]));

        try (var arquivos = Files.list(pasta)) {
            assertThat(arquivos.map(p -> p.getFileName().toString())).containsExactlyInAnyOrder(
                    "fumaca_2026-11_ate_02.bin", "fumaca_2026-11_ponto.bin", "fumaca_2026-10_ate_31.bin");
        }
        assertThat(SmokeCheckpoint.read(SmokeCheckpoint.file(pasta, NOV), NOV, SmokeRun.mapGrid()).hour)
                .isEqualTo(24);
    }

    @Test
    void seOPontoNaoGravaOMesSaiEOCacheDoDiaFica(@TempDir Path pasta) throws IOException {
        // uma pasta no lugar do arquivo do ponto: a troca do temporário falha, como com o arquivo aberto noutro processo
        Path ponto = SmokeCheckpoint.file(pasta, NOV);
        Files.createDirectories(ponto);
        Files.writeString(ponto.resolve("dentro.txt"), "ocupado");

        SmokeMonth mes = SmokeMonth.load(pasta, NOV, LocalDate.of(2026, 11, 3), false, fontes(2, new int[1]));

        assertThat(mes.days()).isEqualTo(2);
        assertThat(SmokeMonth.cacheFile(pasta, NOV, LocalDate.of(2026, 11, 2))).isRegularFile();
    }

    @Test
    void noDiaSeguinteOMesParteDoPontoESaiIgualAoDoZero(@TempDir Path pasta) throws IOException {
        SmokeMonth.load(pasta, NOV, LocalDate.of(2026, 11, 3), false, fontes(2, new int[1]));

        SmokeMonth hoje = SmokeMonth.load(pasta, NOV, LocalDate.of(2026, 11, 4), false, fontes(3, new int[1]));
        SmokeMonth doZero = SmokeMonth.compute(mesSintetico(3), PuffModel.Parameters.DEFAULT, NOV.atDay(3));

        assertThat(hoje.days()).isEqualTo(3);
        for (int d = 0; d < 3; d++) {
            assertThat(hoje.field(d)).as("dia " + d).containsExactly(doZero.field(d));
            assertThat(hoje.manaus(d)).isEqualTo(doZero.manaus(d));
        }
        assertThat(SmokeCheckpoint.read(SmokeCheckpoint.file(pasta, NOV), NOV, SmokeRun.mapGrid()).hour)
                .isEqualTo(48);
        assertThat(pasta.resolve("fumaca_2026-11_ate_02.bin")).doesNotExist();
    }

    @Test
    void oCaminhoExatoNaoUsaNemGravaOPonto(@TempDir Path pasta) throws IOException {
        SmokeMonth exato = SmokeMonth.load(pasta, NOV, LocalDate.of(2026, 11, 3), true, fontes(2, new int[1]));

        assertThat(SmokeCheckpoint.file(pasta, NOV)).doesNotExist();
        assertThat(exato.field(1)).containsExactly(
                SmokeMonth.computeExact(mesSintetico(2), PuffModel.Parameters.DEFAULT, NOV.atDay(2)).field(1));
    }

    @Test
    void oDiaDoVeuSegueOFiltro() {
        ViewFilter filtro = new ViewFilter(30);

        // até o dia da simulação: o dia corrente; no fim do mês, o último dia calculado
        assertThat(SmokeMonth.dayToShow(filtro, 4, false, 25)).isEqualTo(4);
        assertThat(SmokeMonth.dayToShow(filtro, 4, true, 25)).isEqualTo(24);
        assertThat(SmokeMonth.dayToShow(filtro, 27, false, 25)).as("além do último dia calculado").isEqualTo(24);
        filtro.setMode(ViewFilter.Mode.ONE_DAY, 7);
        assertThat(SmokeMonth.dayToShow(filtro, 2, false, 25)).isEqualTo(7);
        filtro.setMode(ViewFilter.Mode.ONE_DAY, 28);
        assertThat(SmokeMonth.dayToShow(filtro, 2, false, 25)).isEqualTo(24);
        filtro.setMode(ViewFilter.Mode.WHOLE_MONTH, 3);
        assertThat(SmokeMonth.dayToShow(filtro, 2, false, 25)).as("a média do mês").isEqualTo(SmokeMonth.MONTH_MEAN);
    }

    @Test
    void oCampoDoDiaEAMediaDas0612E18HorasEManausAMediaDas24() {
        GeoGrid grade = SmokeRun.mapGrid();
        double lat = grade.latitudeOf(62);
        double lon = grade.longitudeOf(62);
        double spin = SmokeRun.SPIN_UP_DAYS * 86_400.0;
        // solto à 1 h do primeiro dia: a grade das 0 h ainda não tem fumaça, as das 6, 12 e 18 h têm
        var puff = new SmokeSources.Release(spin + 3600, lat, lon, 1e9, 0);
        var mes = new SmokeRun.MonthData(YearMonth.of(2026, 11), 2, List.of(puff), PARADO,
                new double[] {Double.NaN, Double.NaN}, new int[2], List.of());

        SmokeMonth fumaca = SmokeMonth.compute(mes, FIXO, LocalDate.of(2026, 11, 2));

        double pico = 1e9 / (2 * Math.PI * 20_000.0 * 20_000.0 * 1500) * 1e6;
        int centro = 62 * grade.width() + 62;
        assertThat(fumaca.days()).isEqualTo(2);
        assertThat(fumaca.field(0)[centro]).isCloseTo((float) (0.75 * pico), within((float) (pico * 1e-5)));
        assertThat(fumaca.field(1)[centro]).isCloseTo((float) pico, within((float) (pico * 1e-5)));
        assertThat(fumaca.field(SmokeMonth.MONTH_MEAN)[centro])
                .isCloseTo((float) (0.875 * pico), within((float) (pico * 1e-5)));
        // em Manaus, o ponto da cidade: a hora 1 é medida antes de o puff sair, e daí em diante a fumaça é a mesma
        var sozinho = new PuffModel(PARADO, FIXO);
        sozinho.release(lat, lon, 1e9, 0);
        double manaus = sozinho.concentration(MapPlaces.MANAUS.latitude(), MapPlaces.MANAUS.longitude()) * 1e6;
        assertThat(manaus).as("Manaus fica a uns 12 km do centro da grade").isPositive();
        assertThat(fumaca.manaus(0)).isCloseTo(22.0 / 24 * manaus, within(manaus * 1e-9));
        assertThat(fumaca.manaus(1)).isCloseTo(manaus, within(manaus * 1e-9));
        assertThat(fumaca.manaus(SmokeMonth.MONTH_MEAN)).isCloseTo(46.0 / 48 * manaus, within(manaus * 1e-9));
    }

    @Test
    void calculoInterrompidoParaNaHoraCheiaSeguinte() {
        var mes = new SmokeRun.MonthData(YearMonth.of(2026, 11), 1, List.of(), PARADO, new double[] {Double.NaN},
                new int[1], List.of());
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> SmokeMonth.compute(mes, FIXO, LocalDate.of(2026, 11, 1)))
                    .isInstanceOf(java.util.concurrent.CancellationException.class);
        } finally {
            // limpa a interrupção para os outros testes da mesma linha
            Thread.interrupted();
        }
    }

    @Test
    void oCacheDevolveOMesQueGravou(@TempDir Path pasta) throws IOException {
        float[][] campos = {{0, 1.5f, 2}, {3, 0, 0.25f}};
        SmokeMonth original = new SmokeMonth(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 2),
                new GeoGrid(-3.2, -59.94, 3, 1, 16_000f), campos, new double[] {0.5, 1.25});
        Path arquivo = SmokeMonth.cacheFile(pasta, original.month, original.lastDay);

        original.write(arquivo);
        SmokeMonth lido = SmokeMonth.read(arquivo, original.grid);

        assertThat(lido.month).isEqualTo(original.month);
        assertThat(lido.lastDay).isEqualTo(original.lastDay);
        assertThat(lido.days()).isEqualTo(2);
        assertThat(lido.field(0)).containsExactly(0, 1.5f, 2);
        assertThat(lido.field(1)).containsExactly(3, 0, 0.25f);
        assertThat(lido.manaus(1)).isEqualTo(1.25);
    }

    @Test
    void soNoMesFechadoOUltimoDiaSaiSemLerOsFocos() {
        // o mês fechado vai até o fim; no mês em curso, o último dia depende dos focos já publicados
        assertThat(SmokeMonth.knownLastDay(YearMonth.of(2026, 10), LocalDate.of(2026, 11, 27)))
                .isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(SmokeMonth.knownLastDay(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 27))).isNull();
        assertThat(SmokeMonth.knownLastDay(YearMonth.of(2026, 11), LocalDate.of(2026, 12, 1)))
                .isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(SmokeMonth.knownLastDay(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 30))).isNull();
    }

    @Test
    void oNomeDoCacheMudaComOUltimoDia(@TempDir Path pasta) {
        assertThat(SmokeMonth.cacheFile(pasta, YearMonth.of(2026, 11), LocalDate.of(2026, 11, 25)))
                .isNotEqualTo(SmokeMonth.cacheFile(pasta, YearMonth.of(2026, 11), LocalDate.of(2026, 11, 26)));
        assertThat(SmokeMonth.cacheFile(pasta, YearMonth.of(2026, 11), LocalDate.of(2026, 11, 25)).getParent())
                .isEqualTo(pasta);
    }

    @Test
    void cacheDeOutraGradeOuEstragadoEErro(@TempDir Path pasta) throws IOException {
        SmokeMonth original = new SmokeMonth(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 1),
                new GeoGrid(-3.2, -59.94, 2, 1, 16_000f), new float[][] {{1, 2}}, new double[] {0.5});
        Path arquivo = SmokeMonth.cacheFile(pasta, original.month, original.lastDay);
        original.write(arquivo);

        assertThatThrownBy(() -> SmokeMonth.read(arquivo, new GeoGrid(-3.2, -59.94, 3, 1, 16_000f)))
                .isInstanceOf(IOException.class);
        Files.write(arquivo, new byte[] {1, 2, 3, 4, 5, 6, 7, 8});
        assertThatThrownBy(() -> SmokeMonth.read(arquivo, original.grid)).isInstanceOf(IOException.class);
    }

    @Test
    void cacheDaFase27ComOModeloAntigoEErro(@TempDir Path pasta) throws IOException {
        SmokeMonth original = new SmokeMonth(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 1),
                new GeoGrid(-3.2, -59.94, 2, 1, 16_000f), new float[][] {{1, 2}}, new double[] {0.5});
        Path arquivo = SmokeMonth.cacheFile(pasta, original.month, original.lastDay);
        original.write(arquivo);
        // o número mágico da fase 27, antes da queima pelo ciclo do dia (fase 30)
        byte[] bytes = Files.readAllBytes(arquivo);
        java.nio.ByteBuffer.wrap(bytes).putInt(0, 0x46554D31);
        Files.write(arquivo, bytes);

        assertThatThrownBy(() -> SmokeMonth.read(arquivo, original.grid)).isInstanceOf(IOException.class);
    }

    @Test
    void cacheFeitoComOutrasHorasPorDiaEErro(@TempDir Path pasta) throws IOException {
        SmokeMonth original = new SmokeMonth(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 1),
                new GeoGrid(-3.2, -59.94, 2, 1, 16_000f), new float[][] {{1, 2}}, new double[] {0.5});
        Path arquivo = SmokeMonth.cacheFile(pasta, original.month, original.lastDay);
        original.write(arquivo);
        assertThat(SmokeMonth.read(arquivo, original.grid).days()).isEqualTo(1);
        // o número de horas por dia vem logo depois da grade: 6 inteiros de 4 bytes
        byte[] bytes = Files.readAllBytes(arquivo);
        java.nio.ByteBuffer.wrap(bytes).putInt(24, SmokeMonth.SNAPSHOT_HOURS.length + 1);
        Files.write(arquivo, bytes);

        assertThatThrownBy(() -> SmokeMonth.read(arquivo, original.grid)).isInstanceOf(IOException.class)
                .hasMessageContaining("horas");
    }
}
