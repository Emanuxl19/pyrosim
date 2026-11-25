package io.github.emanuxl19.pyrosim.vulkan;

import static org.lwjgl.vulkan.VK10.vkDestroyBuffer;
import static org.lwjgl.vulkan.VK10.vkFreeMemory;
import static org.lwjgl.vulkan.VK10.vkUnmapMemory;

import org.lwjgl.vulkan.VkDevice;

/**
 * Um buffer do Vulkan com a memória dele. Se a memória é visível ao host, fica mapeada o tempo todo e
 * {@link #mapped()} aponta para ela; senão vale 0.
 */
record DeviceBuffer(long handle, long memory, long size, long mapped) {

    void destroy(VkDevice device) {
        if (mapped != 0) {
            vkUnmapMemory(device, memory);
        }
        vkDestroyBuffer(device, handle, null);
        vkFreeMemory(device, memory, null);
    }
}
