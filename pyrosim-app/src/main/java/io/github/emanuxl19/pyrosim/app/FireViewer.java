package io.github.emanuxl19.pyrosim.app;

import static org.lwjgl.glfw.Callbacks.glfwFreeCallbacks;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.system.MemoryUtil.NULL;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.cpu.CpuFireEngine;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.OsmMap;
import io.github.emanuxl19.pyrosim.geo.OsmXml;
import io.github.emanuxl19.pyrosim.gpu.GpuFireEngine;
import io.github.emanuxl19.pyrosim.gpu.GpuSupport;
import io.github.emanuxl19.pyrosim.vulkan.FontAtlas;
import io.github.emanuxl19.pyrosim.vulkan.OrbitCamera;
import io.github.emanuxl19.pyrosim.vulkan.OverlayBatch;
import io.github.emanuxl19.pyrosim.vulkan.TerrainMesh;
import io.github.emanuxl19.pyrosim.vulkan.TerrainPicker;
import io.github.emanuxl19.pyrosim.vulkan.TerrainRenderer;
import io.github.emanuxl19.pyrosim.vulkan.TerrainSurface;
import io.github.emanuxl19.pyrosim.vulkan.VulkanContext;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFWErrorCallback;

/**
 * Janela com o terreno em 3D e o incêndio em tempo real (Vulkan), com nomes, focos de calor e painéis por cima.
 * <p>
 * Controles: W A S D ou setas andam pelo mapa; arrastar gira a câmera e o botão direito arrasta o mapa; Q e E giram,
 * Page Up e Page Down inclinam, a roda aproxima; 1 a 8 vão para os lugares com nome, 9 mostra o mapa regional e 0
 * (ou Home) volta ao quadro simulado; um clique mostra os dados do foco ou do ponto, e Ctrl + clique acende o fogo; Espaço pausa, R recomeça,
 * + e − mudam a velocidade; L, F e O ligam e desligam os nomes, os focos e a área queimada observada; V muda o
 * exagero do relevo (1, 2, 4, 8 ou 16 vezes); G vai para a seleção; Tab esconde os painéis, H mostra a ajuda e Esc fecha.
 * <p>
 * Uso: {@code ./gradlew :pyrosim-app:viewer --args="--engine=gpu --size=512"}. Com
 * {@code --capture=arquivo.png --frames=N}, roda N quadros, grava o último num PNG e fecha; {@code --click=x,y} simula
 * um clique nesse ponto da tela (de −1 a 1, y para baixo) no primeiro quadro; {@code --hud=off} desenha só o terreno;
 * {@code --place=N} começa perto do lugar N (as teclas de 1 a 9) e {@code --select=strongest} seleciona o foco de maior
 * FRP do mês, para capturas que mostram o cartão de um foco.
 * <p>
 * {@code --month=2026-09} mostra um mês real com a propagação calibrada ({@link SpreadMode}): os focos VIIRS de cada
 * dia acendem na virada do dia, e o vento e a umidade mudam dia a dia, como no replay dos relatórios. Opções:
 * {@code --area=manaus} (padrão: 61 km com Manaus e Careiro) ou {@code careiro} (o quadro de 15 km das fases 4 a 15),
 * {@code --moisture=daily} (padrão), {@code constant} ou {@code effective}, {@code --observed} para começar com a área
 * queimada do AQ1km por cima e {@code --exaggeration=F} para o exagero vertical. No fim do mês, a simulação para e o
 * console mostra a comparação com o AQ1km.
 * <p>
 * {@code --scenario=careiro} é o cenário da fase 4: Careiro, outubro de 2023, com a umidade fixa (70% da tabela),
 * {@value #STEPS_PER_DAY} passos por dia e o vento médio de 3 a 13/10.
 */
public final class FireViewer {

    private static final float DEMO_EXAGGERATION = 3f;
    /** O relevo de Careiro varia ~70 m em 15 km: sem exagero maior, ele some na tela. */
    private static final float REAL_EXAGGERATION = 8f;
    static final int STEPS_PER_DAY = 24;
    private static final int CLICK_TOLERANCE_PIXELS = 5;
    /** A malha tem no máximo ~513 × 513 vértices; o estado continua célula a célula. */
    private static final int MESH_VERTICES_PER_SIDE = 512;
    private static final int MAX_STEPS_PER_FRAME = 64;
    private static final int MAX_FRAMES_PER_STEP = 16;
    /** Distância da câmera ao ir para um lugar com nome. */
    private static final float PLACE_DISTANCE = 9_000f;

    /** Um mês real com a propagação calibrada. */
    private record Month(MapArea area, MonthScenario scenario, SpreadMode mode, MonthPlayback playback) {
    }

    private final Landscape landscape;
    private final FireSimulation engine;
    private final String engineName;
    private final int side;
    /** Exagero com que a malha foi montada; o atual muda com a tecla V. */
    private final float meshExaggeration;
    private float exaggeration;
    private final RealScenario scenario;
    private final Month month;
    private final OrbitCamera camera;
    private final Vector3f home;
    private final float homeDistance;
    private final long window;
    /** O estado do quadro, reaproveitado: sem ele, cada quadro alocava 4 MB no quadro de 2048². */
    private final byte[] frameState;
    private TerrainRenderer renderer;
    private ViewerHud hud;
    private OverlayBatch batch;

    private boolean running = true;
    private int stepsPerFrame = 1;
    private int framesPerStep = 1;
    private boolean showObserved;
    private boolean showLabels = true;
    private boolean showFoci = true;
    private boolean showPanels = true;
    private boolean showHelp;
    private ViewerHud.Selection selection;
    private BurnedAreaComparison endOfMonth;
    private float[] simulatedClick;
    private boolean dragging;
    private boolean panning;
    private double pressX;
    private double pressY;
    private double lastX;
    private double lastY;
    private Vector3f flyTarget;
    private float flyDistance;
    /** Lado do mapa regional em metros; 0 sem ele. */
    private float regionalSize;

    private FireViewer(long window, Landscape landscape, FireSimulation engine, String engineName, int side,
                       RealScenario scenario, Month month, float verticalExaggeration) {
        this.window = window;
        this.landscape = landscape;
        this.engine = engine;
        this.engineName = engineName;
        this.side = side;
        this.scenario = scenario;
        this.month = month;
        this.meshExaggeration = verticalExaggeration;
        this.exaggeration = verticalExaggeration;
        this.frameState = new byte[landscape.cellCount()];
        float mapSize = side * landscape.cellSizeMeters();
        double meanElevation = 0;
        for (float e : landscape.elevation()) {
            meanElevation += e;
        }
        meanElevation /= landscape.cellCount();
        this.home = new Vector3f(0, (float) meanElevation * verticalExaggeration, 0);
        this.homeDistance = mapSize * 1.35f;
        this.camera = new OrbitCamera(home, homeDistance, 15f, 50f);
        camera.setBounds(-mapSize / 2, mapSize / 2, -mapSize / 2, mapSize / 2);
    }

    public static void main(String[] args) throws Exception {
        int side = 512;
        boolean gpu = false;
        Path capture = null;
        int captureFrames = 120;
        int stepsPerFrame = 1;
        float[] click = null;
        boolean real = false;
        YearMonth monthToShow = null;
        MapArea area = MapArea.MANAUS;
        SpreadMode mode = SpreadMode.DAILY;
        boolean observed = false;
        boolean withHud = true;
        int startPlace = 0;
        boolean selectStrongest = false;
        boolean memory = false;
        boolean withRegion = true;
        boolean withOsm = true;
        Float exaggeration = null;
        for (String arg : args) {
            if (arg.startsWith("--size=")) {
                side = Integer.parseInt(arg.substring(7));
            } else if (arg.equals("--engine=gpu")) {
                gpu = true;
            } else if (arg.equals("--engine=cpu")) {
                gpu = false;
            } else if (arg.startsWith("--capture=")) {
                capture = Path.of(arg.substring(10));
            } else if (arg.startsWith("--frames=")) {
                captureFrames = Integer.parseInt(arg.substring(9));
            } else if (arg.startsWith("--click=")) {
                String[] xy = arg.substring(8).split(",");
                click = new float[] {Float.parseFloat(xy[0]), Float.parseFloat(xy[1])};
            } else if (arg.startsWith("--speed=")) {
                stepsPerFrame = Integer.parseInt(arg.substring(8));
            } else if (arg.equals("--scenario=careiro")) {
                real = true;
            } else if (arg.startsWith("--month=")) {
                monthToShow = YearMonth.parse(arg.substring(8));
            } else if (arg.startsWith("--area=")) {
                area = MapArea.valueOf(arg.substring(7).toUpperCase(Locale.ROOT));
            } else if (arg.startsWith("--moisture=")) {
                mode = SpreadMode.parse(arg.substring(11));
            } else if (arg.equals("--observed")) {
                observed = true;
            } else if (arg.equals("--hud=off")) {
                withHud = false;
            } else if (arg.startsWith("--place=")) {
                startPlace = Integer.parseInt(arg.substring(8));
            } else if (arg.equals("--select=strongest")) {
                selectStrongest = true;
            } else if (arg.equals("--memory")) {
                memory = true;
            } else if (arg.equals("--region=off")) {
                withRegion = false;
            } else if (arg.equals("--osm=off")) {
                withOsm = false;
            } else if (arg.startsWith("--exaggeration=")) {
                exaggeration = Float.parseFloat(arg.substring(15));
            } else {
                throw new IllegalArgumentException("opção desconhecida: " + arg);
            }
        }
        if (real && monthToShow != null) {
            throw new IllegalArgumentException("use --scenario=careiro (fase 4) ou --month=, não os dois");
        }
        if (gpu && !GpuSupport.isAvailable()) {
            System.out.println("GPU indisponivel (" + GpuSupport.describe() + "); rodando na CPU");
            gpu = false;
        }
        FontAtlas font = withHud ? FontAtlas.system().orElse(null) : null;
        if (withHud && font == null) {
            System.out.println("nenhuma fonte do sistema encontrada; a janela abre sem textos nem paineis");
        }

        GLFWErrorCallback.createPrint(System.err).set();
        if (!glfwInit()) {
            throw new IllegalStateException("não foi possível iniciar o GLFW");
        }
        glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API);
        glfwWindowHint(GLFW_RESIZABLE, GLFW_TRUE);
        long window = glfwCreateWindow(1280, 800, "PyroSim", NULL, NULL);
        if (window == NULL) {
            throw new IllegalStateException("não foi possível criar a janela");
        }

        RealScenario scenario = null;
        Month month = null;
        Landscape landscape;
        FireSimulation engine;
        byte[] surface;
        float defaultExaggeration;
        GeoGrid grid = null;
        byte[] landCover = null;
        MapArea hudArea = null;
        RegionalMap regional = null;
        float[] factors = null;
        if (monthToShow != null) {
            System.out.println("carregando " + area + " em " + monthToShow + " (relevo, cobertura, focos, tempo e area "
                    + "queimada reais)...");
            MonthScenario s = MonthScenario.load(area, monthToShow);
            landscape = s.landscape;
            side = s.grid.width();
            SpreadParameters params = mode.params();
            factors = mode.factors(s);
            engine = createEngine(gpu, landscape, s.dailyWind[0], params);
            month = new Month(area, s, mode, new MonthPlayback(engine, side, s.dailyWind, factors,
                    SpreadMode.STEPS_PER_DAY, s::detectionCells));
            surface = TerrainSurface.encodeWithObserved(landscape, s.landCover,
                    s.burned == null ? null : observedBurned(s));
            defaultExaggeration = REAL_EXAGGERATION;
            grid = s.grid;
            landCover = s.landCover;
            hudArea = area;
            System.out.printf(Locale.ROOT, "%d focos VIIRS no mes; propagacao com %s%n", s.detections.size(),
                    mode.description);
            if (withRegion && area == MapArea.MANAUS) {
                System.out.println("carregando o mapa regional de 300 km (relevo, cobertura e focos em volta)...");
                regional = RegionalMap.load(s.grid, monthToShow);
                System.out.printf(Locale.ROOT, "%d focos VIIRS no mapa regional, fora do quadro%n",
                        regional.detections.size());
            }
        } else if (real) {
            System.out.println("carregando o cenario de Careiro (relevo, cobertura, focos e vento reais)...");
            scenario = RealScenario.careiro2023(RealScenario.DROUGHT_MOISTURE_FACTOR);
            landscape = scenario.landscape;
            side = scenario.grid.width();
            engine = createEngine(gpu, landscape, scenario.weather, FireDemo.PARAMS);
            surface = TerrainSurface.encode(landscape, scenario.landCover, null);
            defaultExaggeration = REAL_EXAGGERATION;
            grid = scenario.grid;
            landCover = scenario.landCover;
            hudArea = MapArea.CAREIRO;
        } else {
            landscape = FireDemo.proceduralLandscape(side);
            engine = FireDemo.createEngine(landscape, gpu ? FireDemo.Engine.GPU : FireDemo.Engine.CPU);
            FireDemo.igniteDefault(engine, side);
            surface = TerrainSurface.encode(landscape, null, null);
            defaultExaggeration = DEMO_EXAGGERATION;
        }
        // ruas, zonas e nomes do OpenStreetMap: só para o desenho; sem o Overpass, a janela abre sem eles
        boolean osmLoaded = false;
        List<OsmXml.Place> osmPlaces = null;
        if (withOsm && grid != null) {
            try {
                System.out.println("carregando ruas e zonas do OpenStreetMap...");
                TerrainSurface.overlayOsm(surface, OsmMap.city(grid));
                osmLoaded = true;
            } catch (IOException e) {
                System.out.println("sem as ruas do OpenStreetMap: " + e.getMessage());
            }
        }
        byte[] regionalSurface = null;
        if (regional != null) {
            regionalSurface = TerrainSurface.encode(regional.landscape, regional.landCover, null);
            if (withOsm) {
                try {
                    OsmMap.Regional roads = OsmMap.regional(regional.grid);
                    TerrainSurface.overlayOsm(regionalSurface, roads.roads());
                    osmPlaces = roads.places();
                } catch (IOException e) {
                    System.out.println("sem as estradas do mapa regional: " + e.getMessage());
                }
            }
        }
        MemoryProbe.Sample loaded = memory ? MemoryProbe.sample("cenario carregado", true) : null;
        if (loaded != null) {
            System.out.println(MemoryProbe.describe(loaded, null));
        }
        try (VulkanContext ctx = new VulkanContext(window)) {
            String engineName = gpu ? "GPU " + GpuSupport.describe() : "CPU paralela";
            var viewer = new FireViewer(window, landscape, engine, engineName, side, scenario, month,
                    exaggeration != null ? exaggeration : defaultExaggeration);
            viewer.stepsPerFrame = stepsPerFrame;
            viewer.simulatedClick = click;
            viewer.showObserved = observed;
            if (font != null) {
                viewer.hud = new ViewerHud(landscape, grid, landCover, viewer.meshExaggeration, hudArea,
                        month == null ? null : month.scenario(), mode, factors, month == null ? null : surface, regional,
                        osmPlaces, osmLoaded);
                viewer.batch = new OverlayBatch(font);
                List<String> names = viewer.hud.placeNames();
                for (int i = 0; i < Math.min(8, names.size()); i++) {
                    System.out.println("  tecla " + (i + 1) + ": " + ascii(names.get(i)));
                }
                if (regional != null) {
                    System.out.println("  tecla 9: mapa regional inteiro");
                }
                if (startPlace >= 1 && startPlace <= names.size()) {
                    Vector3f place = viewer.hud.placeWorld(startPlace - 1);
                    viewer.camera.setTarget(place.x, place.y, place.z);
                    viewer.camera.setDistance(PLACE_DISTANCE);
                }
                if (selectStrongest && viewer.hud.strongestMarker() >= 0) {
                    viewer.selection = ViewerHud.Selection.marker(viewer.hud.strongestMarker());
                    if (startPlace == 0) {
                        Vector3f focus = viewer.hud.selectionWorld(viewer.selection);
                        viewer.camera.setTarget(focus.x, focus.y, focus.z);
                        viewer.camera.setDistance(PLACE_DISTANCE);
                    }
                }
            }
            int stride = Math.max(1, side / MESH_VERTICES_PER_SIDE);
            TerrainMesh mesh = TerrainMesh.build(landscape, viewer.meshExaggeration, stride);
            int vertexCount = mesh.vertexCount();
            try (TerrainRenderer renderer = new TerrainRenderer(ctx, mesh, side, side, surface, font)) {
                // a malha já está na GPU: os arrays dela (15 MB no quadro de Manaus) podem ir embora
                mesh = null;
                viewer.renderer = renderer;
                renderer.setShowObserved(observed);
                renderer.setOsmCity(osmLoaded);
                float detailSize = side * landscape.cellSizeMeters();
                if (regional != null) {
                    // o mapa regional em volta, com um buraco onde o quadro simulado fica
                    GeoGrid g = regional.grid;
                    renderer.addContextLayer(regional.mesh(grid, viewer.meshExaggeration), g.width(), g.height(),
                            regionalSurface,
                            regional.landscape.initialState());
                    float regionalHalf = g.width() * g.cellSizeMeters() / 2;
                    viewer.camera.setBounds(-regionalHalf, regionalHalf, -regionalHalf, regionalHalf);
                    viewer.regionalSize = 2 * regionalHalf;
                }
                renderer.setHaze(Math.max(detailSize * 2.2f, viewer.regionalSize * 1.6f));
                if (startPlace == 9 && viewer.regionalSize > 0) {
                    viewer.camera.setDistance(viewer.regionalSize * 0.7f);
                }
                viewer.installCallbacks();
                // sem acentos: o console do Windows não usa UTF-8
                System.out.println("Vulkan: " + ctx.deviceName() + " | simulacao: " + engineName + " | malha: "
                        + vertexCount + " vertices para " + side + " x " + side + " celulas");
                // o lixo da carga (recortes do WorldCover, blocos do relevo, CSV do INPE) sai de uma vez, antes do laço
                System.gc();
                MemoryProbe.Sample ready = memory ? MemoryProbe.sample("janela pronta", true) : null;
                if (ready != null) {
                    System.out.println(MemoryProbe.describe(ready, loaded));
                }
                long frames = viewer.loop(capture, captureFrames);
                if (ready != null) {
                    // primeiro sem GC, para a taxa de alocação; depois com GC, para o que ficou vivo
                    System.out.println(MemoryProbe.describe(MemoryProbe.sample(frames + " quadros", false), ready));
                    System.out.println(MemoryProbe.describe(MemoryProbe.sample(frames + " quadros, depois do GC", true),
                            null));
                }
            }
        } finally {
            if (engine instanceof AutoCloseable closeable) {
                closeable.close();
            }
            glfwFreeCallbacks(window);
            glfwDestroyWindow(window);
            glfwTerminate();
            GLFWErrorCallback previous = glfwSetErrorCallback(null);
            if (previous != null) {
                previous.free();
            }
        }
    }

    private static FireSimulation createEngine(boolean gpu, Landscape landscape, Weather weather,
                                               SpreadParameters params) {
        return gpu
                ? new GpuFireEngine(landscape, weather, params, FireDemo.SEED)
                : CpuFireEngine.parallel(landscape, weather, params, FireDemo.SEED);
    }

    /** Se a célula ({@code y * largura + x}) cai num pixel do AQ1km marcado como queimado no mês. */
    private static IntPredicate observedBurned(MonthScenario s) {
        int width = s.grid.width();
        return i -> s.burned.classAt(s.grid.latitudeOf(i / width), s.grid.longitudeOf(i % width)) == 1;
    }

    /** Sem acentos, para o console do Windows. */
    private static String ascii(String text) {
        return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    /** O laço de quadros; devolve quantos quadros desenhou. */
    private long loop(Path capture, int captureFrames) {
        long start = System.nanoTime();
        long lastTitle = start;
        long lastFrame = start;
        int framesSinceTitle = 0;
        int frame = 0;
        double fps = 0;
        while (!glfwWindowShouldClose(window)) {
            glfwPollEvents();
            long now = System.nanoTime();
            float dt = Math.min(0.1f, (now - lastFrame) / 1e9f);
            lastFrame = now;
            moveCamera(dt);
            if (simulatedClick != null && frame == 1) {
                igniteAt(simulatedClick[0], simulatedClick[1]);
            }
            if (running && frame % framesPerStep == 0) {
                for (int i = 0; i < stepsPerFrame && running; i++) {
                    advance();
                }
            }
            if (capture != null && frame == captureFrames) {
                renderer.captureNextFrame(capture);
            }
            float seconds = (now - start) / 1e9f;
            engine.snapshotInto(frameState);
            byte[] state = frameState;
            var viewProjection = camera.viewProjection(renderer.aspectRatio());
            if (hud != null) {
                int[] size = renderer.screenSize();
                hud.draw(batch, camera, size[0], size[1], view(seconds, fps, state));
                renderer.render(state, viewProjection, camera.eye(), seconds, batch);
            } else {
                renderer.render(state, viewProjection, camera.eye(), seconds, null);
            }
            frame++;
            framesSinceTitle++;
            if (capture != null && frame > captureFrames) {
                double mean = frame / ((System.nanoTime() - start) / 1e9);
                System.out.printf(Locale.ROOT, "quadro %d gravado em %s (media de %.1f quadros por segundo)%n",
                        captureFrames, capture.toAbsolutePath(), mean);
                break;
            }
            if (now - lastTitle > 500_000_000L) {
                fps = framesSinceTitle / ((now - lastTitle) / 1e9);
                glfwSetWindowTitle(window, title(fps));
                lastTitle = now;
                framesSinceTitle = 0;
            }
        }
        return frame;
    }

    private ViewerHud.View view(float seconds, double fps, byte[] state) {
        boolean finished = month != null && month.playback().finished();
        int day = month != null ? month.playback().day() : 0;
        return new ViewerHud.View(seconds, fps, engineName, speedText(), running, finished, day, engine.stepCount(),
                state, endOfMonth, showLabels, showFoci, showObserved, showPanels, showHelp, selection);
    }

    /** Teclas de andar e girar, seguradas: a velocidade acompanha a distância da câmera. */
    private void moveCamera(float dt) {
        float speed = camera.distance() * 0.8f * dt;
        float right = 0;
        float forward = 0;
        if (pressed(GLFW_KEY_W) || pressed(GLFW_KEY_UP)) {
            forward += speed;
        }
        if (pressed(GLFW_KEY_S) || pressed(GLFW_KEY_DOWN)) {
            forward -= speed;
        }
        if (pressed(GLFW_KEY_D) || pressed(GLFW_KEY_RIGHT)) {
            right += speed;
        }
        if (pressed(GLFW_KEY_A) || pressed(GLFW_KEY_LEFT)) {
            right -= speed;
        }
        if (right != 0 || forward != 0) {
            flyTarget = null;
            camera.pan(right, forward);
        }
        if (pressed(GLFW_KEY_Q)) {
            camera.rotate(-70 * dt, 0);
        }
        if (pressed(GLFW_KEY_E)) {
            camera.rotate(70 * dt, 0);
        }
        if (pressed(GLFW_KEY_PAGE_UP)) {
            camera.rotate(0, 40 * dt);
        }
        if (pressed(GLFW_KEY_PAGE_DOWN)) {
            camera.rotate(0, -40 * dt);
        }
        Vector3f target = camera.target();
        if (flyTarget != null) {
            float t = Math.min(1, 6 * dt);
            target.lerp(flyTarget, t);
            camera.setDistance(camera.distance() + (flyDistance - camera.distance()) * t);
            if (target.distance(flyTarget) < 5 && Math.abs(camera.distance() - flyDistance) < 5) {
                flyTarget = null;
            }
        }
        // o alvo acompanha o chão, para a câmera girar em volta do terreno e não de um ponto no ar
        float ground = hud != null ? hud.groundHeight(target.x, target.z) : target.y;
        camera.setTarget(target.x, target.y + (ground - target.y) * Math.min(1, 8 * dt), target.z);
    }

    private boolean pressed(int key) {
        return glfwGetKey(window, key) == GLFW_PRESS;
    }

    /**
     * Um passo. No mês real, o {@link MonthPlayback} troca o tempo e acende os focos na virada do dia e, no fim do
     * mês, a simulação para. No cenário da fase 4, a cada virada de dia acende os focos daquele dia antes do passo.
     */
    private void advance() {
        if (month != null) {
            if (!month.playback().step()) {
                running = false;
                reportMonth();
            }
            return;
        }
        if (scenario != null && engine.stepCount() % STEPS_PER_DAY == 0) {
            LocalDate day = currentDay();
            if (!day.isAfter(scenario.lastDay)) {
                scenario.igniteDay(engine, day);
            }
        }
        engine.step();
    }

    /** No fim do mês, uma vez: a comparação com o AQ1km, como nos relatórios (inclui o fogo aceso com o mouse). */
    private void reportMonth() {
        if (endOfMonth != null) {
            return;
        }
        MonthScenario s = month.scenario();
        if (s.burned == null) {
            System.out.printf(Locale.ROOT, "fim do periodo com tempo do ERA5 (ate %s); o AQ1km de %s ainda nao saiu%n",
                    s.lastDay(), s.month);
            return;
        }
        endOfMonth = BurnedAreaComparison.compare(s.grid, engine.snapshot(), s.burned, CalibrationRun.PIXEL_THRESHOLD);
        System.out.printf(Locale.ROOT, "fim de %s (%s, %s): %s | area observada %.0f ha%n", s.month, month.area(),
                month.mode(), CalibrationRun.metrics(endOfMonth), endOfMonth.observedHectares());
    }

    private LocalDate currentDay() {
        return scenario.firstDay.plusDays(engine.stepCount() / STEPS_PER_DAY);
    }

    private String speedText() {
        return framesPerStep > 1 ? "1 passo a cada " + framesPerStep + " quadros" : stepsPerFrame + " passo(s)/quadro";
    }

    private String title(double fps) {
        String place = month != null ? month.area().label + ", " + month.scenario().month
                : scenario != null ? scenario.name : "terreno de demonstração";
        return String.format(Locale.of("pt", "BR"), "PyroSim — %s — %.0f quadros/s — H: ajuda", place, fps);
    }

    private void faster() {
        if (framesPerStep > 1) {
            framesPerStep /= 2;
        } else {
            stepsPerFrame = Math.min(stepsPerFrame * 2, MAX_STEPS_PER_FRAME);
        }
    }

    private void slower() {
        if (stepsPerFrame > 1) {
            stepsPerFrame /= 2;
        } else {
            framesPerStep = Math.min(framesPerStep * 2, MAX_FRAMES_PER_STEP);
        }
    }

    /** 1, 2, 4, 8, 16 e de novo 1: a malha não muda, o shader escala alturas e inclinações. */
    private void cycleExaggeration() {
        exaggeration = exaggeration >= 16 ? 1 : exaggeration * 2;
        renderer.setExaggerationRatio(exaggeration / meshExaggeration);
        if (hud != null) {
            hud.setExaggeration(exaggeration);
        }
    }

    private void flyTo(Vector3f target, float distance) {
        flyTarget = new Vector3f(target);
        flyDistance = distance;
    }

    private void installCallbacks() {
        glfwSetFramebufferSizeCallback(window, (w, width, height) -> renderer.framebufferResized());
        glfwSetKeyCallback(window, (w, key, scancode, action, mods) -> {
            if (action != GLFW_PRESS && action != GLFW_REPEAT) {
                return;
            }
            switch (key) {
                case GLFW_KEY_ESCAPE -> glfwSetWindowShouldClose(window, true);
                case GLFW_KEY_SPACE -> running = !running && (month == null || !month.playback().finished());
                case GLFW_KEY_R -> restart();
                case GLFW_KEY_O -> {
                    if (month != null) {
                        showObserved = !showObserved;
                        renderer.setShowObserved(showObserved);
                    }
                }
                case GLFW_KEY_L -> showLabels = !showLabels;
                case GLFW_KEY_F -> showFoci = !showFoci;
                case GLFW_KEY_TAB -> showPanels = !showPanels;
                case GLFW_KEY_H -> showHelp = !showHelp;
                case GLFW_KEY_V -> cycleExaggeration();
                case GLFW_KEY_G -> {
                    if (hud != null && selection != null) {
                        flyTo(hud.selectionWorld(selection), Math.min(camera.distance(), PLACE_DISTANCE));
                    }
                }
                case GLFW_KEY_0, GLFW_KEY_HOME -> flyTo(home, homeDistance);
                case GLFW_KEY_9 -> {
                    if (regionalSize > 0) {
                        flyTo(home, regionalSize * 0.7f);
                    }
                }
                case GLFW_KEY_EQUAL, GLFW_KEY_KP_ADD -> faster();
                case GLFW_KEY_MINUS, GLFW_KEY_KP_SUBTRACT -> slower();
                default -> {
                    int place = key - GLFW_KEY_1;
                    if (hud != null && place >= 0 && place < 8 && place < hud.placeNames().size()) {
                        flyTo(hud.placeWorld(place), PLACE_DISTANCE);
                    }
                }
            }
        });
        glfwSetMouseButtonCallback(window, (w, button, action, mods) -> {
            if (button == GLFW_MOUSE_BUTTON_RIGHT) {
                panning = action == GLFW_PRESS;
                if (panning) {
                    flyTarget = null;
                }
                return;
            }
            if (button != GLFW_MOUSE_BUTTON_LEFT) {
                return;
            }
            if (action == GLFW_PRESS) {
                dragging = true;
                pressX = lastX;
                pressY = lastY;
            } else if (action == GLFW_RELEASE) {
                dragging = false;
                if (Math.abs(lastX - pressX) < CLICK_TOLERANCE_PIXELS && Math.abs(lastY - pressY) < CLICK_TOLERANCE_PIXELS) {
                    if ((mods & GLFW_MOD_CONTROL) != 0 || hud == null) {
                        igniteAtCursor();
                    } else {
                        selectAtCursor();
                    }
                }
            }
        });
        glfwSetCursorPosCallback(window, (w, x, y) -> {
            if (dragging) {
                camera.rotate((float) (x - lastX) * 0.3f, (float) (y - lastY) * 0.2f);
            }
            if (panning) {
                int[] height = new int[1];
                glfwGetWindowSize(window, new int[1], height);
                // metros por pixel no alvo: 2 × tan(22,5°) × distância / altura da janela
                float metersPerPixel = 0.828f * camera.distance() / Math.max(1, height[0]);
                camera.pan((float) -(x - lastX) * metersPerPixel, (float) (y - lastY) * metersPerPixel);
            }
            lastX = x;
            lastY = y;
        });
        glfwSetScrollCallback(window, (w, dx, dy) -> {
            flyTarget = null;
            camera.zoom(dy > 0 ? 0.9f : 1.1f);
        });
    }

    private void restart() {
        if (month != null) {
            month.playback().reset();
            endOfMonth = null;
            running = true;
        } else {
            engine.reset();
            if (scenario == null) {
                FireDemo.igniteDefault(engine, side);
            }
        }
    }

    /** O foco sob o cursor (a até 12 pixels) ou, se não houver, a célula do terreno; clique no céu limpa. */
    private void selectAtCursor() {
        int[] windowWidth = new int[1];
        int[] windowHeight = new int[1];
        glfwGetWindowSize(window, windowWidth, windowHeight);
        int[] screen = renderer.screenSize();
        float sx = (float) (lastX * screen[0] / Math.max(1, windowWidth[0]));
        float sy = (float) (lastY * screen[1] / Math.max(1, windowHeight[0]));
        int marker = hud.pickMarker(sx, sy);
        if (marker >= 0) {
            selection = ViewerHud.Selection.marker(marker);
            return;
        }
        selection = TerrainPicker.pick(landscape, exaggeration, camera.viewProjection(renderer.aspectRatio()),
                (float) (2 * lastX / windowWidth[0] - 1), (float) (2 * lastY / windowHeight[0] - 1))
                .map(cell -> ViewerHud.Selection.cell(cell.x(), cell.y()))
                .orElse(null);
    }

    private void igniteAtCursor() {
        int[] width = new int[1];
        int[] height = new int[1];
        glfwGetWindowSize(window, width, height);
        igniteAt((float) (2 * lastX / width[0] - 1), (float) (2 * lastY / height[0] - 1));
    }

    /** Acende a célula sob o ponto da tela; x e y de −1 a 1, com y crescendo para baixo. */
    private void igniteAt(float ndcX, float ndcY) {
        TerrainPicker.pick(landscape, exaggeration, camera.viewProjection(renderer.aspectRatio()), ndcX, ndcY)
                .ifPresent(cell -> {
                    boolean lit = engine.ignite(cell.x(), cell.y());
                    System.out.println("clique na celula (" + cell.x() + ", " + cell.y() + ")" + (lit ? ": acesa" : ""));
                });
    }
}
