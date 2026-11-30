package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.smoke.LatticeWind;
import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.core.smoke.WindField;
import io.github.emanuxl19.pyrosim.geo.ForecastWind;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.PurpleAir;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A previsão de fumaça em Manaus para os 3 dias depois do último dia com focos publicados (em geral, hoje, amanhã e
 * depois). Uso: {@code ./gradlew :pyrosim-app:smokeforecast}.
 * <p>
 * O modelo (o da fase 23 com a queima pelo ciclo do dia da fase 30) anda até o fim do último dia com focos, com o
 * vento analisado; daí em diante, com o vento
 * previsto do GFS em 925/850 hPa e os focos do último dia repetidos ({@link SmokeForecast#fromLastDay}). Com a chave
 * do PurpleAir, entra a mediana dos sensores do último dia e a previsão híbrida.
 */
public final class SmokeTodayRun {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    private SmokeTodayRun() {
    }

    /**
     * O vento cujo instante 0 é a meia-noite UTC de {@code windStart}, no relógio do modelo (0 em
     * {@code modelStart}).
     */
    static WindField shifted(WindField wind, LocalDate modelStart, LocalDate windStart) {
        double offset = ChronoUnit.DAYS.between(modelStart, windStart) * 86_400.0;
        return (lat, lon, t, out) -> wind.at(lat, lon, t - offset, out);
    }

    /**
     * Se o vento ao vivo (desde {@link ForecastWind#liveStart}) cobre o galho que começa no dia seguinte a
     * {@code last}.
     */
    static boolean windCovers(LocalDate last, LocalDate today) {
        return !last.plusDays(1).isBefore(ForecastWind.liveStart(today));
    }

    /** A parte de cada setor visto de Manaus ({@link FociCompass#SECTORS}) na fumaça somada dos dias. */
    static double[] sectorShares(double[][] byTag) {
        double[] shares = new double[FociCompass.SECTORS.length];
        double total = 0;
        for (double[] day : byTag) {
            for (int k = 0; k < day.length; k++) {
                shares[k / FarMapRun.BANDS.length] += day[k];
                total += day[k];
            }
        }
        return normalized(shares, total);
    }

    /** A parte de cada faixa de distância de Manaus ({@link FarMapRun#BANDS}) na fumaça somada dos dias. */
    static double[] bandShares(double[][] byTag) {
        double[] shares = new double[FarMapRun.BANDS.length];
        double total = 0;
        for (double[] day : byTag) {
            for (int k = 0; k < day.length; k++) {
                shares[SmokeSources.band(k)] += day[k];
                total += day[k];
            }
        }
        return normalized(shares, total);
    }

    private static double[] normalized(double[] shares, double total) {
        for (int i = 0; i < shares.length; i++) {
            shares[i] = total > 0 ? shares[i] / total : 0;
        }
        return shares;
    }

    /**
     * A previsão emitida em {@code issued}: os dados do mês até o último dia com focos ({@code last}), os galhos com e
     * sem focos novos (o com focos leva a grade {@code grid}, se ela não for nula), o modelo da fase 23 em cada dia e
     * a mediana dos sensores por dia, de {@code sensors} sensores (vazia sem a chave ou sem a rede, e
     * {@code sensorProblem} diz por quê). Sem previsão, só {@code problem}, e o resto fica nulo.
     */
    record Today(LocalDate issued, SmokeRun.MonthData data, LocalDate last, SmokeForecast.Branch withFires,
                 SmokeForecast.Branch withoutFires, double[] nowcast, Map<LocalDate, Double> measured, int sensors,
                 String sensorProblem, String problem) {

        private static Today failed(LocalDate issued, String problem) {
            return new Today(issued, null, null, null, null, null, Map.of(), 0, null, problem);
        }
    }

    /** A previsão de hoje, a mesma da {@code smokeforecast} e do boletim. */
    static Today forecast(LocalDate today, GeoGrid grid) throws IOException {
        YearMonth month = YearMonth.from(today.minusDays(1));
        SmokeRun.MonthData data = SmokeRun.load(month, today);
        if (data == null) {
            // começo de mês sem focos publicados ainda: o mês anterior
            month = month.minusMonths(1);
            data = SmokeRun.load(month, today);
        }
        if (data == null) {
            return Today.failed(today, "nenhum dia com focos publicados no INPE em " + month.plusMonths(1) + " nem em "
                    + month + ": sem previsao");
        }
        LocalDate last = month.atDay(data.days());
        if (!windCovers(last, today)) {
            return Today.failed(today, "os focos do INPE vao so ate " + last + ", antes do vento previsto (desde "
                    + ForecastWind.liveStart(today) + "): sem previsao");
        }
        LocalDate spin = month.atDay(1).minusDays(SmokeRun.SPIN_UP_DAYS);
        LatticeWind live = ForecastWind.live(SmokeRun.LATTICE, today);
        WindField wind = shifted(live, spin, ForecastWind.liveStart(today));
        SmokeForecast.Branch com = SmokeForecast.fromLastDay(data, PuffModel.Parameters.DEFAULT, wind, true, grid);
        SmokeForecast.Branch sem = SmokeForecast.fromLastDay(data, PuffModel.Parameters.DEFAULT, wind, false);
        double[] nowcast = SmokeRun.simulate(data, PuffModel.Parameters.DEFAULT, false, null).daily();

        Map<LocalDate, Double> median = Map.of();
        int count = 0;
        String sensorProblem = null;
        try {
            String key = PurpleAir.key(System.getenv(), PurpleAir.defaultKeyFile());
            double lat = MapPlaces.MANAUS.latitude();
            double lon = MapPlaces.MANAUS.longitude();
            double box = SmokeRun.SENSOR_BOX_DEGREES;
            List<PurpleAir.Sensor> sensors = PurpleAir.sensors(key, lat - box, lat + box, lon - box, lon + box);
            count = sensors.size();
            median = SmokeRun.sensorMedian(key, sensors, month, data.days());
        } catch (IOException e) {
            sensorProblem = "sem os sensores PurpleAir: " + e.getMessage();
        }
        return new Today(today, data, last, com, sem, nowcast, median, count, sensorProblem, null);
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/previsao-hoje");
        Files.createDirectories(output);
        long t0 = System.nanoTime();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Today t = forecast(today, null);
        if (t.problem() != null) {
            System.out.println(t.problem());
            return;
        }
        if (t.sensorProblem() != null) {
            System.out.println(t.sensorProblem());
        }
        SmokeRun.MonthData data = t.data();
        LocalDate last = t.last();
        SmokeForecast.Branch com = t.withFires();
        SmokeForecast.Branch sem = t.withoutFires();
        double nowcast = t.nowcast()[data.days() - 1];
        Double measured = t.measured().get(last);

        List<String> report = new ArrayList<>();
        report.add(String.format(Locale.ROOT, "Previsao de fumaca em Manaus, emitida em %s com os focos VIIRS ate %s (o"
                + " ultimo dia publicado) e o vento previsto do GFS (925/850 hPa)", today, last.format(DAY)));
        report.add(String.format(Locale.ROOT, "PM2.5 = %.2f + %.3f x fumaca do modelo (ajuste da fase 30 contra os"
                + " sensores); o erro tipico de cada antecedencia esta no teste do passado (docs/fase-28.md)",
                SmokeVeil.SENSOR_BACKGROUND, SmokeVeil.SENSOR_SCALE));
        report.add(measured == null ? String.format(Locale.ROOT, "%s: sem a mediana dos sensores", last.format(DAY))
                : String.format(Locale.ROOT, "%s: mediana dos sensores %.0f ug/m3; modelo %.0f ug/m3", last.format(DAY),
                measured, SmokeVeil.pm25(nowcast)));
        report.add("");
        report.add(String.format(Locale.ROOT, "dia (antecedencia) | PM2.5 previsto (focos de %s repetidos) | sem focos"
                + " novos | hibrida (sensores de %s + mudanca)", last.format(DAY), last.format(DAY)));
        for (int k = 0; k < SmokeForecast.LEADS; k++) {
            String hybrid = measured == null ? "-" : String.format(Locale.ROOT, "%.0f",
                    SmokeSkill.hybridValue(measured, com.daily()[k], nowcast));
            report.add(String.format(Locale.ROOT, "%s (%d dia%s) | %.0f ug/m3 | %.0f | %s",
                    last.plusDays(k + 1).format(DAY), k + 1, k == 0 ? "" : "s", SmokeVeil.pm25(com.daily()[k]),
                    SmokeVeil.pm25(sem.daily()[k]), hybrid));
        }
        double[] sectors = sectorShares(com.byTag());
        double[] bands = bandShares(com.byTag());
        StringBuilder from = new StringBuilder(String.format(Locale.ROOT, "de onde viria a fumaca prevista (3 dias),"
                + " supondo que os focos de %s se repitam:", last.format(DAY)));
        for (int s = 0; s < sectors.length; s++) {
            if (sectors[s] >= 0.05) {
                from.append(String.format(Locale.ROOT, " %s %.0f%%", FociCompass.SECTORS[s], 100 * sectors[s]));
            }
        }
        from.append(" |");
        for (int b = 0; b < bands.length; b++) {
            if (bands[b] >= 0.05) {
                String label = b + 1 < FarMapRun.BANDS.length
                        ? String.format(Locale.ROOT, "%.0f-%.0f km", FarMapRun.BANDS[b], FarMapRun.BANDS[b + 1])
                        : String.format(Locale.ROOT, "mais de %.0f km", FarMapRun.BANDS[b]);
                from.append(String.format(Locale.ROOT, " %s %.0f%%", label, 100 * bands[b]));
            }
        }
        report.add("");
        report.add(from.toString());
        report.add(String.format(Locale.ROOT, "%d focos soltos no modelo; tempo %.0f s", data.releases().size(),
                (System.nanoTime() - t0) / 1e9));
        report.forEach(System.out::println);
        Files.write(output.resolve("previsao-" + today + ".txt"), report, StandardCharsets.UTF_8);
    }
}
