package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.smoke.PuffModel;
import io.github.emanuxl19.pyrosim.core.smoke.WindField;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A previsão da fumaça em Manaus: o modelo da fase 23 ({@link SmokeRun}) com um galho no fim de cada dia D. O galho
 * parte dos puffs do fim de D e anda 3 dias com o vento da variante e com os focos de D repetidos a cada dia, na mesma
 * hora e no mesmo lugar (ou sem focos novos), medindo a média de cada dia em Manaus.
 */
final class SmokeForecast {

    /** Quantos dias à frente. */
    static final int LEADS = 3;
    private static final double DAY = 86_400;

    /** O que o galho supõe do futuro. */
    enum Variant {
        FORECAST("previsão: vento previsto a 100 m, focos de ontem"),
        NO_NEW_FIRES("previsão sem focos novos"),
        ANALYSIS_100M("vento analisado a 100 m, focos de ontem"),
        PERFECT_WIND("vento analisado em 925/850 hPa, focos de ontem");

        final String label;

        Variant(String label) {
            this.label = label;
        }
    }

    /** O vento de uma variante no galho emitido em {@code issueSeconds} (no relógio do modelo). */
    interface Winds {
        WindField of(Variant variant, double issueSeconds);
    }

    /**
     * A fumaça do modelo em Manaus no mês: {@code nowcast[dia]}, a da fase 23 (o que aconteceu), e
     * {@code forecast[variante][dia D][k − 1]}, a média do dia D + k prevista no fim de D; NaN além do mês.
     */
    record Result(double[] nowcast, double[][][] forecast) {
    }

    /**
     * Um galho: a fumaça média de cada dia em Manaus, a de cada etiqueta de origem ({@code byTag[dia][etiqueta]}) e,
     * se pedida, a grade de cada dia ({@code fields[dia]}, a média das horas de {@link SmokeMonth#SNAPSHOT_HOURS},
     * como a janela da fase 27; vazia sem grade).
     */
    record Branch(double[] daily, double[][] byTag, float[][] fields) {
    }

    private SmokeForecast() {
    }

    /** O vento previsto que muda com a antecedência: o de 1 dia no 1º dia depois da emissão, o de 2 no 2º, e assim. */
    static WindField leadWind(WindField[] byLead, double issueSeconds) {
        return (lat, lon, t, out) -> {
            int k = (int) Math.floor((t - issueSeconds) / DAY);
            byLead[Math.clamp(k, 0, byLead.length - 1)].at(lat, lon, t, out);
        };
    }

    /** O mês com os galhos de todas as variantes. */
    static Result run(SmokeRun.MonthData data, PuffModel.Parameters parameters, Winds winds) {
        Variant[] variants = Variant.values();
        double[][][] forecast = new double[variants.length][data.days()][LEADS];
        for (double[][] v : forecast) {
            for (double[] row : v) {
                Arrays.fill(row, Double.NaN);
            }
        }
        double spin = SmokeRun.SPIN_UP_DAYS * DAY;
        SmokeRun.Simulated s = SmokeRun.simulateEachHour(data, parameters, false, (h, model) -> {
            int day = h / 24 - 1;
            if (h % 24 != 0 || day < 0) {
                return;
            }
            double issue = model.time();
            List<SmokeSources.Release> persistent = persistentReleases(data.releases(), spin + day * DAY);
            int leads = Math.min(LEADS, data.days() - 1 - day);
            for (Variant v : variants) {
                PuffModel branch = model.copy(winds.of(v, issue));
                double[] daily = branch(branch, v == Variant.NO_NEW_FIRES ? List.of() : persistent, leads, null)
                        .daily();
                System.arraycopy(daily, 0, forecast[v.ordinal()][day], 0, leads);
            }
        });
        return new Result(s.daily(), forecast);
    }

    /**
     * A previsão emitida no fim do último dia dos dados: os {@link #LEADS} dias seguintes, com {@code forecastWind}
     * (no relógio do modelo) e os focos do último dia repetidos ({@code newFires}) ou nenhum.
     */
    static Branch fromLastDay(SmokeRun.MonthData data, PuffModel.Parameters parameters, WindField forecastWind,
                              boolean newFires) {
        return fromLastDay(data, parameters, forecastWind, newFires, null);
    }

    /** O mesmo, com a grade de cada dia previsto em {@code grid} ({@code null}: sem grade). */
    static Branch fromLastDay(SmokeRun.MonthData data, PuffModel.Parameters parameters, WindField forecastWind,
                              boolean newFires, GeoGrid grid) {
        int days = data.days();
        // um dia a mais, sem focos: o gancho da meia-noite depois do último dia pega os puffs do fim dele
        SmokeRun.MonthData extended = new SmokeRun.MonthData(data.month(), days + 1, data.releases(), data.wind(),
                Arrays.copyOf(data.cams(), days + 1), Arrays.copyOf(data.near(), days + 1), data.detections());
        double lastDayStart = (SmokeRun.SPIN_UP_DAYS + days - 1) * DAY;
        Branch[] result = new Branch[1];
        SmokeRun.simulateEachHour(extended, parameters, false, (h, model) -> {
            if (h == days * 24) {
                List<SmokeSources.Release> persistent = newFires ? persistentReleases(data.releases(), lastDayStart)
                        : List.of();
                result[0] = branch(model.copy(forecastWind), persistent, LEADS, grid);
            }
        });
        return result[0];
    }

    /** Os focos do dia que começa em {@code dayStart}, repetidos nos {@link #LEADS} dias seguintes, em ordem. */
    static List<SmokeSources.Release> persistentReleases(List<SmokeSources.Release> releases, double dayStart) {
        List<SmokeSources.Release> ofDay = new ArrayList<>();
        for (SmokeSources.Release r : releases) {
            if (r.seconds() >= dayStart && r.seconds() < dayStart + DAY) {
                ofDay.add(r);
            }
        }
        List<SmokeSources.Release> repeated = new ArrayList<>(ofDay.size() * LEADS);
        for (int k = 1; k <= LEADS; k++) {
            for (SmokeSources.Release r : ofDay) {
                repeated.add(new SmokeSources.Release(r.seconds() + k * DAY, r.latitude(), r.longitude(), r.grams(),
                        r.tag()));
            }
        }
        return repeated;
    }

    /**
     * Anda o galho {@code leads} dias, com o mesmo passo e a mesma ordem do {@link SmokeRun#simulateEachHour} (mede
     * Manaus no começo de cada hora, depois solta os puffs do passo), e devolve a média de cada dia. Com
     * {@code grid}, a grade das horas de {@link SmokeMonth#SNAPSHOT_HOURS} sai logo depois de medir Manaus, como no
     * {@link SmokeMonth#compute}; o galho começa à meia-noite UTC, então a hora do galho é a hora UTC.
     */
    private static Branch branch(PuffModel model, List<SmokeSources.Release> releases, int leads, GeoGrid grid) {
        double issue = model.time();
        double[] hourly = new double[leads * 24];
        double[][] byTag = new double[leads][SmokeSources.TAGS];
        double[] tags = new double[SmokeSources.TAGS];
        float[][] fields = grid == null ? new float[0][] : new float[leads][grid.width() * grid.height()];
        double[] latitudes = grid == null ? null : SmokeMonth.latitudes(grid);
        double[] longitudes = grid == null ? null : SmokeMonth.longitudes(grid);
        double[] c = grid == null ? null : new double[grid.width() * grid.height()];
        double lat = MapPlaces.MANAUS.latitude();
        double lon = MapPlaces.MANAUS.longitude();
        int next = 0;
        int perHour = (int) Math.round(3600 / SmokeRun.STEP_SECONDS);
        for (int step = 0; step < leads * 24 * perHour; step++) {
            double t = model.time();
            if (step % perHour == 0) {
                int hour = step / perHour;
                hourly[hour] = model.concentration(lat, lon, tags) * 1e6;
                for (int k = 0; k < tags.length; k++) {
                    byTag[hour / 24][k] += tags[k] * 1e6 / 24;
                }
                if (grid != null && Arrays.stream(SmokeMonth.SNAPSHOT_HOURS).anyMatch(s -> s == hour % 24)) {
                    Arrays.fill(c, 0);
                    model.addConcentrationGrid(latitudes, longitudes, c);
                    float[] f = fields[hour / 24];
                    for (int i = 0; i < f.length; i++) {
                        f[i] += (float) (c[i] * 1e6 / SmokeMonth.SNAPSHOT_HOURS.length);
                    }
                }
            }
            while (next < releases.size() && releases.get(next).seconds() < t + SmokeRun.STEP_SECONDS) {
                SmokeSources.Release r = releases.get(next++);
                model.release(r.latitude(), r.longitude(), r.grams(), r.tag());
            }
            model.step(SmokeRun.STEP_SECONDS);
        }
        if (Math.abs(model.time() - issue - leads * DAY) > 1e-3) {
            throw new IllegalStateException("o galho andou " + (model.time() - issue) + " s");
        }
        return new Branch(SmokeRun.dailyMeans(hourly), byTag, fields);
    }
}
