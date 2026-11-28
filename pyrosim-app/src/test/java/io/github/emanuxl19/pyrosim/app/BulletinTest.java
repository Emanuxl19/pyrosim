package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.app.ForecastErrors.Pick;
import io.github.emanuxl19.pyrosim.app.ForecastErrors.Predictor;
import io.github.emanuxl19.pyrosim.app.ForecastErrors.Row;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BulletinTest {

    private static final LocalDate ULTIMO = LocalDate.of(2026, 11, 26);

    private static Row linha(int antecedencia, Predictor previsao, double erro) {
        return new Row(antecedencia, previsao, erro, 0, 0.5, 110, 32, 10, 5);
    }

    /** Os erros do teste: persistência melhor com 1 dia, o modelo com 2 e 3. */
    private static final List<Row> ERROS = List.of(
            linha(1, Predictor.PERSISTENCE, 17.4), linha(1, Predictor.FORECAST_100M, 18.7),
            linha(1, Predictor.ANALYSIS_925, 20.1), linha(1, Predictor.HYBRID, 17.5),
            linha(2, Predictor.PERSISTENCE, 24.2), linha(2, Predictor.FORECAST_100M, 18.8),
            linha(2, Predictor.ANALYSIS_925, 21.6), linha(2, Predictor.HYBRID, 25.5),
            linha(3, Predictor.PERSISTENCE, 27.4), linha(3, Predictor.FORECAST_100M, 21.6),
            linha(3, Predictor.ANALYSIS_925, 23.4), linha(3, Predictor.HYBRID, 30.5));

    private static Bulletin.Data dados(double medido, double modelo, List<Row> erros, String aviso) {
        List<Bulletin.Recent> recentes = new ArrayList<>();
        for (int d = 6; d >= 1; d--) {
            recentes.add(new Bulletin.Recent(ULTIMO.minusDays(d), 40 + d, 25 + d));
        }
        recentes.add(new Bulletin.Recent(ULTIMO, medido, modelo));
        List<Bulletin.Lead> previsoes = List.of(
                new Bulletin.Lead(1, ULTIMO.plusDays(1), 36, 36, 131),
                new Bulletin.Lead(2, ULTIMO.plusDays(2), 43, 34, 138),
                new Bulletin.Lead(3, ULTIMO.plusDays(3), 29, 18, 124));
        double[] setores = new double[FociCompass.SECTORS.length];
        setores[2] = 0.97;
        setores[3] = 0.03;
        double[] faixas = new double[FarMapRun.BANDS.length];
        faixas[3] = 0.44;
        faixas[4] = 0.40;
        faixas[2] = 0.16;
        return new Bulletin.Data(LocalDate.of(2026, 11, 28), ULTIMO, 16, recentes, previsoes, erros, 5000, setores,
                setores, faixas, List.of(new byte[] {1, 2, 3}, new byte[] {4}, new byte[] {5}), aviso);
    }

    @Test
    void oAvisoSaiQuandoOModeloFicaAbaixoDoMedidoPorMaisQueOErroDele() {
        assertThat(Bulletin.underestimates(124, 30, 20.1)).isTrue();
        assertThat(Bulletin.underestimates(50, 30, 20.1)).as("diferença 20 < 20,1").isFalse();
        assertThat(Bulletin.underestimates(30, 124, 20.1)).as("acima não avisa").isFalse();
        assertThat(Bulletin.underestimates(Double.NaN, 30, 20.1)).isFalse();
        assertThat(Bulletin.underestimates(124, 30, Double.NaN)).as("sem o erro, sem a regra").isFalse();
    }

    @Test
    void oAvisoApareceNaPaginaSoQuandoValeARegra() {
        String com = Bulletin.html(dados(124, 30, ERROS, null));
        String sem = Bulletin.html(dados(40, 30, ERROS, null));

        assertThat(com).contains(Bulletin.UNDERESTIMATE_TITLE);
        assertThat(sem).doesNotContain(Bulletin.UNDERESTIMATE_TITLE);
    }

    @Test
    void oDestaqueDeCadaDiaEODeMenorErroEComOsSensores() {
        assertThat(Bulletin.shown(ERROS, 1, true)).isEqualTo(Pick.PERSISTENCE);
        assertThat(Bulletin.shown(ERROS, 2, true)).isEqualTo(Pick.MODEL);
        // sem a mediana dos sensores, nem a persistência nem a híbrida existem
        assertThat(Bulletin.shown(ERROS, 1, false)).isEqualTo(Pick.MODEL);
        assertThat(Bulletin.shown(List.of(linha(1, Predictor.HYBRID, 1)), 1, false)).isEqualTo(Pick.MODEL);
    }

    @Test
    void oValorDeCadaEscolha() {
        Bulletin.Lead l = new Bulletin.Lead(2, ULTIMO.plusDays(2), 43, 34, 138);

        assertThat(Bulletin.value(Pick.PERSISTENCE, l, 124)).isEqualTo(124);
        assertThat(Bulletin.value(Pick.MODEL, l, 124)).isEqualTo(43);
        assertThat(Bulletin.value(Pick.HYBRID, l, 124)).isEqualTo(138);
    }

    @Test
    void aPaginaTrazAsDatasOsNumerosOsErrosEAsFaixas() {
        String html = Bulletin.html(dados(124, 30, ERROS, null));

        assertThat(html).contains("28/11/2026", "26/11", "27/11", "28/11", "29/11");
        // 27/11: a persistência (124, erro 17,4); 28/11: o modelo (43, erro 21,6, o maior entre os dois ventos)
        assertThat(html).contains(">124<", ">43<", ">29<", "17,4", "21,6", "23,4");
        assertThat(html).contains("persistência", "híbrida", "sem focos novos", "131", "138");
        assertThat(html).contains(AirQuality.UNHEALTHY.label, AirQuality.SENSITIVE.label, "50 µg/m³");
        assertThat(html).contains("16 sensores", "5.000 focos", "L 97%", "500 a 750 km 44%");
        assertThat(html).contains("data:image/png;base64,AQID");
    }

    @Test
    void aPaginaNaoCarregaNadaDeFora() {
        String html = Bulletin.html(dados(124, 30, ERROS, null));

        assertThat(html).startsWith("<!doctype html>");
        assertThat(html).doesNotContain("http:", "https:", "<link", "src=\"//", "@import");
        assertThat(html).contains("<meta name=\"viewport\"", "prefers-color-scheme: dark");
    }

    @Test
    void oTextoDeForaVaiEscapado() {
        String html = Bulletin.html(dados(Double.NaN, 30, ERROS, "<script>alert(1)</script> & cia"));

        assertThat(html).doesNotContain("<script>alert").contains("&lt;script&gt;alert(1)&lt;/script&gt; &amp; cia");
        assertThat(Bulletin.escape("a\"b'c")).isEqualTo("a&quot;b&#39;c");
    }

    @Test
    void semSensoresOBoletimDizESoMostraOModelo() {
        String html = Bulletin.html(dados(Double.NaN, 30, ERROS, "sem a chave"));

        assertThat(html).contains("sem a chave", AirQuality.NO_DATA.label);
        assertThat(html).doesNotContain(Bulletin.UNDERESTIMATE_TITLE);
    }

    @Test
    void semOsErrosDoTesteOBoletimDizQueFaltaRodar() {
        String html = Bulletin.html(dados(124, 30, List.of(), null));

        assertThat(html).contains(Bulletin.NO_ERRORS);
    }

    /** A altura (y) dos números achados por {@code regex} no SVG, na ordem. */
    private static List<Double> alturas(String svg, String regex) {
        List<Double> ys = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(regex).matcher(svg);
        while (m.find()) {
            ys.add(Double.parseDouble(m.group(1)));
        }
        return ys;
    }

    @Test
    void comFumacaForteOsRotulosDe35E50NaoSeEncostam() {
        String forte = Bulletin.chart(List.of(new Bulletin.Recent(ULTIMO.minusDays(1), 380, 30),
                new Bulletin.Recent(ULTIMO, 400, 40)));
        String normal = Bulletin.chart(dados(124, 30, ERROS, null).recent());

        for (String svg : List.of(forte, normal)) {
            List<Double> linhas = alturas(svg, "<line class=\"ref\" x1=\"\\d+\" x2=\"[\\d.]+\" y1=\"([\\d.]+)\"");
            List<Double> rotulos = alturas(svg, "<text class=\"reflabel\" x=\"\\d+\" y=\"([\\d.]+)\">");
            assertThat(linhas).hasSize(2);
            assertThat(rotulos).hasSize(2);
            assertThat(rotulos.get(0) - rotulos.get(1)).as("35,5 abaixo do 50, com folga").isGreaterThanOrEqualTo(18);
            assertThat(rotulos.get(1)).as("o do 50 fica em cima da linha").isLessThan(linhas.get(1));
        }
        // com as linhas longe (escala até 150), o rótulo do 35,5 também fica em cima da linha dele
        List<Double> linhas = alturas(normal, "<line class=\"ref\" x1=\"\\d+\" x2=\"[\\d.]+\" y1=\"([\\d.]+)\"");
        assertThat(alturas(normal, "<text class=\"reflabel\" x=\"\\d+\" y=\"([\\d.]+)\">").get(0))
                .isLessThan(linhas.get(0));
    }

    @Test
    void oGraficoTemAsDuasSeriesEAsMarcas() {
        String svg = Bulletin.chart(dados(124, 30, ERROS, null).recent());

        assertThat(svg).startsWith("<svg").contains("Sensores", "Modelo", "35,5", "50");
        // o dia sem medição interrompe a linha dos sensores em vez de ligar por cima
        List<Bulletin.Recent> buraco = List.of(new Bulletin.Recent(ULTIMO.minusDays(4), 40, 20),
                new Bulletin.Recent(ULTIMO.minusDays(3), 42, 21),
                new Bulletin.Recent(ULTIMO.minusDays(2), Double.NaN, 22),
                new Bulletin.Recent(ULTIMO.minusDays(1), 50, 24), new Bulletin.Recent(ULTIMO, 52, 25));
        String comBuraco = Bulletin.chart(buraco);
        assertThat(comBuraco.split("class=\"line sensors\"", -1)).as("dois trechos").hasSize(3);
        assertThat(comBuraco.split("class=\"line model\"", -1)).as("um trecho").hasSize(2);
        assertThat(comBuraco).doesNotContain("NaN");
    }
}
