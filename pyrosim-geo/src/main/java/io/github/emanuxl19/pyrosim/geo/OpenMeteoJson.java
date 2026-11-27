package io.github.emanuxl19.pyrosim.geo;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Leitura mínima das respostas do Open-Meteo, sem biblioteca de JSON: só vetores numéricos de uma seção. */
final class OpenMeteoJson {

    private OpenMeteoJson() {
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
