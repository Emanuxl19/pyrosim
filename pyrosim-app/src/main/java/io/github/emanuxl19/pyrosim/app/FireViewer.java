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
import io.github.emanuxl19.pyrosim.geo.Firebreaks;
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
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntPredicate;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFWErrorCallback;

/**
 * Janela com o terreno em 3D e o incêndio em tempo real (Vulkan), com nomes, focos de calor e painéis por cima.
 * <p>
 * Controles: W A S D ou setas andam pelo mapa; arrastar gira a câmera e o botão direito arrasta o mapa; Q e E giram,
 * Page Up e Page Down inclinam, a roda aproxima; 1 a 8 vão para os lugares com nome, 9 mostra o mapa regional de
 * 300 km (de novo, o de 2.000 km, com os focos a até 1.000 km de Manaus como calor no terreno) e 0
 * (ou Home) volta ao quadro simulado; um clique mostra os dados do foco ou do ponto, e Ctrl + clique acende o fogo; Espaço pausa, R recomeça,
 * + e − mudam a velocidade; L, F e O ligam e desligam os nomes, os focos e a área queimada observada; V muda o
 * exagero do relevo (1, 2, 4, 8 ou 16 vezes); G vai para a seleção; Tab esconde os painéis, H mostra a ajuda e Esc fecha.
 * <p>
 * Uso: {@code ./gradlew :pyrosim-app:viewer --args="--engine=gpu --size=512"}. Com
 * {@code --capture=arquivo.png --frames=N}, roda N quadros, grava o último num PNG e fecha; {@code --click=x,y} simula
 * um clique nesse ponto da tela (de −1 a 1, y para baixo) no primeiro quadro; {@code --hud=off} desenha só o terreno
 * e {@code --panels=off} esconde os painéis (a tecla Tab); {@code --place=N} começa perto do lugar N (as teclas de 1 a
 * 9) e {@code --select=strongest} seleciona o foco de maior FRP do mês, para capturas que mostram o cartão de um foco;
 * {@code --select-at=x,y} seleciona o que estiver nesse ponto da tela, como um clique.
 * <p>
 * {@code --month=2026-09} mostra um mês real com a propagação calibrada ({@link SpreadMode}): os focos VIIRS de cada
 * dia acendem na virada do dia, e o vento e a umidade mudam dia a dia, como no replay dos relatórios. Opções:
 * {@code --area=manaus} (padrão: 61 km com Manaus e Careiro) ou {@code careiro} (o quadro de 15 km das fases 4 a 15),
 * {@code --moisture=daily} (padrão), {@code constant} ou {@code effective}, {@code --observed} para começar com a área
 * queimada do AQ1km por cima e {@code --exaggeration=F} para o exagero vertical. No fim do mês, a simulação para e o
 * console mostra a comparação com o AQ1km. Em Manaus, os anéis de 300 e 2.000 km ficam em volta: {@code --far=off}
 * tira o de 2.000 km e {@code --region=off}, os dois; {@code --place=10} começa vendo o de 2.000 km inteiro. Num
 * mês real, o véu de fumaça do modelo da fase 23 ({@link SmokeMonth}) cobre as camadas no dia do filtro (tecla P);
 * {@code --smoke=off} abre sem ele e sem o cálculo.
 * <p>
 * Para medir (fase 32): {@code --rings=sync} carrega os anéis antes da janela, como antes; {@code --culling=off}
 * desenha todos os blocos do terreno; {@code --vsync=off} troca os quadros sem esperar o monitor. Fase 33:
 * {@code --smoke=exact} calcula a fumaça do mês como antes (desde o aquecimento, com a grade puff a puff) e
 * {@code --cache=off} carrega sem o cache binário. Fase 35: {@code --abertura=antiga} abre como antes (compila os
 * shaders, não prepara o motor em segundo plano e dá os primeiros passos antes do primeiro quadro).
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
    /** Raio da média larga do relevo aplainado: 8 células de 30 m, uma janela de uns 500 m. */
    private static final int FLATTEN_RADIUS_CELLS = 8;
    /** Quais vias do OpenStreetMap viram aceiro na simulação de um mês real ({@code --firebreaks=}; fase 21). */
    static final Firebreaks.Roads DEFAULT_FIREBREAKS = Firebreaks.Roads.ALL;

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
    /** O mês na tela; troca quando outro mês termina de carregar ({@link #applyMonth}). */
    private Month month;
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
    /** Filtro dos focos e a troca de mês em segundo plano. */
    private ViewFilter filter;
    private MonthLoader loader;
    private final ExecutorService monthExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "carga-do-mes");
        thread.setDaemon(true);
        return thread;
    });
    private Future<MonthLoader.Loaded> pending;
    private YearMonth pendingMonth;
    private String loadError;
    private long loadErrorUntil;
    // o que o HUD precisa de novo quando o mês troca
    private GeoGrid hudGrid;
    private byte[] hudLandCover;
    private MapArea hudArea;
    private List<OsmXml.Place> hudOsmPlaces;
    private List<OsmXml.Place> hudFarOsmPlaces;
    private boolean hudOsm;
    private Surroundings rings;
    /** A camada do anel de 2.000 km no renderizador, para trocar o estado (os focos do filtro); −1 sem ela. */
    private int farLayer = -1;
    /** Para capturas: o mês a pedir no 2º quadro e o quadro em que a captura foi pedida. */
    private YearMonth loadMonthTarget;
    private long captureFrame = -1;
    private BurnedAreaComparison endOfMonth;
    private float[] simulatedClick;
    /** {@code --select-at=x,y}: seleciona o que estiver nesse ponto da tela no primeiro quadro. */
    private float[] simulatedSelection;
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
    /** Lado do anel de 2.000 km em metros; 0 sem ele. */
    private float farSize;
    /** Lado do quadro simulado em metros, para a névoa. */
    private float detailSize;
    /** Se a última ida da tecla 9 foi para o anel de 300 km: a próxima vai para o de 2.000 km. */
    private boolean atRegional;
    /** O véu de fumaça do modelo da fase 23 num mês real; {@code null} sem ele ({@code --smoke=off}). */
    private SmokeLayer smoke;
    private boolean showSmoke = true;
    /** O tempo de cada etapa da abertura, fechado no primeiro quadro desenhado (fase 32); depois, {@code null}. */
    private LoadTimer loadTimer;
    /** Os anéis montados em segundo plano depois da abertura (fase 32); {@code null} depois que chegam. */
    private Future<RingBundle> ringsTask;
    /** O começo do {@code main}, para dizer quando os anéis apareceram desde o início da abertura. */
    private long openingStart;
    /** {@code --place=}: a 9 e a 10 (as vistas dos anéis) esperam os anéis chegarem. */
    private int startPlace;
    private boolean measureMemory;
    /** O contexto do Vulkan, para o {@code --memory} dizer o que ele pediu ao driver. */
    private VulkanContext vulkan;
    /** {@code --abertura=antiga}: sem o SPIR-V guardado, sem o kernel em segundo plano e com os passos antes do 1º quadro. */
    private boolean oldOpening;
    /** {@code --smoke=exact}: a fumaça calculada como antes da fase 33, para comparar. */
    private boolean smokeExact;
    private float[] hudFactors;
    private byte[] hudSurface;
    /** O filtro quando não há HUD: o dia da simulação. */
    private final ViewFilter untilToday = new ViewFilter(31);
    private final ExecutorService smokeExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "fumaca-do-mes");
        thread.setDaemon(true);
        return thread;
    });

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
        for (int i = 0; i < landscape.cellCount(); i++) {
            meanElevation += landscape.elevation(i);
        }
        meanElevation /= landscape.cellCount();
        this.home = new Vector3f(0, (float) meanElevation * verticalExaggeration, 0);
        this.homeDistance = mapSize * 1.35f;
        this.camera = new OrbitCamera(home, homeDistance, 15f, 50f);
        camera.setBounds(-mapSize / 2, mapSize / 2, -mapSize / 2, mapSize / 2);
    }

    public static void main(String[] args) throws Exception {
        long openingStart = System.nanoTime();
        LoadTimer timer = new LoadTimer();
        int side = 512;
        boolean gpu = false;
        Path capture = null;
        int captureFrames = 120;
        int stepsPerFrame = 1;
        float[] click = null;
        float[] selectAt = null;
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
        boolean withFar = true;
        boolean withPanels = true;
        boolean withOsm = true;
        String filterOption = null;
        YearMonth loadMonth = null;
        Float exaggeration = null;
        Firebreaks.Roads firebreakRoads = DEFAULT_FIREBREAKS;
        boolean withSmoke = true;
        boolean culling = true;
        boolean ringsSync = false;
        boolean vsync = true;
        boolean smokeExact = false;
        boolean oldOpening = false;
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
            } else if (arg.startsWith("--select-at=")) {
                String[] xy = arg.substring(12).split(",");
                selectAt = new float[] {Float.parseFloat(xy[0]), Float.parseFloat(xy[1])};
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
            } else if (arg.equals("--far=off")) {
                withFar = false;
            } else if (arg.equals("--panels=off")) {
                withPanels = false;
            } else if (arg.equals("--smoke=off")) {
                withSmoke = false;
            } else if (arg.equals("--osm=off")) {
                withOsm = false;
            } else if (arg.startsWith("--filter=")) {
                filterOption = arg.substring(9);
            } else if (arg.startsWith("--load-month=")) {
                loadMonth = YearMonth.parse(arg.substring(13));
            } else if (arg.startsWith("--exaggeration=")) {
                exaggeration = Float.parseFloat(arg.substring(15));
            } else if (arg.equals("--culling=off")) {
                culling = false;
            } else if (arg.equals("--rings=sync")) {
                ringsSync = true;
            } else if (arg.equals("--vsync=off")) {
                vsync = false;
            } else if (arg.equals("--smoke=exact")) {
                smokeExact = true;
            } else if (arg.equals("--cache=off")) {
                // antes de qualquer leitura: tudo carrega como antes da fase 33
                System.setProperty("pyrosim.cache.binario", "off");
            } else if (arg.equals("--abertura=antiga")) {
                oldOpening = true;
            } else if (arg.startsWith("--firebreaks=")) {
                firebreakRoads = Firebreaks.Roads.valueOf(arg.substring(13).toUpperCase(Locale.ROOT));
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
        timer.mark("gpu");
        FontAtlas font = withHud ? FontAtlas.system().orElse(null) : null;
        if (withHud && font == null) {
            System.out.println("nenhuma fonte do sistema encontrada; a janela abre sem textos nem paineis");
        }
        timer.mark("fonte");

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
        timer.mark("janela");
        probe(memory, "janela do GLFW", null);

        RealScenario scenario = null;
        Month month = null;
        Landscape landscape;
        FireSimulation engine;
        byte[] surface;
        float defaultExaggeration;
        GeoGrid grid = null;
        byte[] landCover = null;
        MapArea hudArea = null;
        Surroundings rings = null;
        Future<RingBundle> ringsTask = null;
        RingBundle syncRings = null;
        float[] factors = null;
        // ruas, zonas e nomes do OpenStreetMap: no desenho e, num mês real, como aceiro; sem o Overpass, a janela abre
        // sem eles
        boolean osmLoaded = false;
        byte[] osmCity = null;
        Firebreaks firebreaks = null;
        if (monthToShow != null) {
            System.out.println("carregando " + area + " em " + monthToShow + " (relevo, cobertura, focos, tempo e area "
                    + "queimada reais)...");
            MonthScenario s = MonthScenario.load(area, monthToShow);
            timer.mark("quadro");
            if (withOsm) {
                osmCity = loadOsm(s.grid);
                osmLoaded = osmCity != null;
                timer.mark("ruas");
            }
            if (osmCity != null && firebreakRoads != Firebreaks.Roads.NONE) {
                firebreaks = Firebreaks.of(s.grid, s.landscape, osmCity, firebreakRoads);
                s = s.withFirebreaks(firebreaks);
                System.out.printf(Locale.ROOT, "aceiro: %s do OpenStreetMap, %d celulas de via%n", firebreakRoads.label,
                        firebreaks.cells());
                timer.mark("aceiro");
            }
            landscape = s.landscape;
            side = s.grid.width();
            SpreadParameters params = mode.params();
            factors = mode.factors(s);
            engine = createEngine(gpu, landscape, s.dailyWind[0], params);
            month = new Month(area, s, mode, new MonthPlayback(engine, side, s.dailyWind, factors,
                    SpreadMode.STEPS_PER_DAY, s::detectionCells));
            surface = TerrainSurface.encodeWithObserved(landscape, s.landCover,
                    s.burned == null ? null : MonthLoader.observedBurned(s));
            defaultExaggeration = REAL_EXAGGERATION;
            grid = s.grid;
            landCover = s.landCover;
            hudArea = area;
            System.out.printf(Locale.ROOT, "%d focos VIIRS no mes; propagacao com %s%n", s.detections.size(),
                    mode.description);
            timer.mark("motor");
            probe(memory, "motor criado", null);
            if (withRegion && area == MapArea.MANAUS) {
                // a janela abre sem esperar os anéis (fase 32): eles chegam alguns segundos depois
                System.out.println("o mapa regional de 300 km" + (withFar ? " e o de 2.000 km" : "")
                        + (ringsSync ? " carregam antes da janela" : " carregam em segundo plano")
                        + " (relevo, cobertura e focos em volta)...");
                GeoGrid detail = s.grid;
                YearMonth ringMonth = monthToShow;
                boolean ringFar = withFar;
                RingBundle.Roads roads = withOsm ? OsmMap::regional : null;
                // a mesma regra do exagero da malha do quadro (meshExaggeration): o relevo dos anéis casa com o dele
                float ringExaggeration = exaggeration != null ? exaggeration : defaultExaggeration;
                Callable<RingBundle> job = () -> {
                    // o tempo e a alocação da montagem, na linha que a faz (fase 33)
                    long t0 = System.nanoTime();
                    long bytes0 = LoadTimer.currentThreadAllocatedBytes();
                    RingBundle bundle = RingBundle.load(detail, ringMonth, ringFar, roads, ringExaggeration);
                    System.out.printf(Locale.ROOT, "aneis montados em %.1f s, alocando %.0f MB%n",
                            (System.nanoTime() - t0) / 1e9,
                            (LoadTimer.currentThreadAllocatedBytes() - bytes0) / (1024.0 * 1024.0));
                    return bundle;
                };
                if (ringsSync) {
                    // como antes da fase 32, para comparar: a janela espera os anéis
                    syncRings = job.call();
                    timer.mark("aneis");
                } else {
                    ExecutorService ringExecutor = Executors.newSingleThreadExecutor(r -> {
                        Thread thread = new Thread(r, "aneis-em-volta");
                        thread.setDaemon(true);
                        return thread;
                    });
                    ringsTask = ringExecutor.submit(job);
                    // a linha termina depois da tarefa: nada dela (nem o que guardou para si) fica vivo
                    ringExecutor.shutdown();
                }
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
        if (!oldOpening) {
            // na GPU, o kernel compila enquanto o Vulkan e a malha montam (fase 35)
            engine.prepareInBackground();
        }
        List<OsmXml.Place> osmPlaces = null;
        if (withOsm && grid != null && monthToShow == null) {
            osmCity = loadOsm(grid);
            osmLoaded = osmCity != null;
        }
        if (osmCity != null) {
            TerrainSurface.overlayOsm(surface, osmCity);
        }
        List<OsmXml.Place> farOsmPlaces = null;
        MemoryProbe.Sample loaded = memory ? MemoryProbe.sample("cenario carregado", true) : null;
        if (loaded != null) {
            System.out.println(MemoryProbe.describe(loaded, null));
        }
        try (VulkanContext ctx = new VulkanContext(window)) {
            probe(memory, "vulkan pronto", ctx);
            if (!oldOpening) {
                // o SPIR-V já compilado, sem o shaderc (uns 1,1 s por abertura; fase 35)
                ctx.setShaderCache(io.github.emanuxl19.pyrosim.geo.Downloads.cacheRoot().resolve("spirv"));
            }
            String engineName = gpu ? "GPU " + GpuSupport.describe() : "CPU paralela";
            var viewer = new FireViewer(window, landscape, engine, engineName, side, scenario, month,
                    exaggeration != null ? exaggeration : defaultExaggeration);
            viewer.stepsPerFrame = stepsPerFrame;
            viewer.simulatedClick = click;
            viewer.simulatedSelection = selectAt;
            viewer.showObserved = observed;
            if (font != null) {
                viewer.hud = new ViewerHud(landscape, grid, landCover, viewer.meshExaggeration, hudArea,
                        month == null ? null : month.scenario(), mode, factors, month == null ? null : surface, rings,
                        osmPlaces, farOsmPlaces, osmLoaded);
                viewer.hudGrid = grid;
                viewer.hudLandCover = landCover;
                viewer.hudFactors = factors;
                viewer.hudSurface = month == null ? null : surface;
                viewer.hudArea = hudArea;
                viewer.hudOsmPlaces = osmPlaces;
                viewer.hudFarOsmPlaces = farOsmPlaces;
                viewer.hudOsm = osmLoaded;
                viewer.rings = rings;
                if (month != null) {
                    viewer.filter = new ViewFilter(month.scenario().month.lengthOfMonth());
                    viewer.loader = new MonthLoader(area, landscape, landCover, osmCity, firebreaks, rings, mode);
                    viewer.loadMonthTarget = loadMonth;
                    if (filterOption != null && filterOption.startsWith("day:")) {
                        viewer.filter.setMode(ViewFilter.Mode.ONE_DAY, Integer.parseInt(filterOption.substring(4)) - 1);
                    } else if ("month".equals(filterOption)) {
                        viewer.filter.setMode(ViewFilter.Mode.WHOLE_MONTH, 0);
                    }
                }
                viewer.batch = new OverlayBatch(font);
                List<String> names = viewer.hud.placeNames();
                for (int i = 0; i < Math.min(8, names.size()); i++) {
                    System.out.println("  tecla " + (i + 1) + ": " + ascii(names.get(i)));
                }
                if (ringsTask != null || syncRings != null) {
                    System.out.println("  tecla 9: mapa regional inteiro" + (withFar ? " (de novo: o de 2.000 km)" : "")
                            + (ringsTask != null ? ", quando os aneis chegarem" : ""));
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
            timer.mark("vulkan e paineis");
            int stride = Math.max(1, side / MESH_VERTICES_PER_SIDE);
            // no desenho, o relevo da cidade, das ruas e da água sai liso: o SRTM mede o topo dos telhados e da copa
            TerrainMesh mesh = TerrainMesh.build(landscape, viewer.meshExaggeration, stride, null,
                    grid == null ? null : flatCells(surface), FLATTEN_RADIUS_CELLS);
            int vertexCount = mesh.vertexCount();
            timer.mark("malha");
            try (TerrainRenderer renderer = new TerrainRenderer(ctx, mesh, side, side, surface, font, vsync)) {
                // a malha já está na GPU: os arrays dela (15 MB no quadro de Manaus) podem ir embora
                mesh = null;
                viewer.renderer = renderer;
                renderer.setShowObserved(observed);
                renderer.setOsmCity(osmLoaded);
                renderer.setCulling(culling);
                timer.mark("renderizador");
                probe(memory, "malha do quadro na GPU", ctx);
                viewer.vulkan = ctx;
                float detailSize = side * landscape.cellSizeMeters();
                viewer.detailSize = detailSize;
                if (withSmoke && month != null && grid != null) {
                    // cada camada lê a mesma grade de fumaça, cada uma com a sua transformação; as dos anéis entram
                    // quando eles chegam
                    renderer.setSmokeTransform(-1, SmokeVeil.transform(grid, SmokeRun.mapGrid()));
                    renderer.setSmokeVisible(true);
                    viewer.smoke = new SmokeLayer();
                    viewer.smokeExact = smokeExact;
                    viewer.startSmoke(monthToShow);
                }
                viewer.updateHaze();
                // as vistas dos anéis (9 e 10) esperam os anéis chegarem
                viewer.startPlace = startPlace;
                viewer.ringsTask = ringsTask;
                // o main fica vivo durante todo o laço: com a tarefa aqui, as malhas dos anéis (28 MB) não iriam embora
                ringsTask = null;
                viewer.openingStart = openingStart;
                viewer.measureMemory = memory;
                viewer.oldOpening = oldOpening;
                if (syncRings != null) {
                    viewer.applyRings(syncRings);
                    syncRings = null;
                    timer.mark("malhas dos aneis");
                }
                viewer.showPanels = withPanels;
                viewer.installCallbacks();
                // sem acentos: o console do Windows não usa UTF-8
                System.out.println("Vulkan: " + ctx.deviceName() + " | apresentacao: " + renderer.presentMode()
                        + " | simulacao: " + engineName + " | malha: "
                        + vertexCount + " vertices para " + side + " x " + side + " celulas");
                // o lixo da carga (recortes do WorldCover, blocos do relevo, CSV do INPE) sai de uma vez, antes do laço
                System.gc();
                timer.mark("gc");
                MemoryProbe.Sample ready = memory ? MemoryProbe.sample("janela pronta", true) : null;
                if (ready != null) {
                    System.out.println(MemoryProbe.describe(ready, loaded));
                    System.out.println(ctx.memoryLedger().describe());
                }
                viewer.loadTimer = timer;
                long frames = viewer.loop(capture, captureFrames);
                if (ready != null) {
                    // primeiro sem GC, para a taxa de alocação; depois com GC, para o que ficou vivo
                    System.out.println(MemoryProbe.describe(MemoryProbe.sample(frames + " quadros", false), ready));
                    System.out.println(MemoryProbe.describe(MemoryProbe.sample(frames + " quadros, depois do GC", true),
                            null));
                    System.out.println(ctx.memoryLedger().describe());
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

    /** Células de cidade, rua, zona, aeroporto e água, que a malha aplaina no desenho. */
    private static IntPredicate flatCells(byte[] surface) {
        return i -> {
            int kind = surface[i] & 0x7F;
            return kind == TerrainSurface.URBAN || kind == TerrainSurface.WATER || kind == TerrainSurface.ROAD
                    || kind == TerrainSurface.MAJOR_ROAD || kind == TerrainSurface.ZONE || kind == TerrainSurface.AIRPORT;
        };
    }

    /** Ruas e zonas do OpenStreetMap na grade; {@code null} se o Overpass falhar. */
    private static byte[] loadOsm(GeoGrid grid) {
        try {
            System.out.println("carregando ruas e zonas do OpenStreetMap...");
            return OsmMap.city(grid);
        } catch (IOException e) {
            System.out.println("sem as ruas do OpenStreetMap (e sem aceiro): " + e.getMessage());
            return null;
        }
    }

    private static FireSimulation createEngine(boolean gpu, Landscape landscape, Weather weather,
                                               SpreadParameters params) {
        return gpu
                ? new GpuFireEngine(landscape, weather, params, FireDemo.SEED)
                : CpuFireEngine.parallel(landscape, weather, params, FireDemo.SEED);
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
            if (loadTimer != null) {
                loadTimer.mark("eventos");
            }
            long now = System.nanoTime();
            float dt = Math.min(0.1f, (now - lastFrame) / 1e9f);
            lastFrame = now;
            moveCamera(dt);
            if (pending != null && pending.isDone()) {
                finishMonthLoad();
            }
            // fase 35: com o cache, os anéis ficam prontos antes do laço; subi-los para a GPU no quadro 0 atrasava o
            // primeiro quadro em uns 0,8 s, e eles entram no quadro 1
            if (ringsTask != null && ringsTask.isDone() && (frame > 0 || oldOpening)) {
                finishRings();
            }
            if (simulatedClick != null && frame == 1) {
                igniteAt(simulatedClick[0], simulatedClick[1]);
            }
            if (simulatedSelection != null && frame == 1 && hud != null) {
                // como um clique simples nesse ponto da tela (de −1 a 1, y para baixo), para capturas do cartão
                int[] w = new int[1];
                int[] h = new int[1];
                glfwGetWindowSize(window, w, h);
                lastX = (simulatedSelection[0] + 1) / 2 * w[0];
                lastY = (simulatedSelection[1] + 1) / 2 * h[0];
                selectAtCursor();
            }
            // fase 35: o primeiro quadro sai antes dos primeiros passos, e os passos do quadro 0 vêm logo depois dele; o
            // quadro 1 em diante mostra o mesmo de antes, e a captura não muda
            boolean stepsLater = stepsAfterFirstFrame(frame, oldOpening, capture != null, captureFrames);
            if (!stepsLater && running && frame % framesPerStep == 0) {
                for (int i = 0; i < stepsPerFrame && running; i++) {
                    advance();
                }
            }
            if (loadTimer != null && !stepsLater) {
                // com a GPU, o TornadoVM compila o kernel no primeiro passo, se não compilou em segundo plano
                loadTimer.mark("primeiros passos");
            }
            // a troca de mês pedida na linha de comando espera os anéis, que também trocam de mês
            if (loadMonthTarget != null && frame >= 2 && ringsTask == null) {
                requestMonth((int) java.time.temporal.ChronoUnit.MONTHS.between(month.scenario().month, loadMonthTarget));
                loadMonthTarget = null;
            }
            updateSmoke();
            // a captura espera os anéis, a troca de mês pedida e a fumaça do mês terminarem
            if (capture != null && captureFrame < 0 && frame >= captureFrames && pending == null && loadMonthTarget == null
                    && ringsTask == null && (smoke == null || !smoke.calculating())) {
                renderer.captureNextFrame(capture);
                captureFrame = frame;
            }
            float seconds = (now - start) / 1e9f;
            engine.snapshotInto(frameState);
            byte[] state = frameState;
            var viewProjection = camera.viewProjection(renderer.aspectRatio());
            updateHaze();
            if (loadTimer != null) {
                loadTimer.mark("estado");
            }
            if (hud != null) {
                int[] size = renderer.screenSize();
                ViewerHud.View view = view(seconds, fps, state);
                byte[] farState = farLayer >= 0 ? hud.farState(view) : null;
                if (farState != null) {
                    renderer.updateContextState(farLayer, farState);
                }
                hud.draw(batch, camera, size[0], size[1], view);
                if (loadTimer != null) {
                    loadTimer.mark("painel");
                }
                renderer.render(state, viewProjection, camera.eye(), seconds, batch);
            } else {
                renderer.render(state, viewProjection, camera.eye(), seconds, null);
            }
            if (loadTimer != null) {
                loadTimer.mark("primeiro quadro");
                System.out.println(loadTimer.report());
                if (vulkan != null) {
                    System.out.println(vulkan.describeOpening());
                }
                loadTimer = null;
            }
            if (stepsLater && running && frame % framesPerStep == 0) {
                long stepsStart = System.nanoTime();
                for (int i = 0; i < stepsPerFrame && running; i++) {
                    advance();
                }
                System.out.printf(Locale.ROOT, "primeiros passos, depois do primeiro quadro: %.1f s%n",
                        (System.nanoTime() - stepsStart) / 1e9);
            }
            frame++;
            framesSinceTitle++;
            if (capture != null && captureFrame >= 0 && frame > captureFrame && !renderer.capturePending()) {
                double mean = frame / ((System.nanoTime() - start) / 1e9);
                System.out.printf(Locale.ROOT, "quadro %d gravado em %s (media de %.1f quadros por segundo; %d de %d "
                        + "triangulos na vista)%n", captureFrame, capture.toAbsolutePath(), mean,
                        renderer.drawnTriangles(), renderer.allTriangles());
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
        String loading = pending != null
                ? String.format(Locale.of("pt", "BR"), "Carregando %02d/%d: focos do INPE, tempo do ERA5 e AQ1km...",
                pendingMonth.getMonthValue(), pendingMonth.getYear())
                : ringsTask != null ? "Carregando o mapa em volta: relevo, cobertura e focos até 1.000 km..."
                : loadError != null && System.nanoTime() < loadErrorUntil ? loadError : null;
        SmokeLayer.Info smokeInfo = smoke == null ? null
                : smoke.info(filter != null ? filter : untilToday, currentMonthDay(), finished);
        return new ViewerHud.View(seconds, fps, engineName, speedText(), running, finished, day, engine.stepCount(),
                state, endOfMonth, showLabels, showFoci, showObserved, showPanels, showHelp, selection, filter, loading,
                smokeInfo, showSmoke);
    }

    /** Começa a calcular (ou ler do cache) a fumaça do mês, em segundo plano. */
    private void startSmoke(YearMonth target) {
        smoke.start(target, smokeExecutor.submit(() -> {
            long t0 = System.nanoTime();
            SmokeMonth loaded = SmokeMonth.load(target, java.time.LocalDate.now(java.time.ZoneOffset.UTC), smokeExact);
            System.out.printf(Locale.ROOT, "fumaca de %s pronta em %.1f s%n", target, (System.nanoTime() - t0) / 1e9);
            return loaded;
        }));
    }

    /** Na linha de desenho: pega a fumaça pronta e troca o véu quando o dia do filtro ou o mês muda. */
    private void updateSmoke() {
        if (smoke == null) {
            return;
        }
        smoke.poll();
        GeoGrid g = SmokeRun.mapGrid();
        if (smoke.cleared()) {
            renderer.updateSmoke(new byte[g.width() * g.height()], g.width(), g.height());
        }
        boolean finished = month != null && month.playback().finished();
        byte[] veil = smoke.veilIfChanged(filter != null ? filter : untilToday, currentMonthDay(), finished);
        if (veil != null) {
            renderer.updateSmoke(veil, g.width(), g.height());
        }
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
            boolean more = month.playback().step();
            probeFirstStep();
            if (!more) {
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
        probeFirstStep();
    }

    /**
     * Se os passos do quadro {@code frame} vêm depois de desenhá-lo (fase 35): só no quadro 0, só na abertura nova e
     * não quando a captura sai no próprio quadro 0 ({@code --frames=0}), que tem de mostrar os passos dele, como antes.
     */
    static boolean stepsAfterFirstFrame(int frame, boolean oldOpening, boolean capturing, int captureFrames) {
        return frame == 0 && !oldOpening && !(capturing && captureFrames <= 0);
    }

    private void probeFirstStep() {
        if (measureMemory && engine.stepCount() == 1) {
            // na GPU, o TornadoVM aloca os buffers do dispositivo no primeiro passo
            probe(true, "primeiro passo", vulkan);
        }
    }

    /** Com {@code --memory}, a memória do processo numa etapa da abertura e, com o Vulkan, o que ele pediu ao driver. */
    private static void probe(boolean memory, String label, VulkanContext ctx) {
        if (!memory) {
            return;
        }
        System.out.println(MemoryProbe.describe(MemoryProbe.sample(label, true), null));
        if (ctx != null) {
            System.out.println(ctx.memoryLedger().describe());
        }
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

    /** Inclinação de quem olha o anel de 2.000 km inteiro: mais de cima, para o fundo do mapa não sumir no horizonte. */
    private static final float FAR_PITCH = 72f;

    private void lookFromAbove() {
        camera.rotate(0, FAR_PITCH - camera.pitchDegrees());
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
                case GLFW_KEY_P -> {
                    if (smoke != null) {
                        showSmoke = !showSmoke;
                        renderer.setSmokeVisible(showSmoke);
                    }
                }
                case GLFW_KEY_L -> showLabels = !showLabels;
                case GLFW_KEY_F -> showFoci = !showFoci;
                case GLFW_KEY_TAB -> showPanels = !showPanels;
                case GLFW_KEY_H -> showHelp = !showHelp;
                case GLFW_KEY_V -> cycleExaggeration();
                case GLFW_KEY_U -> {
                    if (filter != null) {
                        filter.nextMode(currentMonthDay());
                    }
                }
                case GLFW_KEY_J -> stepDay(-1);
                case GLFW_KEY_K -> stepDay(1);
                case GLFW_KEY_N -> requestMonth((mods & GLFW_MOD_SHIFT) != 0 ? -12 : -1);
                case GLFW_KEY_M -> requestMonth((mods & GLFW_MOD_SHIFT) != 0 ? 12 : 1);
                case GLFW_KEY_G -> {
                    if (hud != null && selection != null) {
                        flyTo(hud.selectionWorld(selection), Math.min(camera.distance(), PLACE_DISTANCE));
                    }
                }
                case GLFW_KEY_0, GLFW_KEY_HOME -> {
                    flyTo(home, homeDistance);
                    atRegional = false;
                }
                case GLFW_KEY_9 -> {
                    // a primeira vez, o anel de 300 km; de novo, o de 2.000 km
                    if (farSize > 0 && atRegional) {
                        flyTo(home, farSize * 0.7f);
                        lookFromAbove();
                        atRegional = false;
                    } else if (regionalSize > 0) {
                        flyTo(home, regionalSize * 0.7f);
                        atRegional = true;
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

    /** Dia da simulação (0 = primeiro), dentro do mês. */
    private int currentMonthDay() {
        return month == null ? 0 : Math.min(month.playback().day(), month.scenario().month.lengthOfMonth() - 1);
    }

    /** Anda o dia do filtro; do modo "até o dia", passa para "só um dia", começando no dia da simulação. */
    private void stepDay(int delta) {
        if (filter == null) {
            return;
        }
        if (filter.mode() == ViewFilter.Mode.UNTIL_TODAY) {
            filter.setMode(ViewFilter.Mode.ONE_DAY, currentMonthDay());
        }
        if (delta < 0) {
            filter.previousDay();
        } else {
            filter.nextDay();
        }
    }

    /** Pede outro mês ({@code months} depois, ou antes), entre 2012 e o mês corrente; carrega em segundo plano. */
    private void requestMonth(int months) {
        // com os anéis ainda chegando, a troca espera: o mês novo também troca os focos deles
        if (loader == null || pending != null || ringsTask != null) {
            return;
        }
        YearMonth target = ViewFilter.step(month.scenario().month, months, YearMonth.now(java.time.ZoneOffset.UTC));
        if (target.equals(month.scenario().month)) {
            return;
        }
        pendingMonth = target;
        pending = monthExecutor.submit(() -> loader.load(target));
    }

    /** Na linha de desenho: troca para o mês carregado, ou mostra por alguns segundos por que não deu. */
    private void finishMonthLoad() {
        try {
            applyMonth(pending.get());
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            loadError = String.format(Locale.of("pt", "BR"), "Não deu para carregar %02d/%d: %s",
                    pendingMonth.getMonthValue(), pendingMonth.getYear(), cause.getMessage());
            loadErrorUntil = System.nanoTime() + 8_000_000_000L;
            System.out.println(ascii(loadError));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            pending = null;
        }
    }

    /** Na linha de desenho: põe os anéis que chegaram, ou mostra por alguns segundos por que não deu. */
    private void finishRings() {
        try {
            applyRings(ringsTask.get());
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            loadError = "Não deu para carregar o mapa em volta: " + cause.getMessage();
            loadErrorUntil = System.nanoTime() + 8_000_000_000L;
            System.out.println(ascii(loadError));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            ringsTask = null;
        }
    }

    /**
     * Os anéis montados em segundo plano entram na GPU (cada um com um buraco onde o de dentro fica), nos painéis, na
     * fumaça e na troca de mês; o filtro de dias e a câmera ficam como estavam.
     */
    private void applyRings(RingBundle bundle) {
        rings = bundle.rings();
        RegionalMap near = rings.near();
        GeoGrid g = near.grid;
        renderer.addContextLayer(bundle.nearMesh(), g.width(), g.height(), bundle.nearSurface(),
                near.landscape.initialState());
        float half = g.width() * g.cellSizeMeters() / 2;
        regionalSize = 2 * half;
        RegionalMap far = rings.far();
        if (far != null) {
            GeoGrid fg = far.grid;
            // os focos do anel de 2.000 km vão no estado, como calor: o HUD troca o estado a cada dia
            farLayer = renderer.addContextLayer(bundle.farMesh(), fg.width(), fg.height(), bundle.farSurface(),
                    far.landscape.initialState(), true);
            half = fg.width() * fg.cellSizeMeters() / 2;
            farSize = 2 * half;
        }
        camera.setBounds(-half, half, -half, half);
        if (smoke != null) {
            GeoGrid smokeGrid = SmokeRun.mapGrid();
            renderer.setSmokeTransform(0, SmokeVeil.transform(g, smokeGrid));
            if (farLayer >= 0) {
                renderer.setSmokeTransform(farLayer, SmokeVeil.transform(far.grid, smokeGrid));
            }
        }
        hudOsmPlaces = bundle.nearPlaces();
        hudFarOsmPlaces = bundle.farPlaces();
        if (loader != null) {
            loader = loader.withRings(rings);
        }
        if (hud != null) {
            hud = new ViewerHud(landscape, hudGrid, hudLandCover, meshExaggeration, hudArea,
                    month == null ? null : month.scenario(), month == null ? null : month.mode(), hudFactors,
                    hudSurface, rings, hudOsmPlaces, hudFarOsmPlaces, hudOsm);
            // a seleção fica: os marcadores do quadro vêm primeiro na lista do HUD, com ou sem os anéis, então o número
            // de um foco escolhido (um clique, --select=strongest, --select-at) continua apontando o mesmo foco
            hud.setExaggeration(exaggeration);
        }
        updateHaze();
        System.out.printf(Locale.ROOT, "aneis na tela %.1f s depois do comeco da abertura: %d focos VIIRS no mapa "
                + "regional, fora do quadro%n", (System.nanoTime() - openingStart) / 1e9, near.detections.size());
        if (far != null) {
            System.out.printf(Locale.ROOT, "%d focos VIIRS no mapa de 2.000 km, fora dos 300 km (%s)%n",
                    far.detections.size(), rings.southAmerica() ? "America do Sul"
                            : "so o Brasil: o INPE publica a America do Sul desde 2023");
        }
        if (measureMemory) {
            System.out.println(MemoryProbe.describe(MemoryProbe.sample("aneis prontos", true), null));
            if (vulkan != null) {
                System.out.println(vulkan.memoryLedger().describe());
            }
        }
        if (startPlace == 9) {
            camera.setDistance(regionalSize * 0.7f);
            atRegional = true;
        } else if (startPlace == 10 && farSize > 0) {
            camera.setDistance(farSize * 0.7f);
            lookFromAbove();
        }
    }

    /** O mês novo no mesmo motor e na mesma malha: só a superfície, o tempo, os focos e os painéis mudam. */
    private void applyMonth(MonthLoader.Loaded loaded) {
        MonthScenario s = loaded.scenario();
        engine.reset();
        month = new Month(month.area(), s, month.mode(), new MonthPlayback(engine, side, s.dailyWind, loaded.factors(),
                SpreadMode.STEPS_PER_DAY, s::detectionCells));
        renderer.updateSurface(loaded.surface());
        rings = loaded.rings();
        hudFactors = loaded.factors();
        hudSurface = loaded.surface();
        hud = new ViewerHud(landscape, hudGrid, hudLandCover, meshExaggeration, hudArea, s, month.mode(),
                loaded.factors(), loaded.surface(), rings, hudOsmPlaces, hudFarOsmPlaces, hudOsm);
        hud.setExaggeration(exaggeration);
        filter = new ViewFilter(s.month.lengthOfMonth());
        endOfMonth = null;
        selection = null;
        running = true;
        if (smoke != null) {
            startSmoke(s.month);
        }
        System.out.printf(Locale.ROOT, "mes trocado para %s: %d focos VIIRS no quadro%n", s.month, s.detections.size());
    }

    /** O que um botão da barra de filtros pede. */
    private void apply(ViewerHud.Action action) {
        switch (action) {
            case MODE_UNTIL_TODAY -> filter.setMode(ViewFilter.Mode.UNTIL_TODAY, currentMonthDay());
            case MODE_ONE_DAY -> filter.setMode(ViewFilter.Mode.ONE_DAY, currentMonthDay());
            case MODE_WHOLE_MONTH -> filter.setMode(ViewFilter.Mode.WHOLE_MONTH, currentMonthDay());
            case DAY_PREVIOUS -> stepDay(-1);
            case DAY_NEXT -> stepDay(1);
            case MONTH_PREVIOUS -> requestMonth(-1);
            case MONTH_NEXT -> requestMonth(1);
            case YEAR_PREVIOUS -> requestMonth(-12);
            case YEAR_NEXT -> requestMonth(12);
        }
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
        ViewerHud.Action action = hud.buttonAt(sx, sy);
        if (action != null) {
            apply(action);
            return;
        }
        int marker = hud.pickMarker(sx, sy);
        if (marker >= 0) {
            selection = ViewerHud.Selection.marker(marker);
            return;
        }
        float ndcX = (float) (2 * lastX / windowWidth[0] - 1);
        float ndcY = (float) (2 * lastY / windowHeight[0] - 1);
        var viewProjection = camera.viewProjection(renderer.aspectRatio());
        selection = TerrainPicker.pick(landscape, exaggeration, viewProjection, ndcX, ndcY)
                .map(cell -> ViewerHud.Selection.cell(cell.x(), cell.y()))
                .orElse(null);
        RegionalMap far = hud.far();
        if (selection == null && far != null && hud.near() != null) {
            // fora do quadro, uma célula do anel de 2.000 km, se não cair debaixo do anel de 300 km
            float nearHalf = hud.near().grid.width() * hud.near().grid.cellSizeMeters() / 2;
            float center = (far.grid.width() - 1) / 2f;
            float cell = far.grid.cellSizeMeters();
            selection = TerrainPicker.pick(far.landscape, exaggeration, viewProjection, ndcX, ndcY)
                    .filter(c -> Math.abs(c.x() - center) * cell > nearHalf || Math.abs(c.y() - center) * cell > nearHalf)
                    .map(c -> ViewerHud.Selection.farCell(c.x(), c.y()))
                    .orElse(null);
        }
    }

    /**
     * A névoa de distância. Sem o anel de 2.000 km, fixa como antes (2,2 vezes o quadro ou 1,6 vez o mapa de 300 km);
     * com ele, acompanha a câmera: de perto, o horizonte a mil quilômetros some no céu; de longe, o mapa inteiro
     * aparece.
     */
    private void updateHaze() {
        float fixed = Math.max(detailSize * 2.2f, regionalSize * 1.6f);
        renderer.setHaze(farSize <= 0 ? fixed : Math.max(fixed, Math.min(farSize * 1.6f, camera.distance() * 4f)));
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
