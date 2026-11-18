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
