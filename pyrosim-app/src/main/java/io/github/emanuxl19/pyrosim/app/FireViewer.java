package io.github.emanuxl19.pyrosim.app;

import static org.lwjgl.glfw.Callbacks.glfwFreeCallbacks;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.system.MemoryUtil.NULL;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Landscape;
import io.github.emanuxl19.pyrosim.core.StepMetrics;
import io.github.emanuxl19.pyrosim.cpu.CpuFireEngine;
import io.github.emanuxl19.pyrosim.gpu.GpuFireEngine;
import io.github.emanuxl19.pyrosim.gpu.GpuSupport;
import io.github.emanuxl19.pyrosim.vulkan.OrbitCamera;
import io.github.emanuxl19.pyrosim.vulkan.TerrainMesh;
import io.github.emanuxl19.pyrosim.vulkan.TerrainPicker;
import io.github.emanuxl19.pyrosim.vulkan.TerrainRenderer;
import io.github.emanuxl19.pyrosim.vulkan.VulkanContext;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Locale;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFWErrorCallback;

/**
 * Janela com o terreno em 3D e o incêndio em tempo real (Vulkan).
 * <p>
 * Controles: arrastar gira a câmera, a roda aproxima, um clique acende o fogo naquele ponto, Espaço pausa,
 * R recomeça, + e − mudam quantos passos a simulação dá por quadro, Esc fecha.
 * <p>
 * Uso: {@code ./gradlew :pyrosim-app:viewer --args="--engine=gpu --size=512"}. Com
 * {@code --capture=arquivo.png --frames=N}, roda N quadros, grava o último num PNG e fecha; {@code --click=x,y} simula
 * um clique nesse ponto da tela (de −1 a 1, y para baixo) no primeiro quadro, para testar a ignição pelo mouse.
 * {@code --scenario=careiro} troca o terreno procedural pelo cenário real de Careiro (AM), outubro de 2023: os focos
 * VIIRS de cada dia acendem quando o relógio da simulação chega ao dia ({@value #STEPS_PER_DAY} passos por dia).
 */
public final class FireViewer {

    private static final float DEMO_EXAGGERATION = 3f;
    /** O relevo de Careiro varia ~70 m em 15 km: sem exagero maior, ele some na tela. */
    private static final float REAL_EXAGGERATION = 8f;
    static final int STEPS_PER_DAY = 24;
    private static final int CLICK_TOLERANCE_PIXELS = 5;

    private final Landscape landscape;
    private final FireSimulation engine;
    private final String engineName;
    private final int side;
    private final float verticalExaggeration;
    private final RealScenario scenario;
    private final OrbitCamera camera;
    private final long window;
    private TerrainRenderer renderer;

    private boolean running = true;
    private int stepsPerFrame = 1;
    private float[] simulatedClick;
    private boolean dragging;
    private double pressX;
    private double pressY;
    private double lastX;
    private double lastY;

    private FireViewer(long window, Landscape landscape, FireSimulation engine, String engineName, int side,
                       RealScenario scenario) {
        this.window = window;
        this.landscape = landscape;
        this.engine = engine;
        this.engineName = engineName;
        this.side = side;
        this.scenario = scenario;
        this.verticalExaggeration = scenario == null ? DEMO_EXAGGERATION : REAL_EXAGGERATION;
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
        for (String arg : args) {
            if (arg.startsWith("--size=")) {
                side = Integer.parseInt(arg.substring(7));
            } else if (arg.equals("--engine=gpu")) {
                gpu = true;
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
            }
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
        Landscape landscape;
        FireSimulation engine;
        if (real) {
            System.out.println("carregando o cenario de Careiro (relevo, cobertura, focos e vento reais)...");
            scenario = RealScenario.careiro2023(RealScenario.DROUGHT_MOISTURE_FACTOR);
            landscape = scenario.landscape;
            side = scenario.grid.width();
            engine = gpu
                    ? new GpuFireEngine(landscape, scenario.weather, FireDemo.PARAMS, FireDemo.SEED)
                    : CpuFireEngine.parallel(landscape, scenario.weather, FireDemo.PARAMS, FireDemo.SEED);
        } else {
            landscape = FireDemo.proceduralLandscape(side);
            engine = FireDemo.createEngine(landscape, gpu ? FireDemo.Engine.GPU : FireDemo.Engine.CPU);
            FireDemo.igniteDefault(engine, side);
        }
        try (VulkanContext ctx = new VulkanContext(window)) {
            String engineName = gpu ? "GPU " + GpuSupport.describe() : "CPU paralela";
            var viewer = new FireViewer(window, landscape, engine, engineName, side, scenario);
            viewer.stepsPerFrame = stepsPerFrame;
            viewer.simulatedClick = click;
            TerrainMesh mesh = TerrainMesh.build(landscape, viewer.verticalExaggeration);
            try (TerrainRenderer renderer = new TerrainRenderer(ctx, mesh, side, side)) {
                viewer.renderer = renderer;
                viewer.installCallbacks();
                // sem acentos: o console do Windows não usa UTF-8
                System.out.println("Vulkan: " + ctx.deviceName() + " | simulacao: " + engineName);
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
            if (running) {
                for (int i = 0; i < stepsPerFrame; i++) {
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

    /** Um passo; no cenário real, a cada virada de dia acende os focos daquele dia antes do passo. */
    private void advance() {
        if (scenario != null && engine.stepCount() % STEPS_PER_DAY == 0) {
            LocalDate day = currentDay();
            if (!day.isAfter(scenario.lastDay)) {
                scenario.igniteDay(engine, day);
            }
        }
        engine.step();
    }

    private LocalDate currentDay() {
        return scenario.firstDay.plusDays(engine.stepCount() / STEPS_PER_DAY);
    }

    private String title(double fps) {
        StepMetrics metrics = StepMetrics.of(engine.stepCount(), engine.snapshot());
        String state = running ? "" : "  [PAUSADO]";
        String place = scenario == null ? "" : "  |  " + scenario.name + ", dia " + currentDay();
        return String.format(Locale.of("pt", "BR"),
                "PyroSim%s  |  %s  |  passo %d  |  %.1f ha  |  %.0f fps  |  %d passo(s)/quadro%s"
                        + "  —  arrastar: girar · roda: zoom · clique: acender · Espaço: pausa · R: recomeçar · +/−: velocidade",
                place, engineName, engine.stepCount(), metrics.burnedAreaHectares(landscape.cellSizeMeters()), fps,
                stepsPerFrame, state);
    }

    private void installCallbacks() {
        glfwSetFramebufferSizeCallback(window, (w, width, height) -> renderer.framebufferResized());
        glfwSetKeyCallback(window, (w, key, scancode, action, mods) -> {
            if (action != GLFW_PRESS && action != GLFW_REPEAT) {
                return;
            }
            switch (key) {
                case GLFW_KEY_ESCAPE -> glfwSetWindowShouldClose(window, true);
                case GLFW_KEY_SPACE -> running = !running;
                case GLFW_KEY_R -> {
                    engine.reset();
                    if (scenario == null) {
                        FireDemo.igniteDefault(engine, side);
                    }
                }
                case GLFW_KEY_EQUAL, GLFW_KEY_KP_ADD -> stepsPerFrame = Math.min(stepsPerFrame * 2, 64);
                case GLFW_KEY_MINUS, GLFW_KEY_KP_SUBTRACT -> stepsPerFrame = Math.max(stepsPerFrame / 2, 1);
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
