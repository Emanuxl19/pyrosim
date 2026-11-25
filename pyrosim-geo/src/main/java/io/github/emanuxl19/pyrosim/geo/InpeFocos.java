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
import java.time.LocalDateTime;
import java.time.YearMonth;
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
    private static final String REFERENCE_URL = "https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/"
            + "anual/Brasil_sat_ref/focos_br_ref_%d.zip";
    /** Satélite dos arquivos de referência, que não têm coluna de satélite: o AQUA_M-T de 2003 em diante. */
    public static final String REFERENCE = "REFERENCIA";
    private static final String ANNUAL_URL = "https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/"
            + "anual/Brasil_todos_sats/focos_br_todos-sats_%d.zip";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    private InpeFocos() {
    }

    public static String monthlyUrl(YearMonth month) {
        return String.format(Locale.ROOT, MONTHLY_URL, month.format(MONTH));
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
     * Baixa (uma vez) o mês e devolve o caminho do CSV no cache. Tenta o ZIP (meses antigos); se o INPE responder
     * 404, baixa o CSV direto (meses de 2026).
     */
    public static Path monthlyBrazil(YearMonth month) throws IOException {
        Path directory = Downloads.cacheRoot().resolve("inpe");
        String name = "focos_mensal_br_" + month.format(MONTH);
        Path csv = directory.resolve(name + ".csv");
        if (Files.exists(csv)) {
            return csv;
        }
        Path zip;
        try {
            zip = Downloads.fetchIfMissing(URI.create(monthlyUrl(month)), directory.resolve(name + ".zip"));
        } catch (IOException e) {
            if (e.getMessage() == null || !e.getMessage().contains("HTTP 404")) {
                throw e;
            }
            Downloads.fetch(URI.create(monthlyCsvUrl(month)), csv);
            return csv;
        }
        return unzipCsv(zip, csv);
    }

    /** Baixa (uma vez) o arquivo anual de todos os satélites e devolve o caminho do CSV no cache (cerca de 500 MB). */
    public static Path annualBrazil(int year) throws IOException {
        Path directory = Downloads.cacheRoot().resolve("inpe");
        String name = "focos_br_todos-sats_" + year;
        Path csv = directory.resolve(name + ".csv");
        if (Files.exists(csv)) {
            return csv;
        }
        return unzipCsv(Downloads.fetchIfMissing(URI.create(annualUrl(year)), directory.resolve(name + ".zip")), csv);
    }

    /** Baixa (uma vez) o arquivo anual do satélite de referência e devolve o caminho do CSV no cache. */
    public static Path referenceBrazil(int year) throws IOException {
        Path directory = Downloads.cacheRoot().resolve("inpe");
        String name = "focos_br_ref_" + year;
        Path csv = directory.resolve(name + ".csv");
        if (Files.exists(csv)) {
            return csv;
        }
        return unzipCsv(Downloads.fetchIfMissing(URI.create(referenceUrl(year)), directory.resolve(name + ".zip")), csv);
    }

    private static Path unzipCsv(Path zip, Path csv) throws IOException {
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                if (entry.getName().endsWith(".csv")) {
                    Path partial = Files.createTempFile(csv.getParent(), csv.getFileName().toString(), ".part");
                    try {
                        Files.copy(in, partial, StandardCopyOption.REPLACE_EXISTING);
                        Files.move(partial, csv, StandardCopyOption.ATOMIC_MOVE);
                    } finally {
                        Files.deleteIfExists(partial);
                    }
                    return csv;
                }
            }
        }
        throw new IOException("o ZIP não tem CSV: " + zip);
    }

    /** Lê o CSV linha a linha e guarda só os focos que passam no filtro (o arquivo mensal tem ~1 milhão de linhas). */
    public static List<FireDetection> read(Path csv, Predicate<FireDetection> filter) throws IOException {
        try (InputStream raw = Files.newInputStream(csv);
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

            List<FireDetection> detections = new ArrayList<>();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.isBlank()) {
                    continue;
                }
                String[] f = line.split(",", -1);
                FireDetection detection = new FireDetection(
                        Double.parseDouble(f[lat].trim()),
                        Double.parseDouble(f[lon].trim()),
                        LocalDateTime.parse(f[time].trim(), TIME),
                        satellite >= 0 ? f[satellite].trim() : REFERENCE,
                        municipality >= 0 ? f[municipality].trim() : "",
                        frp >= 0 && !f[frp].isBlank() ? Float.valueOf(f[frp].trim()) : null);
                if (filter.test(detection)) {
                    detections.add(detection);
                }
            }
            return detections;
        }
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
     * detecções de 2025 e 2026. Com NPP e NOAA-20, presentes desde 2018, a contagem de focos é comparável entre anos.
     */
    public static Predicate<FireDetection> viirsNppNoaa20() {
        return viirs().and(f -> !f.satellite().startsWith("NOAA-21"));
    }
}
