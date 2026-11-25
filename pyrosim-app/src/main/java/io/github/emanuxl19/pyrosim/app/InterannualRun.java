package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.ClimateIndices;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import io.github.emanuxl19.pyrosim.geo.OpenMeteoDaily;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import javax.imageio.ImageIO;

/**
 * Variação entre anos: o total de focos de agosto a outubro na região da {@link RegionalCounts}, de 2004 a 2026,
 * pelo satélite de referência do INPE (AQUA_M-T), o mesmo em todos os anos. Uso:
 * {@code ./gradlew :pyrosim-app:interannual}.
 * <p>
 * O alvo é o logaritmo do total, ajustado por mínimos quadrados. Os previsores conhecidos antes de agosto são o ONI
 * de maio a julho (El Niño), o TNA de maio a julho (Atlântico Norte tropical), a chuva de janeiro a julho na região
 * (ERA5) e o total da estação anterior. A chuva e o ONI de agosto a outubro entram só como explicação, porque não
 * se conhecem antes da estação. A validação deixa um ano de fora em 2004-2025, e 2026 é o teste fora do tempo.
 */
public final class InterannualRun {

    private static final int FIRST = 2003;
    private static final int MODEL_FIRST = 2004;
    private static final int TEST = 2026;
    private static final String AQUA = "AQUA_M-T";

    private InterannualRun() {
    }

    /** Um modelo: nome, previsores escolhidos e se ele vale como previsão (só usa o que se sabe antes de agosto). */
    private record Model(String name, int[] predictors, boolean forecast) {
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args.length > 0 ? args[0] : "results/interanual");
        RegionalCounts.Box region = RegionalCounts.region();
        Predicate<FireDetection> inRegion = f -> region.contains(f.latitude(), f.longitude())
                && f.timeUtc().getMonthValue() >= 8 && f.timeUtc().getMonthValue() <= 10;

        int years = TEST - FIRST + 1;
        double[] total = new double[years];
        for (int year = FIRST; year < TEST; year++) {
            total[year - FIRST] = InpeFocos.read(InpeFocos.referenceBrazil(year), inRegion).size();
        }
        for (int month = 8; month <= 10; month++) {
            total[TEST - FIRST] += InpeFocos.read(InpeFocos.monthlyBrazil(YearMonth.of(TEST, month)),
                    inRegion.and(f -> f.satellite().equals(AQUA))).size();
        }

        Map<String, Double> oni = ClimateIndices.oni();
        Map<YearMonth, Double> tna = ClimateIndices.tna();
        double[][] rain = rain(region); // [ano][0 = jan-jul, 1 = ago-out], média de 5 pontos do ERA5

        // previsores por ano: [0] ONI mai-jul, [1] TNA mai-jul, [2](mm), [3] log do total anterior,
        // [4] chuva ago-out (mm), [5] ONI ago-out
        double[][] all = new double[years][];
        for (int year = MODEL_FIRST; year <= TEST; year++) {
            all[year - FIRST] = new double[] {oni.get("MJJ " + year), ClimateIndices.mean(tna, year, 5, 7),
                    rain[year - FIRST][0], Math.log(total[year - 1 - FIRST]), rain[year - FIRST][1],
                    oni.get("ASO " + year)};
        }

        List<String> report = new ArrayList<>();
        report.add(String.format(Locale.ROOT, "focos do satelite de referencia (AQUA_M-T) de ago-out na regiao de"
                + " %.2f a %.2f de latitude e %.2f a %.2f de longitude", region.south(), region.north(),
                region.west(), region.east()));
        report.add("  ano  | focos  | ONI mai-jul | ONI ago-out | TNA mai-jul | chuva jan-jul | chuva ago-out");
        for (int year = MODEL_FIRST; year <= TEST; year++) {
            double[] p = all[year - FIRST];
            report.add(String.format(Locale.ROOT, "  %d | %6.0f |    %+5.2f    |    %+5.2f    |    %+5.2f    |"
                    + "     %5.0f mm  |    %4.0f mm", year, total[year - FIRST], p[0], p[5], p[1], p[2], p[4]));
        }

        List<Model> models = List.of(
                new Model("media (climatologia)", new int[] {}, true),
                new Model("ONI mai-jul", new int[] {0}, true),
                new Model("TNA mai-jul", new int[] {1}, true),
                new Model("chuva jan-jul", new int[] {2}, true),
                new Model("estacao anterior", new int[] {3}, true),
                new Model("ONI + TNA mai-jul", new int[] {0, 1}, true),
                new Model("ONI + TNA + chuva jan-jul", new int[] {0, 1, 2}, true),
                new Model("chuva ago-out (explicativo)", new int[] {4}, false),
                new Model("ONI ago-out (explicativo)", new int[] {5}, false));

        int n = TEST - MODEL_FIRST;
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            y[i] = Math.log(total[MODEL_FIRST + i - FIRST]);
        }
        double[] climatology = LeastSquares.leaveOneOut(new double[n][0], y);
        double climatologyError = squaredError(climatology, y);

        report.add("");
        report.add(String.format(Locale.ROOT, "log do total, minimos quadrados; validacao deixando um ano de fora em"
                + " %d-%d (%d anos); teste em %d (observado %.0f):", MODEL_FIRST, TEST - 1, n, TEST,
                total[TEST - FIRST]));
        Map<String, double[]> looByModel = new LinkedHashMap<>();
        Map<String, Double> testByModel = new LinkedHashMap<>();
        for (Model model : models) {
            double[][] x = new double[n][];
            for (int i = 0; i < n; i++) {
                x[i] = select(all[MODEL_FIRST + i - FIRST], model.predictors());
            }
            double[] loo = LeastSquares.leaveOneOut(x, y);
            looByModel.put(model.name(), loo);
            var fit = LeastSquares.fit(x, y);
            double test = Math.exp(fit.predict(select(all[TEST - FIRST], model.predictors())));
            testByModel.put(model.name(), test);
            StringBuilder coefficients = new StringBuilder();
            for (double c : fit.coefficients()) {
                coefficients.append(String.format(Locale.ROOT, " %+.4f", c));
            }
            report.add(String.format(Locale.ROOT, "  %-28s | erro tipico x%.2f | ganho sobre a media %+.2f | Spearman"
                    + " %s | %d previsto %6.0f (x%.2f do observado) | coef%s", model.name(),
                    Math.exp(Math.sqrt(squaredError(loo, y) / n)), 1 - squaredError(loo, y) / climatologyError,
                    model.predictors().length == 0 ? " n/d " : String.format(Locale.ROOT, "%+.2f",
                            Ranks.spearman(loo, y)), TEST, test, test / total[TEST - FIRST], coefficients));
        }
        report.add("  erro tipico: exp da raiz do erro quadratico medio do log (x2,00 = erra pelo dobro ou pela"
                + " metade); ganho sobre a media: 1 - erro do modelo / erro da media, ambos deixando um ano de fora");

        // ano a ano: observado, previsores e a previsão de dois modelos (sem o próprio ano; 2026 com 2004-2025)
        report.add("");
        report.add("  ano  | focos  | ONI mai-jul | ONI ago-out | TNA mai-jul | chuva jan-jul | chuva ago-out |"
                + " previsto ONI+TNA | explicado chuva ago-out");
        double[] forecast = looByModel.get("ONI + TNA mai-jul");
        double[] explained = looByModel.get("chuva ago-out (explicativo)");
        for (int year = MODEL_FIRST; year <= TEST; year++) {
            double[] p = all[year - FIRST];
            int i = year - MODEL_FIRST;
            double f1 = year == TEST ? testByModel.get("ONI + TNA mai-jul") : Math.exp(forecast[i]);
            double f2 = year == TEST ? testByModel.get("chuva ago-out (explicativo)") : Math.exp(explained[i]);
            report.add(String.format(Locale.ROOT, "  %d | %6.0f |    %+5.2f    |    %+5.2f    |    %+5.2f    |"
                    + "     %5.0f mm  |    %4.0f mm    |      %6.0f      |     %6.0f", year, total[year - FIRST], p[0],
                    p[5], p[1], p[2], p[4], f1, f2));
        }
        report.forEach(System.out::println);
        Files.createDirectories(output);
        Files.write(output.resolve("interanual.txt"), report, StandardCharsets.UTF_8);
        ImageIO.write(chart(total, looByModel.get("ONI mai-jul"), all), "png", output.resolve("interanual.png").toFile());
    }

    /** Chuva média de 5 pontos do ERA5 (centro e centros dos quadrantes): [ano][jan-jul, ago-out], em mm. */
    private static double[][] rain(RegionalCounts.Box region) throws IOException {
        double latC = (region.south() + region.north()) / 2;
        double lonC = (region.west() + region.east()) / 2;
        double dLat = (region.north() - region.south()) / 4;
        double dLon = (region.east() - region.west()) / 4;
        double[][] points = {{latC, lonC}, {latC - dLat, lonC - dLon}, {latC - dLat, lonC + dLon},
                {latC + dLat, lonC - dLon}, {latC + dLat, lonC + dLon}};
        double[][] rain = new double[TEST - FIRST + 1][2];
        for (double[] point : points) {
            for (OpenMeteoDaily.Day day : OpenMeteoDaily.daily(point[0], point[1], LocalDate.of(FIRST, 1, 1),
                    LocalDate.of(TEST, 10, 31))) {
                int month = day.date().getMonthValue();
                if (month <= 10) {
                    rain[day.date().getYear() - FIRST][month <= 7 ? 0 : 1] += day.precipitationMillimeters()
                            / points.length;
                }
            }
        }
        return rain;
    }

    private static double[] select(double[] all, int[] chosen) {
        double[] result = new double[chosen.length];
        for (int k = 0; k < chosen.length; k++) {
            result[k] = all[chosen[k]];
        }
        return result;
    }

    private static double squaredError(double[] predicted, double[] observed) {
        double sum = 0;
        for (int i = 0; i < observed.length; i++) {
            sum += (predicted[i] - observed[i]) * (predicted[i] - observed[i]);
        }
        return sum;
    }

    /**
     * Focos por ano em escala logarítmica: observado em laranja, previsão do modelo do ONI de maio a julho em ciano
     * (cada ano previsto sem ele), e 2026 previsto com o modelo ajustado em 2004-2025.
     */
    private static BufferedImage chart(double[] total, double[] loo, double[][] all) {
        int width = 900;
        int height = 420;
        int left = 70;
        int right = 20;
        int top = 30;
        int bottom = 50;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x20, 0x20, 0x24));
        g.fillRect(0, 0, width, height);
        double minLog = Math.log10(300);
        double maxLog = Math.log10(5000);
        int years = TEST - MODEL_FIRST + 1;
        java.util.function.IntUnaryOperator xOf = i -> left + i * (width - left - right) / (years - 1);
        java.util.function.DoubleUnaryOperator yOf = v -> top + (maxLog - Math.log10(v)) / (maxLog - minLog)
                * (height - top - bottom);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        for (int level : new int[] {500, 1000, 2000, 5000}) {
            int yy = (int) yOf.applyAsDouble(level);
            g.setColor(new Color(0x40, 0x40, 0x48));
            g.drawLine(left, yy, width - right, yy);
            g.setColor(Color.LIGHT_GRAY);
            g.drawString(String.format(Locale.ROOT, "%,d", level).replace(',', '.'), 8, yy + 4);
        }
        for (int i = 0; i < years; i += 2) {
            g.drawString(Integer.toString(MODEL_FIRST + i), xOf.applyAsInt(i) - 14, height - bottom + 20);
        }
        g.setStroke(new BasicStroke(2.5f));
        g.setColor(new Color(0xFF, 0x9A, 0x1F));
        for (int i = 1; i < years; i++) {
            g.drawLine(xOf.applyAsInt(i - 1), (int) yOf.applyAsDouble(total[MODEL_FIRST + i - 1 - FIRST]),
                    xOf.applyAsInt(i), (int) yOf.applyAsDouble(total[MODEL_FIRST + i - FIRST]));
        }
        g.setColor(new Color(0x00, 0xE5, 0xFF));
        for (int i = 1; i < loo.length; i++) {
            g.drawLine(xOf.applyAsInt(i - 1), (int) yOf.applyAsDouble(Math.exp(loo[i - 1])), xOf.applyAsInt(i),
                    (int) yOf.applyAsDouble(Math.exp(loo[i])));
        }
        double[][] x = new double[loo.length][];
        double[] y = new double[loo.length];
        for (int i = 0; i < loo.length; i++) {
            x[i] = new double[] {all[MODEL_FIRST + i - FIRST][0]};
            y[i] = Math.log(total[MODEL_FIRST + i - FIRST]);
        }
        double test = Math.exp(LeastSquares.fit(x, y).predict(new double[] {all[TEST - FIRST][0]}));
        int xt = xOf.applyAsInt(years - 1);
        g.drawLine(xOf.applyAsInt(years - 2), (int) yOf.applyAsDouble(Math.exp(loo[loo.length - 1])), xt,
                (int) yOf.applyAsDouble(test));
        g.drawOval(xt - 6, (int) yOf.applyAsDouble(test) - 6, 12, 12);
        g.setColor(new Color(0xFF, 0x9A, 0x1F));
        g.drawString("observado (AQUA, ago-out)", left + 10, top + 4);
        g.setColor(new Color(0x00, 0xE5, 0xFF));
        g.drawString("previsto pelo ONI de mai-jul (cada ano sem ele; 2026 com 2004-2025)", left + 200, top + 4);
        g.dispose();
        return image;
    }
}
