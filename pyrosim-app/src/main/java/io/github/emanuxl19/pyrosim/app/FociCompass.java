package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.DetectionColumns;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Para que lado de Manaus ficam os focos, e a que distância: oito setores da rosa dos ventos (N, NE, L, SE, S, SO, O,
 * NO) a partir do centro da cidade, contados por dia para o filtro da janela. Só conta: de onde a fumaça vem depende
 * do vento dos dias, que é a fase 23.
 */
final class FociCompass {

    static final String[] SECTORS = {"N", "NE", "L", "SE", "S", "SO", "O", "NO"};

    /** Quantos focos o setor tem. */
    record Share(String sector, int count) {
    }

    /**
     * Os focos dos dias do filtro.
     *
     * @param sectors  setores com foco, do que tem mais para o que tem menos
     * @param medianKm metade dos focos fica a menos disso de Manaus; NaN sem focos
     */
    record Summary(int total, int outsideBrazil, List<Share> sectors, double medianKm) {

        /** Os três setores com mais focos, com a fração de cada um: "L 60% · NE 30% · N 10%". */
        String describe() {
            if (total == 0) {
                return "sem focos";
            }
            List<String> parts = new ArrayList<>();
            for (Share s : sectors.subList(0, Math.min(3, sectors.size()))) {
                parts.add(String.format(Locale.ROOT, "%s %d%%", s.sector(), Math.round(100.0 * s.count() / total)));
            }
            return String.join(" · ", parts);
        }
    }

    private final int[][] sectorCounts;
    private final int[] outside;
    /** Distância de cada foco a Manaus, por dia. */
    private final float[][] distances;

    FociCompass(List<FireDetection> detections, int days) {
        this(days, DetectionColumns.of(detections));
    }

    /** A bússola de várias partes juntas (o quadro e o anel de longe), sem copiá-las numa lista só (fase 36). */
    FociCompass(int days, DetectionColumns... parts) {
        sectorCounts = new int[days][SECTORS.length];
        outside = new int[days];
        List<List<Float>> perDay = new ArrayList<>();
        for (int d = 0; d < days; d++) {
            perDay.add(new ArrayList<>());
        }
        // pelas colunas (fase 36): os 176 mil focos do anel de longe não viram objetos para a bússola
        for (DetectionColumns columns : parts) {
            for (int i = 0; i < columns.size(); i++) {
                int d = LocalDate.ofEpochDay(Math.floorDiv(columns.epochSecond(i), 86_400L)).getDayOfMonth() - 1;
                if (d >= days) {
                    continue;
                }
                double latitude = columns.latitude(i);
                double longitude = columns.longitude(i);
                sectorCounts[d][sectorIndex(latitude, longitude)]++;
                outside[d] += columns.outsideBrazil(i) ? 1 : 0;
                perDay.get(d).add((float) MapPlaces.distanceKm(latitude, longitude, MapPlaces.MANAUS.latitude(),
                        MapPlaces.MANAUS.longitude()));
            }
        }
        distances = new float[days][];
        for (int d = 0; d < days; d++) {
            List<Float> list = perDay.get(d);
            distances[d] = new float[list.size()];
            for (int i = 0; i < list.size(); i++) {
                distances[d][i] = list.get(i);
            }
        }
    }

    /** O setor do ponto visto de Manaus. */
    static String sector(double latitude, double longitude) {
        return SECTORS[sectorIndex(latitude, longitude)];
    }

    static String sector(FireDetection f) {
        return sector(f.latitude(), f.longitude());
    }

    /** O índice do setor em {@link #SECTORS}. */
    static int sectorIndex(double latitude, double longitude) {
        return (int) Math.floor((bearing(latitude, longitude) + 22.5) / 45) % SECTORS.length;
    }

    /** Rumo do ponto visto de Manaus, em graus a partir do norte no sentido horário, de 0 a 360. */
    static double bearing(double latitude, double longitude) {
        double lat0 = MapPlaces.MANAUS.latitude();
        double lon0 = MapPlaces.MANAUS.longitude();
        double north = (latitude - lat0) * 111_320;
        double east = (longitude - lon0) * 111_320 * Math.cos(Math.toRadians((latitude + lat0) / 2));
        double degrees = Math.toDegrees(Math.atan2(east, north));
        return degrees < 0 ? degrees + 360 : degrees;
    }

    /**
     * Os focos dos dias marcados em {@code shows} (0 = o primeiro do mês). A janela pede a cada quadro: o resumo dos
     * mesmos dias sai guardado, sem ordenar as distâncias de novo (150 mil em novembro de 2026).
     */
    Summary summary(boolean[] shows) {
        if (lastSummary != null && Arrays.equals(shows, lastShows)) {
            return lastSummary;
        }
        lastShows = shows.clone();
        lastSummary = compute(shows);
        return lastSummary;
    }

    private boolean[] lastShows;
    private Summary lastSummary;

    private Summary compute(boolean[] shows) {
        int[] counts = new int[SECTORS.length];
        int total = 0;
        int outsideBrazil = 0;
        int n = 0;
        for (int d = 0; d < sectorCounts.length && d < shows.length; d++) {
            if (shows[d]) {
                n += distances[d].length;
            }
        }
        float[] all = new float[n];
        int k = 0;
        for (int d = 0; d < sectorCounts.length && d < shows.length; d++) {
            if (!shows[d]) {
                continue;
            }
            for (int s = 0; s < SECTORS.length; s++) {
                counts[s] += sectorCounts[d][s];
                total += sectorCounts[d][s];
            }
            outsideBrazil += outside[d];
            System.arraycopy(distances[d], 0, all, k, distances[d].length);
            k += distances[d].length;
        }
        List<Share> shares = new ArrayList<>();
        for (int s = 0; s < SECTORS.length; s++) {
            if (counts[s] > 0) {
                shares.add(new Share(SECTORS[s], counts[s]));
            }
        }
        shares.sort(Comparator.comparingInt(Share::count).reversed());
        Arrays.sort(all);
        double median = all.length == 0 ? Double.NaN
                : all.length % 2 == 1 ? all[all.length / 2] : (all[all.length / 2 - 1] + all[all.length / 2]) / 2.0;
        return new Summary(total, outsideBrazil, List.copyOf(shares), median);
    }
}
