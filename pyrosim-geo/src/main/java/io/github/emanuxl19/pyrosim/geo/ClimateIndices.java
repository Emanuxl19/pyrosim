package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Índices climáticos da NOAA que ajudam a explicar secas na Amazônia.
 * <ul>
 *   <li><b>ONI</b> (CPC): anomalia da temperatura do mar no Niño 3.4, em médias de três meses. Acima de +0,5 °C é
 *   El Niño, que costuma secar o norte e o centro da Amazônia.</li>
 *   <li><b>TNA</b> (PSL): anomalia da temperatura do mar no Atlântico Norte tropical. Positiva, puxa a chuva para o
 *   norte e seca o sul e o oeste da Amazônia (2005, 2010).</li>
 * </ul>
 */
public final class ClimateIndices {

    public static final String ONI_URL = "https://www.cpc.ncep.noaa.gov/data/indices/oni.ascii.txt";
    public static final String TNA_URL = "https://psl.noaa.gov/data/correlation/tna.data";
    private static final double PSL_MISSING = -99.99;

    private ClimateIndices() {
    }

    /** O ONI, baixado uma vez, por trimestre e ano ({@code "MJJ 2026"}). */
    public static Map<String, Double> oni() throws IOException {
        return parseOni(Files.readString(Downloads.fetchIfMissing(URI.create(ONI_URL),
                Downloads.cacheRoot().resolve("noaa").resolve("oni.ascii.txt")), StandardCharsets.UTF_8));
    }

    /** O TNA, baixado uma vez, por mês. */
    public static Map<YearMonth, Double> tna() throws IOException {
        return parseMonthly(Files.readString(Downloads.fetchIfMissing(URI.create(TNA_URL),
                Downloads.cacheRoot().resolve("noaa").resolve("tna.data")), StandardCharsets.UTF_8));
    }

    /** Linhas {@code SEAS YR TOTAL ANOM}: a chave é trimestre e ano, o valor é a anomalia. */
    static Map<String, Double> parseOni(String text) {
        Map<String, Double> values = new LinkedHashMap<>();
        for (String line : text.split("\\R")) {
            String[] f = line.trim().split("\\s+");
            if (f.length == 4 && f[1].matches("\\d{4}")) {
                values.put(f[0] + " " + f[1], Double.parseDouble(f[3]));
            }
        }
        return values;
    }

    /** Formato mensal da PSL: uma linha por ano com 12 valores; -99,99 é falta de dado; o resto é cabeçalho e rodapé. */
    static Map<YearMonth, Double> parseMonthly(String text) {
        Map<YearMonth, Double> values = new LinkedHashMap<>();
        for (String line : text.split("\\R")) {
            String[] f = line.trim().split("\\s+");
            if (f.length == 13 && f[0].matches("\\d{4}")) {
                int year = Integer.parseInt(f[0]);
                for (int m = 1; m <= 12; m++) {
                    double v = Double.parseDouble(f[m]);
                    if (v != PSL_MISSING) {
                        values.put(YearMonth.of(year, m), v);
                    }
                }
            }
        }
        return values;
    }

    /** Média dos meses {@code from} a {@code to} do ano; falha se faltar algum. */
    public static double mean(Map<YearMonth, Double> monthly, int year, int from, int to) {
        double sum = 0;
        for (int m = from; m <= to; m++) {
            Double v = monthly.get(YearMonth.of(year, m));
            if (v == null) {
                throw new IllegalArgumentException("sem dado em " + YearMonth.of(year, m));
            }
            sum += v;
        }
        return sum / (to - from + 1);
    }
}
