package io.github.emanuxl19.pyrosim.vulkan;

import static io.github.emanuxl19.pyrosim.vulkan.Vk.check;
import static org.lwjgl.glfw.GLFWVulkan.glfwCreateWindowSurface;
import static org.lwjgl.glfw.GLFWVulkan.glfwGetRequiredInstanceExtensions;
import static org.lwjgl.glfw.GLFWVulkan.glfwVulkanSupported;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRSurface.*;
import static org.lwjgl.vulkan.KHRSwapchain.*;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK13.*;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.function.Consumer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkApplicationInfo;
import org.lwjgl.vulkan.VkBufferCopy;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkCommandPoolCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkDeviceCreateInfo;
import org.lwjgl.vulkan.VkDeviceQueueCreateInfo;
import org.lwjgl.vulkan.VkExtensionProperties;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageViewCreateInfo;
import org.lwjgl.vulkan.VkInstance;
import org.lwjgl.vulkan.VkInstanceCreateInfo;
import org.lwjgl.vulkan.VkMemoryAllocateInfo;
import org.lwjgl.vulkan.VkMemoryRequirements;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan13Features;
import org.lwjgl.vulkan.VkQueue;
import org.lwjgl.vulkan.VkQueueFamilyProperties;
import org.lwjgl.vulkan.VkSubmitInfo;

/**
 * Instância, superfície da janela, GPU escolhida, dispositivo lógico com dynamic rendering e synchronization2
 * (Vulkan 1.3), a fila e o pool de comandos. Também cria buffers e imagens, que todo o resto usa.
 */
public final class VulkanContext implements AutoCloseable {

    final long window;
    final VkInstance instance;
    final long surface;
    final VkPhysicalDevice physicalDevice;
    final VkDevice device;
    final int queueFamily;
    final VkQueue queue;
    final long commandPool;
    private final VkPhysicalDeviceMemoryProperties memoryProperties;
    private final String deviceName;
    private final MemoryLedger ledger = new MemoryLedger();
    private final OpeningClock clock = new OpeningClock(System::nanoTime);
    private volatile java.nio.file.Path shaderCache;

    public VulkanContext(long window) {
        if (!glfwVulkanSupported()) {
            throw new IllegalStateException("o GLFW não encontrou um carregador de Vulkan nesta máquina");
        }
        this.window = window;
        try (MemoryStack stack = stackPush()) {
            this.instance = createInstance(stack);
            LongBuffer pSurface = stack.mallocLong(1);
            check(glfwCreateWindowSurface(instance, window, null, pSurface), "glfwCreateWindowSurface");
            this.surface = pSurface.get(0);

            Choice choice = choosePhysicalDevice(stack);
            this.physicalDevice = choice.device;
            this.queueFamily = choice.queueFamily;
            this.deviceName = choice.name;
            this.memoryProperties = VkPhysicalDeviceMemoryProperties.calloc();
            vkGetPhysicalDeviceMemoryProperties(physicalDevice, memoryProperties);

            this.device = createDevice(stack);
            PointerBuffer pQueue = stack.mallocPointer(1);
            vkGetDeviceQueue(device, queueFamily, 0, pQueue);
            this.queue = new VkQueue(pQueue.get(0), device);

            VkCommandPoolCreateInfo poolInfo = VkCommandPoolCreateInfo.calloc(stack).sType$Default()
                    .flags(VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT)
                    .queueFamilyIndex(queueFamily);
            LongBuffer pPool = stack.mallocLong(1);
            check(vkCreateCommandPool(device, poolInfo, null, pPool), "vkCreateCommandPool");
            this.commandPool = pPool.get(0);
        }
    }

    public String deviceName() {
        return deviceName;
    }

    private static VkInstance createInstance(MemoryStack stack) {
        PointerBuffer extensions = glfwGetRequiredInstanceExtensions();
        if (extensions == null) {
            throw new IllegalStateException("o GLFW não informou as extensões de superfície do Vulkan");
        }
        VkApplicationInfo app = VkApplicationInfo.calloc(stack).sType$Default()
                .pApplicationName(stack.UTF8("PyroSim"))
                .pEngineName(stack.UTF8("PyroSim"))
                .apiVersion(VK_API_VERSION_1_3);
        VkInstanceCreateInfo info = VkInstanceCreateInfo.calloc(stack).sType$Default()
                .pApplicationInfo(app)
                .ppEnabledExtensionNames(extensions);
        PointerBuffer pInstance = stack.mallocPointer(1);
        check(vkCreateInstance(info, null, pInstance), "vkCreateInstance");
        return new VkInstance(pInstance.get(0), info);
    }

    private record Choice(VkPhysicalDevice device, int queueFamily, String name, int score) {
    }

    /** A melhor GPU com Vulkan 1.3, swapchain e uma fila que desenha e apresenta na janela. Placa dedicada ganha. */
    private Choice choosePhysicalDevice(MemoryStack stack) {
        IntBuffer count = stack.mallocInt(1);
        check(vkEnumeratePhysicalDevices(instance, count, null), "vkEnumeratePhysicalDevices");
        PointerBuffer handles = stack.mallocPointer(count.get(0));
        check(vkEnumeratePhysicalDevices(instance, count, handles), "vkEnumeratePhysicalDevices");

        Choice best = null;
        for (int i = 0; i < handles.capacity(); i++) {
            VkPhysicalDevice candidate = new VkPhysicalDevice(handles.get(i), instance);
            VkPhysicalDeviceProperties props = VkPhysicalDeviceProperties.malloc(stack);
            vkGetPhysicalDeviceProperties(candidate, props);
            int api = props.apiVersion();
            boolean vulkan13 = VK_API_VERSION_MAJOR(api) > 1 || VK_API_VERSION_MINOR(api) >= 3;
            int family = graphicsAndPresentFamily(stack, candidate);
            if (!vulkan13 || family < 0 || !hasSwapchain(stack, candidate)) {
                continue;
            }
            int score = switch (props.deviceType()) {
                case VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU -> 2;
                case VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU -> 1;
                default -> 0;
            };
            if (best == null || score > best.score) {
                best = new Choice(candidate, family, props.deviceNameString(), score);
            }
        }
        if (best == null) {
            throw new IllegalStateException("nenhuma GPU com Vulkan 1.3 que desenhe nesta janela");
        }
        return best;
    }

    private int graphicsAndPresentFamily(MemoryStack stack, VkPhysicalDevice candidate) {
        IntBuffer count = stack.mallocInt(1);
        vkGetPhysicalDeviceQueueFamilyProperties(candidate, count, null);
        VkQueueFamilyProperties.Buffer families = VkQueueFamilyProperties.malloc(count.get(0), stack);
        vkGetPhysicalDeviceQueueFamilyProperties(candidate, count, families);
        IntBuffer supported = stack.mallocInt(1);
        for (int f = 0; f < families.capacity(); f++) {
            if ((families.get(f).queueFlags() & VK_QUEUE_GRAPHICS_BIT) != 0) {
                check(vkGetPhysicalDeviceSurfaceSupportKHR(candidate, f, surface, supported),
                        "vkGetPhysicalDeviceSurfaceSupportKHR");
                if (supported.get(0) != 0) {
                    return f;
                }
            }
        }
        return -1;
    }

    private static boolean hasSwapchain(MemoryStack stack, VkPhysicalDevice candidate) {
        IntBuffer count = stack.mallocInt(1);
        check(vkEnumerateDeviceExtensionProperties(candidate, (ByteBuffer) null, count, null),
                "vkEnumerateDeviceExtensionProperties");
        VkExtensionProperties.Buffer extensions = VkExtensionProperties.malloc(count.get(0), stack);
        check(vkEnumerateDeviceExtensionProperties(candidate, (ByteBuffer) null, count, extensions),
                "vkEnumerateDeviceExtensionProperties");
        for (VkExtensionProperties extension : extensions) {
            if (VK_KHR_SWAPCHAIN_EXTENSION_NAME.equals(extension.extensionNameString())) {
                return true;
            }
        }
        return false;
    }

    private VkDevice createDevice(MemoryStack stack) {
        VkPhysicalDeviceVulkan13Features vulkan13 = VkPhysicalDeviceVulkan13Features.calloc(stack).sType$Default()
                .dynamicRendering(true)
                .synchronization2(true);
        VkDeviceQueueCreateInfo.Buffer queues = VkDeviceQueueCreateInfo.calloc(1, stack);
        queues.get(0).sType$Default()
                .queueFamilyIndex(queueFamily)
                .pQueuePriorities(stack.floats(1f));
        VkDeviceCreateInfo info = VkDeviceCreateInfo.calloc(stack).sType$Default()
                .pNext(vulkan13)
                .pQueueCreateInfos(queues)
                .ppEnabledExtensionNames(stack.pointers(stack.UTF8(VK_KHR_SWAPCHAIN_EXTENSION_NAME)));
        PointerBuffer pDevice = stack.mallocPointer(1);
        check(vkCreateDevice(physicalDevice, info, null, pDevice), "vkCreateDevice");
        return new VkDevice(pDevice.get(0), physicalDevice, info, VK_API_VERSION_1_3);
    }

    int findMemoryType(int typeBits, int properties) {
        for (int i = 0; i < memoryProperties.memoryTypeCount(); i++) {
            boolean allowed = (typeBits & (1 << i)) != 0;
            boolean matches = (memoryProperties.memoryTypes(i).propertyFlags() & properties) == properties;
            if (allowed && matches) {
                return i;
            }
        }
        throw new IllegalStateException("nenhum tipo de memória com as propriedades " + properties);
    }

    /** Buffer com memória própria; se a memória for visível ao host, já volta mapeada. */
    DeviceBuffer createBuffer(long size, int usage, int memoryProperties) {
        try (MemoryStack stack = stackPush()) {
            VkBufferCreateInfo info = VkBufferCreateInfo.calloc(stack).sType$Default()
                    .size(size)
                    .usage(usage)
                    .sharingMode(VK_SHARING_MODE_EXCLUSIVE);
            LongBuffer pBuffer = stack.mallocLong(1);
            check(vkCreateBuffer(device, info, null, pBuffer), "vkCreateBuffer");
            long buffer = pBuffer.get(0);

            VkMemoryRequirements requirements = VkMemoryRequirements.malloc(stack);
            vkGetBufferMemoryRequirements(device, buffer, requirements);
            VkMemoryAllocateInfo allocation = VkMemoryAllocateInfo.calloc(stack).sType$Default()
                    .allocationSize(requirements.size())
                    .memoryTypeIndex(findMemoryType(requirements.memoryTypeBits(), memoryProperties));
            LongBuffer pMemory = stack.mallocLong(1);
            check(vkAllocateMemory(device, allocation, null, pMemory), "vkAllocateMemory");
            long memory = pMemory.get(0);
            ledger.allocated(memory, (memoryProperties & VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT) != 0
                    ? MemoryLedger.Kind.HOST_BUFFER : MemoryLedger.Kind.DEVICE_BUFFER, requirements.size());
            check(vkBindBufferMemory(device, buffer, memory, 0), "vkBindBufferMemory");

            long mapped = 0;
            if ((memoryProperties & VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT) != 0) {
                PointerBuffer pData = stack.mallocPointer(1);
                check(vkMapMemory(device, memory, 0, VK_WHOLE_SIZE, 0, pData), "vkMapMemory");
                mapped = pData.get(0);
            }
            return new DeviceBuffer(buffer, memory, size, mapped);
        }
    }

    /** Buffer na memória da GPU com o conteúdo de {@code data}, copiado por um buffer intermediário. */
    DeviceBuffer createDeviceLocalBuffer(ByteBuffer data, int usage) {
        long upload = clock.start();
        long size = data.remaining();
        DeviceBuffer staging = createBuffer(size, VK_BUFFER_USAGE_TRANSFER_SRC_BIT,
                VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
        MemoryUtil.memCopy(MemoryUtil.memAddress(data), staging.mapped(), size);
        DeviceBuffer target = createBuffer(size, usage | VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
        submitNow(cmd -> {
            try (MemoryStack stack = stackPush()) {
                VkBufferCopy.Buffer region = VkBufferCopy.calloc(1, stack).size(size);
                vkCmdCopyBuffer(cmd, staging.handle(), target.handle(), region);
            }
        });
        staging.destroy(this);
        clock.add("uploads", upload);
        return target;
    }

    /** O instante para passar depois a {@link #openingAdd} (o tempo da abertura dentro do Vulkan; fase 35). */
    long openingStart() {
        return clock.start();
    }

    /** Soma à categoria o tempo desde {@code start}. */
    void openingAdd(String category, long start) {
        clock.add(category, start);
    }

    /** O tempo da abertura dentro do Vulkan, por categoria, numa linha. */
    public String describeOpening() {
        return clock.describe();
    }

    /** A pasta do SPIR-V já compilado ({@link ShaderCompiler#compileResource(String, java.nio.file.Path)}); nula, compila. */
    public void setShaderCache(java.nio.file.Path dir) {
        this.shaderCache = dir;
    }

    java.nio.file.Path shaderCache() {
        return shaderCache;
    }

    /** Devolve uma memória ao driver e tira do {@link #memoryLedger()}. */
    void freeMemory(long memory) {
        vkFreeMemory(device, memory, null);
        ledger.freed(memory);
    }

    /** O que o Vulkan pediu ao driver e ainda não devolveu. */
    public MemoryLedger memoryLedger() {
        return ledger;
    }

    /** Imagem 2D na memória da GPU, com a view dela. Devolve {imagem, memória, view}. */
    long[] createImage(int width, int height, int format, int usage, int aspect) {
        try (MemoryStack stack = stackPush()) {
            VkImageCreateInfo info = VkImageCreateInfo.calloc(stack).sType$Default()
                    .imageType(VK_IMAGE_TYPE_2D)
                    .format(format)
                    .mipLevels(1)
                    .arrayLayers(1)
                    .samples(VK_SAMPLE_COUNT_1_BIT)
                    .tiling(VK_IMAGE_TILING_OPTIMAL)
                    .usage(usage)
                    .sharingMode(VK_SHARING_MODE_EXCLUSIVE)
                    .initialLayout(VK_IMAGE_LAYOUT_UNDEFINED);
            info.extent().set(width, height, 1);
            LongBuffer pImage = stack.mallocLong(1);
            check(vkCreateImage(device, info, null, pImage), "vkCreateImage");
            long image = pImage.get(0);

            VkMemoryRequirements requirements = VkMemoryRequirements.malloc(stack);
            vkGetImageMemoryRequirements(device, image, requirements);
            VkMemoryAllocateInfo allocation = VkMemoryAllocateInfo.calloc(stack).sType$Default()
                    .allocationSize(requirements.size())
                    .memoryTypeIndex(findMemoryType(requirements.memoryTypeBits(), VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT));
            LongBuffer pMemory = stack.mallocLong(1);
            check(vkAllocateMemory(device, allocation, null, pMemory), "vkAllocateMemory");
            ledger.allocated(pMemory.get(0), MemoryLedger.Kind.IMAGE, requirements.size());
            check(vkBindImageMemory(device, image, pMemory.get(0), 0), "vkBindImageMemory");

            return new long[] {image, pMemory.get(0), createImageView(image, format, aspect)};
        }
    }

    long createImageView(long image, int format, int aspect) {
        try (MemoryStack stack = stackPush()) {
            VkImageViewCreateInfo info = VkImageViewCreateInfo.calloc(stack).sType$Default()
                    .image(image)
                    .viewType(VK_IMAGE_VIEW_TYPE_2D)
                    .format(format);
            info.subresourceRange().aspectMask(aspect).levelCount(1).layerCount(1);
            LongBuffer pView = stack.mallocLong(1);
            check(vkCreateImageView(device, info, null, pView), "vkCreateImageView");
            return pView.get(0);
        }
    }

    /** Grava comandos, envia e espera terminarem. Para carregar dados uma vez, não para o laço de quadros. */
    void submitNow(Consumer<VkCommandBuffer> recorder) {
        try (MemoryStack stack = stackPush()) {
            VkCommandBufferAllocateInfo allocate = VkCommandBufferAllocateInfo.calloc(stack).sType$Default()
                    .commandPool(commandPool)
                    .level(VK_COMMAND_BUFFER_LEVEL_PRIMARY)
                    .commandBufferCount(1);
            PointerBuffer pCommand = stack.mallocPointer(1);
            check(vkAllocateCommandBuffers(device, allocate, pCommand), "vkAllocateCommandBuffers");
            VkCommandBuffer cmd = new VkCommandBuffer(pCommand.get(0), device);

            VkCommandBufferBeginInfo begin = VkCommandBufferBeginInfo.calloc(stack).sType$Default()
                    .flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT);
            check(vkBeginCommandBuffer(cmd, begin), "vkBeginCommandBuffer");
            recorder.accept(cmd);
            check(vkEndCommandBuffer(cmd), "vkEndCommandBuffer");

            VkSubmitInfo submit = VkSubmitInfo.calloc(stack).sType$Default().pCommandBuffers(pCommand);
            check(vkQueueSubmit(queue, submit, VK_NULL_HANDLE), "vkQueueSubmit");
            check(vkQueueWaitIdle(queue), "vkQueueWaitIdle");
            vkFreeCommandBuffers(device, commandPool, pCommand);
        }
    }

    void waitIdle() {
        check(vkDeviceWaitIdle(device), "vkDeviceWaitIdle");
    }

    @Override
    public void close() {
        vkDeviceWaitIdle(device);
        vkDestroyCommandPool(device, commandPool, null);
        vkDestroyDevice(device, null);
        vkDestroySurfaceKHR(instance, surface, null);
        vkDestroyInstance(instance, null);
        memoryProperties.free();
    }
}
