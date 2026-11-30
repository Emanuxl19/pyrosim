package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.core.smoke.WindField;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SmokeCheckpointTest {

    private static final PuffModel.Parameters P = PuffModel.Parameters.DEFAULT;
    private static final YearMonth NOVEMBRO = YearMonth.of(2026, 11);

    /** Vento que muda no espaço e no tempo, soprando para oeste, rumo a Manaus. */
    private static WindField vento(double extra) {
        return (lat, lon, t, out) -> {
            out[0] = -6 + Math.sin(lat + t / 40_000) + (t < 5 * 86_400 ? 0 : extra);
            out[1] = Math.cos(lon - t / 30_000);
        };
    }

    /** Puffs a cada 3 h, desde o aquecimento até o fim do dia 3, a leste de Manaus. */
    private static List<SmokeSources.Release> solturas() {
        List<SmokeSources.Release> r = new ArrayList<>();
        for (int k = 0; k < 13 * 8; k++) {
            r.add(new SmokeSources.Release(k * 3 * 3600.0, -3 + (k % 7) * 0.4, -55 + (k % 5) * 0.6,
                    1e5 * (1 + k % 3), k % SmokeSources.TAGS));
        }
        return r;
    }

    private static SmokeRun.MonthData mes(int dias, List<SmokeSources.Release> solturas, WindField vento) {
        return new SmokeRun.MonthData(NOVEMBRO, dias, solturas, vento, new double[dias], new int[dias], List.of());
    }

    private static long bits(double v) {
        return Double.doubleToRawLongBits(v);
    }

    @Test
    void oMesRetomadoDoPontoEIgualBitABitAoMesCalculadoDoZero() {
        var ontem = SmokeMonth.computeResumable(mes(2, solturas(), vento(0)), P, NOVEMBRO.atDay(2), null);
        SmokeRun.MonthData hoje = mes(3, solturas(), vento(0));

        var retomado = SmokeMonth.computeResumable(hoje, P, NOVEMBRO.atDay(3), ontem.checkpoint());
        var doZero = SmokeMonth.computeResumable(hoje, P, NOVEMBRO.atDay(3), null);

        assertThat(ontem.resumed()).isFalse();
        assertThat(ontem.checkpoint().hour).as("o começo do último dia").isEqualTo(24);
        assertThat(retomado.resumed()).isTrue();
        assertThat(retomado.month().days()).isEqualTo(3);
        for (int d = 0; d < 3; d++) {
            assertThat(retomado.month().field(d)).as("dia " + d).containsExactly(doZero.month().field(d));
            assertThat(bits(retomado.month().manaus(d))).as("Manaus no dia " + d)
                    .isEqualTo(bits(doZero.month().manaus(d)));
        }
        assertThat(retomado.month().manaus(2)).isPositive();
        assertThat(retomado.checkpoint().hour).isEqualTo(48);
        assertThat(retomado.checkpoint().fingerprint).isEqualTo(doZero.checkpoint().fingerprint);
    }

    @Test
    void umPuffDiferenteAntesDoPontoRefazDoZeroEDepoisDeleNao() {
        var ontem = SmokeMonth.computeResumable(mes(2, solturas(), vento(0)), P, NOVEMBRO.atDay(2), null);
        List<SmokeSources.Release> antes = new ArrayList<>(solturas());
        SmokeSources.Release r = antes.get(30);
        antes.set(30, new SmokeSources.Release(r.seconds(), r.latitude(), r.longitude(), r.grams() * 1.001, r.tag()));
        List<SmokeSources.Release> depois = new ArrayList<>(solturas());
        // a soltura de número 100 é do dia 3, depois do ponto
        SmokeSources.Release s = depois.get(100);
        depois.set(100, new SmokeSources.Release(s.seconds(), s.latitude(), s.longitude(), s.grams() * 2, s.tag()));

        var mudouAntes = SmokeMonth.computeResumable(mes(3, antes, vento(0)), P, NOVEMBRO.atDay(3),
                ontem.checkpoint());
        var mudouDepois = SmokeMonth.computeResumable(mes(3, depois, vento(0)), P, NOVEMBRO.atDay(3),
                ontem.checkpoint());

        assertThat(mudouAntes.resumed()).isFalse();
        assertThat(mudouDepois.resumed()).isTrue();
        assertThat(mudouDepois.month().field(2))
                .containsExactly(SmokeMonth.computeResumable(mes(3, depois, vento(0)), P, NOVEMBRO.atDay(3), null)
                        .month().field(2));
    }

    @Test
    void ventoOuParametroDiferenteAntesDoPontoRefazDoZero() {
        var ontem = SmokeMonth.computeResumable(mes(2, solturas(), vento(0)), P, NOVEMBRO.atDay(2), null);
        // o vento muda a partir do 5º dia do aquecimento: antes do ponto, que fica no começo do dia 2 do mês (11º dia)
        var ventoMudou = SmokeMonth.computeResumable(mes(3, solturas(), vento(0.5)), P, NOVEMBRO.atDay(3),
                ontem.checkpoint());
        var outroK = new PuffModel.Parameters(P.sigma0Meters(), P.diffusivity() * 2, P.lifetimeSeconds(),
                P.mixingHeightMeters(), P.maxAgeSeconds());
        var parametroMudou = SmokeMonth.computeResumable(mes(3, solturas(), vento(0)), outroK, NOVEMBRO.atDay(3),
                ontem.checkpoint());

        assertThat(ventoMudou.resumed()).isFalse();
        assertThat(parametroMudou.resumed()).isFalse();
    }

    @Test
    void pontoDepoisDoUltimoDiaNaoServe() {
        var tresDias = SmokeMonth.computeResumable(mes(3, solturas(), vento(0)), P, NOVEMBRO.atDay(3), null);

        var doisDias = SmokeMonth.computeResumable(mes(2, solturas(), vento(0)), P, NOVEMBRO.atDay(2),
                tresDias.checkpoint());

        assertThat(doisDias.resumed()).isFalse();
    }

    @Test
    void oPontoGravadoVoltaIgual(@TempDir Path pasta) throws IOException {
        SmokeCheckpoint ponto = SmokeMonth.computeResumable(mes(2, solturas(), vento(0)), P, NOVEMBRO.atDay(2), null)
                .checkpoint();
        Path arquivo = SmokeCheckpoint.file(pasta, NOVEMBRO);

        ponto.write(arquivo, NOVEMBRO);
        SmokeCheckpoint lido = SmokeCheckpoint.read(arquivo, NOVEMBRO, SmokeRun.mapGrid());

        assertThat(lido).isNotNull();
        assertThat(lido.hour).isEqualTo(ponto.hour);
        assertThat(lido.fingerprint).isEqualTo(ponto.fingerprint);
        assertThat(lido.state.size()).isEqualTo(ponto.state.size()).isPositive();
        assertThat(lido.state.latitudes()).containsExactly(ponto.state.latitudes());
        assertThat(lido.state.ages()).containsExactly(ponto.state.ages());
        assertThat(lido.state.tags()).containsExactly(ponto.state.tags());
        assertThat(bits(lido.state.time())).isEqualTo(bits(ponto.state.time()));
        assertThat(lido.fields).hasDimensions(1, SmokeRun.mapGrid().width() * SmokeRun.mapGrid().height());
        assertThat(lido.fields[0]).containsExactly(ponto.fields[0]);
        assertThat(lido.manaus).containsExactly(ponto.manaus);
    }

    @Test
    void pontoEstragadoDeOutroMesOuAusenteNaoServe(@TempDir Path pasta) throws IOException {
        SmokeCheckpoint ponto = SmokeMonth.computeResumable(mes(2, solturas(), vento(0)), P, NOVEMBRO.atDay(2), null)
                .checkpoint();
        Path arquivo = SmokeCheckpoint.file(pasta, NOVEMBRO);
        ponto.write(arquivo, NOVEMBRO);
        Path estragado = pasta.resolve("estragado.bin");
        byte[] bytes = Files.readAllBytes(arquivo);
        Files.write(estragado, java.util.Arrays.copyOf(bytes, bytes.length / 2));

        assertThat(SmokeCheckpoint.read(estragado, NOVEMBRO, SmokeRun.mapGrid())).isNull();
        assertThat(SmokeCheckpoint.read(arquivo, YearMonth.of(2026, 10), SmokeRun.mapGrid())).isNull();
        assertThat(SmokeCheckpoint.read(pasta.resolve("nada.bin"), NOVEMBRO, SmokeRun.mapGrid())).isNull();
        assertThat(SmokeCheckpoint.read(arquivo, NOVEMBRO, new io.github.emanuxl19.pyrosim.geo.GeoGrid(-3.2, -59.94,
                10, 10, 16_000f))).isNull();
    }

    @Test
    void pontoGravadoPorOutraVersaoDaContaDoMesNaoServe(@TempDir Path pasta) throws IOException {
        SmokeCheckpoint ponto = SmokeMonth.computeResumable(mes(2, solturas(), vento(0)), P, NOVEMBRO.atDay(2), null)
                .checkpoint();
        Path arquivo = SmokeCheckpoint.file(pasta, NOVEMBRO);

        ponto.write(arquivo, NOVEMBRO, SmokeMonth.MAGIC + 1);
        assertThat(SmokeCheckpoint.read(arquivo, NOVEMBRO, SmokeRun.mapGrid())).as("outra versão da conta").isNull();

        ponto.write(arquivo, NOVEMBRO);
        assertThat(SmokeCheckpoint.read(arquivo, NOVEMBRO, SmokeRun.mapGrid())).as("a versão de hoje").isNotNull();
    }

    @Test
    void pontoComOInstanteForaDaHoraNaoServe(@TempDir Path pasta) throws IOException {
        SmokeCheckpoint ponto = SmokeMonth.computeResumable(mes(2, solturas(), vento(0)), P, NOVEMBRO.atDay(2), null)
                .checkpoint();
        PuffModel.State s = ponto.state;
        SmokeCheckpoint torto = new SmokeCheckpoint(ponto.hour, new PuffModel.State(s.time() + 3600, s.latitudes(),
                s.longitudes(), s.initialMasses(), s.ages(), s.tags()), ponto.fingerprint, ponto.fields, ponto.manaus);
        Path arquivo = SmokeCheckpoint.file(pasta, NOVEMBRO);

        torto.write(arquivo, NOVEMBRO);

        assertThat(SmokeCheckpoint.read(arquivo, NOVEMBRO, SmokeRun.mapGrid())).isNull();
    }

    @Test
    void aImpressaoDigitalSoOlhaOQueVemAntesDaHora() {
        SmokeRun.MonthData a = mes(3, solturas(), vento(0));
        List<SmokeSources.Release> outra = new ArrayList<>(solturas());
        outra.add(new SmokeSources.Release(12.5 * 86_400, -3, -55, 1e5, 0));
        SmokeRun.MonthData b = mes(3, outra.stream()
                .sorted(java.util.Comparator.comparingDouble(SmokeSources.Release::seconds)).toList(), vento(0));

        // a soltura nova é do dia 3 do mês (12,5 dias depois do começo do aquecimento): depois da hora 24, antes da 72
        assertThat(SmokeCheckpoint.fingerprint(a, P, 24)).isEqualTo(SmokeCheckpoint.fingerprint(b, P, 24));
        assertThat(SmokeCheckpoint.fingerprint(a, P, 72)).isNotEqualTo(SmokeCheckpoint.fingerprint(b, P, 72));
        assertThat(SmokeCheckpoint.fingerprint(a, P, 24)).isNotEqualTo(SmokeCheckpoint.fingerprint(a, P, 48));
    }

    @Test
    void comLocalDateDeFimDoMesOPontoContaOsDias() {
        // o ponto é no começo do último dia: com 1 dia, na hora 0 (só o aquecimento fica para trás)
        var umDia = SmokeMonth.computeResumable(mes(1, solturas(), vento(0)), P, LocalDate.of(2026, 11, 1), null);

        assertThat(umDia.checkpoint().hour).isZero();
        assertThat(umDia.checkpoint().fields).isEmpty();
    }
}
