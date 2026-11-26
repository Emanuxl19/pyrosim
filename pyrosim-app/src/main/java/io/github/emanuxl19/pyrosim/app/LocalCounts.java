package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.FuelMoistureModel;
import io.github.emanuxl19.pyrosim.core.WaterDeficit;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import io.github.emanuxl19.pyrosim.geo.OpenMeteoDaily;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.HashSet;

/**
 * Focos do AQUA (o satélite de referência do INPE) na grade de Careiro, de agosto a outubro de 2004 a 2026, e o
 * tempo do ERA5 de cada dia, para prever quantos focos o mês terá em Careiro sem olhar os focos dele.
 * <p>
 * A série do AQUA é a única que cobre mais de 20 anos com o mesmo satélite. O VIIRS da simulação vê muito mais
 * focos; a conversão entre os dois é medida em ago-out/2023, a estação de calibração ({@link #viirsPerAqua()}).
 */
final class LocalCounts {

    static final int FIRST = 2004;
    static final int TEST = 2026;
    private static final LocalDate ERA5_START = LocalDate.of(2003, 1, 1);
    private static final LocalDate ERA5_END = LocalDate.of(TEST, 10, 31);
    private static final int TRAILING_DAYS = 30;
    /** Ano em que a conversão do AQUA para o VIIRS é medida: o da calibração do kappa. */
    static final int CONVERSION_YEAR = 2023;

    /** Variáveis de cada dia, na ordem da tabela. */
    static final List<String> FEATURES = List.of(
            "fator de umidade regional (media dos 5 pontos, fase 10)",
            "fator regional, media dos 30 dias ate o dia",
            "deficit hidrico regional / 100 mm",
            "fator de umidade em Careiro (ponto do ERA5)",
            "dia seco em Careiro (fator <= 1, o corte do nivel B)");
    /**
     * O modelo do nível D da previsão: o fator de umidade regional, o de maior ganho na validação deixando um ano de
     * fora em 2004-2025 ({@link LocalCountRun}, fase 14).
     */
    static final int[] MODEL = {0};

    final SeasonTable table;

    private LocalCounts(SeasonTable table) {
        this.table = table;
    }

    /** Lê os focos do AQUA de cada ano e o tempo diário de 2003 a 2026 nos 5 pontos da região e em Careiro. */
    static LocalCounts load() throws IOException {
        FuelMoistureModel phase5 = new FuelMoistureModel(12, CalibrationRun.RAIN_SCALE_MILLIMETERS, 0.5);
        int n = (int) ChronoUnit.DAYS.between(ERA5_START, ERA5_END) + 1;
        double[] regionalFactor = new double[n];
        double[] regionalDeficit = new double[n];
        double[][] points = RegionalCounts.era5Points();
        for (double[] point : points) {
            Series s = series(phase5, point[0], point[1], n);
            for (int i = 0; i < n; i++) {
                regionalFactor[i] += s.factor[i] / points.length;
                regionalDeficit[i] += s.deficit[i] / points.length;
            }
        }
        double[] trailing = SeasonTable.trailingMean(regionalFactor, TRAILING_DAYS);
        Series careiro = series(phase5, RealScenario.CAREIRO_LATITUDE, RealScenario.CAREIRO_LONGITUDE, n);

        int years = TEST - FIRST + 1;
        double[][] counts = new double[years][];
        double[][][] features = new double[years][RegionalCounts.SEASON_DAYS][];
        RegionalCounts.Box box = RegionalCounts.careiro();
        for (int year = FIRST; year <= TEST; year++) {
            counts[year - FIRST] = Arrays.stream(RegionalCounts.aquaDaily(year, box)).asDoubleStream().toArray();
            for (int d = 0; d < RegionalCounts.SEASON_DAYS; d++) {
                int i = (int) ChronoUnit.DAYS.between(ERA5_START, LocalDate.of(year, 8, 1).plusDays(d));
                features[year - FIRST][d] = new double[] {regionalFactor[i], trailing[i], regionalDeficit[i] / 100,
                        careiro.factor[i], careiro.factor[i] <= 1 ? 1 : 0};
            }
        }
        return new LocalCounts(new SeasonTable(FIRST, counts, features));
    }

    private record Series(double[] factor, double[] deficit) {
    }

    private static Series series(FuelMoistureModel model, double latitude, double longitude, int n) throws IOException {
        List<OpenMeteoDaily.Day> days = OpenMeteoDaily.daily(latitude, longitude, ERA5_START, ERA5_END);
        if (days.size() != n || !days.get(0).date().equals(ERA5_START)) {
            throw new IllegalStateException("o ERA5 devolveu " + days.size() + " de " + n + " dias em " + latitude
                    + ", " + longitude);
        }
        double[] rain = days.stream().mapToDouble(OpenMeteoDaily.Day::precipitationMillimeters).toArray();
        float[] factor = model.dailyFactors(days.stream().mapToDouble(OpenMeteoDaily.Day::maxTemperature).toArray(),
                days.stream().mapToDouble(OpenMeteoDaily.Day::minHumidity).toArray(), rain);
        double[] f = new double[n];
        for (int i = 0; i < n; i++) {
            f[i] = factor[i];
        }
        return new Series(f, WaterDeficit.daily(rain, 0));
    }

    /**
     * Focos do AQUA previstos para cada dia do mês (agosto a outubro), com o modelo ajustado sem o ano do mês e sem
     * o ano de teste.
     */
    double[] dailyAqua(YearMonth month, int[] chosen) {
        if (month.getMonthValue() < 8 || month.getMonthValue() > 10) {
            throw new IllegalArgumentException("a estação vai de agosto a outubro: " + month);
        }
        PoissonRegression fit = table.fit(chosen, new HashSet<>(List.of(month.getYear(), TEST)));
        double[] season = table.predict(fit, month.getYear(), chosen);
        int from = (int) ChronoUnit.DAYS.between(LocalDate.of(month.getYear(), 8, 1), month.atDay(1));
        return Arrays.copyOfRange(season, from, from + month.lengthOfMonth());
    }

    /** Focos VIIRS (NPP e NOAA-20) por foco do AQUA na grade de Careiro, em ago-out do ano de conversão. */
    double viirsPerAqua() throws IOException {
        GeoGrid grid = new GeoGrid(RealScenario.CAREIRO_LATITUDE, RealScenario.CAREIRO_LONGITUDE, 512, 512, 30f);
        double viirs = 0;
        for (int month = 8; month <= 10; month++) {
            viirs += InpeFocos.read(InpeFocos.monthlyBrazil(YearMonth.of(CONVERSION_YEAR, month)),
                    InpeFocos.inside(grid).and(InpeFocos.viirsNppNoaa20())).size();
        }
        return viirs / table.total(CONVERSION_YEAR);
    }
}
