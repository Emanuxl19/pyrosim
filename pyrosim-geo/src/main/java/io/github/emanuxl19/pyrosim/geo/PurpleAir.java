package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Sensores PurpleAir (os da rede SEMA-AM e da UEA em Manaus) pela API v1, com a chave de leitura do usuário. A chave
 * fica fora do repositório (variável {@code PURPLEAIR_API_KEY} ou {@code ~/.pyrosim/purpleair.key}), vai só no
 * cabeçalho {@code X-API-Key} e não entra em nome de arquivo, mensagem nem log.
 * <p>
 * O PM2.5 cru do PurpleAir superestima; a correção é a da EPA para os Estados Unidos, estendida para a fumaça densa
 * (Barkjohn et al., 2022, equações 1 a 3), sobre o canal {@code pm2.5_cf_1} e a umidade do próprio sensor.
 */
public final class PurpleAir {

    public static final String KEY_VARIABLE = "PURPLEAIR_API_KEY";
    private static final String API = "https://api.purpleair.com/v1/sensors";

    /** Um sensor: o índice da API, o nome e a posição. */
    public record Sensor(int index, String name, double latitude, double longitude) {
    }

    private PurpleAir() {
    }

    /** O arquivo da chave: {@code ~/.pyrosim/purpleair.key}. */
    public static Path defaultKeyFile() {
        return Paths.get(System.getProperty("user.home"), ".pyrosim", "purpleair.key");
    }

    /** A chave: a variável de ambiente, se houver; senão, o arquivo (sem espaços nas pontas). */
    public static String key(Map<String, String> environment, Path file) throws IOException {
        String fromEnvironment = environment.get(KEY_VARIABLE);
        if (fromEnvironment != null && !fromEnvironment.isBlank()) {
            return fromEnvironment.trim();
        }
        if (!Files.exists(file)) {
            throw new IOException("sem chave do PurpleAir: defina " + KEY_VARIABLE + " ou grave a chave de leitura em "
                    + file);
        }
        String fromFile = Files.readString(file, StandardCharsets.UTF_8).trim();
        if (fromFile.isEmpty()) {
            throw new IOException("o arquivo da chave do PurpleAir está vazio: " + file);
        }
        return fromFile;
    }

    /**
     * PM2.5 corrigido (µg/m³) a partir do canal {@code cf_1} (média dos canais A e B) e da umidade relativa (%) do
     * sensor: linear com a umidade até 570, quadrático de 611 em diante, e a mistura das duas no meio. Nunca negativo.
     */
    public static double correct(double paCf1, double humidity) {
        double linear = paCf1 * 0.524 - 0.0862 * humidity + 5.75;
        double quadratic = paCf1 * paCf1 * 4.21e-4 + paCf1 * 0.392 + 3.44;
        double value;
        if (paCf1 < 570) {
            value = linear;
        } else if (paCf1 < 611) {
            double w = 0.0244 * paCf1 - 13.9;
            value = w * quadratic + (1 - w) * linear;
        } else {
            value = quadratic;
        }
        return Math.max(0, value);
    }

    /** Os canais A e B concordam se diferem até 5 µg/m³ ou menos de 70% da média deles. */
    public static boolean agree(double a, double b) {
        double difference = Math.abs(a - b);
        double mean = (a + b) / 2;
        return difference <= 5 || mean > 0 && difference / mean < 0.7;
    }

    /** Os sensores ao ar livre na caixa. */
    public static List<Sensor> sensors(String key, double south, double north, double west, double east)
            throws IOException {
        String url = String.format(Locale.ROOT, "%s?fields=name,latitude,longitude&location_type=0&nwlng=%.4f"
                + "&nwlat=%.4f&selng=%.4f&selat=%.4f", API, west, north, east, south);
        Path file = Downloads.cacheRoot().resolve("purpleair").resolve(String.format(Locale.ROOT,
                "sensores_%.4f_%.4f_%.4f_%.4f.json", south, north, west, east));
        Downloads.fetchIfMissing(URI.create(url), file, Map.of("X-API-Key", key));
        return parseSensors(Files.readString(file, StandardCharsets.UTF_8));
    }

    /**
     * O PM2.5 corrigido de cada dia UTC do período, pela média diária da API (a correção é linear até 570 µg/m³, então
     * corrigir a média do dia dá o mesmo que corrigir as horas e tirar a média). Dia sem dado ou com os canais
     * discordando fica de fora.
     */
    public static Map<LocalDate, Double> daily(String key, int sensor, LocalDate start, LocalDate end)
            throws IOException {
        long from = start.atStartOfDay(ZoneOffset.UTC).toEpochSecond();
        long to = end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toEpochSecond();
        String url = String.format(Locale.ROOT, "%s/%d/history?start_timestamp=%d&end_timestamp=%d&average=1440"
                + "&fields=humidity,pm2.5_cf_1_a,pm2.5_cf_1_b", API, sensor, from, to);
        Path file = Downloads.cacheRoot().resolve("purpleair").resolve(String.format(Locale.ROOT,
                "historico_%d_%s_%s.json", sensor, start, end));
        Downloads.fetchIfMissing(URI.create(url), file, Map.of("X-API-Key", key));
        return parseDaily(Files.readString(file, StandardCharsets.UTF_8));
    }

    static List<Sensor> parseSensors(String json) {
        List<String> fields = fields(json);
        int index = fields.indexOf("sensor_index");
        int name = fields.indexOf("name");
        int lat = fields.indexOf("latitude");
        int lon = fields.indexOf("longitude");
        List<Sensor> sensors = new ArrayList<>();
        for (List<String> row : rows(json)) {
            if (row.get(lat).equals("null") || row.get(lon).equals("null")) {
                continue;
            }
            sensors.add(new Sensor(Integer.parseInt(row.get(index)), name >= 0 ? row.get(name) : "",
                    Double.parseDouble(row.get(lat)), Double.parseDouble(row.get(lon))));
        }
        return sensors;
    }

    static Map<LocalDate, Double> parseDaily(String json) {
        List<String> fields = fields(json);
        int time = fields.indexOf("time_stamp");
        int humidity = fields.indexOf("humidity");
        int a = fields.indexOf("pm2.5_cf_1_a");
        int b = fields.indexOf("pm2.5_cf_1_b");
        Map<LocalDate, Double> days = new TreeMap<>();
        for (List<String> row : rows(json)) {
            if (row.get(a).equals("null") || row.get(b).equals("null")) {
                continue;
            }
            double va = Double.parseDouble(row.get(a));
            double vb = Double.parseDouble(row.get(b));
            if (!agree(va, vb)) {
                continue;
            }
            // sem a umidade, o artigo manda usar 50%
            double rh = humidity < 0 || row.get(humidity).equals("null") ? 50 : Double.parseDouble(row.get(humidity));
            LocalDate day = Instant.ofEpochSecond(Long.parseLong(row.get(time))).atZone(ZoneOffset.UTC).toLocalDate();
            days.put(day, correct((va + vb) / 2, rh));
        }
        return days;
    }

    /** Os nomes do vetor "fields" da resposta. */
    private static List<String> fields(String json) {
        int start = json.indexOf("\"fields\"");
        if (start < 0) {
            throw new IllegalArgumentException("resposta do PurpleAir sem \"fields\"");
        }
        return scalars(json, json.indexOf('[', start), new int[1]);
    }

    /** As linhas do vetor "data": uma lista de valores (texto; "null" para nulo) por linha. */
    private static List<List<String>> rows(String json) {
        int start = json.indexOf("\"data\"");
        if (start < 0) {
            throw new IllegalArgumentException("resposta do PurpleAir sem \"data\"");
        }
        List<List<String>> rows = new ArrayList<>();
        int i = json.indexOf('[', start) + 1;
        int[] end = new int[1];
        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == '[') {
                rows.add(scalars(json, i, end));
                i = end[0];
            } else if (c == ']') {
                break;
            }
            i++;
        }
        return rows;
    }

    /** Os valores de um vetor de escalares que começa em {@code open}; {@code end[0]} recebe a posição do ']'. */
    private static List<String> scalars(String json, int open, int[] end) {
        List<String> values = new ArrayList<>();
        StringBuilder token = new StringBuilder();
        boolean inString = false;
        boolean quoted = false;
        for (int i = open + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (c == '\\' && i + 1 < json.length()) {
                    token.append(json.charAt(++i));
                } else if (c == '"') {
                    inString = false;
                } else {
                    token.append(c);
                }
            } else if (c == '"') {
                inString = true;
                quoted = true;
            } else if (c == ',' || c == ']') {
                String value = quoted ? token.toString() : token.toString().trim();
                if (quoted || !value.isEmpty()) {
                    values.add(value);
                }
                token.setLength(0);
                quoted = false;
                if (c == ']') {
                    end[0] = i;
                    return values;
                }
            } else if (!Character.isWhitespace(c)) {
                token.append(c);
            }
        }
        throw new IllegalArgumentException("vetor sem fim na resposta do PurpleAir");
    }
}
