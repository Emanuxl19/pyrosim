package io.github.emanuxl19.pyrosim.vulkan;

import static io.github.emanuxl19.pyrosim.vulkan.Vk.check;
import static org.lwjgl.glfw.GLFW.glfwGetFramebufferSize;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRSwapchain.*;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK12.*;
import static org.lwjgl.vulkan.VK13.*;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;

/**
 * Desenha o terreno com o estado da simulação por cima.
 * <p>
 * Até {@value #FRAMES_IN_FLIGHT} quadros ficam em andamento ao mesmo tempo, cada um com o próprio buffer de
 * uniformes, o próprio buffer de estado e a própria cerca: enquanto a GPU desenha um, o host já prepara o outro.
 * Usa dynamic rendering (sem render pass nem framebuffer) e barreiras do synchronization2, ambos do Vulkan 1.3.
 */
public final class TerrainRenderer implements AutoCloseable {

    private static final int FRAMES_IN_FLIGHT = 2;
    /** mat4 + vec4 + vec4 + vec4, no layout std140 do shader. */
    private static final int UNIFORM_BYTES = 112;
    /** A mesma cor do céu da névoa no shader. */
    private static final float[] SKY = {0.62f, 0.74f, 0.86f};
    private static final Vector3f TOWARD_LIGHT = new Vector3f(-1f, 1.2f, -1f).normalize();

    private final VulkanContext ctx;
    private final int gridWidth;
    private final int gridHeight;
    private final int cellCount;
    private final boolean vsync;
    private final DeviceBuffer vertexBuffer;
    private final DeviceBuffer indexBuffer;
    private final DeviceBuffer surfaceBuffer;
    /** O véu de fumaça (binding 3): um byte de opacidade por célula da grade da fumaça, o mesmo em todas as camadas. */
    private final DeviceBuffer smokeBuffer;
    private final OverlayRenderer overlay;
    private final long descriptorSetLayout;
    private final long pipelineLayout;
    private final long descriptorPool;
    private final Frame[] frames = new Frame[FRAMES_IN_FLIGHT];

    private Swapchain swapchain;
    private long pipeline;
    private long[] renderFinished;
    private int currentFrame;
    private boolean framebufferResized;
    private Path pendingCapture;
    private DeviceBuffer captureBuffer;
    private boolean showObserved;
    private float hazeMeters;
    private float exaggerationRatio = 1f;
    /** Os blocos da malha principal; cada quadro desenha só os que estão na vista (fase 32). */
    private final List<TerrainMesh.Tile> tiles;
    private final FrustumIntersection frustum = new FrustumIntersection();
    private boolean culling = true;
    /** Os trechos do quadro, reaproveitados de camada em camada e de quadro em quadro. */
    private int[] runs = new int[0];
    private long drawnTriangles;
    private long allTriangles;

    private record Frame(VkCommandBuffer commands, long imageAvailable, long fence, DeviceBuffer uniforms,
                         DeviceBuffer state, long descriptorSet) {
    }

    /**
     * Camada de contexto: malha grossa em volta, com superfície fixa e estado que só muda por
     * {@link #updateContextState}, desenhada antes da principal.
     */
    private record ContextLayer(DeviceBuffer vertices, DeviceBuffer indices, List<TerrainMesh.Tile> tiles, int width,
                                int height, DeviceBuffer state, DeviceBuffer surface, long[] descriptorSets,
                                int options) {
    }

    /** Quantas camadas de contexto cabem no conjunto de descritores: o anel de 300 km e o de 2.000 km. */
    public static final int MAX_CONTEXT_LAYERS = 2;

    /** Opções da camada no push constant: bit 0 deixa mostrar o queimado observado; bit 1, camada sem fogo. */
    private static final int LAYER_OBSERVED = 1;
    private static final int LAYER_STATIC = 2;
    /** Bit 2: a superfície tem as ruas do OpenStreetMap; a cidade deixa o padrão de ruas falso. */
    private static final int LAYER_OSM = 4;
    /** Bit 3: o estado da camada tem os focos como calor (byte 128, mais 64 se for de hoje, mais a contagem). */
    private static final int LAYER_HEAT = 8;
    private int osmOption;
    private boolean smokeVisible;
    private int smokeWidth;
    private int smokeHeight;
    /** Onde as células de cada camada caem na grade da fumaça: a principal e as de contexto, na ordem. */
    private final float[][] smokeTransforms = new float[1 + MAX_CONTEXT_LAYERS][];

    private final List<ContextLayer> contexts = new ArrayList<>();

    /** Terreno sem texto por cima. */
    public TerrainRenderer(VulkanContext ctx, TerrainMesh mesh, int gridWidth, int gridHeight, byte[] surface) {
        this(ctx, mesh, gridWidth, gridHeight, surface, null);
    }

    /**
     * @param surface superfície fixa de cada célula ({@link TerrainSurface}), indexada por {@code y * largura + x}
     * @param font    atlas do texto por cima do terreno ({@link OverlayBatch}); {@code null} desenha só o terreno
     */
    public TerrainRenderer(VulkanContext ctx, TerrainMesh mesh, int gridWidth, int gridHeight, byte[] surface,
                           FontAtlas font) {
        this(ctx, mesh, gridWidth, gridHeight, surface, font, true);
    }

    /** @param vsync {@code false} só para medir o custo do quadro sem o teto do monitor ({@link Swapchain}) */
    public TerrainRenderer(VulkanContext ctx, TerrainMesh mesh, int gridWidth, int gridHeight, byte[] surface,
                           FontAtlas font, boolean vsync) {
        this.ctx = ctx;
        this.vsync = vsync;
        this.gridWidth = gridWidth;
        this.gridHeight = gridHeight;
        this.cellCount = gridWidth * gridHeight;
        this.tiles = mesh.tiles();

        ByteBuffer vertices = BufferUtils.createByteBuffer(mesh.vertices().length * Float.BYTES);
        vertices.asFloatBuffer().put(mesh.vertices());
        this.vertexBuffer = ctx.createDeviceLocalBuffer(vertices, VK_BUFFER_USAGE_VERTEX_BUFFER_BIT);
        ByteBuffer indices = BufferUtils.createByteBuffer(mesh.indices().length * Integer.BYTES);
        indices.asIntBuffer().put(mesh.indices());
        this.indexBuffer = ctx.createDeviceLocalBuffer(indices, VK_BUFFER_USAGE_INDEX_BUFFER_BIT);
        if (surface.length != cellCount) {
            throw new IllegalArgumentException("a superfície precisa de um byte por célula: " + surface.length
                    + " para " + cellCount);
        }
        // o shader lê palavras de 4 bytes: arredonda para cima
        ByteBuffer surfaceBytes = BufferUtils.createByteBuffer((cellCount + 3) / 4 * 4);
        surfaceBytes.put(0, surface);
        this.surfaceBuffer = ctx.createDeviceLocalBuffer(surfaceBytes, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);
        // sem fumaça até o primeiro updateSmoke: tudo zero
        this.smokeBuffer = ctx.createDeviceLocalBuffer(BufferUtils.createByteBuffer(LayerConstants.SMOKE_CAPACITY),
                VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);

        this.descriptorSetLayout = createDescriptorSetLayout();
        this.pipelineLayout = createPipelineLayout();
        this.descriptorPool = createDescriptorPool();

        int[] size = framebufferSize();
        long swapchainStart = ctx.openingStart();
        this.swapchain = Swapchain.create(ctx, Math.max(size[0], 1), Math.max(size[1], 1), VK_NULL_HANDLE, vsync);
        ctx.openingAdd("swapchain", swapchainStart);
        this.pipeline = createPipeline(swapchain.format);
        this.renderFinished = createSemaphores(swapchain.images.length);
        for (int i = 0; i < FRAMES_IN_FLIGHT; i++) {
            frames[i] = createFrame();
        }
        this.overlay = font == null ? null : new OverlayRenderer(ctx, font, swapchain.format, FRAMES_IN_FLIGHT);
    }

    /** Mostra ou esconde, por cima do terreno, as células marcadas como queimado observado na superfície. */
    public void setShowObserved(boolean show) {
        showObserved = show;
    }

    /**
     * Acrescenta uma camada de contexto: uma malha grossa em volta da principal (com um buraco onde a de dentro fica),
     * com o próprio tamanho de grade, superfície ({@link TerrainSurface}) e estado (água e cidade como barreira).
     */
    public void addContextLayer(TerrainMesh mesh, int width, int height, byte[] surface, byte[] state) {
        addContextLayer(mesh, width, height, surface, state, false);
    }

    /**
     * O mesmo; com {@code heat}, os bytes de estado de 128 em diante são focos, e o shader pinta a cor do calor.
     *
     * @return o índice da camada, para {@link #updateContextState}
     */
    public int addContextLayer(TerrainMesh mesh, int width, int height, byte[] surface, byte[] state, boolean heat) {
        if (contexts.size() >= MAX_CONTEXT_LAYERS) {
            throw new IllegalStateException("já há " + MAX_CONTEXT_LAYERS + " camadas de contexto");
        }
        if (surface.length != width * height || state.length != width * height) {
            throw new IllegalArgumentException("a superfície e o estado precisam de um byte por célula");
        }
        ByteBuffer vertices = BufferUtils.createByteBuffer(mesh.vertices().length * Float.BYTES);
        vertices.asFloatBuffer().put(mesh.vertices());
        ByteBuffer indices = BufferUtils.createByteBuffer(mesh.indices().length * Integer.BYTES);
        indices.asIntBuffer().put(mesh.indices());
        DeviceBuffer stateBuffer = ctx.createDeviceLocalBuffer(paddedBytes(state), VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);
        DeviceBuffer surfaceBuffer = ctx.createDeviceLocalBuffer(paddedBytes(surface),
                VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);
        long[] sets = new long[FRAMES_IN_FLIGHT];
        for (int i = 0; i < FRAMES_IN_FLIGHT; i++) {
            sets[i] = allocateDescriptorSet(frames[i].uniforms, stateBuffer, surfaceBuffer);
        }
        contexts.add(new ContextLayer(ctx.createDeviceLocalBuffer(vertices, VK_BUFFER_USAGE_VERTEX_BUFFER_BIT),
                ctx.createDeviceLocalBuffer(indices, VK_BUFFER_USAGE_INDEX_BUFFER_BIT), mesh.tiles(), width,
                height, stateBuffer, surfaceBuffer, sets, LAYER_STATIC | (heat ? LAYER_HEAT : 0)));
        return contexts.size() - 1;
    }

    /** Com {@code false}, desenha todos os blocos de todas as camadas, como antes da fase 32 (para comparar). */
    public void setCulling(boolean enabled) {
        culling = enabled;
    }

    /** Os triângulos do último quadro desenhado, nas camadas todas. */
    public long drawnTriangles() {
        return drawnTriangles;
    }

    /** O modo de apresentação em uso (FIFO com vsync; sem, o que o driver tiver), para o console. */
    public String presentMode() {
        return Swapchain.presentModeName(swapchain.presentMode);
    }

    /** Os triângulos de todas as camadas, com ou sem vista. */
    public long allTriangles() {
        return allTriangles;
    }

    /**
     * Troca o estado de uma camada de contexto (os focos do filtro, no anel de 2.000 km), do mesmo tamanho. Espera a
     * GPU terminar os quadros em andamento antes de copiar.
     */
    public void updateContextState(int layer, byte[] state) {
        ContextLayer c = contexts.get(layer);
        if (state.length != c.width() * c.height()) {
            throw new IllegalArgumentException("o estado precisa de um byte por célula: " + state.length);
        }
        copyToDevice(paddedBytes(state), c.state());
    }

    /**
     * Troca o véu de fumaça: um byte de opacidade (0 a 255) por célula da grade da fumaça, {@code y * largura + x}.
     * Espera a GPU terminar os quadros em andamento antes de copiar.
     */
    public void updateSmoke(byte[] opacity, int width, int height) {
        LayerConstants.checkSmoke(opacity, width, height);
        copyToDevice(paddedBytes(opacity), smokeBuffer);
        smokeWidth = width;
        smokeHeight = height;
    }

    /** Mostra ou esconde o véu de fumaça em todas as camadas que têm transformação. */
    public void setSmokeVisible(boolean visible) {
        smokeVisible = visible;
    }

    /**
     * Onde as células de uma camada caem na grade da fumaça: {ax, bx, ay, by}, com x da fumaça = ax · x + bx. A camada
     * −1 é a principal; de 0 em diante, as de contexto, na ordem do {@link #addContextLayer}.
     */
    public void setSmokeTransform(int layer, float[] transform) {
        smokeTransforms[layer + 1] = transform.clone();
    }

    /** O push constant de uma camada, com o véu só se ele estiver ligado e a camada tiver transformação. */
    private float[] layerConstants(int layer, int width, int height, int options) {
        float[] transform = smokeTransforms[layer + 1];
        boolean smoke = smokeVisible && transform != null && smokeWidth > 0;
        return LayerConstants.of(width, height, options | (smoke ? LayerConstants.SMOKE : 0), transform, smokeWidth,
                smokeHeight);
    }

    /** Os bytes com o tamanho arredondado para palavras de 4 bytes, como o shader lê. */
    private static ByteBuffer paddedBytes(byte[] bytes) {
        ByteBuffer padded = BufferUtils.createByteBuffer((bytes.length + 3) / 4 * 4);
        padded.put(0, bytes);
        return padded;
    }

    /** Névoa de distância: a cor vai para a do céu, com metade da mistura a {@code meters} × 0,83; 0 desliga. */
    public void setHaze(float meters) {
        hazeMeters = meters;
    }

    /** Exagero vertical em relação ao da malha (2 dobra as alturas e as inclinações), sem refazer a malha. */
    public void setExaggerationRatio(float ratio) {
        exaggerationRatio = ratio;
    }

    /**
     * Troca a superfície da camada principal (outro mês: o queimado observado muda), do mesmo tamanho. Espera a GPU
     * terminar os quadros em andamento antes de copiar.
     */
    public void updateSurface(byte[] surface) {
        if (surface.length != cellCount) {
            throw new IllegalArgumentException("a superfície precisa de um byte por célula: " + surface.length);
        }
        copyToDevice(paddedBytes(surface), surfaceBuffer);
    }

    /** Copia os bytes para um buffer da GPU, depois de os quadros em andamento terminarem. */
    private void copyToDevice(ByteBuffer bytes, DeviceBuffer target) {
        ctx.waitIdle();
        DeviceBuffer staging = ctx.createBuffer(bytes.remaining(), VK_BUFFER_USAGE_TRANSFER_SRC_BIT,
                VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
        MemoryUtil.memCopy(MemoryUtil.memAddress(bytes), staging.mapped(), bytes.remaining());
        ctx.submitNow(cmd -> {
            try (MemoryStack stack = stackPush()) {
                VkBufferCopy.Buffer region = VkBufferCopy.calloc(1, stack).size(bytes.remaining());
                vkCmdCopyBuffer(cmd, staging.handle(), target.handle(), region);
            }
        });
        staging.destroy(ctx);
    }

    /** Avise quando a superfície tiver as ruas do OpenStreetMap ({@link TerrainSurface#overlayOsm}). */
    public void setOsmCity(boolean osm) {
        osmOption = osm ? LAYER_OSM : 0;
    }

    /** Largura e altura da tela, em pixels, para montar o lote 2D. */
    public int[] screenSize() {
        return new int[] {swapchain.width, swapchain.height};
    }

    /** Avise quando a janela mudar de tamanho: a swapchain é recriada no próximo quadro. */
    public void framebufferResized() {
        framebufferResized = true;
    }

    /** Grava o próximo quadro desenhado num PNG (o caminho é criado se preciso). */
    public void captureNextFrame(Path file) {
        if (!swapchain.copyable) {
            throw new IllegalStateException("a swapchain desta GPU não permite copiar a imagem da tela");
        }
        pendingCapture = file;
    }

    /** Se ainda há uma captura pedida que não foi gravada (com a janela minimizada, nenhum quadro é desenhado). */
    public boolean capturePending() {
        return pendingCapture != null;
    }

    public float aspectRatio() {
        return (float) swapchain.width / swapchain.height;
    }

    /**
     * Desenha um quadro.
     *
     * @param state          estado da simulação, um byte por célula
     * @param viewProjection matriz da câmera
     * @param timeSeconds    relógio para a chama tremular
     */
    public void render(byte[] state, Matrix4f viewProjection, float timeSeconds) {
        render(state, viewProjection, null, timeSeconds, null);
    }

    /**
     * Desenha um quadro com a névoa e o lote 2D por cima.
     *
     * @param eye     posição da câmera, para a névoa e o brilho da água; {@code null} desliga os dois
     * @param batch   texto, painéis e marcadores por cima do terreno; {@code null} se não houver
     */
    public void render(byte[] state, Matrix4f viewProjection, Vector3f eye, float timeSeconds, OverlayBatch batch) {
        int[] size = framebufferSize();
        if (size[0] == 0 || size[1] == 0) {
            return; // janela minimizada
        }
        Frame frame = frames[currentFrame];
        try (MemoryStack stack = stackPush()) {
            check(vkWaitForFences(ctx.device, stack.longs(frame.fence), true, Long.MAX_VALUE), "vkWaitForFences");

            IntBuffer pImageIndex = stack.mallocInt(1);
            int acquired = vkAcquireNextImageKHR(ctx.device, swapchain.handle, Long.MAX_VALUE, frame.imageAvailable,
                    VK_NULL_HANDLE, pImageIndex);
            if (acquired == VK_ERROR_OUT_OF_DATE_KHR) {
                recreateSwapchain();
                return;
            }
            if (acquired != VK_SUBOPTIMAL_KHR) {
                check(acquired, "vkAcquireNextImageKHR");
            }
            int imageIndex = pImageIndex.get(0);
            check(vkResetFences(ctx.device, stack.longs(frame.fence)), "vkResetFences");

            writeUniforms(frame, viewProjection, eye, timeSeconds);
            frustum.set(viewProjection);
            if (overlay != null) {
                overlay.upload(currentFrame, batch);
            }
            MemoryUtil.memByteBuffer(frame.state.mapped(), cellCount).put(0, state, 0, cellCount);

            Path capture = pendingCapture;
            if (capture != null) {
                ensureCaptureBuffer();
            }
            record(stack, frame, imageIndex, capture != null);
            submit(stack, frame, imageIndex);
            if (capture != null) {
                // grava antes de apresentar: se a apresentação pedir uma swapchain nova (janela redimensionada, ou o
                // driver respondendo "desatualizada"), ela destrói o buffer da captura (fase 32: duas vezes em 24
                // rodadas sem vsync); a cerca já garante que a cópia terminou
                pendingCapture = null;
                check(vkWaitForFences(ctx.device, stack.longs(frame.fence), true, Long.MAX_VALUE), "vkWaitForFences");
                saveCapture(capture);
            }
            present(stack, imageIndex);
        }
        currentFrame = (currentFrame + 1) % FRAMES_IN_FLIGHT;
    }

    private void writeUniforms(Frame frame, Matrix4f viewProjection, Vector3f eye, float timeSeconds) {
        FloatBuffer uniforms = MemoryUtil.memFloatBuffer(frame.uniforms.mapped(), UNIFORM_BYTES / Float.BYTES);
        viewProjection.get(0, uniforms);
        uniforms.put(16, TOWARD_LIGHT.x).put(17, TOWARD_LIGHT.y).put(18, TOWARD_LIGHT.z).put(19, exaggerationRatio);
        uniforms.put(20, timeSeconds).put(21, gridWidth).put(22, gridHeight).put(23, showObserved ? 1f : 0f);
        if (eye != null) {
            uniforms.put(24, eye.x).put(25, eye.y).put(26, eye.z).put(27, hazeMeters);
        } else {
            uniforms.put(24, 0f).put(25, 0f).put(26, 0f).put(27, 0f);
        }
    }

    private void record(MemoryStack stack, Frame frame, int imageIndex, boolean capture) {
        VkCommandBuffer cmd = frame.commands;
        long image = swapchain.images[imageIndex];
        check(vkResetCommandBuffer(cmd, 0), "vkResetCommandBuffer");
        VkCommandBufferBeginInfo begin = VkCommandBufferBeginInfo.calloc(stack).sType$Default()
                .flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT);
        check(vkBeginCommandBuffer(cmd, begin), "vkBeginCommandBuffer");

        // imagem da tela e profundidade prontas para receber desenho; o conteúdo anterior não importa
        VkImageMemoryBarrier2.Buffer toDraw = VkImageMemoryBarrier2.calloc(2, stack);
        imageBarrier(toDraw.get(0), image, VK_IMAGE_ASPECT_COLOR_BIT,
                VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT, 0,
                VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT, VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT,
                VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
        long depthStages = VK_PIPELINE_STAGE_2_EARLY_FRAGMENT_TESTS_BIT | VK_PIPELINE_STAGE_2_LATE_FRAGMENT_TESTS_BIT;
        // a profundidade é a mesma para os dois quadros em andamento: espera a escrita do quadro anterior
        imageBarrier(toDraw.get(1), swapchain.depthImage(), VK_IMAGE_ASPECT_DEPTH_BIT,
                depthStages, VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT,
                depthStages, VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT,
                VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_DEPTH_ATTACHMENT_OPTIMAL);
        vkCmdPipelineBarrier2(cmd, VkDependencyInfo.calloc(stack).sType$Default().pImageMemoryBarriers(toDraw));

        VkRenderingAttachmentInfo.Buffer color = VkRenderingAttachmentInfo.calloc(1, stack);
        color.get(0).sType$Default()
                .imageView(swapchain.views[imageIndex])
                .imageLayout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL)
                .loadOp(VK_ATTACHMENT_LOAD_OP_CLEAR)
                .storeOp(VK_ATTACHMENT_STORE_OP_STORE);
        color.get(0).clearValue().color().float32(0, SKY[0]).float32(1, SKY[1]).float32(2, SKY[2]).float32(3, 1f);
        VkRenderingAttachmentInfo depth = VkRenderingAttachmentInfo.calloc(stack).sType$Default()
                .imageView(swapchain.depthView())
                .imageLayout(VK_IMAGE_LAYOUT_DEPTH_ATTACHMENT_OPTIMAL)
                .loadOp(VK_ATTACHMENT_LOAD_OP_CLEAR)
                .storeOp(VK_ATTACHMENT_STORE_OP_DONT_CARE);
        depth.clearValue().depthStencil().depth(1f);
        VkRenderingInfo rendering = VkRenderingInfo.calloc(stack).sType$Default()
                .layerCount(1)
                .pColorAttachments(color)
                .pDepthAttachment(depth);
        rendering.renderArea().extent().set(swapchain.width, swapchain.height);
        vkCmdBeginRendering(cmd, rendering);

        VkViewport.Buffer viewport = VkViewport.calloc(1, stack)
                .width(swapchain.width)
                .height(swapchain.height)
                .minDepth(0f)
                .maxDepth(1f);
        vkCmdSetViewport(cmd, 0, viewport);
        VkRect2D.Buffer scissor = VkRect2D.calloc(1, stack);
        scissor.get(0).extent().set(swapchain.width, swapchain.height);
        vkCmdSetScissor(cmd, 0, scissor);

        vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
        drawnTriangles = 0;
        allTriangles = 0;
        for (int layer = 0; layer < contexts.size(); layer++) {
            ContextLayer context = contexts.get(layer);
            vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineLayout, 0,
                    stack.longs(context.descriptorSets()[currentFrame]), null);
            vkCmdPushConstants(cmd, pipelineLayout, VK_SHADER_STAGE_FRAGMENT_BIT, 0,
                    stack.floats(layerConstants(layer, context.width(), context.height(),
                            context.options() | osmOption)));
            vkCmdBindVertexBuffers(cmd, 0, stack.longs(context.vertices().handle()), stack.longs(0));
            vkCmdBindIndexBuffer(cmd, context.indices().handle(), 0, VK_INDEX_TYPE_UINT32);
            drawVisible(cmd, context.tiles());
        }
        vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineLayout, 0,
                stack.longs(frame.descriptorSet), null);
        vkCmdPushConstants(cmd, pipelineLayout, VK_SHADER_STAGE_FRAGMENT_BIT, 0,
                stack.floats(layerConstants(-1, gridWidth, gridHeight, LAYER_OBSERVED | osmOption)));
        vkCmdBindVertexBuffers(cmd, 0, stack.longs(vertexBuffer.handle()), stack.longs(0));
        vkCmdBindIndexBuffer(cmd, indexBuffer.handle(), 0, VK_INDEX_TYPE_UINT32);
        drawVisible(cmd, tiles);
        if (overlay != null) {
            overlay.record(stack, cmd, currentFrame, swapchain.width, swapchain.height);
        }
        vkCmdEndRendering(cmd);

        if (capture) {
            recordCapture(stack, cmd, image);
        } else {
            VkImageMemoryBarrier2.Buffer toPresent = VkImageMemoryBarrier2.calloc(1, stack);
            imageBarrier(toPresent.get(0), image, VK_IMAGE_ASPECT_COLOR_BIT,
                    VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT, VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT,
                    VK_PIPELINE_STAGE_2_NONE, 0,
                    VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);
            vkCmdPipelineBarrier2(cmd, VkDependencyInfo.calloc(stack).sType$Default().pImageMemoryBarriers(toPresent));
        }
        check(vkEndCommandBuffer(cmd), "vkEndCommandBuffer");
    }

    /** Copia a imagem desenhada para o buffer de captura antes de apresentá-la. */
    private void recordCapture(MemoryStack stack, VkCommandBuffer cmd, long image) {
        VkImageMemoryBarrier2.Buffer toCopy = VkImageMemoryBarrier2.calloc(1, stack);
        imageBarrier(toCopy.get(0), image, VK_IMAGE_ASPECT_COLOR_BIT,
                VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT, VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT,
                VK_PIPELINE_STAGE_2_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_READ_BIT,
                VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        vkCmdPipelineBarrier2(cmd, VkDependencyInfo.calloc(stack).sType$Default().pImageMemoryBarriers(toCopy));

        VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack);
        region.get(0).imageSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
        region.get(0).imageExtent().set(swapchain.width, swapchain.height, 1);
        vkCmdCopyImageToBuffer(cmd, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, captureBuffer.handle(), region);

        VkImageMemoryBarrier2.Buffer toPresent = VkImageMemoryBarrier2.calloc(1, stack);
        imageBarrier(toPresent.get(0), image, VK_IMAGE_ASPECT_COLOR_BIT,
                VK_PIPELINE_STAGE_2_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_READ_BIT,
                VK_PIPELINE_STAGE_2_NONE, 0,
                VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);
        // o host só lê o buffer depois da cerca, mas a escrita da cópia precisa ficar visível para ele
        VkBufferMemoryBarrier2.Buffer toHost = VkBufferMemoryBarrier2.calloc(1, stack);
        toHost.get(0).sType$Default()
                .srcStageMask(VK_PIPELINE_STAGE_2_TRANSFER_BIT)
                .srcAccessMask(VK_ACCESS_2_TRANSFER_WRITE_BIT)
                .dstStageMask(VK_PIPELINE_STAGE_2_HOST_BIT)
                .dstAccessMask(VK_ACCESS_2_HOST_READ_BIT)
                .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .buffer(captureBuffer.handle())
                .size(VK_WHOLE_SIZE);
        vkCmdPipelineBarrier2(cmd, VkDependencyInfo.calloc(stack).sType$Default()
                .pImageMemoryBarriers(toPresent)
                .pBufferMemoryBarriers(toHost));
    }

    /**
     * Os blocos na vista, com os vizinhos na sequência dos índices juntos num desenho só; sem o recorte, todos. A
     * altura da caixa escala pelo mesmo exagero que o shader aplica.
     */
    private void drawVisible(VkCommandBuffer cmd, List<TerrainMesh.Tile> layerTiles) {
        float heightScale = exaggerationRatio > 0 ? exaggerationRatio : 1f;
        if (runs.length < 2 * layerTiles.size()) {
            runs = new int[2 * layerTiles.size()];
        }
        int count = TileCulling.visibleRuns(frustum, layerTiles, heightScale, culling, runs);
        for (int r = 0; r < count; r++) {
            vkCmdDrawIndexed(cmd, runs[2 * r + 1], 1, runs[2 * r], 0, 0);
            drawnTriangles += runs[2 * r + 1] / 3;
        }
        for (TerrainMesh.Tile tile : layerTiles) {
            allTriangles += tile.indexCount() / 3;
        }
    }

    private static void imageBarrier(VkImageMemoryBarrier2 barrier, long image, int aspect,
                                     long srcStage, long srcAccess, long dstStage, long dstAccess,
                                     int oldLayout, int newLayout) {
        barrier.sType$Default()
                .srcStageMask(srcStage)
                .srcAccessMask(srcAccess)
                .dstStageMask(dstStage)
                .dstAccessMask(dstAccess)
                .oldLayout(oldLayout)
                .newLayout(newLayout)
                .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .image(image);
        barrier.subresourceRange().aspectMask(aspect).levelCount(1).layerCount(1);
    }

    private void submit(MemoryStack stack, Frame frame, int imageIndex) {
        VkSemaphoreSubmitInfo.Buffer wait = VkSemaphoreSubmitInfo.calloc(1, stack);
        wait.get(0).sType$Default()
                .semaphore(frame.imageAvailable)
                .stageMask(VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT);
        VkSemaphoreSubmitInfo.Buffer signal = VkSemaphoreSubmitInfo.calloc(1, stack);
        signal.get(0).sType$Default()
                .semaphore(renderFinished[imageIndex])
                .stageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT);
        VkCommandBufferSubmitInfo.Buffer commands = VkCommandBufferSubmitInfo.calloc(1, stack);
        commands.get(0).sType$Default().commandBuffer(frame.commands);
        VkSubmitInfo2.Buffer submit = VkSubmitInfo2.calloc(1, stack);
        submit.get(0).sType$Default()
                .pWaitSemaphoreInfos(wait)
                .pCommandBufferInfos(commands)
                .pSignalSemaphoreInfos(signal);
        check(vkQueueSubmit2(ctx.queue, submit, frame.fence), "vkQueueSubmit2");
    }

    private void present(MemoryStack stack, int imageIndex) {
        VkPresentInfoKHR info = VkPresentInfoKHR.calloc(stack).sType$Default()
                .pWaitSemaphores(stack.longs(renderFinished[imageIndex]))
                .swapchainCount(1)
                .pSwapchains(stack.longs(swapchain.handle))
                .pImageIndices(stack.ints(imageIndex));
        int result = vkQueuePresentKHR(ctx.queue, info);
        if (result == VK_ERROR_OUT_OF_DATE_KHR || result == VK_SUBOPTIMAL_KHR || framebufferResized) {
            framebufferResized = false;
            recreateSwapchain();
        } else {
            check(result, "vkQueuePresentKHR");
        }
    }

    private void recreateSwapchain() {
        int[] size = framebufferSize();
        if (size[0] == 0 || size[1] == 0) {
            return;
        }
        ctx.waitIdle();
        Swapchain old = swapchain;
        old.destroyResources(ctx);
        swapchain = Swapchain.create(ctx, size[0], size[1], old.handle, vsync);
        vkDestroySwapchainKHR(ctx.device, old.handle, null);
        for (long semaphore : renderFinished) {
            vkDestroySemaphore(ctx.device, semaphore, null);
        }
        renderFinished = createSemaphores(swapchain.images.length);
        if (captureBuffer != null) {
            captureBuffer.destroy(ctx);
            captureBuffer = null;
        }
    }

    private void ensureCaptureBuffer() {
        long bytes = (long) swapchain.width * swapchain.height * 4;
        if (captureBuffer == null || captureBuffer.size() != bytes) {
            if (captureBuffer != null) {
                captureBuffer.destroy(ctx);
            }
            captureBuffer = ctx.createBuffer(bytes, VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                    VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
        }
    }

    private void saveCapture(Path file) {
        int width = swapchain.width;
        int height = swapchain.height;
        ByteBuffer pixels = MemoryUtil.memByteBuffer(captureBuffer.mapped(), width * height * 4);
        boolean bgra = swapchain.format == VK_FORMAT_B8G8R8A8_UNORM || swapchain.format == VK_FORMAT_B8G8R8A8_SRGB;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int o = (y * width + x) * 4;
                int c0 = pixels.get(o) & 0xFF;
                int c1 = pixels.get(o + 1) & 0xFF;
                int c2 = pixels.get(o + 2) & 0xFF;
                int rgb = bgra ? (c2 << 16) | (c1 << 8) | c0 : (c0 << 16) | (c1 << 8) | c2;
                image.setRGB(x, y, rgb);
            }
        }
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            ImageIO.write(image, "png", file.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private int[] framebufferSize() {
        try (MemoryStack stack = stackPush()) {
            IntBuffer w = stack.mallocInt(1);
            IntBuffer h = stack.mallocInt(1);
            glfwGetFramebufferSize(ctx.window, w, h);
            return new int[] {w.get(0), h.get(0)};
        }
    }

    private long createDescriptorSetLayout() {
        try (MemoryStack stack = stackPush()) {
            VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(4, stack);
            bindings.get(0).binding(0)
                    .descriptorType(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER)
                    .descriptorCount(1)
                    .stageFlags(VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT);
            bindings.get(1).binding(1)
                    .descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER)
                    .descriptorCount(1)
                    .stageFlags(VK_SHADER_STAGE_FRAGMENT_BIT);
            bindings.get(2).binding(2)
                    .descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER)
                    .descriptorCount(1)
                    .stageFlags(VK_SHADER_STAGE_FRAGMENT_BIT);
            bindings.get(3).binding(3)
                    .descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER)
                    .descriptorCount(1)
                    .stageFlags(VK_SHADER_STAGE_FRAGMENT_BIT);
            VkDescriptorSetLayoutCreateInfo info = VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default()
                    .pBindings(bindings);
            LongBuffer pLayout = stack.mallocLong(1);
            check(vkCreateDescriptorSetLayout(ctx.device, info, null, pLayout), "vkCreateDescriptorSetLayout");
            return pLayout.get(0);
        }
    }

    private long createPipelineLayout() {
        try (MemoryStack stack = stackPush()) {
            // tamanho da grade, opções e fumaça da camada (LayerConstants): a principal e as de contexto usam o mesmo
            // pipeline
            VkPushConstantRange.Buffer push = VkPushConstantRange.calloc(1, stack);
            push.get(0).stageFlags(VK_SHADER_STAGE_FRAGMENT_BIT).offset(0).size(LayerConstants.FLOATS * Float.BYTES);
            VkPipelineLayoutCreateInfo info = VkPipelineLayoutCreateInfo.calloc(stack).sType$Default()
                    .pSetLayouts(stack.longs(descriptorSetLayout))
                    .pPushConstantRanges(push);
            LongBuffer pLayout = stack.mallocLong(1);
            check(vkCreatePipelineLayout(ctx.device, info, null, pLayout), "vkCreatePipelineLayout");
            return pLayout.get(0);
        }
    }

    private long createDescriptorPool() {
        try (MemoryStack stack = stackPush()) {
            VkDescriptorPoolSize.Buffer sizes = VkDescriptorPoolSize.calloc(2, stack);
            // um conjunto por quadro para cada camada (a principal e as de contexto)
            int layers = 1 + MAX_CONTEXT_LAYERS;
            sizes.get(0).type(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER).descriptorCount(layers * FRAMES_IN_FLIGHT);
            // estado, superfície e fumaça
            sizes.get(1).type(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).descriptorCount(3 * layers * FRAMES_IN_FLIGHT);
            VkDescriptorPoolCreateInfo info = VkDescriptorPoolCreateInfo.calloc(stack).sType$Default()
                    .maxSets(layers * FRAMES_IN_FLIGHT)
                    .pPoolSizes(sizes);
            LongBuffer pPool = stack.mallocLong(1);
            check(vkCreateDescriptorPool(ctx.device, info, null, pPool), "vkCreateDescriptorPool");
            return pPool.get(0);
        }
    }

    private long createPipeline(int colorFormat) {
        try (MemoryStack stack = stackPush()) {
            long shaders = ctx.openingStart();
            ByteBuffer vertexSpirv = ShaderCompiler.compileResource("shaders/terrain.vert", ctx.shaderCache());
            ByteBuffer fragmentSpirv = ShaderCompiler.compileResource("shaders/terrain.frag", ctx.shaderCache());
            ctx.openingAdd("shaderc", shaders);
            long modules = ctx.openingStart();
            long vertexModule = createShaderModule(stack, vertexSpirv);
            long fragmentModule = createShaderModule(stack, fragmentSpirv);
            ctx.openingAdd("modulos", modules);

            VkPipelineShaderStageCreateInfo.Buffer stages = VkPipelineShaderStageCreateInfo.calloc(2, stack);
            stages.get(0).sType$Default().stage(VK_SHADER_STAGE_VERTEX_BIT).module(vertexModule).pName(stack.UTF8("main"));
            stages.get(1).sType$Default().stage(VK_SHADER_STAGE_FRAGMENT_BIT).module(fragmentModule).pName(stack.UTF8("main"));

            VkVertexInputBindingDescription.Buffer binding = VkVertexInputBindingDescription.calloc(1, stack);
            binding.get(0).binding(0).stride(TerrainMesh.FLOATS_PER_VERTEX * Float.BYTES)
                    .inputRate(VK_VERTEX_INPUT_RATE_VERTEX);
            VkVertexInputAttributeDescription.Buffer attributes = VkVertexInputAttributeDescription.calloc(3, stack);
            // posição (3), normal (3) e célula (2)
            for (int location = 0; location < 3; location++) {
                attributes.get(location).location(location).binding(0)
                        .format(location < 2 ? VK_FORMAT_R32G32B32_SFLOAT : VK_FORMAT_R32G32_SFLOAT)
                        .offset(location * 3 * Float.BYTES);
            }
            VkPipelineVertexInputStateCreateInfo vertexInput = VkPipelineVertexInputStateCreateInfo.calloc(stack)
                    .sType$Default()
                    .pVertexBindingDescriptions(binding)
                    .pVertexAttributeDescriptions(attributes);
            VkPipelineInputAssemblyStateCreateInfo assembly = VkPipelineInputAssemblyStateCreateInfo.calloc(stack)
                    .sType$Default()
                    .topology(VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST);
            VkPipelineViewportStateCreateInfo viewport = VkPipelineViewportStateCreateInfo.calloc(stack)
                    .sType$Default()
                    .viewportCount(1)
                    .scissorCount(1);
            VkPipelineRasterizationStateCreateInfo raster = VkPipelineRasterizationStateCreateInfo.calloc(stack)
                    .sType$Default()
                    .polygonMode(VK_POLYGON_MODE_FILL)
                    .cullMode(VK_CULL_MODE_NONE)
                    .frontFace(VK_FRONT_FACE_COUNTER_CLOCKWISE)
                    .lineWidth(1f);
            VkPipelineMultisampleStateCreateInfo multisample = VkPipelineMultisampleStateCreateInfo.calloc(stack)
                    .sType$Default()
                    .rasterizationSamples(VK_SAMPLE_COUNT_1_BIT);
            VkPipelineDepthStencilStateCreateInfo depth = VkPipelineDepthStencilStateCreateInfo.calloc(stack)
                    .sType$Default()
                    .depthTestEnable(true)
                    .depthWriteEnable(true)
                    .depthCompareOp(VK_COMPARE_OP_LESS);
            VkPipelineColorBlendAttachmentState.Buffer blendAttachment = VkPipelineColorBlendAttachmentState.calloc(1, stack);
            blendAttachment.get(0).colorWriteMask(VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT
                    | VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT);
            VkPipelineColorBlendStateCreateInfo blend = VkPipelineColorBlendStateCreateInfo.calloc(stack)
                    .sType$Default()
                    .pAttachments(blendAttachment);
            VkPipelineDynamicStateCreateInfo dynamic = VkPipelineDynamicStateCreateInfo.calloc(stack)
                    .sType$Default()
                    .pDynamicStates(stack.ints(VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR));
            VkPipelineRenderingCreateInfo rendering = VkPipelineRenderingCreateInfo.calloc(stack).sType$Default()
                    .colorAttachmentCount(1)
                    .pColorAttachmentFormats(stack.ints(colorFormat))
                    .depthAttachmentFormat(Swapchain.DEPTH_FORMAT);

            VkGraphicsPipelineCreateInfo.Buffer info = VkGraphicsPipelineCreateInfo.calloc(1, stack);
            info.get(0).sType$Default()
                    .pNext(rendering)
                    .pStages(stages)
                    .pVertexInputState(vertexInput)
                    .pInputAssemblyState(assembly)
                    .pViewportState(viewport)
                    .pRasterizationState(raster)
                    .pMultisampleState(multisample)
                    .pDepthStencilState(depth)
                    .pColorBlendState(blend)
                    .pDynamicState(dynamic)
                    .layout(pipelineLayout);
            LongBuffer pPipeline = stack.mallocLong(1);
            long pipelines = ctx.openingStart();
            check(vkCreateGraphicsPipelines(ctx.device, VK_NULL_HANDLE, info, null, pPipeline),
                    "vkCreateGraphicsPipelines");
            ctx.openingAdd("pipelines", pipelines);

            vkDestroyShaderModule(ctx.device, vertexModule, null);
            vkDestroyShaderModule(ctx.device, fragmentModule, null);
            return pPipeline.get(0);
        }
    }

    private long createShaderModule(MemoryStack stack, ByteBuffer spirv) {
        VkShaderModuleCreateInfo info = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(spirv);
        LongBuffer pModule = stack.mallocLong(1);
        check(vkCreateShaderModule(ctx.device, info, null, pModule), "vkCreateShaderModule");
        return pModule.get(0);
    }

    private long[] createSemaphores(int count) {
        try (MemoryStack stack = stackPush()) {
            long[] semaphores = new long[count];
            VkSemaphoreCreateInfo info = VkSemaphoreCreateInfo.calloc(stack).sType$Default();
            LongBuffer pSemaphore = stack.mallocLong(1);
            for (int i = 0; i < count; i++) {
                check(vkCreateSemaphore(ctx.device, info, null, pSemaphore), "vkCreateSemaphore");
                semaphores[i] = pSemaphore.get(0);
            }
            return semaphores;
        }
    }

    private Frame createFrame() {
        try (MemoryStack stack = stackPush()) {
            VkCommandBufferAllocateInfo allocate = VkCommandBufferAllocateInfo.calloc(stack).sType$Default()
                    .commandPool(ctx.commandPool)
                    .level(VK_COMMAND_BUFFER_LEVEL_PRIMARY)
                    .commandBufferCount(1);
            PointerBuffer pCommand = stack.mallocPointer(1);
            check(vkAllocateCommandBuffers(ctx.device, allocate, pCommand), "vkAllocateCommandBuffers");
            VkCommandBuffer commands = new VkCommandBuffer(pCommand.get(0), ctx.device);

            long imageAvailable = createSemaphores(1)[0];
            VkFenceCreateInfo fenceInfo = VkFenceCreateInfo.calloc(stack).sType$Default()
                    .flags(VK_FENCE_CREATE_SIGNALED_BIT);
            LongBuffer pFence = stack.mallocLong(1);
            check(vkCreateFence(ctx.device, fenceInfo, null, pFence), "vkCreateFence");

            int hostMemory = VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
            DeviceBuffer uniforms = ctx.createBuffer(UNIFORM_BYTES, VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT, hostMemory);
            // o shader lê palavras de 4 bytes: arredonda para cima
            long stateBytes = (cellCount + 3L) / 4 * 4;
            DeviceBuffer state = ctx.createBuffer(stateBytes, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, hostMemory);

            long descriptorSet = allocateDescriptorSet(uniforms, state, surfaceBuffer);
            return new Frame(commands, imageAvailable, pFence.get(0), uniforms, state, descriptorSet);
        }
    }

    /** Conjunto de descritores do shader do terreno: uniformes do quadro, estado e superfície da camada. */
    private long allocateDescriptorSet(DeviceBuffer uniforms, DeviceBuffer state, DeviceBuffer surface) {
        try (MemoryStack stack = stackPush()) {
            VkDescriptorSetAllocateInfo setInfo = VkDescriptorSetAllocateInfo.calloc(stack).sType$Default()
                    .descriptorPool(descriptorPool)
                    .pSetLayouts(stack.longs(descriptorSetLayout));
            LongBuffer pSet = stack.mallocLong(1);
            check(vkAllocateDescriptorSets(ctx.device, setInfo, pSet), "vkAllocateDescriptorSets");
            long descriptorSet = pSet.get(0);

            VkDescriptorBufferInfo.Buffer uniformInfo = VkDescriptorBufferInfo.calloc(1, stack);
            uniformInfo.get(0).buffer(uniforms.handle()).range(UNIFORM_BYTES);
            VkDescriptorBufferInfo.Buffer stateInfo = VkDescriptorBufferInfo.calloc(1, stack);
            stateInfo.get(0).buffer(state.handle()).range(VK_WHOLE_SIZE);
            VkDescriptorBufferInfo.Buffer surfaceInfo = VkDescriptorBufferInfo.calloc(1, stack);
            surfaceInfo.get(0).buffer(surface.handle()).range(VK_WHOLE_SIZE);
            VkDescriptorBufferInfo.Buffer smokeInfo = VkDescriptorBufferInfo.calloc(1, stack);
            smokeInfo.get(0).buffer(smokeBuffer.handle()).range(VK_WHOLE_SIZE);
            VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(4, stack);
            writes.get(0).sType$Default().dstSet(descriptorSet).dstBinding(0).descriptorCount(1)
                    .descriptorType(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER).pBufferInfo(uniformInfo);
            writes.get(1).sType$Default().dstSet(descriptorSet).dstBinding(1).descriptorCount(1)
                    .descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).pBufferInfo(stateInfo);
            writes.get(2).sType$Default().dstSet(descriptorSet).dstBinding(2).descriptorCount(1)
                    .descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).pBufferInfo(surfaceInfo);
            writes.get(3).sType$Default().dstSet(descriptorSet).dstBinding(3).descriptorCount(1)
                    .descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).pBufferInfo(smokeInfo);
            vkUpdateDescriptorSets(ctx.device, writes, null);
            return descriptorSet;
        }
    }

    @Override
    public void close() {
        ctx.waitIdle();
        if (overlay != null) {
            overlay.close();
        }
        for (ContextLayer context : contexts) {
            context.vertices().destroy(ctx);
            context.indices().destroy(ctx);
            context.state().destroy(ctx);
            context.surface().destroy(ctx);
        }
        for (Frame frame : frames) {
            vkDestroySemaphore(ctx.device, frame.imageAvailable, null);
            vkDestroyFence(ctx.device, frame.fence, null);
            frame.uniforms.destroy(ctx);
            frame.state.destroy(ctx);
        }
        for (long semaphore : renderFinished) {
            vkDestroySemaphore(ctx.device, semaphore, null);
        }
        if (captureBuffer != null) {
            captureBuffer.destroy(ctx);
        }
        swapchain.destroy(ctx);
        vkDestroyPipeline(ctx.device, pipeline, null);
        vkDestroyPipelineLayout(ctx.device, pipelineLayout, null);
        vkDestroyDescriptorPool(ctx.device, descriptorPool, null);
        vkDestroyDescriptorSetLayout(ctx.device, descriptorSetLayout, null);
        vertexBuffer.destroy(ctx);
        indexBuffer.destroy(ctx);
        surfaceBuffer.destroy(ctx);
        smokeBuffer.destroy(ctx);
    }
}
