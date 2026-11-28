package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.smoke.LatticeWind;
import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.core.smoke.WindField;
import io.github.emanuxl19.pyrosim.geo.ForecastWind;
import io.github.emanuxl19.pyrosim.geo.PurpleAir;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A previsão de fumaça em Manaus funcionaria? Uso: {@code ./gradlew :pyrosim-app:smokehindcast}.
 * <p>
 * Para cada dia D de agosto a novembro de 2024, 2025 e 2026, a previsão emitida no fim de D ({@link SmokeForecast})
 * para D+1, D+2 e D+3, nas quatro variantes de vento e focos, contra a mediana diária dos sensores PurpleAir de Manaus
 * (chave do usuário, fora do repositório), e contra a persistência ("amanhã igual a hoje"), a climatologia e a
 * híbrida. 2026 é o teste: o fundo e a escala da fase 23 foram ajustados em 2023–2025.
 */
public final class SmokeHindcastRun {

    static final List<YearMonth> MONTHS = months(2024, 2025, 2026);
    /** Os meses do ajuste da fase 23, para a climatologia. */
    static final List<YearMonth> TRAINING = months(2023, 2024, 2025);
    /** Os erros do ano de teste, na pasta da rodada. */
    static final String ERRORS_FILE = "previsao-fumaca-erros.csv";
    /** A pasta padrão da rodada. */
    static final String OUTPUT = "results/previsao-fumaca";

    /** Um mês avaliado: o medido, o agora e os galhos ({@link SmokeForecast.Result#forecast}). */
    record Month(double[] observed, double[] nowcast, double[][][] forecast) {
    }

    /** Uma linha da tabela: o nome da previsão, qual previsão ela é e as medidas. */
    record Row(String name, ForecastErrors.Predictor predictor, SmokeSkill.Scores scores) {
    }

    private SmokeHindcastRun() {
    }

    private static List<YearMonth> months(int... years) {
        List<YearMonth> months = new ArrayList<>();
        for (int year : years) {
            for (int m = 8; m <= 11; m++) {
                months.add(YearMonth.of(year, m));
            }
        }
        return List.copyOf(months);
    }

    /** As linhas da tabela de uma antecedência: as bases, as variantes e a híbrida, com os meses juntos. */
    static List<Row> evaluate(List<Month> months, double climatology, int lead) {
        List<double[]> observed = new ArrayList<>();
        List<double[]> persistence = new ArrayList<>();
        List<double[]> climate = new ArrayList<>();
        List<double[]> nowcast = new ArrayList<>();
        List<double[]> hybrid = new ArrayList<>();
        SmokeForecast.Variant[] variants = SmokeForecast.Variant.values();
        List<List<double[]>> byVariant = new ArrayList<>();
        for (int v = 0; v < variants.length; v++) {
            byVariant.add(new ArrayList<>());
        }
        for (Month m : months) {
            observed.add(m.observed());
            persistence.add(SmokeSkill.persistence(m.observed(), lead));
            double[] c = new double[m.observed().length];
            Arrays.fill(c, climatology);
            climate.add(c);
            nowcast.add(SmokeSkill.pm25(m.nowcast()));
            for (int v = 0; v < variants.length; v++) {
                byVariant.get(v).add(SmokeSkill.pm25(SmokeSkill.fromIssue(m.forecast()[v], lead)));
            }
            hybrid.add(SmokeSkill.hybrid(m.observed(), m.nowcast(),
                    m.forecast()[SmokeForecast.Variant.FORECAST.ordinal()], lead));
        }
        double[] obs = SmokeSkill.concat(observed);
        List<String> names = new ArrayList<>(List.of("persistencia (medido no dia D)",
                "climatologia (media dos sensores, 2023-2025)",
                "agora (o modelo com os focos e o vento reais, fase 23)"));
        List<ForecastErrors.Predictor> kinds = new ArrayList<>(List.of(ForecastErrors.Predictor.PERSISTENCE,
                ForecastErrors.Predictor.CLIMATOLOGY, ForecastErrors.Predictor.NOWCAST));
        List<double[]> predictions = new ArrayList<>(List.of(SmokeSkill.concat(persistence),
                SmokeSkill.concat(climate), SmokeSkill.concat(nowcast)));
        for (int v = 0; v < variants.length; v++) {
            names.add(variants[v].label);
            kinds.add(predictor(variants[v]));
            predictions.add(SmokeSkill.concat(byVariant.get(v)));
        }
        names.add("hibrida (medido no dia D + mudanca prevista)");
        kinds.add(ForecastErrors.Predictor.HYBRID);
        predictions.add(SmokeSkill.concat(hybrid));
        // a mesma amostra em todas as linhas: só os dias em que todas as previsões existem
        double[] common = obs.clone();
        for (double[] p : predictions) {
            for (int i = 0; i < common.length; i++) {
                if (Double.isNaN(p[i])) {
                    common[i] = Double.NaN;
                }
            }
        }
        List<Row> rows = new ArrayList<>();
        for (int k = 0; k < names.size(); k++) {
            rows.add(new Row(names.get(k), kinds.get(k), SmokeSkill.score(predictions.get(k), common)));
        }
        return rows;
    }

    private static ForecastErrors.Predictor predictor(SmokeForecast.Variant variant) {
        return switch (variant) {
            case FORECAST -> ForecastErrors.Predictor.FORECAST_100M;
            case NO_NEW_FIRES -> ForecastErrors.Predictor.NO_NEW_FIRES;
            case ANALYSIS_100M -> ForecastErrors.Predictor.ANALYSIS_100M;
            case PERFECT_WIND -> ForecastErrors.Predictor.ANALYSIS_925;
        };
    }

    /** As linhas de uma antecedência como erros para o boletim ({@link ForecastErrors}). */
    static List<ForecastErrors.Row> errors(List<Row> rows, int lead) {
        return rows.stream().map(r -> ForecastErrors.Row.of(lead, r.predictor(), r.scores())).toList();
    }

    /** A média dos dias com medição. */
    static double mean(List<double[]> months) {
        double sum = 0;
        int n = 0;
        for (double[] m : months) {
            for (double v : m) {
                if (!Double.isNaN(v)) {
                    sum += v;
                    n++;
                }
            }
        }
        return sum / n;
    }

    private static double[] observed(Map<LocalDate, Double> sensors, YearMonth month, int days) {
        double[] o = new double[days];
        for (int d = 0; d < days; d++) {
            o[d] = sensors.getOrDefault(month.atDay(d + 1), Double.NaN);
        }
        return o;
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : OUTPUT);
        Files.createDirectories(output);
        long t0 = System.nanoTime();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        String key = PurpleAir.key(System.getenv(), PurpleAir.defaultKeyFile());
        double lat = MapPlaces.MANAUS.latitude();
        double lon = MapPlaces.MANAUS.longitude();
        double box = SmokeRun.SENSOR_BOX_DEGREES;
        List<PurpleAir.Sensor> sensors = PurpleAir.sensors(key, lat - box, lat + box, lon - box, lon + box);
        List<String> report = new ArrayList<>();
        report.add(String.format(Locale.ROOT, "Previsao de fumaca em Manaus (fase 28): galho no fim de cada dia D, %d"
                + " dias a frente; PM2.5 = %.1f + %.2f x fumaca; %d sensores PurpleAir; dia de fumaca: mediana >= %.1f"
                + " ug/m3; hoje %s", SmokeForecast.LEADS, SmokeVeil.SENSOR_BACKGROUND, SmokeVeil.SENSOR_SCALE,
                sensors.size(), SmokeSkill.SMOKY, today));

        List<double[]> training = new ArrayList<>();
        for (YearMonth m : TRAINING) {
            training.add(observed(SmokeRun.sensorMedian(key, sensors, m, m.lengthOfMonth()), m, m.lengthOfMonth()));
        }
        double climatology = mean(training);
        report.add(String.format(Locale.ROOT, "climatologia: %.1f ug/m3 (media dos sensores em ago-nov de 2023 a 2025)",
                climatology));

        List<Month> test = new ArrayList<>();
        List<Month> inSample = new ArrayList<>();
        for (YearMonth month : MONTHS) {
            if (!month.atDay(1).isBefore(today)) {
                continue;
            }
            long m0 = System.nanoTime();
            SmokeRun.MonthData data = SmokeRun.load(month, today);
            if (data == null) {
                continue;
            }
            LocalDate spin = month.atDay(1).minusDays(SmokeRun.SPIN_UP_DAYS);
            LatticeWind[] forecast = ForecastWind.previousRuns(SmokeRun.LATTICE, spin, month.atDay(data.days()));
            WindField[] byLead = {forecast[1], forecast[2], forecast[3]};
            SmokeForecast.Result r = SmokeForecast.run(data, PuffModel.Parameters.DEFAULT, (variant, issue) ->
                    switch (variant) {
                        case FORECAST, NO_NEW_FIRES -> SmokeForecast.leadWind(byLead, issue);
                        case ANALYSIS_100M -> forecast[0];
                        case PERFECT_WIND -> data.wind();
                    });
            double[] obs = observed(SmokeRun.sensorMedian(key, sensors, month, data.days()), month, data.days());
            (month.getYear() == 2026 ? test : inSample).add(new Month(obs, r.nowcast(), r.forecast()));
            long days = Arrays.stream(obs).filter(v -> !Double.isNaN(v)).count();
            report.add(String.format(Locale.ROOT, "%s: %d dias, %d com sensores, %d focos soltos (%.0f s)", month,
                    data.days(), days, data.releases().size(), (System.nanoTime() - m0) / 1e9));
            System.out.println(report.getLast());
            Files.write(output.resolve("previsao-fumaca.txt"), report, StandardCharsets.UTF_8);
        }

        record Period(String name, List<Month> months) {
        }
        List<ForecastErrors.Row> testErrors = new ArrayList<>();
        for (Period period : List.of(new Period("2026 (teste)", test), new Period("2024-2025 (dentro do ajuste)",
                inSample))) {
            for (int lead = 1; lead <= SmokeForecast.LEADS; lead++) {
                report.add("");
                report.add(String.format(Locale.ROOT, "%s, %d dia(s) de antecedencia: dias | erro | vies | r | dias de"
                        + " fumaca medidos | acertos | alarmes falsos", period.name(), lead));
                List<Row> rows = evaluate(period.months(), climatology, lead);
                if (period.months() == test) {
                    testErrors.addAll(errors(rows, lead));
                }
                for (Row row : rows) {
                    SmokeSkill.Scores s = row.scores();
                    report.add(String.format(Locale.ROOT, "  %-55s | %3d | %5.1f | %+5.1f | %5.2f | %2d | %2d | %2d",
                            row.name(), s.days(), s.rmse(), s.bias(), s.r(), s.smokyDays(), s.hits(), s.falseAlarms()));
                }
            }
        }
        report.add("");
        report.add(String.format(Locale.ROOT, "tempo total: %.0f s", (System.nanoTime() - t0) / 1e9));
        report.forEach(System.out::println);
        Files.write(output.resolve("previsao-fumaca.txt"), report, StandardCharsets.UTF_8);
        // os erros do ano de teste, para o boletim (BulletinRun)
        ForecastErrors.write(output.resolve(ERRORS_FILE), testErrors);
    }
}
