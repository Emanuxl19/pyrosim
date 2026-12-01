package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.CellState;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.StepMetrics;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.FuelTable;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.OsmXml;
import io.github.emanuxl19.pyrosim.vulkan.FontAtlas;
import io.github.emanuxl19.pyrosim.vulkan.OrbitCamera;
import io.github.emanuxl19.pyrosim.vulkan.OverlayBatch;
import io.github.emanuxl19.pyrosim.vulkan.ScreenProjector;
import io.github.emanuxl19.pyrosim.vulkan.TextSize;
import io.github.emanuxl19.pyrosim.vulkan.TerrainSurface;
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
    /** A cor do véu de fumaça no shader (0,66; 0,63; 0,58). */
    private static final int SMOKE = 0xFFA8A194;
    private static final int FOCUS_TODAY = 0xFFFF3D00;
    private static final int FOCUS_PAST = 0xFFB71C1C;
    private static final int RIVER = 0xFFBFE6FF;
    private static final int OBSERVED = 0xFF00D9F2;
    private static final float PAD = 10;
    private static final float LEFT_WIDTH = 310;
    private static final float RIGHT_WIDTH = 340;
    private static final Locale PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");
    private static final FuelTable FUELS = FuelTable.worldCover();

    /**
     * O que está selecionado: um foco (índice do marcador) ou uma célula; {@code marker} −1 para célula. Com
     * {@code far}, a célula é do anel de 2.000 km (4 km), não do quadro simulado.
     */
    record Selection(int marker, int cellX, int cellY, boolean far) {
        static Selection marker(int index) {
            return new Selection(index, -1, -1, false);
        }

        static Selection cell(int x, int y) {
            return new Selection(-1, x, y, false);
        }

        static Selection farCell(int x, int y) {
            return new Selection(-1, x, y, true);
        }

        boolean isMarker() {
            return marker >= 0;
        }
    }

    /** O que um botão da barra de filtros faz. */
    enum Action {
        MODE_UNTIL_TODAY, MODE_ONE_DAY, MODE_WHOLE_MONTH, DAY_PREVIOUS, DAY_NEXT, MONTH_PREVIOUS, MONTH_NEXT,
        YEAR_PREVIOUS, YEAR_NEXT
    }

    /** Um botão desenhado, com a área de clique em pixels. */
    private record Button(float x, float y, float w, float h, Action action) {
        boolean contains(float px, float py) {
            return px >= x && px <= x + w && py >= y && py <= y + h;
        }
    }

    /** O botão da barra de filtros no ponto da tela, no último quadro desenhado; {@code null} se nenhum. */
    Action buttonAt(float x, float y) {
        for (Button button : buttons) {
            if (button.contains(x, y)) {
                return button.action();
            }
        }
        return null;
    }

    /** O que muda a cada quadro. {@code day} é o dia do próximo passo (0 = primeiro); {@code end}, a comparação final. */
    record View(float time, double fps, String engine, String speed, boolean running, boolean finished, int day,
                long step, byte[] state, BurnedAreaComparison end, boolean labels, boolean foci, boolean observed,
                boolean panels, boolean help, Selection selection, ViewFilter filter, String loading,
                SmokeLayer.Info smoke, boolean showSmoke) {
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
    /** Superfície do terreno ({@link TerrainSurface}): o bit alto diz se o AQ1km marcou a célula; nulo fora do mês. */
    private final byte[] surface;
    private final List<MapPlaces.Placed> places;
    private final Vector3f[] placeWorld;
    private final Vector3f[] markerWorld;
    private final int[] markerDay;
    private final FireDetection[] markerDetection;
    private final float[] markerX;
    private final float[] markerY;
    private final int lastMarkerDay;
    /** Se o marcador é de um foco do mapa regional, fora do quadro simulado. */
    private final boolean[] markerRegional;
    private final Vector3f[] boxOutline;
    private final RegionalMap regional;
    /** O anel de 2.000 km: os focos dele são calor no terreno ({@link FociHeat}), não marcadores. */
    private final RegionalMap far;
    private final FociHeat farHeat;
    /** O estado de base do anel de 2.000 km (água e cidade), calculado uma vez: são 250 KB. */
    private final byte[] farBase;
    /** Se os focos dos anéis vieram do arquivo da América do Sul (antes de 2023, só os do Brasil). */
    private final boolean southAmerica;
    /** Setores e distâncias de todos os focos do mês (quadro e anéis), vistos de Manaus. */
    private final FociCompass compass;
    /** Se a superfície tem as ruas e zonas do OpenStreetMap (legenda e crédito). */
    private final boolean osm;
    private final List<MapPlaces.Placed> regionalPlaces;
    private final Vector3f[] regionalPlaceWorld;
    /** Cidades e vilas do anel de 2.000 km, fora do de 300 km: as vilas só de mais perto. */
    private final List<FarPlace> farPlaces;

    private record FarPlace(String name, boolean city, Vector3f world) {
    }

    /** Daqui para longe, só Manaus e as cidades do anel de 2.000 km: os nomes de perto se amontoam no centro. */
    private static final float CONTINENTAL_DISTANCE = 450_000;
    /** Projetor do quadro atual e um par reaproveitado para os marcadores (milhares por quadro). */
    private ScreenProjector projector;
    private final float[] markerScratch = new float[2];
    /** Quantos focos o filtro mostra, contados no último quadro desenhado. */
    private int filtered;
    /** Botões da barra de filtros, com a área de clique de cada um, refeitos a cada quadro. */
    private final List<Button> buttons = new ArrayList<>();

    /**
     * @param grid      grade georreferenciada; {@code null} no terreno de demonstração (sem nomes nem focos)
     * @param landCover classes do WorldCover por célula; {@code null} se não houver
     * @param month     mês real; {@code null} fora do modo de mês (sem focos nem painéis do mês)
     * @param rings     os anéis de 300 e 2.000 km em volta, com as cidades e os focos de fora do quadro; {@code null}
     *                  se não houver
     * @param osmPlaces    lugares do OpenStreetMap no anel de 300 km; {@code null} sem eles
     * @param farOsmPlaces lugares do OpenStreetMap no anel de 2.000 km; {@code null} sem eles
     */
    ViewerHud(Landscape landscape, GeoGrid grid, byte[] landCover, float exaggeration, MapArea area,
              MonthScenario month, SpreadMode mode, float[] factors, byte[] surface, Surroundings rings,
              List<OsmXml.Place> osmPlaces, List<OsmXml.Place> farOsmPlaces, boolean osm) {
        this.regional = rings == null ? null : rings.near();
        this.far = rings == null ? null : rings.far();
        this.southAmerica = rings != null && rings.southAmerica();
        this.osm = osm;
        this.regionalPlaces = regional == null ? List.of()
                : osmPlaces != null ? fromOsm(osmPlaces, regional.grid)
                : MapPlaces.inside(MapPlaces.REGIONAL, regional.grid, regional.landCover);
        this.regionalPlaceWorld = regionalPlaces.stream()
                .map(p -> worldOfRingCell(regional, p.cellX(), p.cellY(), 60)).toArray(Vector3f[]::new);
        List<FarPlace> farList = new ArrayList<>();
        if (far != null && farOsmPlaces != null) {
            for (OsmXml.Place p : farOsmPlaces) {
                var cell = far.grid.cellOf(p.latitude(), p.longitude());
                if (cell.isEmpty() || p.kind().equals("village")
                        || regional.grid.cellOf(p.latitude(), p.longitude()).isPresent()) {
                    continue;
                }
                farList.add(new FarPlace(p.name(), p.kind().equals("city"),
                        worldOfRingCell(far, cell.get().x(), cell.get().y(), 200)));
            }
        }
        this.farPlaces = List.copyOf(farList);
        this.farHeat = far == null || month == null ? null : new FociHeat(far.grid, far.detections, month.month);
        this.farBase = farHeat == null ? null : far.landscape.initialState();
        this.landscape = landscape;
        this.grid = grid;
        this.landCover = landCover;
        this.exaggeration = exaggeration;
        this.area = area;
        this.month = month;
        this.mode = mode;
        this.factors = factors;
        this.surface = surface;
        this.insights = month == null ? null
                : MonthInsights.of(month, area == MapArea.MANAUS ? MapArea.CAREIRO.grid : null);
        this.observedHectares = month == null || month.burned == null ? Double.NaN : BurnedAreaComparison.compare(month.grid,
                new byte[month.grid.width() * month.grid.height()], month.burned, CalibrationRun.PIXEL_THRESHOLD)
                .observedHectares();
        this.places = grid == null || landCover == null ? List.of() : MapPlaces.inside(grid, landCover);
        this.placeWorld = places.stream().map(p -> worldOfCell(p.cellX(), p.cellY(), 60)).toArray(Vector3f[]::new);

        // contrato (fase 32): os marcadores do quadro vêm primeiro, na ordem dos focos do mês, e os dos anéis depois. A
        // janela refaz o HUD quando os anéis chegam e mantém o foco escolhido pelo número dele; mudar esta ordem quebra
        // a seleção (o --select=strongest e o clique) na chegada dos anéis
        List<FireDetection> detections = month == null ? List.of() : month.detections;
        List<Vector3f> worlds = new ArrayList<>();
        List<Integer> days = new ArrayList<>();
        List<FireDetection> kept = new ArrayList<>();
        List<Boolean> regionalFlags = new ArrayList<>();
        for (FireDetection f : detections) {
            var cell = grid.cellOf(f.latitude(), f.longitude());
            if (cell.isPresent() && f.timeUtc().getMonth() == month.month.getMonth()) {
                worlds.add(worldOfCell(cell.get().x(), cell.get().y(), 25));
                days.add(f.timeUtc().getDayOfMonth() - 1);
                kept.add(f);
                regionalFlags.add(false);
            }
        }
        if (regional != null && month != null) {
            for (FireDetection f : regional.detections) {
                var cell = regional.grid.cellOf(f.latitude(), f.longitude());
                if (cell.isPresent() && f.timeUtc().getMonth() == month.month.getMonth()) {
                    worlds.add(worldOfRingCell(regional, cell.get().x(), cell.get().y(), 40));
                    days.add(f.timeUtc().getDayOfMonth() - 1);
                    kept.add(f);
                    regionalFlags.add(true);
                }
            }
        }
        this.markerWorld = worlds.toArray(Vector3f[]::new);
        this.markerDay = days.stream().mapToInt(Integer::intValue).toArray();
        this.markerDetection = kept.toArray(FireDetection[]::new);
        this.markerRegional = new boolean[markerWorld.length];
        for (int i = 0; i < markerRegional.length; i++) {
            markerRegional[i] = regionalFlags.get(i);
        }
        this.markerX = new float[markerWorld.length];
        this.markerY = new float[markerWorld.length];
        // o "hoje" do fim do período é o último dia com foco em qualquer anel
        this.lastMarkerDay = Math.max(Arrays.stream(markerDay).max().orElse(0),
                farHeat == null ? 0 : farHeat.lastDay());
        // em partes (fase 36): juntar numa lista montava os 176 mil focos do anel de longe como objetos
        io.github.emanuxl19.pyrosim.geo.DetectionColumns inside = io.github.emanuxl19.pyrosim.geo.DetectionColumns
                .of(kept);
        this.compass = month == null ? null : farHeat == null
                ? new FociCompass(month.month.lengthOfMonth(), inside)
                : new FociCompass(month.month.lengthOfMonth(), inside, farHeat.detections());
        Arrays.fill(markerX, Float.NaN);
        this.boxOutline = area == MapArea.MANAUS && grid != null ? outline(MapArea.CAREIRO.grid) : new Vector3f[0];
    }

    /** Posição do centro da célula com {@code above} metros acima do chão, sem exagero: o y é exagerado ao desenhar. */
    private Vector3f worldOfCell(int x, int y, float above) {
        float cell = landscape.cellSizeMeters();
        float elevation = landscape.elevation(y * landscape.width() + x);
        return new Vector3f((x - (landscape.width() - 1) / 2f) * cell, elevation + above,
                -(y - (landscape.height() - 1) / 2f) * cell);
    }

    /**
     * Posição na tela do ponto (sem exagero) com o exagero atual, escrita em {@code out}; {@code null} se estiver atrás
     * da câmera. Usa a matriz do quadro, calculada uma vez em {@link #draw}.
     */
    private float[] project(Vector3f raw, float[] out) {
        return projector.project(raw.x, raw.y * exaggeration, raw.z, out) ? out : null;
    }

    /** O mesmo para uma célula de um anel (mesmo centro, células de 600 m ou 4 km). */
    private static Vector3f worldOfRingCell(RegionalMap ring, int x, int y, float above) {
        Landscape r = ring.landscape;
        float cell = r.cellSizeMeters();
        return new Vector3f((x - (r.width() - 1) / 2f) * cell, r.elevation(y * r.width() + x) + above,
                -(y - (r.height() - 1) / 2f) * cell);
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
        // fora do quadro simulado, o chão é o do anel mais de dentro que contém o ponto
        Landscape ground = landscape;
        for (RegionalMap ring : new RegionalMap[] {regional, far}) {
            if (ring != null && outside(ground, worldX, worldZ)) {
                ground = ring.landscape;
            }
        }
        float cell = ground.cellSizeMeters();
        int x = Math.round(worldX / cell + (ground.width() - 1) / 2f);
        int y = Math.round(-worldZ / cell + (ground.height() - 1) / 2f);
        x = Math.max(0, Math.min(ground.width() - 1, x));
        y = Math.max(0, Math.min(ground.height() - 1, y));
        return ground.elevation(y * ground.width() + x) * exaggeration;
    }

    /** Se o ponto do mundo fica fora do terreno (todos têm o centro na origem). */
    private static boolean outside(Landscape ground, float worldX, float worldZ) {
        float half = ground.width() * ground.cellSizeMeters() / 2;
        return Math.abs(worldX) > half || Math.abs(worldZ) > half;
    }

    /**
     * O estado novo do anel de 2.000 km para o filtro e o dia da janela, quando muda (a cada dia da simulação ou troca
     * de filtro); {@code null} se não mudou ou se não há o anel.
     */
    byte[] farState(View v) {
        if (farHeat == null) {
            return null;
        }
        ViewFilter filter = v.filter() != null ? v.filter() : new ViewFilter(31);
        boolean[][] days = FociHeat.days(filter, month.month.lengthOfMonth(), v.day(), v.finished(), lastMarkerDay);
        return farHeat.stateIfChanged(farBase, days[0], days[1]);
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
        return s.isMarker() ? lift(markerWorld[s.marker()])
                : s.far() ? lift(worldOfRingCell(far, s.cellX(), s.cellY(), 0))
                : lift(worldOfCell(s.cellX(), s.cellY(), 0));
    }

    /** O anel de 2.000 km, para escolher a célula sob o cursor; {@code null} sem ele. */
    RegionalMap far() {
        return far;
    }

    /** O anel de 300 km; {@code null} sem ele. */
    RegionalMap near() {
        return regional;
    }

    /** O marcador do foco de maior FRP do mês; −1 se nenhum tiver FRP. */
    int strongestMarker() {
        int best = -1;
        for (int i = 0; i < markerDetection.length; i++) {
            Float frp = markerDetection[i].frp();
            if (!markerRegional[i] && frp != null && (best < 0 || frp > markerDetection[best].frp())) {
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
        projector = camera.projector(width, height);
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
            drawToolbar(b, width, v);
        } else {
            buttons.clear();
        }
        if (v.loading() != null) {
            drawLoading(b, width, height, v.loading());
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
        float[] previous = project(boxOutline[0], new float[2]);
        for (int i = 1; i < boxOutline.length; i++) {
            float[] next = project(boxOutline[i], new float[2]);
            if (previous != null && next != null) {
                b.line(previous[0], previous[1], next[0], next[1], 1.5f, 0xB0FFFFFF);
            }
            previous = next;
        }
        float[] corner = project(boxOutline[3 * 24], new float[2]);
        if (onScreen(corner, width, height)) {
            b.textWithShadow(corner[0] + 4, corner[1] - 20, "Quadro de Careiro (fases 4 a 15)", TextSize.SMALL,
                    0xE0FFFFFF);
        }
    }

    private void drawMarkers(OverlayBatch b, OrbitCamera camera, int width, int height, View v) {
        // o filtro diz quais focos aparecem e quais brilham; sem filtro, até hoje, e hoje brilha (no fim, os mais
        // recentes: no mês corrente, são os de agora)
        ViewFilter filter = v.filter() != null ? v.filter() : new ViewFilter(31);
        filtered = 0;
        float pulse = 1 + 0.18f * (float) Math.sin(v.time() * 6);
        // dias anteriores primeiro, pequenos; os de hoje por cima, com brilho
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < markerWorld.length; i++) {
                boolean shows = filter.shows(markerDay[i], v.day(), v.finished(), lastMarkerDay);
                boolean isToday = filter.glows(markerDay[i], v.day(), v.finished(), lastMarkerDay);
                if (pass == 0) {
                    markerX[i] = Float.NaN;
                    filtered += shows ? 1 : 0;
                }
                if (!shows || (pass == 0) == isToday) {
                    continue;
                }
                float[] p = project(markerWorld[i], markerScratch);
                if (!onScreen(p, width, height)) {
                    continue;
                }
                markerX[i] = p[0];
                markerY[i] = p[1];
                if (isToday) {
                    float frp = markerDetection[i].frp() == null ? 5 : markerDetection[i].frp();
                    float radius = (4 + Math.min(4, (float) Math.log1p(frp))) * pulse * (markerRegional[i] ? 0.75f : 1f);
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
        if (s != null && s.far()) {
            // a célula de 4 km escolhida no anel de 2.000 km: um anel branco em volta, sem tapar a cor do calor
            float[] p = project(worldOfRingCell(far, s.cellX(), s.cellY(), 0), markerScratch);
            if (onScreen(p, width, height)) {
                b.circle(p[0], p[1], 13, 0xFFFFFFFF);
                b.circle(p[0], p[1], 10.5f, 0xFF101418);
                b.circle(p[0], p[1], 3, 0xFFFFFFFF);
            }
        }
    }

    /**
     * Cidades, vilas e povoados do OpenStreetMap no mapa regional, menos os que o quadro simulado já nomeia: cidade e
     * vila viram {@link MapPlaces.Kind#CITY}; povoado, {@link MapPlaces.Kind#LANDMARK} (letra pequena, só de perto).
     */
    private static List<MapPlaces.Placed> fromOsm(List<OsmXml.Place> places, GeoGrid grid) {
        java.util.Set<String> named = new java.util.HashSet<>();
        for (MapPlaces.Place p : MapPlaces.ALL) {
            named.add(p.name());
        }
        List<MapPlaces.Placed> placed = new ArrayList<>();
        for (OsmXml.Place p : places) {
            var cell = grid.cellOf(p.latitude(), p.longitude());
            if (cell.isEmpty() || named.contains(p.name())) {
                continue;
            }
            MapPlaces.Kind kind = p.kind().equals("village") ? MapPlaces.Kind.LANDMARK : MapPlaces.Kind.CITY;
            placed.add(new MapPlaces.Placed(new MapPlaces.Place(p.name(), p.latitude(), p.longitude(), kind),
                    cell.get().x(), cell.get().y()));
        }
        return placed;
    }

    private void drawLabels(OverlayBatch b, OrbitCamera camera, int width, int height) {
        // de longe, só as cidades; zonas, pontos conhecidos e povoados aparecem de perto. Vendo o anel de 2.000 km, só
        // Manaus e as cidades dele: os nomes de perto se amontoariam no centro da tela
        boolean near = camera.distance() < 45_000;
        boolean continental = camera.distance() > CONTINENTAL_DISTANCE;
        for (FarPlace place : farPlaces) {
            if (!place.city() && camera.distance() > 2 * CONTINENTAL_DISTANCE) {
                continue;
            }
            float[] p = project(place.world(), new float[2]);
            if (onScreen(p, width, height)) {
                b.circle(p[0], p[1], place.city() ? 4 : 3, 0xFF101418);
                b.circle(p[0], p[1], place.city() ? 2.8f : 2f, 0xFFE0E0E0);
                b.textWithShadow(p[0] + 7, p[1] - 10, place.name(), place.city() ? TextSize.BODY : TextSize.SMALL,
                        0xFFE0E0E0);
            }
        }
        for (int i = 0; i < regionalPlaces.size(); i++) {
            boolean village = regionalPlaces.get(i).place().kind() == MapPlaces.Kind.LANDMARK;
            if (village && !near || continental) {
                continue;
            }
            float[] p = project(regionalPlaceWorld[i], new float[2]);
            if (onScreen(p, width, height)) {
                String name = regionalPlaces.get(i).place().name();
                if (village) {
                    b.circle(p[0], p[1], 2.5f, 0xFFD0D0D0);
                    b.textWithShadow(p[0] + 5, p[1] - 8, name, TextSize.SMALL, 0xFFD0D0D0);
                } else {
                    b.circle(p[0], p[1], 4, 0xFF101418);
                    b.circle(p[0], p[1], 2.8f, 0xFFE0E0E0);
                    b.textWithShadow(p[0] + 7, p[1] - 10, name, TextSize.BODY, 0xFFE0E0E0);
                }
            }
        }
        for (int i = 0; i < places.size(); i++) {
            float[] p = project(placeWorld[i], new float[2]);
            if (!onScreen(p, width, height)) {
                continue;
            }
            MapPlaces.Place place = places.get(i).place();
            String name = place.name();
            if (continental && !place.equals(MapPlaces.MANAUS)) {
                continue;
            }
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
                    if (near) {
                        b.circle(p[0], p[1], 4, TITLE);
                        b.textWithShadow(p[0] + 7, p[1] - 10, name, TextSize.SMALL, 0xFFFFE0B2);
                    }
                }
                case ZONE -> {
                    if (near) {
                        // nome de área: letra grande, translúcida, centrada, sem ponto
                        float w = b.font().width(name.toUpperCase(PT_BR), TextSize.TITLE);
                        b.textWithShadow(p[0] - w / 2, p[1] - 12, name.toUpperCase(PT_BR), TextSize.TITLE, 0xB0FFFFFF);
                    }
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
        double[] options = {0.1, 0.2, 0.5, 1, 2, 5, 10, 20, 50, 100, 200, 500};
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

    // ---------------------------------------------------------------- filtros

    /**
     * Barra de filtros no alto, entre as duas colunas de painéis: o modo dos focos (até o dia da simulação, só um dia,
     * o mês inteiro), o dia escolhido e o mês e o ano carregados, com botões de clicar e o atalho de cada um.
     */
    private void drawToolbar(OverlayBatch b, int width, View v) {
        buttons.clear();
        if (month == null || v.filter() == null) {
            return;
        }
        FontAtlas font = b.font();
        ViewFilter filter = v.filter();
        float rowHeight = font.lineHeight(TextSize.SMALL) + 8;
        float w = 560;
        float x = Math.max(LEFT_WIDTH + 2 * PAD, width / 2f - w / 2);
        float y = PAD;
        b.rect(x, y, w, 2 * rowHeight + 3 * 4 + 2 * PAD, PANEL);
        b.frame(x, y, w, 2 * rowHeight + 3 * 4 + 2 * PAD, 1, BORDER);

        float cx = x + PAD;
        float cy = y + PAD;
        cx += b.text(cx, cy + 4, "Focos (U):", TextSize.SMALL, MUTED) + 8;
        cx = button(b, cx, cy, rowHeight, "até o dia", filter.mode() == ViewFilter.Mode.UNTIL_TODAY,
                Action.MODE_UNTIL_TODAY) + 6;
        cx = button(b, cx, cy, rowHeight, "só um dia", filter.mode() == ViewFilter.Mode.ONE_DAY, Action.MODE_ONE_DAY) + 6;
        cx = button(b, cx, cy, rowHeight, "mês inteiro", filter.mode() == ViewFilter.Mode.WHOLE_MONTH,
                Action.MODE_WHOLE_MONTH) + 12;
        b.text(cx, cy + 4, MonthInsights.number(filtered) + " focos no filtro", TextSize.SMALL, TITLE);

        cx = x + PAD;
        cy += rowHeight + 4;
        cx += b.text(cx, cy + 4, "Dia (J/K):", TextSize.SMALL, MUTED) + 6;
        cx = button(b, cx, cy, rowHeight, "«", false, Action.DAY_PREVIOUS) + 4;
        // no modo "até o dia", o dia mostrado é o da simulação; nos outros, o escolhido
        int shownDay = filter.mode() == ViewFilter.Mode.UNTIL_TODAY
                ? Math.min(v.day(), month.month.lengthOfMonth() - 1) : filter.day();
        cx += b.text(cx, cy + 4, month.month.atDay(shownDay + 1).format(DAY), TextSize.SMALL, TEXT) + 4;
        cx = button(b, cx, cy, rowHeight, "»", false, Action.DAY_NEXT) + 14;
        cx += b.text(cx, cy + 4, "Mês (N/M):", TextSize.SMALL, MUTED) + 6;
        cx = button(b, cx, cy, rowHeight, "«", false, Action.MONTH_PREVIOUS) + 4;
        cx += b.text(cx, cy + 4, String.format(PT_BR, "%02d/%d", month.month.getMonthValue(), month.month.getYear()),
                TextSize.SMALL, TEXT) + 4;
        cx = button(b, cx, cy, rowHeight, "»", false, Action.MONTH_NEXT) + 14;
        cx += b.text(cx, cy + 4, "Ano (Shift):", TextSize.SMALL, MUTED) + 6;
        cx = button(b, cx, cy, rowHeight, "«", false, Action.YEAR_PREVIOUS) + 4;
        cx += b.text(cx, cy + 4, String.valueOf(month.month.getYear()), TextSize.SMALL, TEXT) + 4;
        button(b, cx, cy, rowHeight, "»", false, Action.YEAR_NEXT);
    }

    /** Um botão com o texto, destacado se {@code on}; devolve o x da borda direita. */
    private float button(OverlayBatch b, float x, float y, float h, String label, boolean on, Action action) {
        float w = b.font().width(label, TextSize.SMALL) + 14;
        b.rect(x, y, w, h, on ? 0xFFFFB74D : 0xFF2A323A);
        b.frame(x, y, w, h, 1, on ? 0xFFFFE0B2 : BORDER);
        b.text(x + 7, y + 4, label, TextSize.SMALL, on ? 0xFF101418 : TEXT);
        buttons.add(new Button(x, y, w, h, action));
        return x + w;
    }

    /** Aviso no meio da tela enquanto outro mês carrega em segundo plano. */
    private void drawLoading(OverlayBatch b, int width, int height, String message) {
        float w = b.font().width(message, TextSize.BODY) + 40;
        float h = b.font().lineHeight(TextSize.BODY) + 24;
        b.rect(width / 2f - w / 2, height / 2f - h / 2, w, h, 0xE8101418);
        b.frame(width / 2f - w / 2, height / 2f - h / 2, w, h, 1, TITLE);
        b.text(width / 2f - w / 2 + 20, height / 2f - h / 2 + 12, message, TextSize.BODY, TEXT);
    }

    // ---------------------------------------------------------------- painéis

    private Panel header(View v) {
        Panel p = new Panel("PyroSim", area != null ? area.label : "terreno de demonstração");
        if (month != null) {
            String end = month.partial() ? "até " + month.lastDay().format(DATE) + " (último dia do ERA5)"
                    : "fim do mês";
            String date = v.finished() ? end
                    : month.month.atDay(Math.min(v.day(), month.days() - 1) + 1).format(DATE) + "  (dia "
                            + (Math.min(v.day(), month.days() - 1) + 1) + " de " + month.days() + ")";
            p.row("Data", date);
            p.row("Propagação", modeLabel(mode));
            p.row("Aceiro", month.firebreaks == null || month.firebreaks.cells() == 0 ? "sem aceiro"
                    : month.firebreaks.roads().label + " do OSM (" + MonthInsights.number(month.firebreaks.cells())
                            + " células)");
        }
        p.row("Simulação", v.engine() + String.format(PT_BR, " · %.0f quadros/s", v.fps()));
        p.row("Relevo", String.format(PT_BR, "exagerado %.0f× (tecla V)", exaggeration));
        String end = month != null && month.partial() ? "fim do período com tempo" : "fim do mês";
        String state = v.finished() ? end : v.running() ? "rodando, " + v.speed() : "pausado";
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
        p.row("Focos hoje", finished ? (month.partial() ? "fim do período" : "fim do mês")
                : MonthInsights.number(perDay[day]));
        p.row("Focos até hoje", MonthInsights.number(finished ? insights.total() : cumulative[day]) + " de "
                + MonthInsights.number(insights.total()));
        StepMetrics m = StepMetrics.of(v.step(), v.state());
        double cellHa = landscape.cellSizeMeters() * (double) landscape.cellSizeMeters() / 10_000;
        p.row("Queimando agora", String.format(PT_BR, "%,.0f ha", m.burning() * cellHa), FIRE);
        p.row("Queimado na simulação", String.format(PT_BR, "%,.0f ha", m.burnedAreaHectares(landscape.cellSizeMeters())));
        p.row("Queimado observado no mês", Double.isNaN(observedHectares) ? "AQ1km ainda não publicado"
                : String.format(PT_BR, "%,.0f ha (AQ1km)", observedHectares), OBSERVED);
        if (v.end() != null) {
            BurnedAreaComparison c = v.end();
            p.row("Comparação final", String.format(PT_BR, "IoU %.3f · prec. %.2f · cob. %.2f", c.iou(),
                    c.precision(), c.recall()), TITLE);
        }
        if (far != null) {
            // todos os focos do filtro, do quadro ao anel de 2.000 km, vistos de Manaus
            ViewFilter filter = v.filter() != null ? v.filter() : new ViewFilter(31);
            FociCompass.Summary s = compass.summary(FociHeat.days(filter, month.month.lengthOfMonth(), v.day(),
                    finished, lastMarkerDay)[0]);
            p.row("Focos no filtro, até 1.000 km", MonthInsights.number(s.total()) + (s.outsideBrazil() == 0 ? ""
                    : " (" + MonthInsights.number(s.outsideBrazil()) + " fora do Brasil)"), FIRE);
            p.row("Para que lado de Manaus", s.describe());
            p.row("Metade deles a menos de", Double.isNaN(s.medianKm()) ? "sem focos"
                    : String.format(PT_BR, "%.0f km de Manaus", s.medianKm()));
        }
        SmokeLayer.Info smoke = v.smoke();
        if (smoke != null && smoke.status() != null) {
            p.line(smoke.status(), MUTED, TextSize.SMALL);
        } else if (smoke != null) {
            // o modelo da fase 23 com a escala e o fundo do ajuste contra os sensores PurpleAir
            double model = smoke.smoke().manaus(smoke.day());
            p.row("Fumaça em Manaus (" + smoke.dayLabel() + ")", String.format(PT_BR, "%.0f µg/m³ (modelo)",
                    SmokeVeil.micrograms(model)), SMOKE);
            p.row("PM2.5 previsto em Manaus", String.format(PT_BR, "%.0f µg/m³ (fundo %.1f + fumaça)",
                    SmokeVeil.pm25(model), SmokeVeil.SENSOR_BACKGROUND));
            p.row("Véu de fumaça (P)", v.showSmoke() ? "ligado" : "desligado");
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
        if (month.partial()) {
            p.line(String.format(PT_BR, "Mês em curso: tempo do ERA5 até %s, focos do INPE até %s",
                    month.lastDay().format(DAY), insights.day(lastMarkerDay)), TITLE, TextSize.SMALL);
        }
        List<String> lines = new ArrayList<>(insights.highlights());
        if (regional != null) {
            int outside = 0;
            for (boolean r : markerRegional) {
                outside += r ? 1 : 0;
            }
            int total = insights.total() + outside;
            lines.add(String.format(PT_BR, "No mapa regional (300 km): %s focos; %d%% no quadro simulado",
                    MonthInsights.number(total), total == 0 ? 0 : Math.round(100.0 * insights.total() / total)));
            if (farHeat != null) {
                int all = total + farHeat.detections().size();
                lines.add(String.format(PT_BR, "Até 1.000 km de Manaus (mapa de 2.000 km): %s focos; %d%% nos 300 km%s",
                        MonthInsights.number(all), all == 0 ? 0 : Math.round(100.0 * total / all),
                        southAmerica ? "" : " (só os do Brasil: o INPE publica a América do Sul desde 2023)"));
            }
        }
        for (String line : lines) {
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
        if (s.far()) {
            return farCell(v, s.cellX(), s.cellY());
        }
        if (s.isMarker() && markerRegional[s.marker()]) {
            // foco do mapa regional: só os dados do INPE e a cobertura da célula de 600 m
            FireDetection f = markerDetection[s.marker()];
            var cell = regional.grid.cellOf(f.latitude(), f.longitude()).orElseThrow();
            p = new Panel("Foco de calor", f.satellite() + " · fora do quadro simulado");
            p.row("Hora (Manaus)", MonthInsights.localTime(f.timeUtc()));
            p.row("Município", f.municipality().isBlank() ? "sem dado" : MonthInsights.titleCase(f.municipality()));
            p.row("Potência (FRP)", f.frp() == null ? "sem dado" : String.format(PT_BR, "%.1f MW", f.frp()), FIRE);
            p.row("Dias sem chuva", f.daysWithoutRain() == null ? "sem dado"
                    : String.format(PT_BR, "%.0f", f.daysWithoutRain()));
            p.row("Risco de fogo (INPE)", f.fireRisk() == null ? "sem dado"
                    : String.format(PT_BR, "%.0f%%", f.fireRisk() * 100));
            p.row("Posição", position(f.latitude(), f.longitude()));
            p.row("Cobertura (600 m)", FUELS.of(regional.landCover[cell.y() * regional.grid.width() + cell.x()])
                    .name());
            p.row("Distância de Manaus", String.format(PT_BR, "%.1f km", MapPlaces.distanceKm(f.latitude(),
                    f.longitude(), MapPlaces.MANAUS.latitude(), MapPlaces.MANAUS.longitude())));
            return p;
        }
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
            p.row("Elevação", String.format(PT_BR, "%.0f m", landscape.elevation(y * landscape.width() + x)));
            p.row("Combustível", String.format(PT_BR, "%.0f%%", landscape.fuel(y * landscape.width() + x) * 100));
        }
        int index = y * landscape.width() + x;
        if (landCover != null) {
            p.row("Cobertura", FUELS.of(landCover[index]).name());
        }
        p.row("Na simulação, agora", stateName(v.state()[index],
                month != null && month.firebreaks != null && month.firebreaks.isFirebreak(index)));
        if (surface != null && month.partial()) {
            p.row("AQ1km no mês", "ainda não publicado");
        } else if (surface != null) {
            boolean observed = (surface[index] & TerrainSurface.OBSERVED) != 0;
            p.row("AQ1km no mês", observed ? "queimou" : "não queimou", observed ? OBSERVED : TEXT);
        }
        if (grid != null) {
            p.row("Distância de Manaus", String.format(PT_BR, "%.1f km", MapPlaces.distanceKm(grid.latitudeOf(y),
                    grid.longitudeOf(x), MapPlaces.MANAUS.latitude(), MapPlaces.MANAUS.longitude())));
        }
        return p;
    }

    /** Cartão de uma célula de 4 km do anel de 2.000 km: a cobertura e os focos dela nos dias do filtro. */
    private Panel farCell(View v, int x, int y) {
        GeoGrid g = far.grid;
        int index = y * g.width() + x;
        double latitude = g.latitudeOf(y);
        double longitude = g.longitudeOf(x);
        Panel p = new Panel("Ponto do mapa de 2.000 km", "célula de 4 km");
        p.row("Posição", position(latitude, longitude));
        p.row("Cobertura (4 km)", FUELS.of(far.landCover[index]).name());
        p.row("Elevação", String.format(PT_BR, "%.0f m", far.elevationMeters(index)));
        p.row("De Manaus", String.format(PT_BR, "%.0f km a %s", MapPlaces.distanceKm(latitude, longitude,
                MapPlaces.MANAUS.latitude(), MapPlaces.MANAUS.longitude()), FociCompass.sector(latitude, longitude)));
        if (farHeat != null) {
            ViewFilter filter = v.filter() != null ? v.filter() : new ViewFilter(31);
            boolean[] shows = FociHeat.days(filter, month.month.lengthOfMonth(), v.day(), v.finished(),
                    lastMarkerDay)[0];
            int count = farHeat.count(index, shows);
            p.row("Focos VIIRS no filtro", MonthInsights.number(count), count > 0 ? FIRE : TEXT);
            FireDetection f = farHeat.strongest(index, shows);
            if (f != null) {
                p.row("O mais forte", f.frp() == null ? "sem FRP" : String.format(PT_BR, "%.1f MW", f.frp()), FIRE);
                p.row("Hora (Manaus)", MonthInsights.localTime(f.timeUtc()));
                p.row("Município", (f.municipality().isBlank() ? "sem dado" : MonthInsights.titleCase(f.municipality()))
                        + (f.outsideBrazil() ? " (" + f.country() + ")" : ""));
                p.row("Dias sem chuva", f.daysWithoutRain() == null ? "sem dado"
                        : String.format(PT_BR, "%.0f", f.daysWithoutRain()));
            }
        }
        SmokeLayer.Info smoke = v.smoke();
        if (smoke != null && smoke.smoke() != null) {
            p.row("Fumaça (" + smoke.dayLabel() + ")", String.format(PT_BR, "%.0f µg/m³ (modelo)",
                    SmokeVeil.micrograms(smoke.smoke().valueAt(smoke.day(), latitude, longitude))), SMOKE);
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
        if (osm) {
            items.add(new Object[] {0xFF4D4D52, "Rua (OSM)", 0f});
            items.add(new Object[] {0xFF787369, "Via principal (OSM)", 0f});
            items.add(new Object[] {0xFF8F96A3, "Zona industrial ou comercial", 0f});
            items.add(new Object[] {0xFF99A680, "Aeroporto", 0f});
        }
        if (month != null) {
            items.add(new Object[] {FOCUS_TODAY, "Foco VIIRS de hoje", 6f});
            items.add(new Object[] {FOCUS_PAST, "Foco de outro dia", 3f});
            if (far != null) {
                items.add(new Object[] {0xFFE0702A, "Focos até 1.000 km (4 km)", 0f});
            }
            if (!month.partial()) {
                items.add(new Object[] {v.observed() ? OBSERVED : 0x7000D9F2, "Queimado observado (O)", 0f});
            }
            if (v.smoke() != null) {
                items.add(new Object[] {SMOKE, "Fumaça do modelo (P)", 0f});
            }
        }
        FontAtlas font = b.font();
        float rowHeight = font.lineHeight(TextSize.SMALL) + 2;
        int rows = (items.size() + 1) / 2;
        // a licença ODbL do OpenStreetMap pede o crédito junto do mapa
        float credit = osm ? rowHeight : 0;
        float h = PAD + font.lineHeight(TextSize.LABEL) + 4 + rows * rowHeight + credit + PAD;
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
        if (osm) {
            b.text(x + PAD + 2, top + rows * rowHeight, "Ruas e zonas: © colaboradores do OpenStreetMap", TextSize.SMALL,
                    MUTED);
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
        p.row("1 a 8", "ir para um lugar com nome");
        p.row("9", "mapa regional de 300 km; de novo, o de 2.000 km");
        p.row("G", "ir para o foco ou ponto selecionado");
        p.row("0 ou Home", "ver o mapa inteiro");
        p.row("Clique", "dados do foco ou do ponto");
        p.row("Ctrl + clique", "acender fogo");
        p.row("Espaço / R", "pausar / recomeçar o mês");
        p.row("+ / -", "velocidade");
        p.row("V", "exagero do relevo (1, 2, 4, 8 ou 16 vezes)");
        p.row("L / F / O", "nomes / focos / queimado observado");
        p.row("P", "véu de fumaça do modelo (o dia do filtro)");
        p.row("U", "focos: até o dia, só um dia ou o mês inteiro");
        p.row("J / K", "dia anterior / próximo no filtro");
        p.row("N / M", "mês anterior / próximo (Shift: ano)");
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

    private static String stateName(byte state, boolean firebreak) {
        return switch (state) {
            case CellState.BURNING -> "queimando";
            case CellState.BURNED -> "queimado";
            case CellState.NON_BURNABLE -> firebreak ? "não queima (aceiro: via do OSM)" : "não queima (água ou cidade)";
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
