package io.github.emanuxl19.pyrosim.geo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Focos de calor do INPE (BDQueimadas): arquivo mensal do Brasil, em CSV dentro de um ZIP. */
public final class InpeFocos {

    private static final String MONTHLY_URL =
            "https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/mensal/Brasil/focos_mensal_br_%s.zip";
    private static final String SOUTH_AMERICA_URL =
            "https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/mensal/America_Sul/focos_mensal_%s.zip";
    private static final String REFERENCE_URL = "https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/"
            + "anual/Brasil_sat_ref/focos_br_ref_%d.zip";
    /** Satélite dos arquivos de referência, que não têm coluna de satélite: o AQUA_M-T de 2003 em diante. */
    public static final String REFERENCE = "REFERENCIA";
    private static final String ANNUAL_URL = "https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/"
            + "anual/Brasil_todos_sats/focos_br_todos-sats_%d.zip";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");
    /** O CSV do mês corrente é baixado de novo depois disso. */
    private static final Duration CURRENT_MONTH_MAX_AGE = Duration.ofHours(6);

    private InpeFocos() {
    }

    public static String monthlyUrl(YearMonth month) {
        return String.format(Locale.ROOT, MONTHLY_URL, month.format(MONTH));
    }

    /**
     * Arquivo mensal da América do Sul, com as mesmas colunas do Brasil e o país de cada foco: em ZIP em 2023, em CSV
     * de 2024 em diante; o INPE não publica os meses antes de 2023.
     */
    public static String southAmericaUrl(YearMonth month) {
        return String.format(Locale.ROOT, SOUTH_AMERICA_URL, month.format(MONTH));
    }

    public static String southAmericaCsvUrl(YearMonth month) {
        return southAmericaUrl(month).replace(".zip", ".csv");
    }

    /** Arquivo anual só do satélite de referência, feito para séries longas: a mesma órbita e o mesmo sensor. */
    public static String referenceUrl(int year) {
        return String.format(Locale.ROOT, REFERENCE_URL, year);
    }

    /** Arquivo anual com todos os satélites: o único formato para 2022 e antes, quando não há arquivo mensal. */
    public static String annualUrl(int year) {
        return String.format(Locale.ROOT, ANNUAL_URL, year);
    }

    /** Em 2026 o INPE publica o mês em CSV direto, sem ZIP. */
    public static String monthlyCsvUrl(YearMonth month) {
        return monthlyUrl(month).replace(".zip", ".csv");
    }

    /**
     * Baixa (uma vez) o mês e devolve o arquivo no cache: o ZIP, nos meses antigos, ou o CSV, se o INPE responder 404
     * ao ZIP (meses de 2026). O {@link #read} lê os dois; um CSV extraído de versões anteriores continua valendo.
     */
    public static Path monthlyBrazil(YearMonth month) throws IOException {
        return monthly("focos_mensal_br_" + month.format(MONTH), monthlyUrl(month), monthlyCsvUrl(month), month);
    }

    /**
     * O mesmo para a América do Sul, para os mapas em volta de Manaus, que passam da fronteira. Antes de 2023 o INPE
     * responde 404 ao ZIP e ao CSV: a {@link IOException} diz "HTTP 404", e quem chama usa o arquivo do Brasil.
     */
    public static Path monthlySouthAmerica(YearMonth month) throws IOException {
        return monthly("focos_mensal_sa_" + month.format(MONTH), southAmericaUrl(month), southAmericaCsvUrl(month),
                month);
    }

    /**
     * Só as linhas do mês da América do Sul dentro da caixa, num CSV menor do cache (no quadrado de 2.000 km da fase
     * 22, de 3,5 a 185 MB nos 20 meses da fase 23, contra 110 a 180 MB do arquivo inteiro em 2026). O arquivo
     * inteiro de um mês passado sai do cache depois do recorte; o do mês corrente fica, porque é baixado de novo a cada
     * 6 horas.
     */
    public static Path monthlySouthAmerica(YearMonth month, GeoGrid box) throws IOException {
        Path directory = Downloads.cacheRoot().resolve("inpe");
        Path target = directory.resolve(String.format(Locale.ROOT, "focos_mensal_sa_%s_caixa_%.2f_%.2f_%.2f_%.2f.csv",
                month.format(MONTH), box.south(), box.north(), box.west(), box.east()));
        boolean current = month.equals(YearMonth.now(ZoneOffset.UTC));
        // os anéis e a fumaça da janela pedem o mesmo recorte ao mesmo tempo (fase 32): um baixa, o outro espera
        return PathLocks.withLock(target, () -> {
            if (Files.exists(target) && !stale(target, month, Instant.now())) {
                return target;
            }
            Path whole = monthlySouthAmerica(month);
            subset(whole, box, target);
            if (!current) {
                Files.deleteIfExists(whole);
            }
            return target;
        });
    }

    /** Grava em {@code target} o cabeçalho e as linhas de {@code source} (CSV ou ZIP) dentro da caixa. */
    static void subset(Path source, GeoGrid box, Path target) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent == null) {
            throw new IOException("o recorte precisa de uma pasta: " + target);
        }
        Files.createDirectories(parent);
        Path partial = Files.createTempFile(parent, "recorte", ".part");
        try {
            try (InputStream raw = open(source);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(raw, StandardCharsets.UTF_8));
                 var writer = Files.newBufferedWriter(partial, StandardCharsets.UTF_8)) {
                String header = reader.readLine();
                if (header == null) {
                    throw new IOException("CSV de focos vazio: " + source);
                }
                List<String> columns = Arrays.asList(header.trim().split(","));
                int lat = require(columns, "lat", "latitude");
                int lon = require(columns, "lon", "longitude");
                writer.write(header);
                writer.newLine();
                for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                    if (!line.isBlank() && inBox(line, lat, lon, box)) {
                        writer.write(line);
                        writer.newLine();
                    }
                }
            }
            Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(partial);
        }
    }

    private static Path monthly(String name, String zipUrl, String csvUrl, YearMonth month) throws IOException {
        Path directory = Downloads.cacheRoot().resolve("inpe");
        Path csv = directory.resolve(name + ".csv");
        // o arquivo do mês corrente cresce a cada dia: vale por algumas horas
        boolean current = month.equals(YearMonth.now(ZoneOffset.UTC));
        return PathLocks.withLock(csv, () -> {
            if (Files.exists(csv) && !stale(csv, month, Instant.now())) {
                return csv;
            }
            if (current) {
                Downloads.fetch(URI.create(csvUrl), csv);
                return csv;
            }
            try {
                return Downloads.fetchIfMissing(URI.create(zipUrl), directory.resolve(name + ".zip"));
            } catch (IOException e) {
                if (e.getMessage() == null || !e.getMessage().contains("HTTP 404")) {
                    throw e;
                }
                Downloads.fetch(URI.create(csvUrl), csv);
                return csv;
            }
        });
    }

    /**
     * Se o arquivo do mês precisa ser baixado (ou recortado) de novo: o do mês corrente, depois de 6 horas; o de um mês
     * passado, se foi gravado antes de o mês acabar (quando ainda estava pela metade). Revisão da fase 23.
     */
    static boolean stale(Path file, YearMonth month, Instant now) throws IOException {
        Instant modified = Files.getLastModifiedTime(file).toInstant();
        if (month.equals(YearMonth.from(now.atZone(ZoneOffset.UTC)))) {
            return modified.isBefore(now.minus(CURRENT_MONTH_MAX_AGE));
        }
        return modified.isBefore(month.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    static boolean isOlderThan(Path file, Duration age) throws IOException {
        return Files.getLastModifiedTime(file).toInstant().isBefore(Instant.now().minus(age));
    }

    /** Baixa (uma vez) o arquivo anual de todos os satélites (ZIP de ~70 MB, com ~500 MB de CSV dentro). */
    public static Path annualBrazil(int year) throws IOException {
        return zipped("focos_br_todos-sats_" + year, annualUrl(year));
    }

    /** Baixa (uma vez) o arquivo anual do satélite de referência. */
    public static Path referenceBrazil(int year) throws IOException {
        return zipped("focos_br_ref_" + year, referenceUrl(year));
    }

    /** O CSV, se já foi extraído antes; senão, o ZIP, baixado uma vez e lido sem extrair. */
    private static Path zipped(String name, String url) throws IOException {
        Path directory = Downloads.cacheRoot().resolve("inpe");
        Path csv = directory.resolve(name + ".csv");
        if (Files.exists(csv)) {
            return csv;
        }
        return Downloads.fetchIfMissing(URI.create(url), directory.resolve(name + ".zip"));
    }

    /**
     * Lê o CSV linha a linha e guarda só os focos que passam no filtro (um arquivo mensal tem ~1 milhão de linhas).
     * Um {@code .zip} é lido direto do primeiro CSV de dentro, sem extrair para o disco.
     */
    public static List<FireDetection> read(Path file, Predicate<FireDetection> filter) throws IOException {
        return read(file, null, filter);
    }

    /**
     * Só os focos dentro da grade que passam no filtro. Antes de separar as colunas, lê a latitude e a longitude da
     * linha e pula as que caem fora da caixa da grade: num arquivo do Brasil inteiro, quase todas. Separar cada linha
     * em 16 colunas alocava uns 2 GB por leitura de um mês (fase 20). Com grade e com o cache binário ligado, os focos da
     * caixa ficam guardados ({@link BinaryCache}, fase 33): da segunda vez, sem ler o CSV.
     */
    public static List<FireDetection> read(Path file, GeoGrid grid, Predicate<FireDetection> filter)
            throws IOException {
        return read(file, grid, filter, grid == null ? null : BinaryCache.dir(CACHE_KIND));
    }

    private static final String CACHE_KIND = "focos";
    private static final int CACHE_VERSION = 1;

    /**
     * O mesmo, com os focos de dentro da caixa da grade guardados em {@code cacheDir}, em colunas: enquanto o arquivo
     * tiver o mesmo tamanho e a mesma data, a leitura sai do cache, com os mesmos focos na mesma ordem. Sem pasta (ou sem
     * grade), lê o CSV.
     */
    static List<FireDetection> read(Path file, GeoGrid grid, Predicate<FireDetection> filter, Path cacheDir)
            throws IOException {
        if (cacheDir == null || grid == null) {
            return parse(file, grid, filter, null);
        }
        Path cache = cacheDir.resolve(String.format(Locale.ROOT, "%s_%.4f_%.4f_%.4f_%.4f.bin", file.getFileName(),
                grid.south(), grid.north(), grid.west(), grid.east()));
        String key = "v" + CACHE_VERSION + "|" + BinaryCache.stamp(file) + "|" + grid.south() + "," + grid.north()
                + "," + grid.west() + "," + grid.east();
        Predicate<FireDetection> accept = inside(grid).and(filter);
        // os anéis e a fumaça da janela pedem o mesmo arquivo ao mesmo tempo: um monta o cache, o outro espera e lê
        return PathLocks.withLock(cache, () -> {
            BinaryCache.Sections cached = BinaryCache.read(cache, CACHE_KIND, key);
            List<FireDetection> fromCache = cached == null ? null : Columns.detections(cached, accept);
            if (fromCache != null) {
                return fromCache;
            }
            Columns inBox = new Columns();
            List<FireDetection> accepted = parse(file, grid, filter, inBox);
            try {
                BinaryCache.write(cache, CACHE_KIND, key, inBox.sections());
            } catch (IOException e) {
                // o cache é só um atalho: sem ele, a próxima leitura volta ao CSV
                System.out.println("sem o cache binario dos focos: " + e.getMessage());
            }
            return accepted;
        });
    }

    /** Os focos da caixa em colunas, para o cache: os textos (satélite, município, país) numa tabela só. */
    static final class Columns {

        private int size;
        private double[] latitude = new double[256];
        private double[] longitude = new double[256];
        private long[] seconds = new long[256];
        private int[] satellite = new int[256];
        private int[] municipality = new int[256];
        private int[] country = new int[256];
        private float[] frp = new float[256];
        private float[] daysWithoutRain = new float[256];
        private float[] fireRisk = new float[256];
        private final java.util.Map<String, Integer> texts = new java.util.LinkedHashMap<>();

        void add(FireDetection f) {
            if (size == latitude.length) {
                int capacity = size * 2;
                latitude = Arrays.copyOf(latitude, capacity);
                longitude = Arrays.copyOf(longitude, capacity);
                seconds = Arrays.copyOf(seconds, capacity);
                satellite = Arrays.copyOf(satellite, capacity);
                municipality = Arrays.copyOf(municipality, capacity);
                country = Arrays.copyOf(country, capacity);
                frp = Arrays.copyOf(frp, capacity);
                daysWithoutRain = Arrays.copyOf(daysWithoutRain, capacity);
                fireRisk = Arrays.copyOf(fireRisk, capacity);
            }
            latitude[size] = f.latitude();
            longitude[size] = f.longitude();
            seconds[size] = f.timeUtc().toEpochSecond(ZoneOffset.UTC);
            satellite[size] = text(f.satellite());
            municipality[size] = text(f.municipality());
            country[size] = text(f.country());
            frp[size] = orNaN(f.frp());
            daysWithoutRain[size] = orNaN(f.daysWithoutRain());
            fireRisk[size] = orNaN(f.fireRisk());
            size++;
        }

        private int text(String t) {
            return texts.computeIfAbsent(t, k -> texts.size());
        }

        private static float orNaN(Float value) {
            return value == null ? Float.NaN : value;
        }

        private static Float orNull(float value) {
            return Float.isNaN(value) ? null : value;
        }

        BinaryCache.Sections sections() {
            return new BinaryCache.Sections()
                    .put("latitude", Arrays.copyOf(latitude, size))
                    .put("longitude", Arrays.copyOf(longitude, size))
                    .put("segundos", Arrays.copyOf(seconds, size))
                    .put("satelite", Arrays.copyOf(satellite, size))
                    .put("municipio", Arrays.copyOf(municipality, size))
                    .put("pais", Arrays.copyOf(country, size))
                    .put("frp", Arrays.copyOf(frp, size))
                    .put("dias_sem_chuva", Arrays.copyOf(daysWithoutRain, size))
                    .put("risco_fogo", Arrays.copyOf(fireRisk, size))
                    .put("textos", texts.keySet().toArray(new String[0]));
        }

        /**
         * Os focos do cache que passam em {@code accept}, na ordem do arquivo; {@code null} se as colunas não baterem
         * (o cache estragado é refeito do CSV).
         */
        static List<FireDetection> detections(BinaryCache.Sections s, Predicate<FireDetection> accept) {
            try {
                return columns(s, accept);
            } catch (IllegalArgumentException | IndexOutOfBoundsException | DateTimeException e) {
                // uma seção que falta, um índice fora dos textos ou um instante impossível
                return null;
            }
        }

        private static List<FireDetection> columns(BinaryCache.Sections s, Predicate<FireDetection> accept) {
            double[] latitude = s.doubles("latitude");
            double[] longitude = s.doubles("longitude");
            long[] seconds = s.longs("segundos");
            int[] satellite = s.ints("satelite");
            int[] municipality = s.ints("municipio");
            int[] country = s.ints("pais");
            float[] frp = s.floats("frp");
            float[] daysWithoutRain = s.floats("dias_sem_chuva");
            float[] fireRisk = s.floats("risco_fogo");
            String[] texts = s.strings("textos");
            int n = latitude.length;
            if (longitude.length != n || seconds.length != n || satellite.length != n || municipality.length != n
                    || country.length != n || frp.length != n || daysWithoutRain.length != n || fireRisk.length != n) {
                return null;
            }
            // o país como na leitura do CSV: um texto só por país
            String[] countries = new String[texts.length];
            List<FireDetection> detections = new ArrayList<>();
            for (int i = 0; i < latitude.length; i++) {
                int c = country[i];
                if (countries[c] == null) {
                    countries[c] = texts[c].intern();
                }
                FireDetection f = new FireDetection(latitude[i], longitude[i],
                        LocalDateTime.ofEpochSecond(seconds[i], 0, ZoneOffset.UTC), texts[satellite[i]],
                        texts[municipality[i]], orNull(frp[i]), orNull(daysWithoutRain[i]), orNull(fireRisk[i]),
                        countries[c]);
                if (accept.test(f)) {
                    detections.add(f);
                }
            }
            return detections;
        }
    }

    /** A leitura do CSV; com {@code inBox}, guarda nele cada foco de dentro da caixa, antes do filtro. */
    private static List<FireDetection> parse(Path file, GeoGrid grid, Predicate<FireDetection> filter, Columns inBox)
            throws IOException {
        try (InputStream raw = open(file);
             BufferedReader reader = new BufferedReader(new InputStreamReader(raw, StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            if (header == null) {
                return List.of();
            }
            List<String> columns = Arrays.asList(header.trim().split(","));
            int lat = require(columns, "lat", "latitude");
            int lon = require(columns, "lon", "longitude");
            int time = require(columns, "data_hora_gmt", "data_pas");
            int satellite = columns.indexOf("satelite");
            int municipality = columns.indexOf("municipio");
            int frp = columns.indexOf("frp");
            int daysWithoutRain = columns.indexOf("numero_dias_sem_chuva");
            int fireRisk = columns.indexOf("risco_fogo");
            int country = columns.indexOf("pais");

            Predicate<FireDetection> accept = grid == null ? filter : inside(grid).and(filter);
            List<FireDetection> detections = new ArrayList<>();
            // um texto por satélite e por município, não um por linha: são 150 mil focos no mapa de 2.000 km
            java.util.Map<String, String> texts = new java.util.HashMap<>();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.isBlank()) {
                    continue;
                }
                if (grid != null && !inBox(line, lat, lon, grid)) {
                    continue;
                }
                String[] f = line.split(",", -1);
                FireDetection detection = new FireDetection(
                        Double.parseDouble(f[lat].trim()),
                        Double.parseDouble(f[lon].trim()),
                        LocalDateTime.parse(f[time].trim(), TIME),
                        satellite >= 0 ? texts.computeIfAbsent(f[satellite].trim(), t -> t) : REFERENCE,
                        municipality >= 0 ? texts.computeIfAbsent(f[municipality].trim(), t -> t) : "",
                        frp >= 0 && !f[frp].isBlank() ? Float.valueOf(f[frp].trim()) : null,
                        optional(f, daysWithoutRain),
                        optional(f, fireRisk),
                        // um texto por país, não um por linha: são 150 mil focos no mapa de 2.000 km
                        country >= 0 && !f[country].isBlank() ? f[country].trim().intern() : FireDetection.BRAZIL);
                if (inBox != null) {
                    inBox.add(detection);
                }
                if (accept.test(detection)) {
                    detections.add(detection);
                }
            }
            return detections;
        }
    }

    /** Se a latitude e a longitude da linha caem na caixa da grade (com folga de um milionésimo de grau). */
    private static boolean inBox(String line, int latColumn, int lonColumn, GeoGrid grid) {
        double latitude = Double.parseDouble(field(line, latColumn).trim());
        if (latitude < grid.south() - 1e-6 || latitude > grid.north() + 1e-6) {
            return false;
        }
        double longitude = Double.parseDouble(field(line, lonColumn).trim());
        return longitude >= grid.west() - 1e-6 && longitude <= grid.east() + 1e-6;
    }

    /** A coluna {@code index} da linha, sem separar as outras. */
    private static String field(String line, int index) {
        int start = 0;
        for (int i = 0; i < index; i++) {
            start = line.indexOf(',', start) + 1;
        }
        int end = line.indexOf(',', start);
        return line.substring(start, end < 0 ? line.length() : end);
    }

    /** Valor da coluna, ou {@code null} se a coluna não existe, está vazia ou tem o -999 que o INPE usa para ausente. */
    private static Float optional(String[] fields, int column) {
        if (column < 0 || fields[column].isBlank()) {
            return null;
        }
        float value = Float.parseFloat(fields[column].trim());
        return value < 0 ? null : value;
    }

    private static InputStream open(Path file) throws IOException {
        if (!file.getFileName().toString().endsWith(".zip")) {
            return Files.newInputStream(file);
        }
        ZipInputStream in = new ZipInputStream(Files.newInputStream(file));
        for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
            if (entry.getName().endsWith(".csv")) {
                return in;
            }
        }
        in.close();
        throw new IOException("o ZIP não tem CSV: " + file);
    }

    /** Índice da primeira coluna com um dos nomes: o arquivo anual usa latitude, longitude e data_pas. */
    private static int require(List<String> columns, String... names) throws IOException {
        for (String name : names) {
            int index = columns.indexOf(name);
            if (index >= 0) {
                return index;
            }
        }
        throw new IOException("o CSV de focos não tem a coluna " + String.join(" nem ", names));
    }

    public static Predicate<FireDetection> inside(GeoGrid grid) {
        return f -> grid.cellOf(f.latitude(), f.longitude()).isPresent();
    }

    /** VIIRS (375 m): NPP-375, NPP-375D, NOAA-20, NOAA-21. Os mais finos para localizar o fogo. */
    public static Predicate<FireDetection> viirs() {
        return f -> f.satellite().startsWith("NPP-375") || f.satellite().startsWith("NOAA-20")
                || f.satellite().startsWith("NOAA-21");
    }

    /**
     * VIIRS sem o NOAA-21, que só aparece nos arquivos do INPE depois de 2023 e responde por cerca de um terço das
     * detecções de 2025 e 2026. Com NPP e NOAA-20, presentes desde 2018, a contagem de focos é comparável entre
     * anos.
     */
    public static Predicate<FireDetection> viirsNppNoaa20() {
        return viirs().and(f -> !f.satellite().startsWith("NOAA-21"));
    }
}
