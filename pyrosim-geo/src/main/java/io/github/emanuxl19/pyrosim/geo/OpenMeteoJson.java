package io.github.emanuxl19.pyrosim.geo;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Leitura mínima das respostas do Open-Meteo, sem biblioteca de JSON: só vetores numéricos de uma seção. */
final class OpenMeteoJson {

    private OpenMeteoJson() {
    }

    /**
     * O nome do arquivo do cache de um período. O ERA5 chega com uns 5 dias de atraso: um período que termina nos
     * últimos {@value OpenMeteoDaily#RECENT_DAYS} dias pode vir incompleto, e leva o dia de hoje no nome, para ser baixado
     * de novo a cada dia; depois disso, o nome é fixo e o arquivo, baixado uma vez (fase 35).
     */
    static String cacheName(String kind, double latitude, double longitude, LocalDate start, LocalDate end,
                            LocalDate today) {
        // v2: os arquivos de antes da fase 35 podem ter guardado um período recente incompleto com o nome fixo
        String base = String.format(Locale.ROOT, "%s_v2_%.4f_%.4f_%s_%s", kind, latitude, longitude, start, end);
        return end.isAfter(today.minusDays(OpenMeteoDaily.RECENT_DAYS)) ? base + "_em_" + today + ".json"
                : base + ".json";
    }

    /**
     * A resposta de vários pontos vem como uma lista de objetos, um por ponto, na ordem pedida; a de um ponto só, como
     * um objeto. Devolve o texto de cada objeto, separados pela profundidade das chaves.
     */
    static List<String> locations(String json) {
        List<String> objects = new ArrayList<>();
        int depth = 0;
        int start = -1;
        boolean inString = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"' && (i == 0 || json.charAt(i - 1) != '\\')) {
                inString = !inString;
            } else if (!inString && c == '{') {
                if (depth++ == 0) {
                    start = i;
                }
            } else if (!inString && c == '}' && --depth == 0) {
                objects.add(json.substring(start, i + 1));
            }
        }
        return objects;
    }

    /**
     * Valores do vetor {@code name} dentro da seção {@code section} ("hourly" ou "daily"), como texto; valores
     * ausentes vêm como {@code null}. A seção importa porque "time" também aparece em "hourly_units".
     */
    static List<String> array(String json, String section, String name) {
        int start = json.indexOf("\"" + section + "\":{");
        Matcher m = Pattern.compile("\"" + Pattern.quote(name) + "\":\\[([^\\]]*)\\]").matcher(json);
        if (start < 0 || !m.find(start)) {
            throw new IllegalArgumentException("resposta do Open-Meteo sem o vetor " + section + "." + name);
        }
        List<String> values = new ArrayList<>();
        for (String v : m.group(1).split(",")) {
            values.add(v.trim().replace("\"", ""));
        }
        return values;
    }
}
