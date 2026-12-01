package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.FuelMoistureModel;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.WaterDeficit;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.cpu.CpuFireEngine;
import io.github.emanuxl19.pyrosim.geo.BinaryCache;
import io.github.emanuxl19.pyrosim.geo.CachedHttpTiles;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.Firebreaks;
import io.github.emanuxl19.pyrosim.geo.FuelTable;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.InpeBurnedArea;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import io.github.emanuxl19.pyrosim.geo.LandCoverRaster;
import io.github.emanuxl19.pyrosim.geo.OpenMeteoDaily;
import io.github.emanuxl19.pyrosim.geo.OpenMeteoWind;
import io.github.emanuxl19.pyrosim.geo.RealLandscape;
import io.github.emanuxl19.pyrosim.geo.TerrariumElevation;
import io.github.emanuxl19.pyrosim.geo.WorldCover;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Um mês num quadro do mapa ({@link MapArea}), com tudo que a calibração precisa: terreno real, focos VIIRS do mês, vento e tempo
 * diários do ERA5 e a área queimada observada (AQ1km). O tempo muda dia a dia: vento médio do dia e fator de
 * umidade do {@link FuelMoistureModel}.
 */
final class MonthScenario {

    final YearMonth month;
    final GeoGrid grid;
    final Landscape landscape;
    final List<FireDetection> detections;
    /** Classe do WorldCover de cada célula ({@code y * largura + x}). */
    final byte[] landCover;
    final LandCoverRaster burned;
    /** O vento horário do ERA5 no ponto de Careiro, em UTC, do primeiro ao último dia do mês. */
    final List<OpenMeteoWind.Hour> hourlyWind;
    /** A média vetorial das 24 horas UTC de cada dia. */
    final Weather[] dailyWind;
    final double[] maxTemperature;
    final double[] minHumidity;
    final double[] rain;
    /** Déficit hídrico de cada dia do mês (mm), acumulado desde 1º de janeiro ({@link WaterDeficit}). */
    final double[] waterDeficit;
    /** Temperatura máxima, umidade mínima e chuva dos 9 pontos do ERA5 em volta de Careiro: [variável][ponto][dia]. */
    final double[][][] areaWeather;
    /** As vias que viraram aceiro no {@link #landscape}; {@code null} sem aceiro. */
    final Firebreaks firebreaks;

    private MonthScenario(YearMonth month, GeoGrid grid, Landscape landscape, List<FireDetection> detections,
                          byte[] landCover, LandCoverRaster burned, List<OpenMeteoWind.Hour> hourlyWind,
                          double[] maxTemperature, double[] minHumidity, double[] rain, double[] waterDeficit,
                          double[][][] areaWeather, Firebreaks firebreaks) {
        this.month = month;
        this.grid = grid;
        this.landscape = landscape;
        this.detections = detections;
        this.landCover = landCover;
        this.burned = burned;
        this.hourlyWind = hourlyWind;
        this.dailyWind = windBetween(hourlyWind, month, maxTemperature.length, 0, 24);
        this.maxTemperature = maxTemperature;
        this.minHumidity = minHumidity;
        this.rain = rain;
        this.waterDeficit = waterDeficit;
        this.areaWeather = areaWeather;
        this.firebreaks = firebreaks;
    }

    /**
     * O mesmo mês no terreno com as vias de aceiro ({@link Firebreaks#landscape()}): os focos que caem na via acendem
     * o mato do lado. O resto (focos, tempo, área observada) é o mesmo.
     */
    MonthScenario withFirebreaks(Firebreaks firebreaks) {
        return new MonthScenario(month, grid, firebreaks.landscape(), detections, landCover, burned, hourlyWind,
                maxTemperature, minHumidity, rain, waterDeficit, areaWeather, firebreaks);
    }

    /** A média vetorial de cada dia nas horas UTC em [{@code fromHour}, {@code toHour}). */
    Weather[] windBetween(int fromHour, int toHour) {
        return windBetween(hourlyWind, month, days(), fromHour, toHour);
    }

    /** A média das velocidades horárias de cada dia (m/s) nas horas UTC em [{@code fromHour}, {@code toHour}). */
    double[] speedBetween(int fromHour, int toHour) {
        return speedBetween(hourlyWind, month, days(), fromHour, toHour);
    }

    /**
     * A média vetorial de cada um dos {@code days} primeiros dias do mês nas horas UTC em [{@code fromHour},
     * {@code toHour}). Com a tarde incompleta no último dia do ERA5 (mês corrente), a conta dá erro.
     */
    static Weather[] windBetween(List<OpenMeteoWind.Hour> hours, YearMonth month, int days, int fromHour, int toHour) {
        return OpenMeteoWind.dailyMeans(hours, month.atDay(1), days, fromHour, toHour);
    }

    /** A média das velocidades horárias de cada um dos {@code days} primeiros dias do mês, na mesma janela. */
    static double[] speedBetween(List<OpenMeteoWind.Hour> hours, YearMonth month, int days, int fromHour,
                                 int toHour) {
        return OpenMeteoWind.dailyMeanSpeeds(hours, month.atDay(1), days, fromHour, toHour);
    }

    /** Careiro no mês pedido; o terreno usa a tabela de combustível sem fator de seca: a umidade vem do tempo. */
    static MonthScenario careiro(YearMonth month) throws IOException {
        return load(MapArea.CAREIRO, month);
    }

    /** O quadro pedido no mês; o tempo do ERA5 é sempre o do ponto de Careiro, onde a propagação foi calibrada. */
    static MonthScenario load(MapArea mapArea, YearMonth month) throws IOException {
        GeoGrid grid = mapArea.grid;
        // as classes e o relevo prontos no cache binário (fase 33): sem descomprimir o WorldCover nem os PNGs
        java.nio.file.Path cache = BinaryCache.dir("camadas");
        String name = mapArea.name().toLowerCase(java.util.Locale.ROOT);
        byte[] classes = RealLandscape.classes(grid, name, WorldCover.sourceKey(grid, 1), cache,
                () -> WorldCover.forGrid(grid));
        float[] elevations = RealLandscape.elevations(grid, name, "terrarium z13", cache,
                () -> new TerrariumElevation(CachedHttpTiles.terrarium(), 13));
        Landscape landscape = RealLandscape.build(grid, elevations, classes, FuelTable.worldCover());
        return load(mapArea, month, landscape, classes);
    }

    /**
     * O mês num quadro já montado: reaproveita o relevo e a cobertura, que não mudam de um mês para o outro (a janela
     * troca de mês sem montar o terreno de novo).
     */
    static MonthScenario load(MapArea mapArea, YearMonth month, Landscape landscape, byte[] classes)
            throws IOException {
        GeoGrid grid = mapArea.grid;
        List<FireDetection> detections = InpeFocos.read(InpeFocos.monthlyBrazil(month), grid, InpeFocos.viirs())
                .stream()
                .sorted(Comparator.comparing(FireDetection::timeUtc))
                .toList();
        LocalDate first = month.atDay(1);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (noDayToRequest(month, today)) {
            throw new IllegalStateException("o ERA5 ainda não tem nenhum dia de " + month);
        }
        // o ERA5 chega com uns 5 dias de atraso: o mês vai até o último dia publicado e fica parcial enquanto não tiver
        // todos, no mês corrente e no que acabou há poucos dias (na virada, a janela caía; fase 35)
        List<OpenMeteoDaily.Day> daily = OpenMeteoDaily.daily(RealScenario.CAREIRO_LATITUDE,
                RealScenario.CAREIRO_LONGITUDE, first, lastRequested(month, today));
        int days = contiguousDays(daily, first);
        if (days == 0) {
            throw new IllegalStateException("o ERA5 ainda não tem nenhum dia de " + month);
        }
        boolean partial = !complete(month, days);
        if (partial && overdue(month, today)) {
            throw new IllegalStateException("o ERA5 devolveu " + days + " de " + month.lengthOfMonth() + " dias de "
                    + month);
        }
        LocalDate last = first.plusDays(days - 1);
        daily = daily.subList(0, days);
        List<OpenMeteoWind.Hour> hours = OpenMeteoWind.hourly(RealScenario.CAREIRO_LATITUDE,
                RealScenario.CAREIRO_LONGITUDE, first, last);
        // o déficit acumula desde janeiro, no fim da estação chuvosa, quando o solo está cheio
        List<OpenMeteoDaily.Day> sinceJanuary = OpenMeteoDaily.daily(RealScenario.CAREIRO_LATITUDE,
                RealScenario.CAREIRO_LONGITUDE, LocalDate.of(month.getYear(), 1, 1), last);
        if (!sinceJanuaryCovers(sinceJanuary, days, first)) {
            throw new IllegalStateException("o ERA5 desde janeiro tem dias faltando antes de " + month);
        }
        double[] deficit = WaterDeficit.daily(sinceJanuary.stream()
                .mapToDouble(OpenMeteoDaily.Day::precipitationMillimeters).toArray(), 0);
        // 3 x 3 pontos a 0,25 grau (o espaçamento do ERA5), com Careiro no centro
        double[][][] area = new double[3][9][];
        for (int k = 0; k < 9; k++) {
            List<OpenMeteoDaily.Day> point = k == 4 ? daily : OpenMeteoDaily.daily(
                    RealScenario.CAREIRO_LATITUDE + 0.25 * (k / 3 - 1), RealScenario.CAREIRO_LONGITUDE
                            + 0.25 * (k % 3 - 1), first, last);
            if (point.size() < days) {
                throw new IllegalStateException("o ERA5 devolveu " + point.size() + " de " + days + " dias");
            }
            point = point.subList(0, days);
            area[0][k] = point.stream().mapToDouble(OpenMeteoDaily.Day::maxTemperature).toArray();
            area[1][k] = point.stream().mapToDouble(OpenMeteoDaily.Day::minHumidity).toArray();
            area[2][k] = point.stream().mapToDouble(OpenMeteoDaily.Day::precipitationMillimeters).toArray();
        }
        // o AQ1km de um mês só sai semanas depois que ele acaba
        LandCoverRaster burned = partial ? null : InpeBurnedArea.forGridIfPublished(grid, month);
        return new MonthScenario(month, grid, landscape, detections, classes, burned, List.copyOf(hours),
                daily.stream().mapToDouble(OpenMeteoDaily.Day::maxTemperature).toArray(),
                daily.stream().mapToDouble(OpenMeteoDaily.Day::minHumidity).toArray(),
                daily.stream().mapToDouble(OpenMeteoDaily.Day::precipitationMillimeters).toArray(),
                Arrays.copyOfRange(deficit, deficit.length - days, deficit.length), area, null);
    }

    int days() {
        return dailyWind.length;
    }

    /**
     * Se o mês está incompleto: o tempo vai só até o último dia do ERA5, ou o AQ1km ainda não saiu (no mês corrente e
     * nos primeiros dias, ou semanas, depois dele).
     */
    boolean partial() {
        return burned == null;
    }

    /** O último dia a pedir ao ERA5: o fim do mês, ou ontem (UTC) se o mês ainda não acabou antes disso. */
    static LocalDate lastRequested(YearMonth month, LocalDate todayUtc) {
        LocalDate yesterday = todayUtc.minusDays(1);
        return month.atEndOfMonth().isBefore(yesterday) ? month.atEndOfMonth() : yesterday;
    }

    /** Se o ERA5 tem todos os dias do mês. */
    static boolean complete(YearMonth month, int days) {
        return days == month.lengthOfMonth();
    }

    /** O AQ1km, ou um erro com mensagem se ele ainda não saiu (nulo desde a fase 35): as rodadas de calibração precisam dele. */
    static LandCoverRaster requireBurned(LandCoverRaster burned, YearMonth month) {
        if (burned == null) {
            throw new IllegalStateException("o AQ1km de " + month + " ainda não saiu (o INPE publica semanas depois do "
                    + "mês), e esta rodada precisa dele");
        }
        return burned;
    }

    /** No dia 1 do mês (UTC), ontem é antes dele: não há dia a pedir ao ERA5. */
    static boolean noDayToRequest(YearMonth month, LocalDate todayUtc) {
        return lastRequested(month, todayUtc).isBefore(month.atDay(1));
    }

    /** Se a série desde janeiro tem pelo menos os {@code days} dias do mês, com o dia 1 no lugar certo. */
    static boolean sinceJanuaryCovers(List<OpenMeteoDaily.Day> sinceJanuary, int days, LocalDate first) {
        return sinceJanuary.size() >= days && sinceJanuary.get(sinceJanuary.size() - days).date().equals(first);
    }

    /** Se o mês acabou há mais tempo do que o atraso do ERA5: aí faltar dia é erro, não mês parcial. */
    static boolean overdue(YearMonth month, LocalDate todayUtc) {
        return month.atEndOfMonth().isBefore(todayUtc.minusDays(OpenMeteoDaily.RECENT_DAYS));
    }

    /** Último dia com tempo, o da virada final do replay. */
    LocalDate lastDay() {
        return month.atDay(days());
    }

    /** Quantos dias seguidos, a partir de {@code first}, o ERA5 devolveu. */
    static int contiguousDays(List<OpenMeteoDaily.Day> daily, LocalDate first) {
        int days = 0;
        while (days < daily.size() && daily.get(days).date().equals(first.plusDays(days))) {
            days++;
        }
        return days;
    }

    /**
     * Replay com tempo diário: a cada dia, troca vento e umidade, acende as células dos focos do dia e dá N passos.
     * Roda no motor paralelo da CPU, que dá o mesmo resultado da GPU e aceita parâmetros novos a cada rodada.
     */
    byte[] replay(SpreadParameters params, float[] moistureFactors, int stepsPerDay, long seed) {
        return run(params, moistureFactors, stepsPerDay, seed, this::detectionCells);
    }

    /** Células ({@code y * largura + x}) dos focos VIIRS do dia (0 = primeiro do mês), pela data UTC. */
    int[] detectionCells(int day) {
        return detectionCells(detections, month.atDay(day + 1), grid, firebreaks);
    }

    /**
     * Células dos focos da data (UTC) que caem na grade. Com aceiro, o foco que cai numa célula de via acende a
     * célula livre mais perto ({@link Firebreaks#ignitionCell}); sem aceiro ({@code null}), a célula do foco.
     */
    static int[] detectionCells(List<FireDetection> detections, LocalDate date, GeoGrid grid, Firebreaks firebreaks) {
        return detections.stream()
                .filter(f -> f.timeUtc().toLocalDate().equals(date))
                .mapToInt(f -> firebreaks != null ? firebreaks.ignitionCell(f.latitude(), f.longitude())
                        : grid.cellOf(f.latitude(), f.longitude()).map(c -> c.y() * grid.width() + c.x()).orElse(-1))
                .filter(cell -> cell >= 0)
                .toArray();
    }

    /**
     * Previsão sem os focos do mês: a cada dia, acende em média {@code expectedIgnitions[d]} células sorteadas pelo
     * {@code sampler}. A semente do sorteio é separada da semente da propagação.
     */
    byte[] forecast(SpreadParameters params, float[] moistureFactors, int stepsPerDay, long seed,
                    double[] expectedIgnitions, IgnitionSampler sampler, long samplingSeed) {
        SplittableRandom rng = new SplittableRandom(samplingSeed);
        return run(params, moistureFactors, stepsPerDay, seed, d -> {
            int[] cells = new int[IgnitionSampler.count(expectedIgnitions[d], rng)];
            for (int k = 0; k < cells.length; k++) {
                cells[k] = sampler.sample(rng);
            }
            return cells;
        });
    }

    /** O laço diário ({@link MonthPlayback}): troca vento e umidade, acende as células do dia e dá N passos. */
    private byte[] run(SpreadParameters params, float[] moistureFactors, int stepsPerDay, long seed,
                       IntFunction<int[]> ignitionsOfDay) {
        FireSimulation engine = CpuFireEngine.parallel(landscape, dailyWind[0], params, seed);
        MonthPlayback playback = new MonthPlayback(engine, grid.width(), dailyWind, moistureFactors, stepsPerDay,
                ignitionsOfDay);
        while (playback.step()) {
            // o mês inteiro
        }
        return engine.snapshot();
    }

    /** Focos VIIRS de cada dia do mês que passam no filtro, pela data UTC, como no replay. */
    int[] detectionsPerDay(Predicate<FireDetection> filter) {
        int[] counts = new int[days()];
        for (FireDetection f : detections) {
            LocalDate day = f.timeUtc().toLocalDate();
            if (YearMonth.from(day).equals(month) && filter.test(f)) {
                counts[day.getDayOfMonth() - 1]++;
            }
        }
        return counts;
    }

    /** 1 onde a célula pode pegar fogo (sem barreira e com combustível), 0 no resto: a máscara dos sorteios. */
    double[] burnable() {
        byte[] initial = landscape.initialState();
        double[] mask = new double[initial.length];
        for (int i = 0; i < mask.length; i++) {
            mask[i] = initial[i] != CellState.NON_BURNABLE && landscape.fuel(i) > 0 ? 1 : 0;
        }
        return mask;
    }

    float[] moistureFactors(FuelMoistureModel model) {
        return model.dailyFactors(maxTemperature, minHumidity, rain, waterDeficit);
    }

    /** Fator de umidade com a chuva efetiva: a de cada dia menos a interceptação da copa (FFMC: 0,5 mm). */
    float[] effectiveRainFactors(FuelMoistureModel model, double interceptionMillimeters) {
        return model.dailyFactors(maxTemperature, minHumidity,
                FuelMoistureModel.effectiveRain(rain, interceptionMillimeters), waterDeficit);
    }

    /** Fator de umidade da área de 3 x 3 pontos do ERA5: a média dos fatores de cada ponto ({@code meanDailyFactors}). */
    float[] areaMoistureFactors(FuelMoistureModel model) {
        return model.meanDailyFactors(areaWeather[0], areaWeather[1], areaWeather[2]);
    }

    /** Referência sem simulação: queimou todo pixel do AQ1km que teve pelo menos um foco no mês. */
    byte[] pixelsWithDetections() {
        LandCoverRaster burned = requireBurned(this.burned, month);
        // um boolean por pixel do AQ1km, em vez de um Integer por célula no contains de um HashSet
        boolean[] withDetection = new boolean[burned.pixelCount()];
        for (FireDetection f : detections) {
            int pixel = burned.pixelAt(f.latitude(), f.longitude());
            if (pixel >= 0) {
                withDetection[pixel] = true;
            }
        }
        byte[] state = new byte[grid.width() * grid.height()];
        for (int y = 0; y < grid.height(); y++) {
            for (int x = 0; x < grid.width(); x++) {
                int pixel = burned.pixelAt(grid.latitudeOf(y), grid.longitudeOf(x));
                if (pixel >= 0 && withDetection[pixel]) {
                    state[y * grid.width() + x] = CellState.BURNED;
                }
            }
        }
        return state;
    }
}
