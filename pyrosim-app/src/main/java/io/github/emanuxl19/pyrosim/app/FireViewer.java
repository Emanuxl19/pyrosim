package io.github.emanuxl19.pyrosim.app;

import static org.lwjgl.glfw.Callbacks.glfwFreeCallbacks;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.system.MemoryUtil.NULL;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.SpreadParameters;
import io.github.emanuxl19.pyrosim.core.StepMetrics;
import io.github.emanuxl19.pyrosim.core.Weather;
import io.github.emanuxl19.pyrosim.cpu.CpuFireEngine;
import io.github.emanuxl19.pyrosim.geo.BurnedAreaComparison;
import io.github.emanuxl19.pyrosim.gpu.GpuFireEngine;
import io.github.emanuxl19.pyrosim.gpu.GpuSupport;
import io.github.emanuxl19.pyrosim.vulkan.OrbitCamera;
import io.github.emanuxl19.pyrosim.vulkan.TerrainMesh;
import io.github.emanuxl19.pyrosim.vulkan.TerrainPicker;
import io.github.emanuxl19.pyrosim.vulkan.TerrainRenderer;
import io.github.emanuxl19.pyrosim.vulkan.TerrainSurface;
import io.github.emanuxl19.pyrosim.vulkan.VulkanContext;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFWErrorCallback;

/**
 * Janela com o terreno em 3D e o incêndio em tempo real (Vulkan).
 * <p>
 * Controles: arrastar gira a câmera, a roda aproxima, um clique acende o fogo naquele ponto, Espaço pausa,
 * R recomeça, + e − mudam a velocidade, O mostra a área queimada observada (no modo de mês), Esc fecha.
 * <p>
 * Uso: {@code ./gradlew :pyrosim-app:viewer --args="--engine=gpu --size=512"}. Com
 * {@code --capture=arquivo.png --frames=N}, roda N quadros, grava o último num PNG e fecha; {@code --click=x,y} simula
 * um clique nesse ponto da tela (de −1 a 1, y para baixo) no primeiro quadro, para testar a ignição pelo mouse.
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
    private static final int URBAN_CLASS = 50;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Um mês real com a propagação calibrada. */
    private record Month(MapArea area, MonthScenario scenario, SpreadMode mode, MonthPlayback playback) {
    }

    private final Landscape landscape;
    private final FireSimulation engine;
    private final String engineName;
    private final int side;
    private final float verticalExaggeration;
    private final RealScenario scenario;
    private final Month month;
    private final OrbitCamera camera;
    private final long window;
    private TerrainRenderer renderer;

    private boolean running = true;
    private int stepsPerFrame = 1;
    private int framesPerStep = 1;
    private boolean showObserved;
    private boolean monthReported;
    private float[] simulatedClick;
    private boolean dragging;
    private double pressX;
    private double pressY;
    private double lastX;
    private double lastY;

    private FireViewer(long window, Landscape landscape, FireSimulation engine, String engineName, int side,
                       RealScenario scenario, Month month, float verticalExaggeration) {
        this.window = window;
        this.landscape = landscape;
        this.engine = engine;
        this.engineName = engineName;
        this.side = side;
        this.scenario = scenario;
        this.month = month;
        this.verticalExaggeration = verticalExaggeration;
        float mapSize = side * landscape.cellSizeMeters();
        double meanElevation = 0;
        for (float e : landscape.elevation()) {
            meanElevation += e;
        }
        meanElevation /= landscape.cellCount();
        this.camera = new OrbitCamera(new Vector3f(0, (float) meanElevation * verticalExaggeration, 0),
                mapSize * 1.35f, 15f, 50f);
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
        if (monthToShow != null) {
            System.out.println("carregando " + area + " em " + monthToShow + " (relevo, cobertura, focos, tempo e area "
                    + "queimada reais)...");
            MonthScenario s = MonthScenario.load(area, monthToShow);
            landscape = s.landscape;
            side = s.grid.width();
            SpreadParameters params = mode.params();
            engine = createEngine(gpu, landscape, s.dailyWind[0], params);
            month = new Month(area, s, mode, new MonthPlayback(engine, side, s.dailyWind, mode.factors(s),
                    SpreadMode.STEPS_PER_DAY, s::detectionCells));
            surface = TerrainSurface.encode(landscape, urban(s.landCover), observedBurned(s));
            // o quadro de Manaus tem 4 vezes o lado do de Careiro e o mesmo relevo baixo
            defaultExaggeration = REAL_EXAGGERATION * (float) Math.sqrt(side / 512.0);
            System.out.printf(Locale.ROOT, "%d focos VIIRS no mes; propagacao com %s%n", s.detections.size(),
                    mode.description);
        } else if (real) {
            System.out.println("carregando o cenario de Careiro (relevo, cobertura, focos e vento reais)...");
            scenario = RealScenario.careiro2023(RealScenario.DROUGHT_MOISTURE_FACTOR);
            landscape = scenario.landscape;
            side = scenario.grid.width();
            engine = createEngine(gpu, landscape, scenario.weather, FireDemo.PARAMS);
            surface = TerrainSurface.encode(landscape, urban(scenario.landCover), null);
            defaultExaggeration = REAL_EXAGGERATION;
        } else {
            landscape = FireDemo.proceduralLandscape(side);
            engine = FireDemo.createEngine(landscape, gpu ? FireDemo.Engine.GPU : FireDemo.Engine.CPU);
            FireDemo.igniteDefault(engine, side);
            surface = TerrainSurface.encode(landscape, null, null);
            defaultExaggeration = DEMO_EXAGGERATION;
        }
        try (VulkanContext ctx = new VulkanContext(window)) {
            String engineName = gpu ? "GPU " + GpuSupport.describe() : "CPU paralela";
            var viewer = new FireViewer(window, landscape, engine, engineName, side, scenario, month,
                    exaggeration != null ? exaggeration : defaultExaggeration);
            viewer.stepsPerFrame = stepsPerFrame;
            viewer.simulatedClick = click;
            viewer.showObserved = observed;
            int stride = Math.max(1, side / MESH_VERTICES_PER_SIDE);
            TerrainMesh mesh = TerrainMesh.build(landscape, viewer.verticalExaggeration, stride);
            try (TerrainRenderer renderer = new TerrainRenderer(ctx, mesh, side, side, surface)) {
                viewer.renderer = renderer;
                renderer.setShowObserved(observed);
                viewer.installCallbacks();
                // sem acentos: o console do Windows não usa UTF-8
                System.out.println("Vulkan: " + ctx.deviceName() + " | simulacao: " + engineName + " | malha: "
                        + mesh.vertexCount() + " vertices para " + side + " x " + side + " celulas");
                viewer.loop(capture, captureFrames);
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

    /** Células de área urbana no WorldCover: barreiras que a janela pinta de cidade, não de água. */
    private static boolean[] urban(byte[] landCover) {
        boolean[] urban = new boolean[landCover.length];
        for (int i = 0; i < urban.length; i++) {
            urban[i] = (landCover[i] & 0xFF) == URBAN_CLASS;
        }
        return urban;
    }

    /** Células dentro de um pixel do AQ1km marcado como queimado no mês. */
    private static boolean[] observedBurned(MonthScenario s) {
        boolean[] observed = new boolean[s.grid.width() * s.grid.height()];
        for (int y = 0; y < s.grid.height(); y++) {
            double latitude = s.grid.latitudeOf(y);
            for (int x = 0; x < s.grid.width(); x++) {
                observed[y * s.grid.width() + x] = s.burned.classAt(latitude, s.grid.longitudeOf(x)) == 1;
            }
        }
        return observed;
    }

    private void loop(Path capture, int captureFrames) {
        long start = System.nanoTime();
        long lastTitle = start;
        int framesSinceTitle = 0;
        int frame = 0;
        while (!glfwWindowShouldClose(window)) {
            glfwPollEvents();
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
            float seconds = (System.nanoTime() - start) / 1e9f;
            renderer.render(engine.snapshot(), camera.viewProjection(renderer.aspectRatio()), seconds);
            frame++;
            framesSinceTitle++;
            if (capture != null && frame > captureFrames) {
                double fps = frame / ((System.nanoTime() - start) / 1e9);
                System.out.printf(Locale.ROOT, "quadro %d gravado em %s (media de %.1f quadros por segundo)%n",
                        captureFrames, capture.toAbsolutePath(), fps);
                break;
            }

            long now = System.nanoTime();
            if (now - lastTitle > 500_000_000L) {
                double fps = framesSinceTitle / ((now - lastTitle) / 1e9);
                glfwSetWindowTitle(window, title(fps));
                lastTitle = now;
                framesSinceTitle = 0;
            }
        }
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
        if (monthReported) {
            return;
        }
        monthReported = true;
        MonthScenario s = month.scenario();
        BurnedAreaComparison c = BurnedAreaComparison.compare(s.grid, engine.snapshot(), s.burned,
                CalibrationRun.PIXEL_THRESHOLD);
        System.out.printf(Locale.ROOT, "fim de %s (%s, %s): %s | area observada %.0f ha%n", s.month, month.area(),
                month.mode(), CalibrationRun.metrics(c), c.observedHectares());
    }

    private LocalDate currentDay() {
        return scenario.firstDay.plusDays(engine.stepCount() / STEPS_PER_DAY);
    }

    private String title(double fps) {
        StepMetrics metrics = StepMetrics.of(engine.stepCount(), engine.snapshot());
        String state = running ? "" : month != null && month.playback().finished() ? "  [FIM DO MÊS]" : "  [PAUSADO]";
        String place = "";
        if (month != null) {
            MonthPlayback p = month.playback();
            String day = p.finished() ? "fim do mês"
                    : month.scenario().month.atDay(p.day() + 1).format(DATE) + " (dia " + (p.day() + 1) + " de "
                            + p.days() + ")";
            place = "  |  " + month.area().label + ", " + day + "  |  " + modeLabel(month.mode());
        } else if (scenario != null) {
            place = "  |  " + scenario.name + ", dia " + currentDay();
        }
        String speed = framesPerStep > 1 ? "1 passo a cada " + framesPerStep + " quadros"
                : stepsPerFrame + " passo(s)/quadro";
        String keys = "arrastar: girar · roda: zoom · clique: acender · Espaço: pausa · R: recomeçar · +/−: velocidade"
                + (month != null ? " · O: queimado observado" : "");
        return String.format(Locale.of("pt", "BR"), "PyroSim%s  |  %s  |  passo %d  |  %.1f ha  |  %.0f fps  |  %s%s  —  %s",
                place, engineName, engine.stepCount(), metrics.burnedAreaHectares(landscape.cellSizeMeters()), fps,
                speed, state, keys);
    }

    private static String modeLabel(SpreadMode mode) {
        return switch (mode) {
            case DAILY -> "tempo diário";
            case CONSTANT -> "umidade constante";
            case EFFECTIVE -> "chuva efetiva";
        };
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

    private void installCallbacks() {
        glfwSetFramebufferSizeCallback(window, (w, width, height) -> renderer.framebufferResized());
        glfwSetKeyCallback(window, (w, key, scancode, action, mods) -> {
            if (action != GLFW_PRESS && action != GLFW_REPEAT) {
                return;
            }
            switch (key) {
                case GLFW_KEY_ESCAPE -> glfwSetWindowShouldClose(window, true);
                case GLFW_KEY_SPACE -> running = !running && (month == null || !month.playback().finished());
                case GLFW_KEY_R -> {
                    if (month != null) {
                        month.playback().reset();
                        monthReported = false;
                        running = true;
                    } else {
                        engine.reset();
                        if (scenario == null) {
                            FireDemo.igniteDefault(engine, side);
                        }
                    }
                }
                case GLFW_KEY_O -> {
                    if (month != null) {
                        showObserved = !showObserved;
                        renderer.setShowObserved(showObserved);
                    }
                }
                case GLFW_KEY_EQUAL, GLFW_KEY_KP_ADD -> faster();
                case GLFW_KEY_MINUS, GLFW_KEY_KP_SUBTRACT -> slower();
                default -> {
                }
            }
        });
        glfwSetMouseButtonCallback(window, (w, button, action, mods) -> {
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
                    igniteAtCursor();
                }
            }
        });
        glfwSetCursorPosCallback(window, (w, x, y) -> {
            if (dragging) {
                camera.rotate((float) (x - lastX) * 0.3f, (float) (y - lastY) * 0.2f);
            }
            lastX = x;
            lastY = y;
        });
        glfwSetScrollCallback(window, (w, dx, dy) -> camera.zoom(dy > 0 ? 0.9f : 1.1f));
    }

    private void igniteAtCursor() {
        int[] width = new int[1];
        int[] height = new int[1];
        glfwGetWindowSize(window, width, height);
        igniteAt((float) (2 * lastX / width[0] - 1), (float) (2 * lastY / height[0] - 1));
    }

    /** Acende a célula sob o ponto da tela; x e y de −1 a 1, com y crescendo para baixo. */
    private void igniteAt(float ndcX, float ndcY) {
        TerrainPicker.pick(landscape, verticalExaggeration, camera.viewProjection(renderer.aspectRatio()), ndcX, ndcY)
                .ifPresent(cell -> {
                    boolean lit = engine.ignite(cell.x(), cell.y());
                    System.out.println("clique na celula (" + cell.x() + ", " + cell.y() + ")" + (lit ? ": acesa" : ""));
                });
    }
}
