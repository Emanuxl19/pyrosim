package io.github.emanuxl19.pyrosim.vulkan;

import static io.github.emanuxl19.pyrosim.vulkan.Vk.check;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK13.*;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;

/**
 * Desenha o {@link OverlayBatch} por cima do terreno, no mesmo passe de desenho: triângulos 2D com transparência,
 * sem teste de profundidade, amostrando o {@link FontAtlas} numa imagem de um canal. Cada quadro em andamento tem o
 * próprio buffer de vértices, visível ao host.
 */
final class OverlayRenderer implements AutoCloseable {

    /** 20 mil retângulos ou letras por quadro. */
    private static final int MAX_VERTICES = 120_000;
    private static final int VERTEX_BYTES = OverlayBatch.FLOATS_PER_VERTEX * Float.BYTES;

    private final VulkanContext ctx;
    private final long[] atlas;
    private final long sampler;
    private final long descriptorSetLayout;
    private final long pipelineLayout;
    private final long descriptorPool;
    private final long descriptorSet;
    private final long pipeline;
    private final DeviceBuffer[] vertices;
    private final int[] counts;

    OverlayRenderer(VulkanContext ctx, FontAtlas font, int colorFormat, int framesInFlight) {
        this.ctx = ctx;
        this.atlas = uploadAtlas(ctx, font);
        this.sampler = createSampler();
        this.descriptorSetLayout = createDescriptorSetLayout();
        this.pipelineLayout = createPipelineLayout();
        this.descriptorPool = createDescriptorPool();
        this.descriptorSet = createDescriptorSet();
        this.pipeline = createPipeline(colorFormat);
        this.vertices = new DeviceBuffer[framesInFlight];
        this.counts = new int[framesInFlight];
        int hostMemory = VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
        for (int i = 0; i < framesInFlight; i++) {
            vertices[i] = ctx.createBuffer((long) MAX_VERTICES * VERTEX_BYTES, VK_BUFFER_USAGE_VERTEX_BUFFER_BIT,
                    hostMemory);
        }
    }

    /** Copia o lote para o buffer do quadro; o que passar de {@value #MAX_VERTICES} vértices fica de fora. */
    void upload(int frame, OverlayBatch batch) {
        if (batch == null) {
            counts[frame] = 0;
            return;
        }
        var target = MemoryUtil.memFloatBuffer(vertices[frame].mapped(), MAX_VERTICES * OverlayBatch.FLOATS_PER_VERTEX);
        counts[frame] = batch.writeTo(target, MAX_VERTICES);
    }

    /** Grava o desenho do lote do quadro; chamar dentro do passe de desenho, depois do terreno. */
    void record(MemoryStack stack, VkCommandBuffer cmd, int frame, int width, int height) {
        if (counts[frame] == 0) {
            return;
        }
        vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
        vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineLayout, 0, stack.longs(descriptorSet),
                null);
        vkCmdBindVertexBuffers(cmd, 0, stack.longs(vertices[frame].handle()), stack.longs(0));
        vkCmdPushConstants(cmd, pipelineLayout, VK_SHADER_STAGE_VERTEX_BIT, 0, stack.floats(width, height));
        vkCmdDraw(cmd, counts[frame], 1, 0, 0);
    }

    /** Imagem R8 do atlas na memória da GPU, pronta para o shader ler: {imagem, memória, view}. */
    private static long[] uploadAtlas(VulkanContext ctx, FontAtlas font) {
        byte[] pixels = font.pixels();
        long atlas = ctx.openingStart();
        DeviceBuffer staging = ctx.createBuffer(pixels.length, VK_BUFFER_USAGE_TRANSFER_SRC_BIT,
                VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
        MemoryUtil.memByteBuffer(staging.mapped(), pixels.length).put(0, pixels);
        long[] image = ctx.createImage(FontAtlas.WIDTH, FontAtlas.HEIGHT, VK_FORMAT_R8_UNORM,
                VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_SAMPLED_BIT, VK_IMAGE_ASPECT_COLOR_BIT);
        ctx.submitNow(cmd -> {
            try (MemoryStack stack = stackPush()) {
                transition(stack, cmd, image[0], VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                        0, VK_ACCESS_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,
                        VK_PIPELINE_STAGE_TRANSFER_BIT);
                VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack);
                region.get(0).imageSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
                region.get(0).imageExtent().set(FontAtlas.WIDTH, FontAtlas.HEIGHT, 1);
                vkCmdCopyBufferToImage(cmd, staging.handle(), image[0], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
                transition(stack, cmd, image[0], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                        VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK_ACCESS_TRANSFER_WRITE_BIT,
                        VK_ACCESS_SHADER_READ_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT,
                        VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT);
            }
        });
        staging.destroy(ctx);
        ctx.openingAdd("atlas", atlas);
        return image;
    }

    private static void transition(MemoryStack stack, VkCommandBuffer cmd, long image, int oldLayout, int newLayout,
                                   int srcAccess, int dstAccess, int srcStage, int dstStage) {
        VkImageMemoryBarrier.Buffer barrier = VkImageMemoryBarrier.calloc(1, stack);
        barrier.get(0).sType$Default()
                .oldLayout(oldLayout)
                .newLayout(newLayout)
                .srcAccessMask(srcAccess)
                .dstAccessMask(dstAccess)
                .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .image(image);
        barrier.get(0).subresourceRange().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).levelCount(1).layerCount(1);
        vkCmdPipelineBarrier(cmd, srcStage, dstStage, 0, null, null, barrier);
    }

    private long createSampler() {
        try (MemoryStack stack = stackPush()) {
            VkSamplerCreateInfo info = VkSamplerCreateInfo.calloc(stack).sType$Default()
                    .magFilter(VK_FILTER_LINEAR)
                    .minFilter(VK_FILTER_LINEAR)
                    .mipmapMode(VK_SAMPLER_MIPMAP_MODE_NEAREST)
                    .addressModeU(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE)
                    .addressModeV(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE)
                    .addressModeW(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE)
                    .maxLod(0f);
            LongBuffer pSampler = stack.mallocLong(1);
            check(vkCreateSampler(ctx.device, info, null, pSampler), "vkCreateSampler");
            return pSampler.get(0);
        }
    }

    private long createDescriptorSetLayout() {
        try (MemoryStack stack = stackPush()) {
            VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(1, stack);
            bindings.get(0).binding(0)
                    .descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER)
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
            VkPushConstantRange.Buffer push = VkPushConstantRange.calloc(1, stack);
            push.get(0).stageFlags(VK_SHADER_STAGE_VERTEX_BIT).offset(0).size(2 * Float.BYTES);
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
            VkDescriptorPoolSize.Buffer sizes = VkDescriptorPoolSize.calloc(1, stack);
            sizes.get(0).type(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(1);
            VkDescriptorPoolCreateInfo info = VkDescriptorPoolCreateInfo.calloc(stack).sType$Default()
                    .maxSets(1)
                    .pPoolSizes(sizes);
            LongBuffer pPool = stack.mallocLong(1);
            check(vkCreateDescriptorPool(ctx.device, info, null, pPool), "vkCreateDescriptorPool");
            return pPool.get(0);
        }
    }

    private long createDescriptorSet() {
        try (MemoryStack stack = stackPush()) {
            VkDescriptorSetAllocateInfo allocate = VkDescriptorSetAllocateInfo.calloc(stack).sType$Default()
                    .descriptorPool(descriptorPool)
                    .pSetLayouts(stack.longs(descriptorSetLayout));
            LongBuffer pSet = stack.mallocLong(1);
            check(vkAllocateDescriptorSets(ctx.device, allocate, pSet), "vkAllocateDescriptorSets");
            long set = pSet.get(0);
            VkDescriptorImageInfo.Buffer image = VkDescriptorImageInfo.calloc(1, stack);
            image.get(0).sampler(sampler).imageView(atlas[2]).imageLayout(VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
            VkWriteDescriptorSet.Buffer write = VkWriteDescriptorSet.calloc(1, stack);
            write.get(0).sType$Default().dstSet(set).dstBinding(0).descriptorCount(1)
                    .descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).pImageInfo(image);
            vkUpdateDescriptorSets(ctx.device, write, null);
            return set;
        }
    }

    private long createPipeline(int colorFormat) {
        try (MemoryStack stack = stackPush()) {
            long shaders = ctx.openingStart();
            ByteBuffer vertexSpirv = ShaderCompiler.compileResource("shaders/overlay.vert", ctx.shaderCache());
            ByteBuffer fragmentSpirv = ShaderCompiler.compileResource("shaders/overlay.frag", ctx.shaderCache());
            ctx.openingAdd("shaderc", shaders);
            long modules = ctx.openingStart();
            long vertexModule = createShaderModule(stack, vertexSpirv);
            long fragmentModule = createShaderModule(stack, fragmentSpirv);
            ctx.openingAdd("modulos", modules);
            VkPipelineShaderStageCreateInfo.Buffer stages = VkPipelineShaderStageCreateInfo.calloc(2, stack);
            stages.get(0).sType$Default().stage(VK_SHADER_STAGE_VERTEX_BIT).module(vertexModule).pName(stack.UTF8("main"));
            stages.get(1).sType$Default().stage(VK_SHADER_STAGE_FRAGMENT_BIT).module(fragmentModule).pName(stack.UTF8("main"));

            VkVertexInputBindingDescription.Buffer binding = VkVertexInputBindingDescription.calloc(1, stack);
            binding.get(0).binding(0).stride(VERTEX_BYTES).inputRate(VK_VERTEX_INPUT_RATE_VERTEX);
            // posição (2), coordenada no atlas (2) e cor RGBA (4)
            VkVertexInputAttributeDescription.Buffer attributes = VkVertexInputAttributeDescription.calloc(3, stack);
            attributes.get(0).location(0).binding(0).format(VK_FORMAT_R32G32_SFLOAT).offset(0);
            attributes.get(1).location(1).binding(0).format(VK_FORMAT_R32G32_SFLOAT).offset(2 * Float.BYTES);
            attributes.get(2).location(2).binding(0).format(VK_FORMAT_R32G32B32A32_SFLOAT).offset(4 * Float.BYTES);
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
            // por cima de tudo: sem teste nem escrita de profundidade
            VkPipelineDepthStencilStateCreateInfo depth = VkPipelineDepthStencilStateCreateInfo.calloc(stack)
                    .sType$Default()
                    .depthTestEnable(false)
                    .depthWriteEnable(false);
            VkPipelineColorBlendAttachmentState.Buffer blendAttachment = VkPipelineColorBlendAttachmentState.calloc(1, stack);
            blendAttachment.get(0)
                    .blendEnable(true)
                    .srcColorBlendFactor(VK_BLEND_FACTOR_SRC_ALPHA)
                    .dstColorBlendFactor(VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA)
                    .colorBlendOp(VK_BLEND_OP_ADD)
                    .srcAlphaBlendFactor(VK_BLEND_FACTOR_ONE)
                    .dstAlphaBlendFactor(VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA)
                    .alphaBlendOp(VK_BLEND_OP_ADD)
                    .colorWriteMask(VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT
                            | VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT);
            VkPipelineColorBlendStateCreateInfo blend = VkPipelineColorBlendStateCreateInfo.calloc(stack)
                    .sType$Default()
                    .pAttachments(blendAttachment);
            VkPipelineDynamicStateCreateInfo dynamic = VkPipelineDynamicStateCreateInfo.calloc(stack)
                    .sType$Default()
                    .pDynamicStates(stack.ints(VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR));
            // o passe do terreno tem profundidade: o pipeline declara o mesmo formato, mesmo sem usar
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

    @Override
    public void close() {
        for (DeviceBuffer buffer : vertices) {
            buffer.destroy(ctx);
        }
        vkDestroyPipeline(ctx.device, pipeline, null);
        vkDestroyPipelineLayout(ctx.device, pipelineLayout, null);
        vkDestroyDescriptorPool(ctx.device, descriptorPool, null);
        vkDestroyDescriptorSetLayout(ctx.device, descriptorSetLayout, null);
        vkDestroySampler(ctx.device, sampler, null);
        vkDestroyImageView(ctx.device, atlas[2], null);
        vkDestroyImage(ctx.device, atlas[0], null);
        ctx.freeMemory(atlas[1]);
    }
}
