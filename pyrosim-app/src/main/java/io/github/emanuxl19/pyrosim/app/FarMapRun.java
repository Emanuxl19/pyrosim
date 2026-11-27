package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import io.github.emanuxl19.pyrosim.geo.OpenMeteoWind;
import io.github.emanuxl19.pyrosim.geo.WorldCoverPalette;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;

/**
 * Os focos do mês a até 1.000 km de Manaus (fase 22): quantos em cada anel, país, faixa de distância e setor, por dia,
 * e quanto dos focos de cada dia estava do lado de onde vinha o vento em Manaus (ERA5). Grava o mapa de 2.000 km com
 * os focos em {@code results/mapa-2000km/focos-AAAA-MM.png}.
 * <p>
 * Uso: {@code ./gradlew :pyrosim-app:farmap --args="--month=2026-11"} (padrão: o mês corrente).
 */
public final class FarMapRun {

    /** Faixas de distância de Manaus, em km; a última são os cantos do quadrado, que passam de 1.000 km. */
    static final double[] BANDS = {0, 150, 300, 500, 750, 1000};
    private static final Locale PT = Locale.of("pt", "BR");

    private FarMapRun() {
    }

    public static void main(String[] args) throws IOException {
        YearMonth month = YearMonth.now(ZoneOffset.UTC);
        for (String arg : args) {
            if (arg.startsWith("--month=")) {
                month = YearMonth.parse(arg.substring(8));
            }
        }
        long start = System.nanoTime();
        GeoGrid detail = MapArea.MANAUS.grid;
        System.out.println("carregando os aneis de 300 e 2.000 km em " + month + "...");
        Surroundings rings = Surroundings.load(detail, month, true);
        // os do quadro simulado também, do mesmo arquivo, para o total
        Path file = rings.southAmerica() ? InpeFocos.monthlySouthAmerica(month, RegionalMap.Ring.FAR.grid)
                : InpeFocos.monthlyBrazil(month);
        List<FireDetection> inDetail = InpeFocos.read(file, detail, InpeFocos.viirs());
        List<FireDetection> all = new ArrayList<>(inDetail);
        all.addAll(rings.near().detections);
        all.addAll(rings.far().detections);
        System.out.printf(Locale.ROOT, "focos VIIRS do arquivo %s (%.0f s para carregar)%n%n",
                rings.southAmerica() ? "da America do Sul" : "do Brasil (sem a America do Sul antes de 2023)",
                (System.nanoTime() - start) / 1e9);

        System.out.println("| Onde | Focos VIIRS | % |");
        System.out.println("|---|---:|---:|");
        row("Quadro simulado (61 km)", inDetail.size(), all.size());
        row("Anel de 300 km, fora do quadro", rings.near().detections.size(), all.size());
        row("Anel de 2.000 km, fora dos 300 km", rings.far().detections.size(), all.size());
        row("Total, ate ~1.000 km de Manaus", all.size(), all.size());

        Map<String, Integer> countries = new TreeMap<>();
        for (FireDetection f : all) {
            countries.merge(f.country(), 1, Integer::sum);
        }
        System.out.println("\n| Pais | Focos | % |");
        System.out.println("|---|---:|---:|");
        countries.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .forEach(e -> row(e.getKey(), e.getValue(), all.size()));

        int[] bands = new int[BANDS.length];
        for (FireDetection f : all) {
            bands[band(distanceKm(f))]++;
        }
        System.out.println("\n| Distancia de Manaus | Focos | % |");
        System.out.println("|---|---:|---:|");
        for (int b = 0; b < BANDS.length; b++) {
            String label = b + 1 < BANDS.length ? String.format(PT, "%.0f a %.0f km", BANDS[b], BANDS[b + 1])
                    : String.format(PT, "mais de %.0f km (cantos)", BANDS[b]);
            row(label, bands[b], all.size());
        }

        int days = month.lengthOfMonth();
        boolean[] everyDay = new boolean[days];
        java.util.Arrays.fill(everyDay, true);
        FociCompass compass = new FociCompass(all, days);
        FociCompass.Summary whole = compass.summary(everyDay);
        System.out.println("\n| Setor visto de Manaus | Focos | % |");
        System.out.println("|---|---:|---:|");
        for (FociCompass.Share s : whole.sectors()) {
            row(s.sector(), s.count(), whole.total());
        }
        System.out.printf(PT, "%nMetade dos focos a menos de %.0f km de Manaus.%n", whole.medianKm());

        // o vento em Manaus, dia a dia: de onde vem e quanto dos focos do dia estava desse lado
        LocalDate first = month.atDay(1);
        LocalDate last = month.atEndOfMonth().isBefore(LocalDate.now(ZoneOffset.UTC))
                ? month.atEndOfMonth() : LocalDate.now(ZoneOffset.UTC).minusDays(1);
        List<OpenMeteoWind.Hour> hours = List.of();
        try {
            hours = OpenMeteoWind.hourly(MapPlaces.MANAUS.latitude(), MapPlaces.MANAUS.longitude(), first, last);
        } catch (IOException e) {
            System.out.println("sem o vento do ERA5: " + e.getMessage());
        }
        System.out.println("\n| Dia | Ate 150 km | Ate ~1.000 km | Setor com mais | Mediana (km) | Vento em Manaus vem"
                + " de | Focos do lado do vento |");
        System.out.println("|---|---:|---:|---|---:|---|---:|");
        for (int d = 0; d < days; d++) {
            boolean[] one = new boolean[days];
            one[d] = true;
            FociCompass.Summary s = compass.summary(one);
            if (s.total() == 0) {
                continue;
            }
            int day = d;
            List<FireDetection> ofDay = all.stream().filter(f -> f.timeUtc().getDayOfMonth() - 1 == day).toList();
            long near = ofDay.stream().filter(f -> RegionalMap.Ring.NEAR.grid.cellOf(f.latitude(), f.longitude())
                    .isPresent()).count();
            double from = dailyFrom(hours, month.atDay(d + 1));
            double share = upwindShare(ofDay, from);
            System.out.printf(PT, "| %02d/%02d | %s | %s | %s | %.0f | %s | %s |%n", d + 1, month.getMonthValue(),
                    MonthInsights.number((int) near), MonthInsights.number(s.total()), s.sectors().get(0).sector(),
                    s.medianKm(), Double.isNaN(from) ? "sem dado" : String.format(PT, "%s (%.0f graus)",
                            FociCompass.SECTORS[(int) Math.floor((from + 22.5) / 45) % 8], from),
                    Double.isNaN(share) ? "-" : String.format(PT, "%.0f%%", 100 * share));
        }

        Path out = Path.of("results", "mapa-2000km", "focos-" + month + ".png");
        writeMap(out, rings, all);
        System.out.println("\nmapa: " + out.toAbsolutePath());
    }

    private static void row(String label, int count, int total) {
        System.out.printf(PT, "| %s | %s | %.1f%% |%n", label, MonthInsights.number(count),
                total == 0 ? 0 : 100.0 * count / total);
    }

    static double distanceKm(FireDetection f) {
        return MapPlaces.distanceKm(f.latitude(), f.longitude(), MapPlaces.MANAUS.latitude(),
                MapPlaces.MANAUS.longitude());
    }

    /** A faixa de {@link #BANDS} da distância. */
    static int band(double km) {
        int b = 0;
        while (b + 1 < BANDS.length && km >= BANDS[b + 1]) {
            b++;
        }
        return b;
    }

    /**
     * Fração dos focos com o rumo a até 45° do lado de onde o vento vem ({@code fromDegrees}): numa cunha de 90°, os
     * focos espalhados por igual dariam 25%. NaN sem focos ou sem vento.
     */
    static double upwindShare(List<FireDetection> detections, double fromDegrees) {
        if (detections.isEmpty() || Double.isNaN(fromDegrees)) {
            return Double.NaN;
        }
        int upwind = 0;
        for (FireDetection f : detections) {
            double diff = Math.abs(FociCompass.bearing(f.latitude(), f.longitude()) - fromDegrees) % 360;
            upwind += Math.min(diff, 360 - diff) <= 45 ? 1 : 0;
        }
        return upwind / (double) detections.size();
    }

    /** De onde o vento vem no dia (UTC), pela média vetorial das horas; NaN sem horas no dia. */
    static double dailyFrom(List<OpenMeteoWind.Hour> hours, LocalDate day) {
        double east = 0;
        double north = 0;
        int n = 0;
        for (OpenMeteoWind.Hour h : hours) {
            if (h.time().toLocalDate().equals(day)) {
                // o vetor de onde vem, pesado pela velocidade
                east += h.speed() * Math.sin(Math.toRadians(h.fromDegrees()));
                north += h.speed() * Math.cos(Math.toRadians(h.fromDegrees()));
                n++;
            }
        }
        if (n == 0) {
            return Double.NaN;
        }
        double degrees = Math.toDegrees(Math.atan2(east, north));
        return degrees < 0 ? degrees + 360 : degrees;
    }

    /**
     * O mapa de 2.000 km visto de cima, com o norte para cima: a cobertura do WorldCover (células de 4 km), os focos
     * do mês por cima (vermelho, os mais recentes em amarelo), os contornos dos anéis de 300 km e do quadro, e Manaus.
     */
    private static void writeMap(Path file, Surroundings rings, List<FireDetection> all) throws IOException {
        RegionalMap far = rings.far();
        GeoGrid g = far.grid;
        int scale = 2;
        BufferedImage cover = WorldCoverPalette.render(g, far.landCover);
        BufferedImage image = new BufferedImage(g.width() * scale, g.height() * scale, BufferedImage.TYPE_INT_RGB);
        Graphics2D gr = image.createGraphics();
        gr.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        gr.drawImage(cover, 0, 0, image.getWidth(), image.getHeight(), null);
        // um véu escuro, para os focos aparecerem
        gr.setColor(new Color(0, 0, 0, 90));
        gr.fillRect(0, 0, image.getWidth(), image.getHeight());
        int lastDay = all.stream().mapToInt(f -> f.timeUtc().getDayOfMonth()).max().orElse(1);
        for (FireDetection f : all) {
            double x = (f.longitude() - g.west()) / (g.east() - g.west()) * image.getWidth();
            double y = (g.north() - f.latitude()) / (g.north() - g.south()) * image.getHeight();
            boolean recent = f.timeUtc().getDayOfMonth() > lastDay - 3;
            gr.setColor(recent ? new Color(255, 214, 0, 200) : new Color(229, 57, 53, 110));
            gr.fillRect((int) x, (int) y, recent ? 2 : 1, recent ? 2 : 1);
        }
        gr.setStroke(new BasicStroke(1.5f));
        gr.setColor(new Color(255, 255, 255, 200));
        for (GeoGrid box : List.of(RegionalMap.Ring.NEAR.grid, MapArea.MANAUS.grid)) {
            int x0 = (int) ((box.west() - g.west()) / (g.east() - g.west()) * image.getWidth());
            int x1 = (int) ((box.east() - g.west()) / (g.east() - g.west()) * image.getWidth());
            int y0 = (int) ((g.north() - box.north()) / (g.north() - g.south()) * image.getHeight());
            int y1 = (int) ((g.north() - box.south()) / (g.north() - g.south()) * image.getHeight());
            gr.drawRect(x0, y0, x1 - x0, y1 - y0);
        }
        int mx = (int) ((MapPlaces.MANAUS.longitude() - g.west()) / (g.east() - g.west()) * image.getWidth());
        int my = (int) ((g.north() - MapPlaces.MANAUS.latitude()) / (g.north() - g.south()) * image.getHeight());
        gr.setColor(Color.WHITE);
        gr.fillOval(mx - 4, my - 4, 8, 8);
        gr.drawString("Manaus", mx + 7, my - 6);
        // legenda no canto de baixo, à esquerda
        int lx = 12;
        int ly = image.getHeight() - 58;
        gr.setColor(new Color(16, 20, 24, 210));
        gr.fillRect(lx - 6, ly - 16, 500, 62);
        gr.setColor(new Color(229, 57, 53));
        gr.fillRect(lx, ly - 8, 8, 8);
        gr.setColor(new Color(255, 214, 0));
        gr.fillRect(lx, ly + 8, 8, 8);
        gr.setColor(Color.WHITE);
        gr.drawString(String.format(PT, "Focos VIIRS de 1 a %d/%02d", lastDay - 3,
                all.isEmpty() ? 1 : all.get(0).timeUtc().getMonthValue()), lx + 14, ly);
        gr.drawString(String.format(PT, "Focos VIIRS dos 3 últimos dias (%d a %d)", lastDay - 2, lastDay), lx + 14,
                ly + 16);
        gr.drawString("Quadrados: o anel de 300 km e o quadro simulado de 61 km. Lado do mapa: 2.000 km", lx, ly + 34);
        gr.dispose();
        Files.createDirectories(file.toAbsolutePath().getParent());
        if (!ImageIO.write(image, "png", file.toFile())) {
            throw new IOException("nenhum escritor de PNG disponível");
        }
    }
}
