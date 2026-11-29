package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_FIFO_KHR;
import static org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_IMMEDIATE_KHR;
import static org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_MAILBOX_KHR;

import org.junit.jupiter.api.Test;

class SwapchainTest {

    @Test
    void comVsyncSempreFifo() {
        int[] todos = {VK_PRESENT_MODE_IMMEDIATE_KHR, VK_PRESENT_MODE_MAILBOX_KHR, VK_PRESENT_MODE_FIFO_KHR};

        assertThat(Swapchain.choosePresentMode(todos, true)).isEqualTo(VK_PRESENT_MODE_FIFO_KHR);
    }

    @Test
    void semVsyncImediatoSeHouverDepoisMailboxDepoisFifo() {
        assertThat(Swapchain.choosePresentMode(new int[] {VK_PRESENT_MODE_FIFO_KHR, VK_PRESENT_MODE_MAILBOX_KHR,
            VK_PRESENT_MODE_IMMEDIATE_KHR}, false)).isEqualTo(VK_PRESENT_MODE_IMMEDIATE_KHR);
        assertThat(Swapchain.choosePresentMode(new int[] {VK_PRESENT_MODE_FIFO_KHR, VK_PRESENT_MODE_MAILBOX_KHR},
                false)).isEqualTo(VK_PRESENT_MODE_MAILBOX_KHR);
        // o FIFO existe em todo driver: sem outro, fica ele
        assertThat(Swapchain.choosePresentMode(new int[] {VK_PRESENT_MODE_FIFO_KHR}, false))
                .isEqualTo(VK_PRESENT_MODE_FIFO_KHR);
    }

    @Test
    void oNomeDoModoParaOConsole() {
        assertThat(Swapchain.presentModeName(VK_PRESENT_MODE_IMMEDIATE_KHR)).isEqualTo("imediato");
        assertThat(Swapchain.presentModeName(VK_PRESENT_MODE_MAILBOX_KHR)).isEqualTo("mailbox");
        assertThat(Swapchain.presentModeName(VK_PRESENT_MODE_FIFO_KHR)).isEqualTo("FIFO (vsync)");
        assertThat(Swapchain.presentModeName(99)).isEqualTo("modo 99");
    }
}
