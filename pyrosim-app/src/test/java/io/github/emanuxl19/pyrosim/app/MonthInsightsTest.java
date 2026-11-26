package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

class MonthInsightsTest {

    private static final YearMonth SETEMBRO = YearMonth.of(2026, 9);

    private static FireDetection foco(int dia, int hora, double lat, double lon, String municipio, Float frp) {
        return new FireDetection(lat, lon, LocalDateTime.of(2026, 9, dia, hora, 0), "NOAA-20", municipio, frp,
                10f, 0.8f);
    }

    /** 30 dias: vento calmo, umidade mínima 60% e chuva 0, menos onde o teste mudar. */
    private static MonthInsights insights(List<FireDetection> focos, double[] umidade, double[] chuva) {
        Weather[] vento = new Weather[30];
        java.util.Arrays.fill(vento, Weather.calm());
        return MonthInsights.of(SETEMBRO, focos, vento, new double[30], umidade, chuva, MapArea.CAREIRO.grid);
    }

    private static double[] constante(double valor) {
        double[] v = new double[30];
        java.util.Arrays.fill(v, valor);
        return v;
    }

    @Test
    void focosPorDiaPelaDataUtcComAcumuladoEPico() {
        var focos = List.of(foco(2, 17, -3.39, -59.85, "CAREIRO DA VARZEA", 5f),
                foco(2, 18, -3.39, -59.85, "CAREIRO DA VARZEA", 7f),
                foco(5, 4, -3.39, -59.85, "CAREIRO DA VARZEA", 9f));

        var m = insights(focos, constante(60), constante(0));

        assertThat(m.perDay()).hasSize(30);
        assertThat(m.perDay()[1]).isEqualTo(2);
        assertThat(m.perDay()[4]).isEqualTo(1);
        assertThat(m.cumulative()[3]).isEqualTo(2);
        assertThat(m.cumulative()[29]).isEqualTo(3);
        assertThat(m.peakDay()).isEqualTo(1);
    }

    @Test
    void diaMaisSecoEChuvaDoMes() {
        double[] umidade = constante(60);
        umidade[13] = 38;
        double[] chuva = constante(0);
        chuva[3] = 12.5;
        chuva[20] = 0.4;
        chuva[21] = 3;

        var m = insights(List.of(), umidade, chuva);

        assertThat(m.driestDay()).isEqualTo(13);
        assertThat(m.rainTotal()).isEqualTo(15.9);
        // dia de chuva: 1 mm ou mais
        assertThat(m.rainyDays()).isEqualTo(2);
    }

    @Test
    void ventoEmPalavrasDeOndeEleVemEEmQuilometrosPorHora() {
        // o Weather guarda para onde o vento sopra: para o oeste é vento de leste
        assertThat(MonthInsights.windText(new Weather(-2.5f, 0f))).isEqualTo("de L, 9 km/h");
        assertThat(MonthInsights.windText(new Weather(1f, 1f))).isEqualTo("de SO, 5 km/h");
        assertThat(MonthInsights.windText(new Weather(0f, -3f))).isEqualTo("de N, 11 km/h");
        assertThat(MonthInsights.windText(Weather.calm())).isEqualTo("calmo");
    }

    @Test
    void focosPertoDeManausMunicipiosEFrp() {
        var focos = List.of(
                foco(1, 17, -3.12, -60.03, "MANAUS", 20f),
                foco(1, 17, -3.39, -59.85, "CAREIRO DA VARZEA", 80f),
                foco(2, 17, -3.40, -59.86, "CAREIRO DA VARZEA", null),
                foco(3, 17, -3.80, -60.40, "CAREIRO", 4f));

        var m = insights(focos, constante(60), constante(0));

        // a até 25 km do centro de Manaus: só o primeiro (Careiro fica a ~35 km)
        assertThat(m.nearManaus()).isEqualTo(1);
        assertThat(m.topMunicipalities()).first().satisfies(e -> {
            assertThat(e.getKey()).isEqualTo("CAREIRO DA VARZEA");
            assertThat(e.getValue()).isEqualTo(2);
        });
        assertThat(m.strongest().frp()).isEqualTo(80f);
        assertThat(m.medianFrp()).isEqualTo(20.0);
        // dentro do quadro de Careiro (3,46° a 3,32° S): os dois de Careiro da Várzea
        assertThat(m.insideBox()).isEqualTo(2);
    }

    @Test
    void destaquesEmPortuguesComOsNumerosDoMes() {
        var focos = List.of(foco(14, 17, -3.39, -59.85, "CAREIRO DA VARZEA", 33.4f),
                foco(14, 18, -3.39, -59.85, "CAREIRO DA VARZEA", 5f));
        double[] umidade = constante(60);
        umidade[6] = 41;

        var m = insights(focos, umidade, constante(0));

        assertThat(m.highlights()).contains(
                "Pico: 14/09, com 2 focos (100% do mês)",
                "Dia mais seco: 07/09 (umidade mínima de 41%)",
                "Maior FRP: 33,4 MW em 14/09, Careiro da Varzea");
    }

    @Test
    void mesCorrenteComTempoMaisCurtoQueOMes() {
        // novembro com tempo até o dia 25 e focos até o 26
        Weather[] vento = new Weather[25];
        java.util.Arrays.fill(vento, Weather.calm());
        double[] umidade = new double[25];
        java.util.Arrays.fill(umidade, 60);
        umidade[24] = 35;

        var m = MonthInsights.of(YearMonth.of(2026, 11), List.of(new FireDetection(-3.39, -59.85,
                LocalDateTime.of(2026, 11, 26, 17, 0), "NOAA-20", "CAREIRO DA VARZEA", 5f)), vento, new double[25],
                umidade, new double[25], null);

        assertThat(m.perDay()).hasSize(30);
        assertThat(m.perDay()[25]).isEqualTo(1);
        assertThat(m.lastDetectionDay()).isEqualTo(25);
        assertThat(m.driestDay()).isEqualTo(24);
    }

    @Test
    void horaDeManausEhUtcMenos4() {
        assertThat(MonthInsights.localTime(LocalDateTime.of(2026, 9, 7, 17, 42))).isEqualTo("07/09 13:42");
        assertThat(MonthInsights.localTime(LocalDateTime.of(2026, 9, 8, 2, 5))).isEqualTo("07/09 22:05");
    }
}
