package io.github.emanuxl19.pyrosim.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Os erros da previsão de fumaça no teste de 2026 ({@link SmokeHindcastRun}), gravados num CSV pela rodada do teste e
 * lidos pelo boletim, e a escolha do número em destaque de cada antecedência.
 */
final class ForecastErrors {

    /** As linhas da tabela do teste, na ordem da tabela. */
    enum Predictor {
        PERSISTENCE, CLIMATOLOGY, NOWCAST, FORECAST_100M, NO_NEW_FIRES, ANALYSIS_100M, ANALYSIS_925, HYBRID
    }

    /** O que o boletim pode pôr em destaque, na ordem do desempate. */
    enum Pick {
        PERSISTENCE, MODEL, HYBRID
    }

    /** Uma linha do teste: a antecedência (dias), a previsão e as medidas de {@link SmokeSkill.Scores}. */
    record Row(int lead, Predictor predictor, double rmse, double bias, double r, int days, int smokyDays, int hits,
               int falseAlarms) {

        static Row of(int lead, Predictor predictor, SmokeSkill.Scores s) {
            return new Row(lead, predictor, s.rmse(), s.bias(), s.r(), s.days(), s.smokyDays(), s.hits(),
                    s.falseAlarms());
        }
    }

    private static final String HEADER = "antecedencia,previsao,erro,vies,r,dias,dias_de_fumaca,acertos,"
            + "alarmes_falsos";

    private ForecastErrors() {
    }

    /**
     * O erro (raiz do erro quadrático médio, µg/m³) do que o boletim mostra; NaN sem a linha. O do modelo é o maior
     * entre o vento previsto a 100 m e o analisado em 925/850 hPa: o vento da previsão ao vivo (previsto em 925/850
     * hPa) não tem previsão antiga para testar.
     */
    static double error(List<Row> rows, int lead, Pick pick) {
        return switch (pick) {
            case PERSISTENCE -> rmse(rows, lead, Predictor.PERSISTENCE);
            case HYBRID -> rmse(rows, lead, Predictor.HYBRID);
            case MODEL -> {
                double a = rmse(rows, lead, Predictor.FORECAST_100M);
                double b = rmse(rows, lead, Predictor.ANALYSIS_925);
                yield Double.isNaN(a) ? b : Double.isNaN(b) ? a : Math.max(a, b);
            }
        };
    }

    /** O de menor erro na antecedência; no empate, o primeiro de {@link Pick}; sem erros, o modelo. */
    static Pick best(List<Row> rows, int lead) {
        Pick best = Pick.MODEL;
        double smallest = Double.POSITIVE_INFINITY;
        for (Pick p : Pick.values()) {
            double e = error(rows, lead, p);
            if (e < smallest) {
                smallest = e;
                best = p;
            }
        }
        return best;
    }

    private static double rmse(List<Row> rows, int lead, Predictor predictor) {
        for (Row r : rows) {
            if (r.lead() == lead && r.predictor() == predictor) {
                return r.rmse();
            }
        }
        return Double.NaN;
    }

    static void write(Path file, List<Row> rows) throws IOException {
        List<String> lines = new ArrayList<>(List.of(HEADER));
        for (Row r : rows) {
            lines.add(String.format(Locale.ROOT, "%d,%s,%s,%s,%s,%d,%d,%d,%d", r.lead(), r.predictor(), r.rmse(),
                    r.bias(), r.r(), r.days(), r.smokyDays(), r.hits(), r.falseAlarms()));
        }
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            // na raiz do disco não há pasta a criar
            Files.createDirectories(parent);
        }
        Files.write(file, lines, StandardCharsets.UTF_8);
    }

    /**
     * As linhas do arquivo; nenhuma se ele não existe (o teste do passado ainda não rodou). Uma linha que não se lê (o
     * arquivo estragado ou de outra versão) vira {@link IOException} com o número e o texto dela.
     */
    static List<Row> read(Path file) throws IOException {
        if (!Files.exists(file)) {
            return List.of();
        }
        List<Row> rows = new ArrayList<>();
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank() || line.equals(HEADER)) {
                continue;
            }
            String[] f = line.split(",");
            try {
                rows.add(new Row(Integer.parseInt(f[0]), Predictor.valueOf(f[1]), Double.parseDouble(f[2]),
                        Double.parseDouble(f[3]), Double.parseDouble(f[4]), Integer.parseInt(f[5]),
                        Integer.parseInt(f[6]), Integer.parseInt(f[7]), Integer.parseInt(f[8])));
            } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
                throw new IOException("linha " + (i + 1) + " de " + file + " não se lê: " + line, e);
            }
        }
        return rows;
    }
}
