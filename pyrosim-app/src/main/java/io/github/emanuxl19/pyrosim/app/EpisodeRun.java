package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.geo.BoundaryLayer;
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
 * Os episódios fortes (fase 30): três modelos da fumaça em Manaus (a base da fase 23, a camada de mistura do dia e a
 * queima pelo ciclo do dia), cada um com duas calibrações (mínimos quadrados e eixo maior reduzido), ajustados em
 * 2023–2025 e testados em 2026 contra a mediana dos sensores PurpleAir, com a regra de escolha do
 * {@link EpisodeSkill}. Uso: {@code ./gradlew :pyrosim-app:episodes}.
 */
public final class EpisodeRun {

    /** A camada de mistura fixa da fase 23 (m). */
    static final double REFERENCE_MIXING_METERS = PuffModel.Parameters.DEFAULT.mixingHeightMeters();

    /** Os modelos, do mais simples para o mais complexo. */
    enum Model {
        BASE("base (fase 23)"), MIXING("(a) camada de mistura do dia"), DIURNAL("(c) queima pelo ciclo do dia");

        final String label;

        Model(String label) {
            this.label = label;
        }
    }

    /** As calibrações, da mais simples para a mais complexa. */
    enum Calibration {
        LEAST_SQUARES("minimos quadrados"), REDUCED_MAJOR_AXIS("(b) eixo maior reduzido");

        final String label;

        Calibration(String label) {
            this.label = label;
        }
    }

    /** Uma linha: o modelo, a calibração, o ajuste do treino e as medidas no treino e no teste. */
    record Row(Model model, Calibration calibration, SmokeCalibration.Fit fit, EpisodeSkill.Scores train,
               EpisodeSkill.Scores test) {
    }

    private EpisodeRun() {
    }

    /** O candidato (a): a fumaça de cada dia vezes 1.500 m sobre a camada limite máxima do dia; NaN sem camada. */
    static double[] withMixing(double[] daily, double[] boundaryMax) {
        double[] m = new double[daily.length];
        for (int i = 0; i < m.length; i++) {
            m[i] = boundaryMax[i] > 0 ? daily[i] * REFERENCE_MIXING_METERS / boundaryMax[i] : Double.NaN;
        }
        return m;
    }

    /** O medido só nos dias da amostra: sem o primeiro dia de cada mês (como na fase 23) e sem os dias sem camada. */
    static double[] sample(double[] measured, boolean[] firstOfMonth, double[] boundaryMax) {
        double[] s = measured.clone();
        for (int i = 0; i < s.length; i++) {
            if (firstOfMonth[i] || Double.isNaN(boundaryMax[i])) {
                s[i] = Double.NaN;
            }
        }
        return s;
    }

    /**
     * As seis linhas: para cada modelo ({@code models[Model.ordinal()]}), as duas calibrações ajustadas nos dias de
     * {@code train} e medidas nos outros, todas nos mesmos dias (os que têm o medido e todos os modelos).
     */
    static List<Row> evaluate(double[][] models, double[] observed, boolean[] train) {
        double[] common = observed.clone();
        for (double[] m : models) {
            for (int i = 0; i < common.length; i++) {
                if (Double.isNaN(m[i])) {
                    common[i] = Double.NaN;
                }
            }
        }
        double[] trainObs = masked(common, train, true);
        double[] testObs = masked(common, train, false);
        List<Row> rows = new ArrayList<>();
        for (Model model : Model.values()) {
            double[] x = models[model.ordinal()];
            for (Calibration c : Calibration.values()) {
                SmokeCalibration.Fit fit = c == Calibration.LEAST_SQUARES
                        ? SmokeCalibration.leastSquares(masked(x, train, true), trainObs)
                        : SmokeCalibration.reducedMajorAxis(masked(x, train, true), trainObs);
                double[] predicted = fit.apply(x);
                rows.add(new Row(model, c, fit, EpisodeSkill.score(predicted, trainObs),
                        EpisodeSkill.score(predicted, testObs)));
            }
        }
        return rows;
    }

    /** Os valores só nos dias em que {@code train} é {@code keep}; NaN nos outros. */
    private static double[] masked(double[] values, boolean[] train, boolean keep) {
        double[] m = new double[values.length];
        for (int i = 0; i < m.length; i++) {
            m[i] = train[i] == keep ? values[i] : Double.NaN;
        }
        return m;
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/episodios");
        Files.createDirectories(output);
        long t0 = System.nanoTime();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        String key = PurpleAir.key(System.getenv(), PurpleAir.defaultKeyFile());
        double lat = MapPlaces.MANAUS.latitude();
        double lon = MapPlaces.MANAUS.longitude();
        double box = SmokeRun.SENSOR_BOX_DEGREES;
        List<PurpleAir.Sensor> sensors = PurpleAir.sensors(key, lat - box, lat + box, lon - box, lon + box);
        List<String> report = new ArrayList<>();
        report.add(String.format(Locale.ROOT, "Episodios fortes (fase 30): %d sensores PurpleAir; dia de fumaca:"
                + " mediana >= %.1f ug/m3; camada limite do ERA5 em Manaus; ajuste em 2023-2025, teste em 2026; hoje %s",
                sensors.size(), SmokeSkill.SMOKY, today));

        List<double[]> base = new ArrayList<>();
        List<double[]> diurnal = new ArrayList<>();
        List<double[]> mixing = new ArrayList<>();
        List<double[]> measured = new ArrayList<>();
        List<Boolean> first = new ArrayList<>();
        List<Boolean> train = new ArrayList<>();
        for (YearMonth month : SmokeRun.MONTHS) {
            if (!month.atDay(1).isBefore(today)) {
                continue;
            }
            long m0 = System.nanoTime();
            SmokeRun.MonthData data = SmokeRun.loadBase(month, today);
            if (data == null) {
                continue;
            }
            int days = data.days();
            base.add(SmokeRun.simulate(data, PuffModel.Parameters.DEFAULT, false, null).daily());
            SmokeRun.MonthData cycle = SmokeRun.spread(data);
            diurnal.add(SmokeRun.simulate(cycle, PuffModel.Parameters.DEFAULT, false, null).daily());
            double[] h = BoundaryLayer.dailyMax(BoundaryLayer.hourly(lat, lon, month.atDay(1), month.atDay(days)),
                    month.atDay(1), days);
            mixing.add(h);
            Map<LocalDate, Double> median = SmokeRun.sensorMedian(key, sensors, month, days);
            double[] obs = new double[days];
            for (int d = 0; d < days; d++) {
                obs[d] = median.getOrDefault(month.atDay(d + 1), Double.NaN);
                first.add(d == 0);
                train.add(month.getYear() <= 2025);
            }
            measured.add(obs);
            report.add(String.format(Locale.ROOT, "%s: %d dias, %d com camada, %d focos (%d puffs no ciclo do dia),"
                    + " camada maxima mediana %.0f m (%.0f s)", month, days,
                    Arrays.stream(h).filter(v -> !Double.isNaN(v)).count(), data.releases().size(),
                    cycle.releases().size(),
                    median(h), (System.nanoTime() - m0) / 1e9));
            System.out.println(report.getLast());
            Files.write(output.resolve("episodios.txt"), report, StandardCharsets.UTF_8);
        }

        double[] b = SmokeSkill.concat(base);
        double[] h = SmokeSkill.concat(mixing);
        boolean[] firstOfMonth = new boolean[first.size()];
        boolean[] isTrain = new boolean[train.size()];
        for (int i = 0; i < firstOfMonth.length; i++) {
            firstOfMonth[i] = first.get(i);
            isTrain[i] = train.get(i);
        }
        double[] observed = sample(SmokeSkill.concat(measured), firstOfMonth, h);
        List<Row> rows = evaluate(new double[][] {b, withMixing(b, h), SmokeSkill.concat(diurnal)}, observed,
                isTrain);
        int winner = EpisodeSkill.choose(rows.stream().map(Row::test).toList(), 0);

        for (boolean test : new boolean[] {false, true}) {
            report.add("");
            report.add((test ? "2026 (teste)" : "2023-2025 (ajuste)") + ": modelo | calibracao | fundo | escala | dias"
                    + " | erro | vies | r | dias de fumaca | vies na fumaca | acertos | alarmes falsos");
            for (Row r : rows) {
                EpisodeSkill.Scores s = test ? r.test() : r.train();
                report.add(String.format(Locale.ROOT, "%-30s | %-24s | %6.2f | %7.3f | %3d | %5.1f | %+6.1f | %5.2f"
                        + " | %2d | %+6.1f | %2d | %2d", r.model().label, r.calibration().label,
                        r.fit().background(), r.fit().scale(), s.days(), s.rmse(), s.bias(), s.r(), s.smokyDays(),
                        s.smokyBias(), s.hits(), s.falseAlarms()));
            }
        }
        Row w = rows.get(winner);
        report.add("");
        report.add(winner == 0 ? "regra: fica a base (nenhuma linha passou na guarda com vies menor nos dias de fumaca)"
                : String.format(Locale.ROOT, "regra: ganha %s com %s", w.model().label, w.calibration().label));
        report.add(String.format(Locale.ROOT, "tempo total: %.0f s", (System.nanoTime() - t0) / 1e9));
        report.forEach(System.out::println);
        Files.write(output.resolve("episodios.txt"), report, StandardCharsets.UTF_8);
    }

    private static double median(double[] values) {
        double[] v = Arrays.stream(values).filter(x -> !Double.isNaN(x)).sorted().toArray();
        if (v.length == 0) {
            return Double.NaN;
        }
        return v.length % 2 == 1 ? v[v.length / 2] : (v[v.length / 2 - 1] + v[v.length / 2]) / 2;
    }
}
