package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.app.ForecastErrors.Pick;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * A página do boletim diário de fumaça em Manaus: um HTML só, sem nada de fora (estilo, gráfico em SVG e mapas em PNG
 * dentro dele), a partir dos números do dia ({@link Data}). Quem junta os números é o {@link BulletinRun}.
 */
final class Bulletin {

    static final String UNDERESTIMATE_TITLE = "O modelo está bem abaixo do medido";
    static final String NO_ERRORS = "O teste do passado ainda não gravou os erros: rode :pyrosim-app:smokehindcast";

    private static final Locale PT = Locale.of("pt", "BR");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    /** Abaixo disso, a parte de um setor ou de uma faixa de distância não aparece. */
    private static final double SHOWN_SHARE = 0.05;

    /** Um dia que passou: a mediana dos sensores e o modelo com o que aconteceu, em PM2.5 (µg/m³); NaN sem medição. */
    record Recent(LocalDate date, double measured, double model) {
    }

    /** Um dia previsto, em PM2.5 (µg/m³): o modelo com os focos repetidos, sem focos novos e a híbrida (NaN sem
     * sensores). */
    record Lead(int lead, LocalDate date, double model, double noNewFires, double hybrid) {
    }

    /**
     * Os números do dia: a emissão, o último dia com focos, quantos sensores, os dias que passaram (o último é o dos
     * focos), os previstos, os erros do teste, os focos do último dia e as partes por setor visto de Manaus
     * ({@link FociCompass#SECTORS}), as partes da fumaça prevista por setor e por faixa de distância
     * ({@link FarMapRun#BANDS}), um mapa PNG por dia previsto e um aviso de fora (ou {@code null}).
     */
    record Data(LocalDate issued, LocalDate lastDay, int sensors, List<Recent> recent, List<Lead> leads,
                List<ForecastErrors.Row> errors, int fires, double[] fireSectors, double[] smokeSectors,
                double[] smokeBands, List<byte[]> maps, String note) {

        /** A mediana dos sensores no último dia com focos. */
        double measured() {
            return recent.isEmpty() ? Double.NaN : recent.getLast().measured();
        }

        /** O modelo no último dia com focos. */
        double model() {
            return recent.isEmpty() ? Double.NaN : recent.getLast().model();
        }
    }

    private Bulletin() {
    }

    /** Se o modelo ficou abaixo do medido por mais que o erro típico dele ({@code modelError}). */
    static boolean underestimates(double measured, double model, double modelError) {
        return measured - model > modelError;
    }

    /** O que vai em destaque na antecedência: o de menor erro no teste; sem os sensores, o modelo. */
    static Pick shown(List<ForecastErrors.Row> errors, int lead, boolean measured) {
        return measured ? ForecastErrors.best(errors, lead) : Pick.MODEL;
    }

    /** O PM2.5 da escolha no dia previsto: a persistência é o medido no último dia. */
    static double value(Pick pick, Lead lead, double measured) {
        return switch (pick) {
            case PERSISTENCE -> measured;
            case MODEL -> lead.model();
            case HYBRID -> lead.hybrid();
        };
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&#39;");
                default -> b.append(c);
            }
        }
        return b.toString();
    }

    static String html(Data d) {
        String last = d.lastDay().format(DAY);
        boolean measured = !Double.isNaN(d.measured());
        StringBuilder h = new StringBuilder();
        h.append("<!doctype html>\n<html lang=\"pt-BR\">\n<head>\n<meta charset=\"utf-8\">\n")
                .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
                .append("<title>Fumaça em Manaus, ").append(d.issued().format(DATE)).append("</title>\n")
                .append("<style>\n").append(STYLE).append("</style>\n</head>\n<body>\n<main>\n");
        h.append("<h1>Fumaça em Manaus</h1>\n<p class=\"sub\">Boletim de ").append(d.issued().format(DATE))
                .append(" · focos VIIRS até ").append(last).append(" (o último dia publicado pelo INPE) · vento ")
                .append("previsto do GFS</p>\n");
        if (d.note() != null) {
            h.append("<p class=\"warn\">").append(escape(d.note())).append("</p>\n");
        }
        double modelError = ForecastErrors.error(d.errors(), 1, Pick.MODEL);
        if (underestimates(d.measured(), d.model(), modelError)) {
            h.append("<div class=\"warn\"><strong>").append(UNDERESTIMATE_TITLE).append("</strong><p>Em ")
                    .append(last).append(" os sensores marcaram ").append(num(d.measured()))
                    .append(" µg/m³ e o modelo, ").append(num(d.model())).append(": a diferença passa do erro típico")
                    .append(" do modelo com 1 dia (").append(dec(modelError)).append(" µg/m³). A previsão do modelo")
                    .append(" parte dessa mesma fumaça, então deve ficar baixa também. A persistência e a híbrida")
                    .append(" partem do medido.</p></div>\n");
        }
        appendMeasured(h, d, last);
        appendForecast(h, d, last, measured);
        appendBands(h);
        appendOrigin(h, d, last);
        appendMaps(h, d, last);
        appendMethod(h);
        h.append("<footer>Gerado pelo PyroSim em ").append(d.issued().format(DATE))
                .append(" (<code>:pyrosim-app:bulletin</code>).</footer>\n</main>\n<div id=\"tip\" role=\"status\">")
                .append("</div>\n<script>\n").append(SCRIPT).append("</script>\n</body>\n</html>\n");
        return h.toString();
    }

    private static void appendMeasured(StringBuilder h, Data d, String last) {
        h.append("<h2>O que se mediu</h2>\n<div class=\"tiles\">\n");
        tile(h, last + " · sensores", d.measured(), String.format(PT, "mediana de %d sensores PurpleAir em Manaus",
                d.sensors()));
        tile(h, last + " · modelo", d.model(), "o modelo com os focos e o vento reais (fases 23 e 30)");
        h.append("</div>\n<div class=\"card\">\n<p class=\"keys\"><span class=\"key\"><b class=\"k sensors\"></b>")
                .append("Sensores (mediana)</span><span class=\"key\"><b class=\"k model\"></b>Modelo</span></p>\n")
                .append(chart(d.recent())).append("\n<details><summary>Os números dos últimos dias</summary>\n")
                .append("<div class=\"scroll\"><table><thead><tr><th>dia</th><th>sensores (µg/m³)</th>")
                .append("<th>modelo (µg/m³)</th></tr></thead><tbody>\n");
        for (Recent r : d.recent()) {
            h.append("<tr><td>").append(r.date().format(DAY)).append("</td><td>").append(num(r.measured()))
                    .append("</td><td>").append(num(r.model())).append("</td></tr>\n");
        }
        h.append("</tbody></table></div></details>\n</div>\n");
    }

    private static void appendForecast(StringBuilder h, Data d, String last, boolean measured) {
        boolean errors = !d.errors().isEmpty();
        h.append("<h2>Os próximos 3 dias</h2>\n");
        if (!errors) {
            h.append("<p class=\"warn\">").append(NO_ERRORS).append("</p>\n");
        }
        h.append("<div class=\"tiles\">\n");
        for (Lead l : d.leads()) {
            Pick p = shown(d.errors(), l.lead(), measured);
            double v = value(p, l, d.measured());
            String detail = "da " + pickName(p, last) + (errors ? " · erro típico no teste de 2026: "
                    + dec(ForecastErrors.error(d.errors(), l.lead(), p)) + " µg/m³" : "");
            tile(h, l.date().format(DAY) + " · " + days(l.lead()), v, detail);
        }
        h.append("</div>\n<p class=\"note\">O número de cada dia é o da previsão que errou menos no teste de 2026 ")
                .append("(fase 28) naquela antecedência, entre a persistência (o medido em ").append(last)
                .append(" repetido), o modelo e a híbrida (o medido mais a mudança que o modelo prevê). O erro é a ")
                .append("raiz do erro quadrático médio. O do modelo é o maior entre os dois ventos testados, o ")
                .append("previsto a 100 m e o analisado em 925/850 hPa: o vento previsto em 925/850 hPa, usado ")
                .append("aqui, não tem previsão antiga para testar. O da híbrida é o do teste com o vento previsto a ")
                .append("100 m.</p>\n");
        h.append("<div class=\"card scroll\"><table><thead><tr><th>dia</th><th>modelo (focos de ").append(last)
                .append(" repetidos)</th><th>sem focos novos</th><th>híbrida</th><th>persistência</th></tr>")
                .append("</thead><tbody>\n");
        for (Lead l : d.leads()) {
            h.append("<tr><td>").append(l.date().format(DAY)).append(" (").append(days(l.lead())).append(")</td><td>")
                    .append(num(l.model())).append(error(d, l.lead(), Pick.MODEL)).append("</td><td>")
                    .append(num(l.noNewFires())).append("</td><td>").append(num(l.hybrid()))
                    .append(error(d, l.lead(), Pick.HYBRID)).append("</td><td>").append(num(d.measured()))
                    .append(error(d, l.lead(), Pick.PERSISTENCE)).append("</td></tr>\n");
        }
        h.append("</tbody></table><p class=\"note\">Em µg/m³; entre parênteses, o erro típico no teste de 2026.")
                .append(" \"Sem focos novos\" só tem a fumaça que já estava no ar no fim de ").append(last)
                .append(" e não foi testada como previsão.</p></div>\n");
    }

    private static String error(Data d, int lead, Pick pick) {
        double e = ForecastErrors.error(d.errors(), lead, pick);
        return Double.isNaN(e) ? "" : " <span class=\"err\">(" + dec(e) + ")</span>";
    }

    private static void appendBands(StringBuilder h) {
        h.append("<p class=\"bands\">");
        String[] ranges = {"até 9,0", "9,1 a 35,4", "35,5 a 55,4", "55,5 ou mais"};
        for (int i = 0; i < ranges.length; i++) {
            AirQuality q = AirQuality.values()[i];
            h.append(chip(q)).append(" <span class=\"note\">").append(ranges[i]).append("</span> ");
        }
        h.append("<br><span class=\"note\">Faixas do índice de qualidade do ar da EPA (2024) para o PM2.5 em 24 h.")
                .append(" Padrão brasileiro de 24 h em vigor desde 2025: ")
                .append(num(AirQuality.BRAZIL_STANDARD)).append(" µg/m³ (Resolução CONAMA 506/2024).</span></p>\n");
    }

    private static void appendOrigin(StringBuilder h, Data d, String last) {
        h.append("<h2>De onde vem</h2>\n<div class=\"card\"><p>").append(String.format(PT, "%,d", d.fires()))
                .append(" focos VIIRS em ").append(last).append(" no quadrado de 2.000 km em volta de Manaus. Por ")
                .append("setor visto de Manaus: ").append(sectors(d.fireSectors())).append(".</p>\n<p>A fumaça ")
                .append("prevista para os 3 dias, supondo que os focos de ").append(last).append(" se repitam, ")
                .append("viria de: ").append(sectors(d.smokeSectors())).append("; ").append(bands(d.smokeBands()))
                .append(" de distância.</p></div>\n");
    }

    private static void appendMaps(StringBuilder h, Data d, String last) {
        h.append("<h2>Os mapas da fumaça prevista</h2>\n<div class=\"maps\">\n");
        for (int k = 0; k < d.maps().size() && k < d.leads().size(); k++) {
            Lead l = d.leads().get(k);
            String caption = l.date().format(DAY) + " (" + days(l.lead()) + ")";
            h.append("<figure><img alt=\"Fumaça prevista em ").append(caption).append("\" src=\"data:image/png;base64,")
                    .append(Base64.getEncoder().encodeToString(d.maps().get(k))).append("\"><figcaption>")
                    .append(caption).append("</figcaption></figure>\n");
        }
        h.append("</div>\n<p class=\"note\">Quadrado de 2.000 km, norte para cima. Véu cinza: a fumaça prevista, ")
                .append("média das 0, 6, 12 e 18 h UTC (mais opaco, mais fumaça, de 1 a 300 µg/m³). Pontos ")
                .append("vermelhos: os focos de ").append(last).append(", que a previsão repete. Fundo: a cobertura ")
                .append("do solo do ESA WorldCover.</p>\n");
    }

    private static void appendMethod(StringBuilder h) {
        h.append("<h2>Como é feito e os limites</h2>\n<ul class=\"note\">\n")
                .append("<li>O modelo de puffs da fase 23 anda com os focos VIIRS do INPE e o vento do GFS; desde a ")
                .append("fase 30, a queima de cada foco se espalha pelo ciclo do dia. PM2.5 = ")
                .append(String.format(PT, "%.2f", SmokeVeil.SENSOR_BACKGROUND)).append(" + ")
                .append(String.format(PT, "%.3f", SmokeVeil.SENSOR_SCALE)).append(" × a fumaça do modelo, do ")
                .append("ajuste por mínimos quadrados contra os sensores em 2023–2025.</li>\n")
                .append("<li>Para prever, repete os focos do último dia publicado nos 3 dias seguintes, com o vento ")
                .append("previsto em 925/850 hPa.</li>\n")
                .append("<li>Nos episódios fortes, o modelo fica bem abaixo dos sensores; a persistência e a ")
                .append("híbrida partem do medido.</li>\n")
                .append("<li>Os erros vêm de um ano só de teste (agosto a novembro de 2026).</li>\n")
                .append("<li>Os focos do INPE saem com 1 ou 2 dias de atraso: a previsão começa no dia seguinte ao ")
                .append("último publicado.</li>\n")
                .append("<li>Detalhes em <code>docs/fase-23.md</code>, <code>docs/fase-28.md</code> e ")
                .append("<code>docs/fase-29.md</code> do PyroSim.</li>\n</ul>\n");
    }

    private static void tile(StringBuilder h, String label, double value, String detail) {
        AirQuality q = AirQuality.of(value);
        h.append("<div class=\"card\"><div class=\"label\">").append(escape(label)).append("</div><div><span ")
                .append("class=\"num\">").append(num(value)).append("</span><span class=\"unit\"> µg/m³</span></div>")
                .append("<div>").append(chip(q));
        if (AirQuality.aboveBrazilStandard(value)) {
            h.append(" <span class=\"note\">acima do padrão brasileiro de 24 h</span>");
        }
        h.append("</div><div class=\"note\">").append(escape(detail)).append("</div></div>\n");
    }

    private static String chip(AirQuality q) {
        return "<span class=\"band\"><i style=\"background:" + q.color + "\"></i>" + q.label + "</span>";
    }

    private static String pickName(Pick p, String last) {
        return switch (p) {
            case PERSISTENCE -> "persistência (o medido em " + last + ")";
            case MODEL -> "previsão do modelo";
            case HYBRID -> "híbrida (o medido mais a mudança prevista)";
        };
    }

    private static String days(int lead) {
        return lead + (lead == 1 ? " dia" : " dias");
    }

    private static String num(double v) {
        return Double.isNaN(v) ? "—" : String.format(PT, "%.0f", v);
    }

    private static String dec(double v) {
        return Double.isNaN(v) ? "—" : String.format(PT, "%.1f", v);
    }

    private static String sectors(double[] shares) {
        List<String> parts = new ArrayList<>();
        for (int s = 0; s < shares.length; s++) {
            if (shares[s] >= SHOWN_SHARE) {
                parts.add(String.format(PT, "%s %.0f%%", FociCompass.SECTORS[s], 100 * shares[s]));
            }
        }
        return parts.isEmpty() ? "—" : String.join(" · ", parts);
    }

    private static String bands(double[] shares) {
        List<String> parts = new ArrayList<>();
        for (int b = 0; b < shares.length; b++) {
            if (shares[b] >= SHOWN_SHARE) {
                String label = b + 1 < FarMapRun.BANDS.length
                        ? String.format(PT, "%.0f a %.0f km", FarMapRun.BANDS[b], FarMapRun.BANDS[b + 1])
                        : String.format(PT, "mais de %.0f km", FarMapRun.BANDS[b]);
                parts.add(String.format(PT, "%s %.0f%%", label, 100 * shares[b]));
            }
        }
        return parts.isEmpty() ? "—" : String.join(" · ", parts);
    }

    /**
     * O gráfico dos dias que passaram: os sensores e o modelo em linhas de 2 px, um eixo só, as marcas de 35,5 µg/m³
     * (ruim para grupos sensíveis) e do padrão brasileiro, e uma área de toque por dia para a dica.
     */
    static String chart(List<Recent> recent) {
        int width = 640;
        int height = 260;
        int left = 40;
        int right = 56;
        int top = 14;
        int bottom = 30;
        double max = 60;
        for (Recent r : recent) {
            for (double v : new double[] {r.measured(), r.model()}) {
                max = Double.isNaN(v) ? max : Math.max(max, v);
            }
        }
        int tick = max > 150 ? 50 : 25;
        double yMax = Math.ceil(max / tick) * tick;
        int n = recent.size();
        double plotW = width - left - right;
        double plotH = height - top - bottom;
        double step = n > 1 ? plotW / (n - 1) : plotW;
        double[] xs = new double[n];
        for (int i = 0; i < n; i++) {
            xs[i] = n > 1 ? left + i * step : left + plotW / 2;
        }
        StringBuilder s = new StringBuilder();
        s.append(String.format(Locale.ROOT, "<svg class=\"chart\" viewBox=\"0 0 %d %d\" role=\"img\" aria-label=\"",
                width, height)).append("PM2.5 diário em Manaus nos últimos dias: Sensores (mediana) e Modelo\">");
        for (double v = 0; v <= yMax + 1e-9; v += tick) {
            double y = top + plotH * (1 - v / yMax);
            s.append(String.format(Locale.ROOT, "<line class=\"%s\" x1=\"%d\" x2=\"%.1f\" y1=\"%.1f\" y2=\"%.1f\"/>",
                    v == 0 ? "axis" : "grid", left, left + plotW, y, y));
            s.append(String.format(Locale.ROOT, "<text x=\"%d\" y=\"%.1f\" text-anchor=\"end\">%s</text>", left - 6,
                    y + 4, num(v)));
        }
        double[] refs = {SmokeSkill.SMOKY, AirQuality.BRAZIL_STANDARD};
        String[] refLabels = {"35,5 · ruim para grupos sensíveis", "50 · padrão brasileiro de 24 h"};
        double[] refYs = new double[refs.length];
        for (int k = 0; k < refs.length; k++) {
            refYs[k] = top + plotH * (1 - refs[k] / yMax);
        }
        // com a escala alta, as duas linhas ficam perto: o rótulo do 35,5 desce para baixo da linha dele
        boolean below = refYs[0] - refYs[1] < 18;
        for (int k = 0; k < refs.length; k++) {
            double y = refYs[k];
            s.append(String.format(Locale.ROOT, "<line class=\"ref\" x1=\"%d\" x2=\"%.1f\" y1=\"%.1f\" y2=\"%.1f\"/>",
                    left, left + plotW, y, y));
            s.append(String.format(Locale.ROOT, "<text class=\"reflabel\" x=\"%d\" y=\"%.1f\">%s</text>", left + 4,
                    k == 0 && below ? y + 15 : y - 4, refLabels[k]));
        }
        for (int i = 0; i < n; i++) {
            s.append(String.format(Locale.ROOT, "<text x=\"%.1f\" y=\"%d\" text-anchor=\"middle\">%s</text>", xs[i],
                    height - 10, recent.get(i).date().format(DAY)));
        }
        double[] sensors = recent.stream().mapToDouble(Recent::measured).toArray();
        double[] model = recent.stream().mapToDouble(Recent::model).toArray();
        series(s, "sensors", xs, sensors, top, plotH, yMax);
        series(s, "model", xs, model, top, plotH, yMax);
        endLabels(s, xs, sensors, model, top, plotH, yMax);
        s.append(String.format(Locale.ROOT, "<line class=\"cross\" x1=\"0\" x2=\"0\" y1=\"%d\" y2=\"%.1f\" "
                + "style=\"display:none\"/>", top, top + plotH));
        for (int i = 0; i < n; i++) {
            Recent r = recent.get(i);
            double w = n > 1 ? step : plotW;
            s.append(String.format(Locale.ROOT, "<rect class=\"hit\" tabindex=\"0\" x=\"%.1f\" y=\"%d\" width=\"%.1f\""
                    + " height=\"%.1f\" data-x=\"%.1f\"", xs[i] - w / 2, top, w, plotH, xs[i]))
                    .append(" data-date=\"").append(r.date().format(DAY)).append("\" data-s=\"")
                    .append(reading(r.measured())).append("\" data-m=\"").append(reading(r.model()))
                    .append("\" aria-label=\"").append(r.date().format(DAY)).append(": sensores ")
                    .append(reading(r.measured())).append(", modelo ").append(reading(r.model())).append("\"/>");
        }
        return s.append("</svg>").toString();
    }

    private static String reading(double v) {
        return Double.isNaN(v) ? "sem dado" : num(v) + " µg/m³";
    }

    /** Uma série: um trecho de linha por sequência de dias com valor (o dia sem valor interrompe) e os pontos. */
    private static void series(StringBuilder s, String name, double[] xs, double[] values, int top, double plotH,
                               double yMax) {
        StringBuilder path = new StringBuilder();
        int points = 0;
        for (int i = 0; i <= values.length; i++) {
            boolean has = i < values.length && !Double.isNaN(values[i]);
            if (has) {
                path.append(points == 0 ? "M" : "L").append(String.format(Locale.ROOT, "%.1f %.1f", xs[i],
                        top + plotH * (1 - values[i] / yMax)));
                points++;
            } else {
                if (points >= 2) {
                    s.append("<path class=\"line ").append(name).append("\" d=\"").append(path).append("\"/>");
                }
                path.setLength(0);
                points = 0;
            }
        }
        for (int i = 0; i < values.length; i++) {
            if (!Double.isNaN(values[i])) {
                s.append(String.format(Locale.ROOT, "<circle class=\"dot %s\" cx=\"%.1f\" cy=\"%.1f\" r=\"4\"/>",
                        name, xs[i], top + plotH * (1 - values[i] / yMax)));
            }
        }
    }

    /** O valor no fim de cada linha, se os dois rótulos não se encostam (senão ficam a legenda e a dica). */
    private static void endLabels(StringBuilder s, double[] xs, double[] sensors, double[] model, int top,
                                  double plotH, double yMax) {
        int n = xs.length;
        if (n == 0) {
            return;
        }
        double ys = top + plotH * (1 - sensors[n - 1] / yMax);
        double ym = top + plotH * (1 - model[n - 1] / yMax);
        if (Math.abs(ys - ym) < 14) {
            // NaN não entra aqui: com um rótulo só, nada se encosta
            return;
        }
        for (double[] v : new double[][] {{ys, sensors[n - 1]}, {ym, model[n - 1]}}) {
            if (!Double.isNaN(v[1])) {
                s.append(String.format(Locale.ROOT, "<text class=\"endlabel\" x=\"%.1f\" y=\"%.1f\">%s</text>",
                        xs[n - 1] + 8, v[0] + 4, num(v[1])));
            }
        }
    }

    private static final String STYLE = """
            :root { color-scheme: light; --page: #f9f9f7; --surface: #fcfcfb; --ink: #0b0b0b; --ink2: #52514e;
              --muted: #898781; --grid: #e1e0d9; --axis: #c3c2b7; --border: rgba(11, 11, 11, 0.10);
              --s1: #2a78d6; --s2: #eb6834; --warn: #fff1e8; }
            @media (prefers-color-scheme: dark) {
              :root:not([data-theme="light"]) { color-scheme: dark; --page: #0d0d0d; --surface: #1a1a19;
                --ink: #f0efec; --ink2: #c3c2b7; --muted: #898781; --grid: #2c2c2a; --axis: #383835;
                --border: rgba(255, 255, 255, 0.10); --s1: #3987e5; --s2: #d95926; --warn: #2b1f17; }
            }
            :root[data-theme="dark"] { color-scheme: dark; --page: #0d0d0d; --surface: #1a1a19; --ink: #f0efec;
              --ink2: #c3c2b7; --muted: #898781; --grid: #2c2c2a; --axis: #383835;
              --border: rgba(255, 255, 255, 0.10); --s1: #3987e5; --s2: #d95926; --warn: #2b1f17; }
            body { margin: 0; background: var(--page); color: var(--ink);
              font: 16px/1.5 system-ui, -apple-system, "Segoe UI", sans-serif; }
            main { max-width: 960px; margin: 0 auto; padding: 16px; }
            h1 { font-size: 1.6rem; margin: 8px 0 4px; }
            h2 { font-size: 1.15rem; margin: 28px 0 10px; }
            .sub, .note, .label, footer { color: var(--ink2); }
            .sub { margin: 0; }
            .note, .label { font-size: 0.9rem; }
            footer { font-size: 0.85rem; margin: 32px 0 8px; }
            .card { background: var(--surface); border: 1px solid var(--border); border-radius: 12px;
              padding: 14px 16px; margin: 0 0 12px; }
            .tiles { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 12px; }
            .tiles .card { margin: 0; }
            .num { font-size: 2.25rem; font-weight: 600; line-height: 1.15; }
            .unit { color: var(--ink2); }
            .band { display: inline-flex; align-items: center; gap: 6px; font-size: 0.9rem; }
            .band i { width: 10px; height: 10px; border-radius: 2px; display: inline-block; }
            .bands { line-height: 2; }
            .warn { background: var(--warn); border-left: 4px solid #ec835a; border-radius: 8px;
              padding: 10px 14px; margin: 16px 0; }
            .warn p { margin: 4px 0 0; }
            .scroll { overflow-x: auto; }
            table { border-collapse: collapse; width: 100%; font-variant-numeric: tabular-nums; }
            th, td { text-align: right; padding: 6px 8px; border-bottom: 1px solid var(--grid); white-space: nowrap; }
            th:first-child, td:first-child { text-align: left; }
            th { font-weight: 600; color: var(--ink2); font-size: 0.85rem; }
            .err { color: var(--muted); }
            summary { cursor: pointer; color: var(--ink2); margin-top: 8px; }
            .keys { margin: 0 0 4px; }
            .key { display: inline-flex; align-items: center; gap: 6px; margin-right: 16px; color: var(--ink2);
              font-size: 0.9rem; }
            .k { display: inline-block; width: 16px; height: 2px; border-radius: 1px; }
            .k.sensors { background: var(--s1); }
            .k.model { background: var(--s2); }
            .chart { width: 100%; height: auto; display: block; }
            .chart text { fill: var(--muted); font-size: 12px; }
            .chart .endlabel { fill: var(--ink); font-weight: 600; }
            .chart .reflabel { fill: var(--ink2); font-size: 11px; }
            @media (max-width: 520px) {
              .chart text { font-size: 20px; }
              .chart .reflabel { font-size: 17px; }
            }
            .grid { stroke: var(--grid); stroke-width: 1; }
            .axis, .ref, .cross { stroke: var(--axis); stroke-width: 1; }
            .line { fill: none; stroke-width: 2; stroke-linejoin: round; stroke-linecap: round; }
            .line.sensors { stroke: var(--s1); }
            .line.model { stroke: var(--s2); }
            .dot { stroke: var(--surface); stroke-width: 2; }
            .dot.sensors { fill: var(--s1); }
            .dot.model { fill: var(--s2); }
            .hit { fill: transparent; outline: none; }
            .hit:focus { fill: var(--grid); fill-opacity: 0.35; }
            .maps { display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 12px; }
            figure { margin: 0; }
            figure img { width: 100%; height: auto; display: block; border-radius: 8px; }
            figcaption { color: var(--ink2); font-size: 0.9rem; margin-top: 4px; }
            #tip { position: fixed; display: none; pointer-events: none; background: var(--surface);
              color: var(--ink); border: 1px solid var(--border); border-radius: 8px; padding: 6px 10px;
              font-size: 0.85rem; box-shadow: 0 2px 8px rgba(0, 0, 0, 0.15); }
            #tip .row { display: flex; align-items: center; gap: 6px; }
            #tip .v { font-weight: 600; }
            """;

    /** A dica do gráfico: a mesma no toque, no mouse e no foco do teclado; o texto entra por textContent. */
    private static final String SCRIPT = """
            (function () {
              var tip = document.getElementById('tip');
              document.querySelectorAll('svg.chart .hit').forEach(function (r) {
                var cross = r.ownerSVGElement.querySelector('.cross');
                function show() {
                  tip.textContent = '';
                  var date = document.createElement('strong');
                  date.textContent = r.dataset.date;
                  tip.appendChild(date);
                  [['sensors', r.dataset.s, 'Sensores'], ['model', r.dataset.m, 'Modelo']].forEach(function (x) {
                    var row = document.createElement('div');
                    row.className = 'row';
                    var key = document.createElement('b');
                    key.className = 'k ' + x[0];
                    var value = document.createElement('span');
                    value.className = 'v';
                    value.textContent = x[1];
                    row.appendChild(key);
                    row.appendChild(value);
                    row.appendChild(document.createTextNode(' ' + x[2]));
                    tip.appendChild(row);
                  });
                  cross.setAttribute('x1', r.dataset.x);
                  cross.setAttribute('x2', r.dataset.x);
                  cross.style.display = '';
                  var b = r.getBoundingClientRect();
                  tip.style.display = 'block';
                  var x = Math.min(b.left + b.width / 2 + 12, window.innerWidth - tip.offsetWidth - 8);
                  tip.style.left = Math.max(8, x) + 'px';
                  tip.style.top = (b.top + 8) + 'px';
                }
                function hide() {
                  tip.style.display = 'none';
                  cross.style.display = 'none';
                }
                r.addEventListener('pointerenter', show);
                r.addEventListener('focus', show);
                r.addEventListener('pointerleave', hide);
                r.addEventListener('blur', hide);
              });
            })();
            """;
}
