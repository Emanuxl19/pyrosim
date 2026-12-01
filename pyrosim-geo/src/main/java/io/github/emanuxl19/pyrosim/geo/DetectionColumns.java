package io.github.emanuxl19.pyrosim.geo;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.RandomAccess;

/**
 * Focos em colunas (fase 36): os 176 mil focos do anel de 2.000 km, como objetos, ocupavam uns 30 MB do heap (cada um com
 * um {@code LocalDateTime} e até três {@code Float}); em colunas, uns 50 bytes cada. É uma lista de leitura: {@link #get}
 * monta o foco quando pedido, igual ao de origem; os pontos quentes leem pelos acessores, sem montar objeto. Uma
 * {@link #view} mostra parte dos focos sem copiar as colunas.
 * <p>
 * Um {@code Float} que valia NaN volta como {@code null}, como no cache binário da fase 33 (os arquivos do INPE não
 * trazem NaN).
 */
public final class DetectionColumns extends AbstractList<FireDetection> implements RandomAccess {

    private final double[] latitude;
    private final double[] longitude;
    private final long[] seconds;
    private final int[] nanos;
    private final float[] frp;
    private final float[] daysWithoutRain;
    private final float[] fireRisk;
    /** Índices em {@link #texts}; −1 para texto nulo. */
    private final int[] satellite;
    private final int[] municipality;
    private final int[] country;
    private final String[] texts;
    private final int brazil;
    /** As linhas das colunas que esta lista mostra, numa {@link #view}; nulo, todas, na ordem. */
    private final int[] rows;

    private DetectionColumns(int size, String[] texts) {
        this.latitude = new double[size];
        this.longitude = new double[size];
        this.seconds = new long[size];
        this.nanos = new int[size];
        this.frp = new float[size];
        this.daysWithoutRain = new float[size];
        this.fireRisk = new float[size];
        this.satellite = new int[size];
        this.municipality = new int[size];
        this.country = new int[size];
        this.texts = texts;
        this.brazil = indexOf(texts, FireDetection.BRAZIL);
        this.rows = null;
    }

    private DetectionColumns(DetectionColumns source, int[] rows) {
        this.latitude = source.latitude;
        this.longitude = source.longitude;
        this.seconds = source.seconds;
        this.nanos = source.nanos;
        this.frp = source.frp;
        this.daysWithoutRain = source.daysWithoutRain;
        this.fireRisk = source.fireRisk;
        this.satellite = source.satellite;
        this.municipality = source.municipality;
        this.country = source.country;
        this.texts = source.texts;
        this.brazil = source.brazil;
        this.rows = rows;
    }

    /** As colunas dos focos; uma lista que já é de colunas volta como está. */
    public static DetectionColumns of(List<FireDetection> detections) {
        if (detections instanceof DetectionColumns columns) {
            return columns;
        }
        Map<String, Integer> table = new HashMap<>();
        List<String> texts = new ArrayList<>();
        int n = detections.size();
        int[] satellite = new int[n];
        int[] municipality = new int[n];
        int[] country = new int[n];
        for (int i = 0; i < n; i++) {
            FireDetection f = detections.get(i);
            satellite[i] = intern(table, texts, f.satellite());
            municipality[i] = intern(table, texts, f.municipality());
            country[i] = intern(table, texts, f.country());
        }
        DetectionColumns c = new DetectionColumns(n, texts.toArray(String[]::new));
        for (int i = 0; i < n; i++) {
            FireDetection f = detections.get(i);
            c.latitude[i] = f.latitude();
            c.longitude[i] = f.longitude();
            c.seconds[i] = f.timeUtc().toEpochSecond(ZoneOffset.UTC);
            c.nanos[i] = f.timeUtc().getNano();
            c.frp[i] = orNaN(f.frp());
            c.daysWithoutRain[i] = orNaN(f.daysWithoutRain());
            c.fireRisk[i] = orNaN(f.fireRisk());
        }
        System.arraycopy(satellite, 0, c.satellite, 0, n);
        System.arraycopy(municipality, 0, c.municipality, 0, n);
        System.arraycopy(country, 0, c.country, 0, n);
        return c;
    }

    /**
     * As colunas prontas do cache binário dos focos (fase 33), sem copiar e sem montar objeto. Os índices dos textos têm
     * de caber na tabela, senão {@link IndexOutOfBoundsException} (o cache estragado é refeito); os textos são
     * internados, como o país na leitura do CSV.
     */
    static DetectionColumns fromCache(double[] latitude, double[] longitude, long[] seconds, int[] satellite,
                                      int[] municipality, int[] country, float[] frp, float[] daysWithoutRain,
                                      float[] fireRisk, String[] texts) {
        int n = latitude.length;
        if (longitude.length != n || seconds.length != n || satellite.length != n || municipality.length != n
                || country.length != n || frp.length != n || daysWithoutRain.length != n || fireRisk.length != n) {
            throw new IllegalArgumentException("colunas de tamanhos diferentes no cache dos focos");
        }
        for (int[] column : new int[][] {satellite, municipality, country}) {
            for (int index : column) {
                if (index < 0 || index >= texts.length) {
                    throw new IndexOutOfBoundsException("texto " + index + " de " + texts.length);
                }
            }
        }
        String[] interned = new String[texts.length];
        for (int k = 0; k < texts.length; k++) {
            interned[k] = texts[k].intern();
        }
        return new DetectionColumns(latitude, longitude, seconds, new int[n], frp, daysWithoutRain, fireRisk, satellite,
                municipality, country, interned);
    }

    private DetectionColumns(double[] latitude, double[] longitude, long[] seconds, int[] nanos, float[] frp,
                             float[] daysWithoutRain, float[] fireRisk, int[] satellite, int[] municipality,
                             int[] country, String[] texts) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.seconds = seconds;
        this.nanos = nanos;
        this.frp = frp;
        this.daysWithoutRain = daysWithoutRain;
        this.fireRisk = fireRisk;
        this.satellite = satellite;
        this.municipality = municipality;
        this.country = country;
        this.texts = texts;
        this.brazil = indexOf(texts, FireDetection.BRAZIL);
        this.rows = null;
    }

    /**
     * Os mesmos focos em ordem de hora, numa {@link #view} (sem copiar as colunas), como o {@code sort} de uma lista pela
     * hora: estável entre horas iguais, com os nanos desempatando.
     */
    public DetectionColumns sortedByTime() {
        int n = size();
        boolean wholeSeconds = true;
        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            int r = row(i);
            wholeSeconds &= nanos[r] == 0;
            min = Math.min(min, seconds[r]);
            max = Math.max(max, seconds[r]);
        }
        int[] order = new int[n];
        if (n > 0 && wholeSeconds && n <= 1 << 20 && max - min < 1L << 42) {
            // a hora e a posição numa chave só: o sort de long[] sai estável pela posição, sem Integer nem comparador
            long[] keys = new long[n];
            for (int i = 0; i < n; i++) {
                keys[i] = (seconds[row(i)] - min) << 20 | i;
            }
            java.util.Arrays.sort(keys);
            for (int k = 0; k < n; k++) {
                order[k] = (int) (keys[k] & 0xFFFFF);
            }
        } else {
            Integer[] boxed = new Integer[n];
            for (int i = 0; i < n; i++) {
                boxed[i] = i;
            }
            java.util.Arrays.sort(boxed, java.util.Comparator.<Integer>comparingLong(i -> seconds[row(i)])
                    .thenComparingInt(i -> nanos[row(i)]));
            for (int k = 0; k < n; k++) {
                order[k] = boxed[k];
            }
        }
        return view(order);
    }

    /** Os focos {@code indices} desta lista, nessa ordem, sem copiar as colunas (um {@code int} por foco). */
    public DetectionColumns view(int[] indices) {
        int[] composed = new int[indices.length];
        for (int k = 0; k < indices.length; k++) {
            composed[k] = row(indices[k]);
        }
        return new DetectionColumns(this, composed);
    }

    /** Os focos {@code indices}, nessa ordem, em colunas próprias, com a mesma tabela de textos. */
    public DetectionColumns subset(int[] indices) {
        DetectionColumns c = new DetectionColumns(indices.length, texts);
        for (int k = 0; k < indices.length; k++) {
            c.copyFrom(k, this, indices[k], null);
        }
        return c;
    }

    /** Os focos de {@code a} e depois os de {@code b}, em colunas próprias. */
    public static DetectionColumns concat(DetectionColumns a, DetectionColumns b) {
        Map<String, Integer> table = new HashMap<>();
        List<String> texts = new ArrayList<>();
        int[] fromA = remap(a.texts, table, texts);
        int[] fromB = remap(b.texts, table, texts);
        DetectionColumns c = new DetectionColumns(a.size() + b.size(), texts.toArray(String[]::new));
        for (int i = 0; i < a.size(); i++) {
            c.copyFrom(i, a, i, fromA);
        }
        for (int i = 0; i < b.size(); i++) {
            c.copyFrom(a.size() + i, b, i, fromB);
        }
        return c;
    }

    @Override
    public FireDetection get(int i) {
        int r = row(i);
        return new FireDetection(latitude[r], longitude[r], LocalDateTime.ofEpochSecond(seconds[r], nanos[r],
                ZoneOffset.UTC), text(satellite[r]), text(municipality[r]), orNull(frp[r]), orNull(daysWithoutRain[r]),
                orNull(fireRisk[r]), text(country[r]));
    }

    @Override
    public int size() {
        return rows == null ? latitude.length : rows.length;
    }

    public double latitude(int i) {
        return latitude[row(i)];
    }

    public double longitude(int i) {
        return longitude[row(i)];
    }

    /** O instante do foco em segundos UTC desde 1970. */
    public long epochSecond(int i) {
        return seconds[row(i)];
    }

    /** O mesmo de {@link FireDetection#outsideBrazil()}, sem montar o foco. */
    public boolean outsideBrazil(int i) {
        return country[row(i)] != brazil;
    }

    private int row(int i) {
        if (rows == null) {
            if (i < 0 || i >= latitude.length) {
                throw new IndexOutOfBoundsException("foco " + i + " de " + latitude.length);
            }
            return i;
        }
        return rows[i];
    }

    private void copyFrom(int to, DetectionColumns from, int i, int[] textMap) {
        int r = from.row(i);
        latitude[to] = from.latitude[r];
        longitude[to] = from.longitude[r];
        seconds[to] = from.seconds[r];
        nanos[to] = from.nanos[r];
        frp[to] = from.frp[r];
        daysWithoutRain[to] = from.daysWithoutRain[r];
        fireRisk[to] = from.fireRisk[r];
        satellite[to] = map(textMap, from.satellite[r]);
        municipality[to] = map(textMap, from.municipality[r]);
        country[to] = map(textMap, from.country[r]);
    }

    private static int map(int[] textMap, int index) {
        return textMap == null || index < 0 ? index : textMap[index];
    }

    private static int[] remap(String[] from, Map<String, Integer> table, List<String> texts) {
        int[] map = new int[from.length];
        for (int k = 0; k < from.length; k++) {
            map[k] = intern(table, texts, from[k]);
        }
        return map;
    }

    private static int intern(Map<String, Integer> table, List<String> texts, String text) {
        if (text == null) {
            return -1;
        }
        return table.computeIfAbsent(text, t -> {
            texts.add(t);
            return texts.size() - 1;
        });
    }

    private static int indexOf(String[] texts, String text) {
        for (int k = 0; k < texts.length; k++) {
            if (texts[k].equals(text)) {
                return k;
            }
        }
        return -2;
    }

    private String text(int index) {
        return index < 0 ? null : texts[index];
    }

    private static float orNaN(Float value) {
        return value == null ? Float.NaN : value;
    }

    private static Float orNull(float value) {
        return Float.isNaN(value) ? null : value;
    }
}
