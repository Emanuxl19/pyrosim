package io.github.emanuxl19.pyrosim.vulkan;

import static org.lwjgl.vulkan.VK10.vkDestroyBuffer;
import static org.lwjgl.vulkan.VK10.vkUnmapMemory;

/**
 * Um buffer do Vulkan com a memória dele. Se a memória é visível ao host, fica mapeada o tempo todo e
 * {@link #mapped()} aponta para ela; senão vale 0.
 */
record DeviceBuffer(long handle, long memory, long size, long mapped) {

    void destroy(VulkanContext ctx) {
        if (mapped != 0) {
            vkUnmapMemory(ctx.device, memory);
        }
        vkDestroyBuffer(ctx.device, handle, null);
        ctx.freeMemory(memory);
    }
}
