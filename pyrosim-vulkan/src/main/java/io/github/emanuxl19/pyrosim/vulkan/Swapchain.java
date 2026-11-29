package io.github.emanuxl19.pyrosim.vulkan;

import static io.github.emanuxl19.pyrosim.vulkan.Vk.check;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRSurface.*;
import static org.lwjgl.vulkan.KHRSwapchain.*;
import static org.lwjgl.vulkan.VK10.*;

import java.nio.IntBuffer;
import java.nio.LongBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkSurfaceCapabilitiesKHR;
import org.lwjgl.vulkan.VkSurfaceFormatKHR;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;

/**
 * As imagens que a janela mostra, as views delas e o buffer de profundidade do mesmo tamanho. É recriada quando a
 * janela muda de tamanho.
 */
final class Swapchain {

    static final int DEPTH_FORMAT = VK_FORMAT_D32_SFLOAT;

    final long handle;
    final int format;
    /** O modo de apresentação que o Vulkan usa ({@link #choosePresentMode}). */
    final int presentMode;
    final int width;
    final int height;
    final long[] images;
    final long[] views;
    /** Se as imagens aceitam ser copiadas para um buffer (necessário para capturar a tela). */
    final boolean copyable;
    private final long[] depth;

    private Swapchain(long handle, int format, int width, int height, long[] images, long[] views, boolean copyable,
                      long[] depth, int presentMode) {
        this.presentMode = presentMode;
        this.handle = handle;
        this.format = format;
        this.width = width;
        this.height = height;
        this.images = images;
        this.views = views;
        this.copyable = copyable;
        this.depth = depth;
    }

    long depthImage() {
        return depth[0];
    }

    long depthView() {
        return depth[2];
    }

    /**
     * Com vsync, FIFO (espera o monitor e existe em todo driver). Sem, para medir quanto o quadro custa sem o teto do
     * monitor (fase 32): o imediato, se houver; senão o mailbox; senão, o FIFO.
     */
    static int choosePresentMode(int[] supported, boolean vsync) {
        if (vsync) {
            return VK_PRESENT_MODE_FIFO_KHR;
        }
        int best = VK_PRESENT_MODE_FIFO_KHR;
        for (int mode : supported) {
            if (mode == VK_PRESENT_MODE_IMMEDIATE_KHR) {
                return mode;
            }
            if (mode == VK_PRESENT_MODE_MAILBOX_KHR) {
                best = mode;
            }
        }
        return best;
    }

    private static int presentMode(VulkanContext ctx, MemoryStack stack, boolean vsync) {
        if (vsync) {
            return VK_PRESENT_MODE_FIFO_KHR;
        }
        IntBuffer count = stack.mallocInt(1);
        check(vkGetPhysicalDeviceSurfacePresentModesKHR(ctx.physicalDevice, ctx.surface, count, null),
                "vkGetPhysicalDeviceSurfacePresentModesKHR");
        IntBuffer modes = stack.mallocInt(count.get(0));
        check(vkGetPhysicalDeviceSurfacePresentModesKHR(ctx.physicalDevice, ctx.surface, count, modes),
                "vkGetPhysicalDeviceSurfacePresentModesKHR");
        int[] supported = new int[count.get(0)];
        modes.get(supported);
        return choosePresentMode(supported, false);
    }

    /** O nome do modo de apresentação, para o console. */
    static String presentModeName(int mode) {
        return switch (mode) {
            case VK_PRESENT_MODE_IMMEDIATE_KHR -> "imediato";
            case VK_PRESENT_MODE_MAILBOX_KHR -> "mailbox";
            case VK_PRESENT_MODE_FIFO_KHR -> "FIFO (vsync)";
            default -> "modo " + mode;
        };
    }

    static Swapchain create(VulkanContext ctx, int framebufferWidth, int framebufferHeight, long oldSwapchain,
                            boolean vsync) {
        try (MemoryStack stack = stackPush()) {
            VkSurfaceCapabilitiesKHR caps = VkSurfaceCapabilitiesKHR.malloc(stack);
            check(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(ctx.physicalDevice, ctx.surface, caps),
                    "vkGetPhysicalDeviceSurfaceCapabilitiesKHR");
            VkSurfaceFormatKHR surfaceFormat = chooseFormat(ctx, stack);
            int mode = presentMode(ctx, stack, vsync);

            int width = framebufferWidth;
            int height = framebufferHeight;
            if (caps.currentExtent().width() != 0xFFFFFFFF) {
                width = caps.currentExtent().width();
                height = caps.currentExtent().height();
            } else {
                width = Math.clamp(width, caps.minImageExtent().width(), caps.maxImageExtent().width());
                height = Math.clamp(height, caps.minImageExtent().height(), caps.maxImageExtent().height());
            }
            int imageCount = caps.minImageCount() + 1;
            if (caps.maxImageCount() > 0) {
                imageCount = Math.min(imageCount, caps.maxImageCount());
            }
            boolean copyable = (caps.supportedUsageFlags() & VK_IMAGE_USAGE_TRANSFER_SRC_BIT) != 0;
            int usage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | (copyable ? VK_IMAGE_USAGE_TRANSFER_SRC_BIT : 0);

            VkSwapchainCreateInfoKHR info = VkSwapchainCreateInfoKHR.calloc(stack).sType$Default()
                    .surface(ctx.surface)
                    .minImageCount(imageCount)
                    .imageFormat(surfaceFormat.format())
                    .imageColorSpace(surfaceFormat.colorSpace())
                    .imageArrayLayers(1)
                    .imageUsage(usage)
                    .imageSharingMode(VK_SHARING_MODE_EXCLUSIVE)
                    .preTransform(caps.currentTransform())
                    .compositeAlpha(VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR)
                    .presentMode(mode)
                    .clipped(true)
                    .oldSwapchain(oldSwapchain);
            info.imageExtent().set(width, height);
            LongBuffer pSwapchain = stack.mallocLong(1);
            check(vkCreateSwapchainKHR(ctx.device, info, null, pSwapchain), "vkCreateSwapchainKHR");
            long handle = pSwapchain.get(0);

            IntBuffer count = stack.mallocInt(1);
            check(vkGetSwapchainImagesKHR(ctx.device, handle, count, null), "vkGetSwapchainImagesKHR");
            LongBuffer pImages = stack.mallocLong(count.get(0));
            check(vkGetSwapchainImagesKHR(ctx.device, handle, count, pImages), "vkGetSwapchainImagesKHR");
            long[] images = new long[count.get(0)];
            long[] views = new long[images.length];
            for (int i = 0; i < images.length; i++) {
                images[i] = pImages.get(i);
                views[i] = ctx.createImageView(images[i], surfaceFormat.format(), VK_IMAGE_ASPECT_COLOR_BIT);
            }
            long[] depth = ctx.createImage(width, height, DEPTH_FORMAT,
                    VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT, VK_IMAGE_ASPECT_DEPTH_BIT);
            return new Swapchain(handle, surfaceFormat.format(), width, height, images, views, copyable, depth, mode);
        }
    }

    /** B8G8R8A8_UNORM de preferência: as cores do shader saem como foram escritas, iguais às do PNG exportado. */
    private static VkSurfaceFormatKHR chooseFormat(VulkanContext ctx, MemoryStack stack) {
        IntBuffer count = stack.mallocInt(1);
        check(vkGetPhysicalDeviceSurfaceFormatsKHR(ctx.physicalDevice, ctx.surface, count, null),
                "vkGetPhysicalDeviceSurfaceFormatsKHR");
        VkSurfaceFormatKHR.Buffer formats = VkSurfaceFormatKHR.malloc(count.get(0), stack);
        check(vkGetPhysicalDeviceSurfaceFormatsKHR(ctx.physicalDevice, ctx.surface, count, formats),
                "vkGetPhysicalDeviceSurfaceFormatsKHR");
        for (int preferred : new int[] {VK_FORMAT_B8G8R8A8_UNORM, VK_FORMAT_R8G8B8A8_UNORM}) {
            for (VkSurfaceFormatKHR format : formats) {
                if (format.format() == preferred && format.colorSpace() == VK_COLOR_SPACE_SRGB_NONLINEAR_KHR) {
                    return format;
                }
            }
        }
        return formats.get(0);
    }

    /** Destrói views e profundidade; o handle da swapchain fica a cargo de quem chama (pode virar oldSwapchain). */
    void destroyResources(VulkanContext ctx) {
        for (long view : views) {
            vkDestroyImageView(ctx.device, view, null);
        }
        vkDestroyImageView(ctx.device, depth[2], null);
        vkDestroyImage(ctx.device, depth[0], null);
        vkFreeMemory(ctx.device, depth[1], null);
    }

    void destroy(VulkanContext ctx) {
        destroyResources(ctx);
        vkDestroySwapchainKHR(ctx.device, handle, null);
    }
}
