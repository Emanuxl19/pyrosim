package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * O que dá para contar de um mês real, para os painéis da janela: focos por dia, pico, dia mais seco, chuva, vento,
 * focos perto de Manaus, municípios com mais focos e a maior potência radiativa (FRP). Os dias são os do UTC, como no
 * replay.
 */
final class MonthInsights {

    /** Manaus fica em UTC−4 o ano todo. */
    private static final int MANAUS_UTC_OFFSET_HOURS = -4;
    private static final double NEAR_MANAUS_KM = 25;
    private static final double RAINY_DAY_MM = 1;
    private static final Locale PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private static final String[] COMPASS = {"N", "NE", "L", "SE", "S", "SO", "O", "NO"};
    private static final Set<String> CONNECTORS = Set.of("da", "de", "do", "das", "dos", "e");

    private final YearMonth month;
    private final int[] perDay;
    private final int[] cumulative;
    private final int peakDay;
    private final int driestDay;
    private final double driestHumidity;
    private final double rainTotal;
    private final int rainyDays;
    private final int nearManaus;
    private final List<Map.Entry<String, Integer>> topMunicipalities;
    private final FireDetection strongest;
    private final double medianFrp;
    private final int insideBox;
    private final boolean hasBox;

    private MonthInsights(YearMonth month, int[] perDay, int[] cumulative, int peakDay, int driestDay,
                          double driestHumidity, double rainTotal, int rainyDays, int nearManaus,
                          List<Map.Entry<String, Integer>> topMunicipalities, FireDetection strongest, double medianFrp,
                          int insideBox, boolean hasBox) {
        this.month = month;
        this.perDay = perDay;
        this.cumulative = cumulative;
        this.peakDay = peakDay;
        this.driestDay = driestDay;
        this.driestHumidity = driestHumidity;
        this.rainTotal = rainTotal;
        this.rainyDays = rainyDays;
        this.nearManaus = nearManaus;
        this.topMunicipalities = topMunicipalities;
        this.strongest = strongest;
        this.medianFrp = medianFrp;
        this.insideBox = insideBox;
        this.hasBox = hasBox;
    }

    static MonthInsights of(MonthScenario s, GeoGrid box) {
        return of(s.month, s.detections, s.dailyWind, s.maxTemperature, s.minHumidity, s.rain, box);
    }

    /**
     * @param box caixa para contar os focos de dentro (o quadro de Careiro no de Manaus); {@code null} se não houver
     */
    static MonthInsights of(YearMonth month, List<FireDetection> detections, Weather[] wind, double[] maxTemperature,
                            double[] minHumidity, double[] rain, GeoGrid box) {
        int days = month.lengthOfMonth();
        int[] perDay = new int[days];
        Map<String, Integer> byMunicipality = new HashMap<>();
        List<Float> frps = new ArrayList<>();
        FireDetection strongest = null;
        int nearManaus = 0;
        int insideBox = 0;
        for (FireDetection f : detections) {
            LocalDate day = f.timeUtc().toLocalDate();
            if (!YearMonth.from(day).equals(month)) {
                continue;
            }
            perDay[day.getDayOfMonth() - 1]++;
            if (!f.municipality().isBlank()) {
                byMunicipality.merge(f.municipality(), 1, Integer::sum);
            }
            if (f.frp() != null) {
                frps.add(f.frp());
                if (strongest == null || f.frp() > strongest.frp()) {
                    strongest = f;
                }
            }
            if (MapPlaces.distanceKm(f.latitude(), f.longitude(), MapPlaces.MANAUS.latitude(),
                    MapPlaces.MANAUS.longitude()) <= NEAR_MANAUS_KM) {
                nearManaus++;
            }
            if (box != null && f.latitude() >= box.south() && f.latitude() < box.north()
                    && f.longitude() >= box.west() && f.longitude() < box.east()) {
                insideBox++;
            }
        }
        int[] cumulative = new int[days];
        int peakDay = 0;
        for (int d = 0; d < days; d++) {
            cumulative[d] = perDay[d] + (d > 0 ? cumulative[d - 1] : 0);
            if (perDay[d] > perDay[peakDay]) {
                peakDay = d;
            }
        }
        int driestDay = 0;
        double rainTotal = 0;
        int rainyDays = 0;
        // no mês corrente, o tempo vai só até o último dia do ERA5; os focos, até hoje
        for (int d = 0; d < Math.min(days, minHumidity.length); d++) {
            if (minHumidity[d] < minHumidity[driestDay]) {
                driestDay = d;
            }
            rainTotal += rain[d];
            rainyDays += rain[d] >= RAINY_DAY_MM ? 1 : 0;
        }
        List<Map.Entry<String, Integer>> top = byMunicipality.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(3)
                .map(e -> Map.entry(e.getKey(), e.getValue()))
                .toList();
        frps.sort(Comparator.naturalOrder());
        double median = frps.isEmpty() ? Double.NaN
                : frps.size() % 2 == 1 ? frps.get(frps.size() / 2)
                : (frps.get(frps.size() / 2 - 1) + frps.get(frps.size() / 2)) / 2.0;
        return new MonthInsights(month, perDay, cumulative, peakDay, driestDay, minHumidity[driestDay],
                Math.round(rainTotal * 10) / 10.0, rainyDays, nearManaus, top, strongest, median, insideBox,
                box != null);
    }

    int[] perDay() {
        return perDay.clone();
    }

    int[] cumulative() {
        return cumulative.clone();
    }

    int total() {
        return cumulative.length == 0 ? 0 : cumulative[cumulative.length - 1];
    }

    /** Último dia (0 = primeiro) com algum foco; −1 se o mês não teve foco. */
    int lastDetectionDay() {
        for (int d = perDay.length - 1; d >= 0; d--) {
            if (perDay[d] > 0) {
                return d;
            }
        }
        return -1;
    }

    int peakDay() {
        return peakDay;
    }

    int driestDay() {
        return driestDay;
    }

    double rainTotal() {
        return rainTotal;
    }

    int rainyDays() {
        return rainyDays;
    }

    int nearManaus() {
        return nearManaus;
    }

    List<Map.Entry<String, Integer>> topMunicipalities() {
        return topMunicipalities;
    }

    FireDetection strongest() {
        return strongest;
    }

    double medianFrp() {
        return medianFrp;
    }

    int insideBox() {
        return insideBox;
    }

    /** Frases curtas para o painel de destaques. */
    List<String> highlights() {
        List<String> lines = new ArrayList<>();
        int total = total();
        if (total > 0) {
            lines.add(String.format(PT_BR, "Pico: %s, com %s focos (%d%% do mês)", day(peakDay),
                    number(perDay[peakDay]), Math.round(100.0 * perDay[peakDay] / total)));
        }
        lines.add(String.format(PT_BR, "Dia mais seco: %s (umidade mínima de %.0f%%)", day(driestDay),
                driestHumidity));
        lines.add(String.format(PT_BR, "Chuva no mês: %.0f mm em %d dia(s)", rainTotal, rainyDays));
        if (total > 0) {
            lines.add(String.format(PT_BR, "A até %.0f km do centro de Manaus: %s focos", NEAR_MANAUS_KM,
                    number(nearManaus)));
            if (hasBox) {
                lines.add(String.format(PT_BR, "No quadro de Careiro: %d%% dos focos",
                        Math.round(100.0 * insideBox / total)));
            }
        }
        if (!topMunicipalities.isEmpty()) {
            StringBuilder line = new StringBuilder("Mais focos: ");
            for (int i = 0; i < topMunicipalities.size(); i++) {
                var e = topMunicipalities.get(i);
                line.append(i > 0 ? ", " : "").append(titleCase(e.getKey())).append(" (").append(number(e.getValue()))
                        .append(')');
            }
            lines.add(line.toString());
        }
        if (strongest != null) {
            lines.add(String.format(PT_BR, "Maior FRP: %.1f MW em %s, %s", strongest.frp(),
                    strongest.timeUtc().format(DAY), titleCase(strongest.municipality())));
        }
        return lines;
    }

    /** Dia do mês (0 = primeiro) como {@code dd/MM}. */
    String day(int day) {
        return month.atDay(day + 1).format(DAY);
    }

    /** De onde o vento vem (rosa de 8 pontos, L e O em português) e a velocidade em km/h; abaixo de 1 km/h, calmo. */
    static String windText(Weather w) {
        double kmh = Math.hypot(w.windX(), w.windY()) * 3.6;
        if (kmh < 1) {
            return "calmo";
        }
        // o Weather guarda para onde o vento sopra; o vento "de" algum lugar é o contrário
        double toward = Math.toDegrees(Math.atan2(w.windX(), w.windY()));
        double from = (toward + 180 + 360) % 360;
        return "de " + COMPASS[(int) Math.round(from / 45) % 8] + ", " + Math.round(kmh) + " km/h";
    }

    /** Hora de Manaus (UTC−4) de um horário UTC, como {@code dd/MM HH:mm}. */
    static String localTime(LocalDateTime utc) {
        return utc.plusHours(MANAUS_UTC_OFFSET_HOURS).format(DAY_TIME);
    }

    /** {@code CAREIRO DA VARZEA} vira {@code Careiro da Varzea}. */
    static String titleCase(String name) {
        StringBuilder out = new StringBuilder();
        for (String word : name.toLowerCase(PT_BR).split(" ")) {
            if (word.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(CONNECTORS.contains(word) && !out.isEmpty() ? word
                    : Character.toUpperCase(word.charAt(0)) + word.substring(1));
        }
        return out.toString();
    }

    /** Número inteiro com o ponto de milhar do português. */
    static String number(long value) {
        return String.format(PT_BR, "%,d", value);
    }
}
