package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Os focos VIIRS como fontes de fumaça: cada detecção solta um puff de PM2.5 na hora e no ponto dela, com a massa de
 * uma hora de queima no FRP medido. A energia radiativa vira combustível queimado (0,368 kg/MJ, Wooster et al., 2005)
 * e o combustível vira PM2.5 (9,1 g/kg, floresta tropical, Andreae, 2019). Quantas horas de queima cada detecção
 * representa não se sabe: a escala ajustada aos dados é esse número de horas.
 */
final class SmokeSources {

    /** Gramas de PM2.5 por MJ de energia radiativa do fogo. */
    static final double GRAMS_PER_MJ = 0.368 * 9.1;
    /** Etiquetas: o setor visto de Manaus (8) vezes a faixa de distância ({@link FarMapRun#BANDS}). */
    static final int TAGS = FociCompass.SECTORS.length * FarMapRun.BANDS.length;

    /** Um puff a soltar: segundos desde o início, posição, massa em gramas e etiqueta de origem. */
    record Release(double seconds, double latitude, double longitude, double grams, int tag) {
    }

    private SmokeSources() {
    }

    /** Os puffs dos focos a partir de {@code start} (UTC), em ordem de hora; foco sem FRP usa a mediana do período. */
    static List<Release> of(List<FireDetection> detections, LocalDateTime start) {
        List<FireDetection> kept = detections.stream().filter(f -> !f.timeUtc().isBefore(start))
                .sorted(Comparator.comparing(FireDetection::timeUtc)).toList();
        double median = median(kept);
        List<Release> releases = new ArrayList<>(kept.size());
        for (FireDetection f : kept) {
            double frp = f.frp() != null ? f.frp().doubleValue() : median;
            releases.add(new Release(Duration.between(start, f.timeUtc()).toSeconds(), f.latitude(), f.longitude(),
                    GRAMS_PER_MJ * frp * 3600, tag(f.latitude(), f.longitude())));
        }
        return releases;
    }

    /**
     * O peso do ciclo do dia na hora local de Manaus (UTC − 4): pico às 15 h, largura de 3 h e piso de 0,1. A forma foi
     * fixada antes de rodar, sem ajuste aos dados (fase 30, candidato c).
     */
    static double diurnalWeight(double localHour) {
        return 0.1 + Math.exp(-(localHour - 15) * (localHour - 15) / 18);
    }

    /**
     * A queima pelo ciclo do dia: cada puff de {@link #of} (1 hora de queima no FRP da passagem do satélite) vira 4
     * puffs, na hora dele e 6, 12 e 18 h depois, cada um com 6 horas de queima vezes w(hora do puff) / w(hora da
     * passagem). Os segundos contam da meia-noite UTC, como em {@link #of}. Sai em ordem de hora.
     */
    static List<Release> diurnal(List<Release> releases) {
        List<Release> spread = new ArrayList<>(releases.size() * 4);
        for (Release r : releases) {
            double atPass = diurnalWeight(localHour(r.seconds()));
            for (int k = 0; k < 4; k++) {
                double t = r.seconds() + k * 6 * 3600.0;
                spread.add(new Release(t, r.latitude(), r.longitude(),
                        r.grams() * 6 * diurnalWeight(localHour(t)) / atPass, r.tag()));
            }
        }
        spread.sort(Comparator.comparingDouble(Release::seconds));
        return spread;
    }

    private static double localHour(double secondsFromUtcMidnight) {
        double utc = secondsFromUtcMidnight / 3600 % 24;
        return ((utc - 4) % 24 + 24) % 24;
    }

    private static double median(List<FireDetection> detections) {
        double[] frp = detections.stream().filter(f -> f.frp() != null).mapToDouble(FireDetection::frp).sorted()
                .toArray();
        if (frp.length == 0) {
            return 0;
        }
        return frp.length % 2 == 1 ? frp[frp.length / 2] : (frp[frp.length / 2 - 1] + frp[frp.length / 2]) / 2;
    }

    /** A etiqueta do ponto: setor × faixas + faixa. */
    static int tag(double latitude, double longitude) {
        double km = MapPlaces.distanceKm(latitude, longitude, MapPlaces.MANAUS.latitude(), MapPlaces.MANAUS.longitude());
        return FociCompass.sectorIndex(latitude, longitude) * FarMapRun.BANDS.length + FarMapRun.band(km);
    }

    static String sector(int tag) {
        return FociCompass.SECTORS[tag / FarMapRun.BANDS.length];
    }

    static int band(int tag) {
        return tag % FarMapRun.BANDS.length;
    }
}
