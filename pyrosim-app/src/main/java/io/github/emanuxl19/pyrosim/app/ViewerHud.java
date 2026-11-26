package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.StepMetrics;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.FuelTable;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.vulkan.FontAtlas;
import io.github.emanuxl19.pyrosim.vulkan.OrbitCamera;
import io.github.emanuxl19.pyrosim.vulkan.OverlayBatch;
import io.github.emanuxl19.pyrosim.vulkan.TextSize;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.joml.Vector3f;

/**
 * Tudo que a janela desenha por cima do 3D: nomes dos lugares, focos de calor do mês, contorno do quadro de Careiro,
 * painéis (situação, tempo do dia, fogo, destaques, seleção, legenda e ajuda), bússola e escala. As posições fixas no
 * mundo são calculadas uma vez; o lote 2D é refeito a cada quadro.
 */
final class ViewerHud {

    // cores ARGB
    private static final int PANEL = 0xD8101418;
    private static final int BORDER = 0x40FFFFFF;
    private static final int TITLE = 0xFFFFB74D;
    private static final int TEXT = 0xFFE8ECEF;
    private static final int MUTED = 0xFF9AA5AE;
    private static final int FIRE = 0xFFFF6D00;
    private static final int FOCUS_TODAY = 0xFFFF3D00;
    private static final int FOCUS_PAST = 0xFFB71C1C;
    private static final int RIVER = 0xFFBFE6FF;
    private static final int OBSERVED = 0xFF00D9F2;
    private static final float PAD = 10;
    private static final float LEFT_WIDTH = 310;
    private static final float RIGHT_WIDTH = 340;
    private static final Locale PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final FuelTable FUELS = FuelTable.worldCover();

    /** O que está selecionado: um foco (índice do marcador) ou uma célula; {@code marker} −1 para célula. */
    record Selection(int marker, int cellX, int cellY) {
        static Selection marker(int index) {
            return new Selection(index, -1, -1);
        }

        static Selection cell(int x, int y) {
            return new Selection(-1, x, y);
        }

        boolean isMarker() {
            return marker >= 0;
        }
    }

    /** O que muda a cada quadro. {@code day} é o dia do próximo passo (0 = primeiro); {@code end}, a comparação final. */
    record View(float time, double fps, String engine, String speed, boolean running, boolean finished, int day,
                long step, byte[] state, BurnedAreaComparison end, boolean labels, boolean foci, boolean observed,
                boolean panels, boolean help, Selection selection) {
    }

    private final Landscape landscape;
    private final GeoGrid grid;
    private final byte[] landCover;
    private float exaggeration;
    private final MapArea area;
    private final MonthScenario month;
    private final SpreadMode mode;
    private final float[] factors;
    private final MonthInsights insights;
    private final double observedHectares;
    private final boolean[] observedCells;
    private final List<MapPlaces.Placed> places;
    private final Vector3f[] placeWorld;
    private final Vector3f[] markerWorld;
    private final int[] markerDay;
    private final FireDetection[] markerDetection;
    private final float[] markerX;
    private final float[] markerY;
    private final Vector3f[] boxOutline;

    /**
     * @param grid      grade georreferenciada; {@code null} no terreno de demonstração (sem nomes nem focos)
     * @param landCover classes do WorldCover por célula; {@code null} se não houver
     * @param month     mês real; {@code null} fora do modo de mês (sem focos nem painéis do mês)
     */
    ViewerHud(Landscape landscape, GeoGrid grid, byte[] landCover, float exaggeration, MapArea area,
              MonthScenario month, SpreadMode mode, float[] factors, boolean[] observedCells) {
        this.landscape = landscape;
        this.grid = grid;
        this.landCover = landCover;
        this.exaggeration = exaggeration;
        this.area = area;
        this.month = month;
        this.mode = mode;
        this.factors = factors;
        this.observedCells = observedCells;
        this.insights = month == null ? null
                : MonthInsights.of(month, area == MapArea.MANAUS ? MapArea.CAREIRO.grid : null);
        this.observedHectares = month == null ? 0 : BurnedAreaComparison.compare(month.grid,
                new byte[month.grid.width() * month.grid.height()], month.burned, CalibrationRun.PIXEL_THRESHOLD)
                .observedHectares();
        this.places = grid == null || landCover == null ? List.of() : MapPlaces.inside(grid, landCover);
        this.placeWorld = places.stream().map(p -> worldOfCell(p.cellX(), p.cellY(), 60)).toArray(Vector3f[]::new);

        List<FireDetection> detections = month == null ? List.of() : month.detections;
        List<Vector3f> worlds = new ArrayList<>();
        List<Integer> days = new ArrayList<>();
        List<FireDetection> kept = new ArrayList<>();
        for (FireDetection f : detections) {
            var cell = grid.cellOf(f.latitude(), f.longitude());
            if (cell.isPresent() && f.timeUtc().getMonth() == month.month.getMonth()) {
                worlds.add(worldOfCell(cell.get().x(), cell.get().y(), 25));
                days.add(f.timeUtc().getDayOfMonth() - 1);
                kept.add(f);
            }
        }
        this.markerWorld = worlds.toArray(Vector3f[]::new);
        this.markerDay = days.stream().mapToInt(Integer::intValue).toArray();
        this.markerDetection = kept.toArray(FireDetection[]::new);
        this.markerX = new float[markerWorld.length];
        this.markerY = new float[markerWorld.length];
        Arrays.fill(markerX, Float.NaN);
        this.boxOutline = area == MapArea.MANAUS && grid != null ? outline(MapArea.CAREIRO.grid) : new Vector3f[0];
    }

    /** Posição do centro da célula com {@code above} metros acima do chão, sem exagero: o y é exagerado ao desenhar. */
    private Vector3f worldOfCell(int x, int y, float above) {
        float cell = landscape.cellSizeMeters();
        float elevation = landscape.elevation()[y * landscape.width() + x];
        return new Vector3f((x - (landscape.width() - 1) / 2f) * cell, elevation + above,
                -(y - (landscape.height() - 1) / 2f) * cell);
    }

    /** O ponto com a altura exagerada como o terreno está agora. */
    private Vector3f lift(Vector3f raw) {
        return new Vector3f(raw.x, raw.y * exaggeration, raw.z);
    }

    /** Muda o exagero vertical, como o do terreno, para nomes e focos continuarem em cima do chão. */
    void setExaggeration(float exaggeration) {
        this.exaggeration = exaggeration;
    }

    /** Altura do chão (já exagerada) no ponto do mundo, para a câmera girar em volta do terreno. */
    float groundHeight(float worldX, float worldZ) {
        float cell = landscape.cellSizeMeters();
        int x = Math.round(worldX / cell + (landscape.width() - 1) / 2f);
        int y = Math.round(-worldZ / cell + (landscape.height() - 1) / 2f);
        x = Math.max(0, Math.min(landscape.width() - 1, x));
        y = Math.max(0, Math.min(landscape.height() - 1, y));
        return landscape.elevation()[y * landscape.width() + x] * exaggeration;
    }

    /** Lugares com nome, na ordem das teclas de 1 a 9. */
    List<String> placeNames() {
        return places.stream().map(p -> p.place().name()).toList();
    }

    Vector3f placeWorld(int index) {
        return lift(placeWorld[index]);
    }

    /** Onde está a seleção no mundo, com o exagero atual: o foco ou o centro da célula. */
    Vector3f selectionWorld(Selection s) {
        return s.isMarker() ? lift(markerWorld[s.marker()]) : lift(worldOfCell(s.cellX(), s.cellY(), 0));
    }

    /** O marcador do foco de maior FRP do mês; −1 se nenhum tiver FRP. */
    int strongestMarker() {
        int best = -1;
        for (int i = 0; i < markerDetection.length; i++) {
            Float frp = markerDetection[i].frp();
            if (frp != null && (best < 0 || frp > markerDetection[best].frp())) {
                best = i;
            }
        }
        return best;
    }

    /** O marcador de foco mais perto do ponto da tela, a até 12 pixels, no último quadro desenhado; −1 se nenhum. */
    int pickMarker(float x, float y) {
        int best = -1;
        float bestDistance = 12 * 12;
        for (int i = 0; i < markerX.length; i++) {
            if (Float.isNaN(markerX[i])) {
                continue;
            }
            float dx = markerX[i] - x;
            float dy = markerY[i] - y;
            if (dx * dx + dy * dy <= bestDistance) {
                bestDistance = dx * dx + dy * dy;
                best = i;
            }
        }
        return best;
    }

    void draw(OverlayBatch b, OrbitCamera camera, int width, int height, View v) {
        b.clear();
        if (boxOutline.length > 0) {
            drawOutline(b, camera, width, height);
        }
        if (v.foci() && month != null) {
            drawMarkers(b, camera, width, height, v);
        } else {
            Arrays.fill(markerX, Float.NaN);
        }
        if (v.labels()) {
            drawLabels(b, camera, width, height);
        }
        drawCompass(b, camera, width, height);
        drawScale(b, camera, width, height);
        if (v.panels()) {
            float y = PAD;
            y += header(v).draw(b, PAD, y, LEFT_WIDTH) + 8;
            if (month != null) {
                int day = Math.min(v.day(), month.days() - 1);
                y += weather(day).draw(b, PAD, y, LEFT_WIDTH) + 8;
                fire(v, day).draw(b, PAD, y, LEFT_WIDTH);
                float right = width - PAD - RIGHT_WIDTH;
                float ry = 76;
                ry += highlights(b.font()).draw(b, right, ry, RIGHT_WIDTH) + 8;
                if (v.selection() != null) {
                    selection(v).draw(b, right, ry, RIGHT_WIDTH);
                } else {
                    drawLegend(b, right, ry, RIGHT_WIDTH, v);
                }
            } else if (v.selection() != null && !v.selection().isMarker()) {
                selection(v).draw(b, width - PAD - RIGHT_WIDTH, 76, RIGHT_WIDTH);
            } else if (grid != null) {
                drawLegend(b, width - PAD - RIGHT_WIDTH, 76, RIGHT_WIDTH, v);
            }
        }
        if (v.help()) {
            help().draw(b, width / 2f - 260, height / 2f - 200, 520);
        } else {
            String hint = "H: ajuda  ·  Tab: painéis  ·  clique num foco ou no mapa para ver os dados";
            float w = b.font().width(hint, TextSize.SMALL);
            b.rect(width / 2f - w / 2 - 8, height - 26, w + 16, 20, 0xA0101418);
            b.text(width / 2f - w / 2, height - 24, hint, TextSize.SMALL, MUTED);
        }
    }

    // ---------------------------------------------------------------- mundo

    private Vector3f[] outline(GeoGrid box) {
        double[][] corners = {{box.south(), box.west()}, {box.south(), box.east()}, {box.north(), box.east()},
                {box.north(), box.west()}};
        int perEdge = 24;
        Vector3f[] points = new Vector3f[4 * perEdge + 1];
        for (int edge = 0; edge < 4; edge++) {
            double[] a = corners[edge];
            double[] c = corners[(edge + 1) % 4];
            for (int k = 0; k < perEdge; k++) {
                double t = k / (double) perEdge;
                points[edge * perEdge + k] = worldOf(a[0] + (c[0] - a[0]) * t, a[1] + (c[1] - a[1]) * t, 30);
            }
        }
        points[4 * perEdge] = points[0];
        return points;
    }

    private Vector3f worldOf(double latitude, double longitude, float above) {
        var cell = grid.cellOf(latitude, longitude).orElseThrow();
        return worldOfCell(cell.x(), cell.y(), above);
    }

    private void drawOutline(OverlayBatch b, OrbitCamera camera, int width, int height) {
        float[] previous = camera.toScreen(lift(boxOutline[0]), width, height);
        for (int i = 1; i < boxOutline.length; i++) {
            float[] next = camera.toScreen(lift(boxOutline[i]), width, height);
            if (previous != null && next != null) {
                b.line(previous[0], previous[1], next[0], next[1], 1.5f, 0xB0FFFFFF);
            }
            previous = next;
        }
        float[] corner = camera.toScreen(lift(boxOutline[3 * 24]), width, height);
        if (onScreen(corner, width, height)) {
            b.textWithShadow(corner[0] + 4, corner[1] - 20, "Quadro de Careiro (fases 4 a 15)", TextSize.SMALL,
                    0xE0FFFFFF);
        }
    }

    private void drawMarkers(OverlayBatch b, OrbitCamera camera, int width, int height, View v) {
        int today = v.day();
        float pulse = 1 + 0.18f * (float) Math.sin(v.time() * 6);
        // dias anteriores primeiro, pequenos; os de hoje por cima, com brilho
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < markerWorld.length; i++) {
                boolean isToday = markerDay[i] == today;
                if (pass == 0) {
                    markerX[i] = Float.NaN;
                }
                if (markerDay[i] > today || (pass == 0) == isToday) {
                    continue;
                }
                float[] p = camera.toScreen(lift(markerWorld[i]), width, height);
                if (!onScreen(p, width, height)) {
                    continue;
                }
                markerX[i] = p[0];
                markerY[i] = p[1];
                if (isToday) {
                    float frp = markerDetection[i].frp() == null ? 5 : markerDetection[i].frp();
                    float radius = (4 + Math.min(4, (float) Math.log1p(frp))) * pulse;
                    b.circle(p[0], p[1], radius * 2.2f, 0x50FF6D00);
                    b.circle(p[0], p[1], radius, FOCUS_TODAY);
                    b.circle(p[0], p[1], radius * 0.45f, 0xFFFFE0B2);
                } else {
                    b.circle(p[0], p[1], 2.6f, 0xC0000000 | (FOCUS_PAST & 0xFFFFFF));
                }
            }
        }
        Selection s = v.selection();
        if (s != null && s.isMarker() && !Float.isNaN(markerX[s.marker()])) {
            b.circle(markerX[s.marker()], markerY[s.marker()], 13, 0xFFFFFFFF);
            b.circle(markerX[s.marker()], markerY[s.marker()], 10.5f, 0xFF101418);
            b.circle(markerX[s.marker()], markerY[s.marker()], 5, FOCUS_TODAY);
        }
    }

    private void drawLabels(OverlayBatch b, OrbitCamera camera, int width, int height) {
        for (int i = 0; i < places.size(); i++) {
            float[] p = camera.toScreen(lift(placeWorld[i]), width, height);
            if (!onScreen(p, width, height)) {
                continue;
            }
            MapPlaces.Place place = places.get(i).place();
            String name = place.name();
            switch (place.kind()) {
                case CITY -> {
                    b.circle(p[0], p[1], 5, 0xFF101418);
                    b.circle(p[0], p[1], 3.5f, 0xFFFFFFFF);
                    b.textWithShadow(p[0] + 8, p[1] - 12, name, TextSize.LABEL, 0xFFFFFFFF);
                }
                case RIVER -> {
                    float w = b.font().width(name, TextSize.BODY);
                    b.textWithShadow(p[0] - w / 2, p[1] - 9, name, TextSize.BODY, RIVER);
                }
                case LANDMARK -> {
                    b.circle(p[0], p[1], 4, TITLE);
                    b.textWithShadow(p[0] + 7, p[1] - 10, name, TextSize.SMALL, 0xFFFFE0B2);
                }
            }
        }
    }

    private static boolean onScreen(float[] p, int width, int height) {
        return p != null && p[0] > -20 && p[0] < width + 20 && p[1] > -20 && p[1] < height + 20;
    }

    private void drawCompass(OverlayBatch b, OrbitCamera camera, int width, int height) {
        float cx = width - 42;
        float cy = 42;
        b.circle(cx, cy, 30, 0xD8101418);
        b.circle(cx, cy, 2, TEXT);
        Vector3f target = camera.target();
        float[] here = camera.toScreen(target, width, height);
        float[] north = camera.toScreen(new Vector3f(target.x, target.y, target.z - 1000), width, height);
        if (here == null || north == null) {
            return;
        }
        float dx = north[0] - here[0];
        float dy = north[1] - here[1];
        float length = (float) Math.hypot(dx, dy);
        if (length < 1e-3f) {
            return;
        }
        dx /= length;
        dy /= length;
        b.line(cx - dx * 18, cy - dy * 18, cx, cy, 3, MUTED);
        b.line(cx, cy, cx + dx * 18, cy + dy * 18, 4, 0xFFE53935);
        b.text(cx + dx * 24 - 5, cy + dy * 24 - 9, "N", TextSize.SMALL, TEXT);
    }

    private void drawScale(OverlayBatch b, OrbitCamera camera, int width, int height) {
        Vector3f target = camera.target();
        double yaw = Math.toRadians(camera.yawDegrees());
        // 1 km para a direita da tela, no chão
        Vector3f right = new Vector3f(target.x + (float) (1000 * Math.cos(yaw)), target.y,
                target.z - (float) (1000 * Math.sin(yaw)));
        float[] a = camera.toScreen(target, width, height);
        float[] c = camera.toScreen(right, width, height);
        if (a == null || c == null) {
            return;
        }
        double pixelsPerKm = Math.hypot(c[0] - a[0], c[1] - a[1]);
        double[] options = {0.1, 0.2, 0.5, 1, 2, 5, 10, 20};
        double km = options[0];
        for (double option : options) {
            if (option * pixelsPerKm <= 170) {
                km = option;
            }
        }
        float length = (float) (km * pixelsPerKm);
        float x = width - PAD - length - 10;
        float y = height - 52;
        b.rect(x - 8, y - 22, length + 16, 34, 0xA0101418);
        b.rect(x, y, length, 4, TEXT);
        b.rect(x, y - 5, 2, 9, TEXT);
        b.rect(x + length - 2, y - 5, 2, 9, TEXT);
        String label = km < 1 ? String.format(PT_BR, "%.0f m", km * 1000) : String.format(PT_BR, "%.0f km", km);
        b.text(x + length / 2 - b.font().width(label, TextSize.SMALL) / 2, y - 20, label, TextSize.SMALL, TEXT);
    }

    // ---------------------------------------------------------------- painéis

    private Panel header(View v) {
        Panel p = new Panel("PyroSim", area != null ? area.label : "terreno de demonstração");
        if (month != null) {
            String date = v.finished() ? "fim do mês"
                    : month.month.atDay(Math.min(v.day(), month.days() - 1) + 1).format(DATE) + "  (dia "
                            + (Math.min(v.day(), month.days() - 1) + 1) + " de " + month.days() + ")";
            p.row("Data", date);
            p.row("Propagação", modeLabel(mode));
        }
        p.row("Simulação", v.engine() + String.format(PT_BR, " · %.0f quadros/s", v.fps()));
        p.row("Relevo", String.format(PT_BR, "exagerado %.0f× (tecla V)", exaggeration));
        String state = v.finished() ? "fim do mês" : v.running() ? "rodando, " + v.speed() : "pausado";
        p.row("Situação", state + " · passo " + MonthInsights.number(v.step()));
        return p;
    }

    private Panel weather(int day) {
        Panel p = new Panel("Tempo do dia", "ERA5, ponto de Careiro");
        p.row("Vento", MonthInsights.windText(month.dailyWind[day]));
        p.row("Umidade mínima", String.format(PT_BR, "%.0f%%", month.minHumidity[day]));
        p.row("Temperatura máxima", String.format(PT_BR, "%.1f °C", month.maxTemperature[day]));
        p.row("Chuva", String.format(PT_BR, "%.1f mm", month.rain[day]));
        p.row("Fator de umidade", String.format(PT_BR, "%.2f%s", factors[day],
                mode == SpreadMode.CONSTANT ? " (fixo)" : factors[day] < 1 ? " (seco)" : " (úmido)"));
        return p;
    }

    private Panel fire(View v, int day) {
        Panel p = new Panel("Fogo", "focos VIIRS e simulação");
        int[] perDay = insights.perDay();
        int[] cumulative = insights.cumulative();
        boolean finished = v.finished();
        p.row("Focos hoje", finished ? "fim do mês" : MonthInsights.number(perDay[day]));
        p.row("Focos até hoje", MonthInsights.number(finished ? insights.total() : cumulative[day]) + " de "
                + MonthInsights.number(insights.total()));
        StepMetrics m = StepMetrics.of(v.step(), v.state());
        double cellHa = landscape.cellSizeMeters() * (double) landscape.cellSizeMeters() / 10_000;
        p.row("Queimando agora", String.format(PT_BR, "%,.0f ha", m.burning() * cellHa), FIRE);
        p.row("Queimado na simulação", String.format(PT_BR, "%,.0f ha", m.burnedAreaHectares(landscape.cellSizeMeters())));
        p.row("Queimado observado no mês", String.format(PT_BR, "%,.0f ha (AQ1km)", observedHectares), OBSERVED);
        if (v.end() != null) {
            BurnedAreaComparison c = v.end();
            p.row("Comparação final", String.format(PT_BR, "IoU %.3f · prec. %.2f · cob. %.2f", c.iou(),
                    c.precision(), c.recall()), TITLE);
        }
        p.chart("Focos por dia", 56, (batch, x, y, w, h) -> {
            int max = Arrays.stream(perDay).max().orElse(1);
            float barWidth = w / perDay.length;
            for (int d = 0; d < perDay.length; d++) {
                float barHeight = max == 0 ? 0 : Math.max(perDay[d] > 0 ? 1 : 0, perDay[d] / (float) max * h);
                int color = finished || d < v.day() ? 0xFFFFA040 : d == v.day() ? FIRE : 0x50FFFFFF;
                batch.rect(x + d * barWidth + 1, y + h - barHeight, Math.max(1, barWidth - 2), barHeight, color);
            }
            batch.rect(x, y + h, w, 1, BORDER);
            batch.text(x, y + h + 2, "1", TextSize.SMALL, MUTED);
            String last = String.valueOf(perDay.length);
            batch.text(x + w - batch.font().width(last, TextSize.SMALL), y + h + 2, last, TextSize.SMALL, MUTED);
            String peak = "pico " + insights.day(insights.peakDay()) + ": " + MonthInsights.number(perDay[insights.peakDay()]);
            batch.text(x + w / 2 - batch.font().width(peak, TextSize.SMALL) / 2, y + h + 2, peak, TextSize.SMALL, MUTED);
        });
        return p;
    }

    private Panel highlights(FontAtlas font) {
        Panel p = new Panel("Destaques do mês", MonthInsights.number(insights.total()) + " focos VIIRS no quadro");
        for (String line : insights.highlights()) {
            List<String> wrapped = wrap(font, "·  " + line, RIGHT_WIDTH - 2 * PAD, TextSize.SMALL);
            for (int i = 0; i < wrapped.size(); i++) {
                p.line((i > 0 ? "    " : "") + wrapped.get(i), TEXT, TextSize.SMALL);
            }
        }
        return p;
    }

    private Panel selection(View v) {
        Selection s = v.selection();
        int x;
        int y;
        Panel p;
        if (s.isMarker()) {
            FireDetection f = markerDetection[s.marker()];
            var cell = grid.cellOf(f.latitude(), f.longitude()).orElseThrow();
            x = cell.x();
            y = cell.y();
            p = new Panel("Foco de calor", f.satellite());
            p.row("Hora (Manaus)", MonthInsights.localTime(f.timeUtc()));
            p.row("Município", f.municipality().isBlank() ? "sem dado" : MonthInsights.titleCase(f.municipality()));
            p.row("Potência (FRP)", f.frp() == null ? "sem dado" : String.format(PT_BR, "%.1f MW", f.frp()), FIRE);
            p.row("Dias sem chuva", f.daysWithoutRain() == null ? "sem dado"
                    : String.format(PT_BR, "%.0f", f.daysWithoutRain()));
            p.row("Risco de fogo (INPE)", f.fireRisk() == null ? "sem dado"
                    : String.format(PT_BR, "%.0f%%", f.fireRisk() * 100));
            p.row("Posição", position(f.latitude(), f.longitude()));
        } else {
            x = s.cellX();
            y = s.cellY();
            p = new Panel("Ponto do mapa", "célula de 30 m");
            p.row("Posição", grid == null ? x + ", " + y : position(grid.latitudeOf(y), grid.longitudeOf(x)));
            p.row("Elevação", String.format(PT_BR, "%.0f m", landscape.elevation()[y * landscape.width() + x]));
            p.row("Combustível", String.format(PT_BR, "%.0f%%", landscape.fuel()[y * landscape.width() + x] * 100));
        }
        int index = y * landscape.width() + x;
        if (landCover != null) {
            p.row("Cobertura", FUELS.of(landCover[index]).name());
        }
        p.row("Na simulação, agora", stateName(v.state()[index]));
        if (observedCells != null) {
            p.row("AQ1km no mês", observedCells[index] ? "queimou" : "não queimou",
                    observedCells[index] ? OBSERVED : TEXT);
        }
        if (grid != null) {
            p.row("Distância de Manaus", String.format(PT_BR, "%.1f km", MapPlaces.distanceKm(grid.latitudeOf(y),
                    grid.longitudeOf(x), MapPlaces.MANAUS.latitude(), MapPlaces.MANAUS.longitude())));
        }
        return p;
    }

    /** Legenda em duas colunas: cores do terreno e, no modo de mês, os focos e o queimado observado. */
    private void drawLegend(OverlayBatch b, float x, float y, float w, View v) {
        List<Object[]> items = new ArrayList<>(List.of(
                new Object[] {0xFF1C4D21, "Floresta", 0f}, new Object[] {0xFF94A857, "Campo e pasto", 0f},
                new Object[] {0xFFB8B366, "Agricultura", 0f}, new Object[] {0xFF668C61, "Área alagável", 0f},
                new Object[] {0xFFA8A199, "Cidade", 0f}, new Object[] {0xFF1A4257, "Água", 0f},
                new Object[] {0xFF2B2624, "Queimado (simulação)", 0f}, new Object[] {0xFFFF6F00, "Fogo ativo", 0f}));
        if (month != null) {
            items.add(new Object[] {FOCUS_TODAY, "Foco VIIRS de hoje", 6f});
            items.add(new Object[] {FOCUS_PAST, "Foco de outro dia", 3f});
            items.add(new Object[] {v.observed() ? OBSERVED : 0x7000D9F2, "Queimado observado (O)", 0f});
        }
        FontAtlas font = b.font();
        float rowHeight = font.lineHeight(TextSize.SMALL) + 2;
        int rows = (items.size() + 1) / 2;
        float h = PAD + font.lineHeight(TextSize.LABEL) + 4 + rows * rowHeight + PAD;
        b.rect(x, y, w, h, PANEL);
        b.frame(x, y, w, h, 1, BORDER);
        b.rect(x, y, 3, h, TITLE);
        b.text(x + PAD + 2, y + PAD, "Legenda", TextSize.LABEL, TITLE);
        float top = y + PAD + font.lineHeight(TextSize.LABEL) + 4;
        float column = (w - 2 * PAD) / 2;
        for (int i = 0; i < items.size(); i++) {
            float ix = x + PAD + 2 + (i % 2) * column;
            float iy = top + (i / 2) * rowHeight;
            int color = (Integer) items.get(i)[0];
            float dot = (Float) items.get(i)[2];
            if (dot > 0) {
                b.circle(ix + 7, iy + rowHeight / 2, dot, color);
            } else {
                b.rect(ix, iy + 3, 14, rowHeight - 7, color);
            }
            b.text(ix + 20, iy, (String) items.get(i)[1], TextSize.SMALL, TEXT);
        }
    }

    private Panel help() {
        Panel p = new Panel("Controles", "H fecha esta ajuda");
        p.row("W A S D ou setas", "andar pelo mapa");
        p.row("Botão direito + arrastar", "arrastar o mapa");
        p.row("Arrastar", "girar a câmera");
        p.row("Q / E", "girar para os lados");
        p.row("Page Up / Page Down", "inclinar");
        p.row("Roda do mouse", "aproximar e afastar");
        p.row("1 a 9", "ir para um lugar com nome");
        p.row("G", "ir para o foco ou ponto selecionado");
        p.row("0 ou Home", "ver o mapa inteiro");
        p.row("Clique", "dados do foco ou do ponto");
        p.row("Ctrl + clique", "acender fogo");
        p.row("Espaço / R", "pausar / recomeçar o mês");
        p.row("+ / -", "velocidade");
        p.row("V", "exagero do relevo (1, 2, 4, 8 ou 16 vezes)");
        p.row("L / F / O", "nomes / focos / queimado observado");
        p.row("Tab", "mostrar ou esconder os painéis");
        p.row("Esc", "fechar");
        return p;
    }

    private static String modeLabel(SpreadMode mode) {
        return switch (mode) {
            case DAILY -> "tempo diário (p0 0,6)";
            case CONSTANT -> "umidade constante (p0 0,7)";
            case EFFECTIVE -> "chuva efetiva (p0 0,6)";
        };
    }

    private static String stateName(byte state) {
        return switch (state) {
            case CellState.BURNING -> "queimando";
            case CellState.BURNED -> "queimado";
            case CellState.NON_BURNABLE -> "não queima (água ou cidade)";
            default -> "intacto";
        };
    }

    private static String position(double latitude, double longitude) {
        return String.format(PT_BR, "%.4f° %s, %.4f° %s", Math.abs(latitude), latitude < 0 ? "S" : "N",
                Math.abs(longitude), longitude < 0 ? "O" : "L");
    }

    /** Quebra o texto em linhas que cabem na largura, pelas palavras. */
    static List<String> wrap(FontAtlas font, String text, float maxWidth, TextSize size) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(candidate, size) > maxWidth) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }

    /** Desenha um gráfico dentro do retângulo dado. */
    @FunctionalInterface
    interface Chart {
        void draw(OverlayBatch batch, float x, float y, float w, float h);
    }

    /** Painel com título, subtítulo e linhas; mede tudo antes de desenhar, para o fundo vir primeiro. */
    private static final class Panel {
        private record Item(String left, String right, int color, TextSize size, Chart chart, float chartHeight) {
        }

        private final String title;
        private final String subtitle;
        private final List<Item> items = new ArrayList<>();

        Panel(String title, String subtitle) {
            this.title = title;
            this.subtitle = subtitle;
        }

        void row(String left, String right) {
            row(left, right, TEXT);
        }

        void row(String left, String right, int color) {
            items.add(new Item(left, right, color, TextSize.SMALL, null, 0));
        }

        void line(String text, int color, TextSize size) {
            items.add(new Item(text, null, color, size, null, 0));
        }

        void chart(String label, float height, Chart chart) {
            items.add(new Item(label, null, MUTED, TextSize.SMALL, chart, height));
        }

        float height(FontAtlas font) {
            float h = PAD + font.lineHeight(TextSize.LABEL) + 2;
            if (subtitle != null) {
                h += font.lineHeight(TextSize.SMALL);
            }
            h += 4;
            for (Item item : items) {
                h += font.lineHeight(item.size()) + 2;
                if (item.chart() != null) {
                    h += item.chartHeight() + font.lineHeight(TextSize.SMALL) + 4;
                }
            }
            return h + PAD;
        }

        /** Desenha o painel com o canto superior esquerdo em (x, y); devolve a altura. */
        float draw(OverlayBatch b, float x, float y, float w) {
            FontAtlas font = b.font();
            float h = height(font);
            b.rect(x, y, w, h, PANEL);
            b.frame(x, y, w, h, 1, BORDER);
            b.rect(x, y, 3, h, TITLE);
            float cy = y + PAD;
            b.text(x + PAD + 2, cy, title, TextSize.LABEL, TITLE);
            cy += font.lineHeight(TextSize.LABEL) + 2;
            if (subtitle != null) {
                b.text(x + PAD + 2, cy - 2, subtitle, TextSize.SMALL, MUTED);
                cy += font.lineHeight(TextSize.SMALL);
            }
            cy += 4;
            for (Item item : items) {
                float lh = font.lineHeight(item.size());
                float textX = x + PAD + 2;
                b.text(textX, cy, item.left(), item.size(), item.right() == null ? item.color() : MUTED);
                if (item.right() != null) {
                    float rw = font.width(item.right(), item.size());
                    b.text(x + w - PAD - rw, cy, item.right(), item.size(), item.color());
                }
                cy += lh + 2;
                if (item.chart() != null) {
                    item.chart().draw(b, x + PAD + 2, cy, w - 2 * PAD - 4, item.chartHeight());
                    cy += item.chartHeight() + font.lineHeight(TextSize.SMALL) + 4;
                }
            }
            return h;
        }

    }
}
