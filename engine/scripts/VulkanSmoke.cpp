// Linux Vulkan 1.0 offscreen smoke test, independent of Android's WSI.
// The production vertex and fragment shaders run on the selected Vulkan ICD.
// Pixels are read back only here, never in the app.
#include "mre.h"
#include <vulkan/vulkan.h>
#include <algorithm>
#include <array>
#include <cstdint>
#include <cstring>
#include <cstdlib>
#include <fstream>
#include <iostream>
#include <string>
#include <vector>

namespace {
void check(bool ok, const char* why) {
    if (!ok) {
        std::cerr << "FAILED: " << why << '\n';
        std::exit(1);
    }
}
#define VK_OK(expr) do { VkResult result = (expr); if (result != VK_SUCCESS) { \
    std::cerr << "VkResult " << result << ' '; check(false, #expr); }} while (false)

using Push = std::array<float, 24>;
static_assert(sizeof(Push) == 96);
struct Pixel { uint8_t r, g, b, a; };
static_assert(sizeof(Pixel) == 4);
using Image = std::vector<Pixel>;
constexpr uint32_t width = 660;
constexpr uint32_t artHeight = 212;
constexpr uint32_t menuWidth = 488;
constexpr uint32_t menuHeight = 352;
constexpr uint32_t maxHeight = menuHeight;
constexpr uint32_t switchWidth = 168;
constexpr uint32_t switchHeight = 112;
constexpr uint32_t buttonHeight = 120;
constexpr uint32_t iconSize = buttonHeight;
constexpr uint32_t pillWidth = 264;
constexpr VkFormat rgba = VK_FORMAT_R8G8B8A8_UNORM;
constexpr VkDeviceSize bytes = width * maxHeight * sizeof(Pixel);

struct Offscreen {
    VkInstance instance{};
    VkPhysicalDevice gpu{};
    VkDevice device{};
    VkQueue queue{};
    uint32_t family{};
    VkCommandPool pool{};
    VkImage target{};
    VkImageView view{};
    VkBuffer readback{};
    VkDeviceMemory pixels{}, staging{};
    VkRenderPass pass{};
    VkFramebuffer framebuffer{};
    VkPipelineLayout layout{};
    VkPipeline pipeline{};
    VkImage artwork{};
    VkDeviceMemory artworkMemory{};
    VkImageView artworkView{};
    VkSampler sampler{};
    VkDescriptorSetLayout bindings{};
    VkDescriptorPool descriptors{};
    VkDescriptorSet material{};
    unsigned renders = 0;

    Offscreen() {
        VkInstanceCreateInfo ic{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
        VK_OK(vkCreateInstance(&ic, nullptr, &instance));
        uint32_t n = 0;
        VK_OK(vkEnumeratePhysicalDevices(instance, &n, nullptr));
        check(n > 0, "no Vulkan device, verify VK_DRIVER_FILES");
        std::vector<VkPhysicalDevice> devices(n);
        VK_OK(vkEnumeratePhysicalDevices(instance, &n, devices.data()));
        gpu = devices.front();
        VkPhysicalDeviceProperties props;
        vkGetPhysicalDeviceProperties(gpu, &props);
        std::cout << "Vulkan ICD: " << props.deviceName << std::endl;
        vkGetPhysicalDeviceQueueFamilyProperties(gpu, &n, nullptr);
        std::vector<VkQueueFamilyProperties> queues(n);
        vkGetPhysicalDeviceQueueFamilyProperties(gpu, &n, queues.data());
        while (family < n && !(queues[family].queueFlags & VK_QUEUE_GRAPHICS_BIT)) ++family;
        check(family < n, "no graphics queue");
        float priority = 1;
        VkDeviceQueueCreateInfo q{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
        q.queueFamilyIndex = family;
        q.queueCount = 1;
        q.pQueuePriorities = &priority;
        VkDeviceCreateInfo dc{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
        dc.queueCreateInfoCount = 1;
        dc.pQueueCreateInfos = &q;
        VK_OK(vkCreateDevice(gpu, &dc, nullptr, &device));
        vkGetDeviceQueue(device, family, 0, &queue);
        VkCommandPoolCreateInfo cp{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        cp.queueFamilyIndex = family;
        VK_OK(vkCreateCommandPool(device, &cp, nullptr, &pool));
        createTarget();
        createArtwork();
        createPipeline();
    }

    VkDeviceMemory allocate(VkMemoryRequirements req, VkMemoryPropertyFlags flags) {
        VkPhysicalDeviceMemoryProperties p;
        vkGetPhysicalDeviceMemoryProperties(gpu, &p);
        for (uint32_t i=0; i<p.memoryTypeCount; ++i) {
            if ((req.memoryTypeBits & (1u<<i)) && (p.memoryTypes[i].propertyFlags & flags) == flags) {
                VkMemoryAllocateInfo a{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
                a.allocationSize = req.size;
                a.memoryTypeIndex = i;
                VkDeviceMemory mem;
                VK_OK(vkAllocateMemory(device, &a, nullptr, &mem));
                return mem;
            }
        }
        check(false, "required memory type unavailable");
        return VK_NULL_HANDLE;
    }

    void createTarget() {
        VkImageCreateInfo image{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
        image.imageType = VK_IMAGE_TYPE_2D;
        image.format = rgba;
        image.extent = {width, maxHeight, 1};
        image.mipLevels = image.arrayLayers = 1;
        image.samples = VK_SAMPLE_COUNT_1_BIT;
        image.tiling = VK_IMAGE_TILING_OPTIMAL;
        image.usage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT;
        VK_OK(vkCreateImage(device, &image, nullptr, &target));
        VkMemoryRequirements req;
        vkGetImageMemoryRequirements(device, target, &req);
        pixels = allocate(req, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
        VK_OK(vkBindImageMemory(device, target, pixels, 0));
        VkImageViewCreateInfo iv{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
        iv.image = target;
        iv.format = rgba;
        iv.viewType = VK_IMAGE_VIEW_TYPE_2D;
        iv.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        VK_OK(vkCreateImageView(device, &iv, nullptr, &view));
        VkBufferCreateInfo buf{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO};
        buf.size = bytes;
        buf.usage = VK_BUFFER_USAGE_TRANSFER_DST_BIT | VK_BUFFER_USAGE_TRANSFER_SRC_BIT;
        VK_OK(vkCreateBuffer(device, &buf, nullptr, &readback));
        vkGetBufferMemoryRequirements(device, readback, &req);
        staging = allocate(req, VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
        VK_OK(vkBindBufferMemory(device, readback, staging, 0));

        VkAttachmentDescription color{};
        color.format = rgba;
        color.samples = VK_SAMPLE_COUNT_1_BIT;
        color.loadOp = VK_ATTACHMENT_LOAD_OP_CLEAR;
        color.storeOp = VK_ATTACHMENT_STORE_OP_STORE;
        color.stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
        color.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
        color.finalLayout = VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
        VkAttachmentReference ref{0, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};
        VkSubpassDescription subpass{};
        subpass.colorAttachmentCount = 1;
        subpass.pColorAttachments = &ref;
        VkSubpassDependency copy{0, VK_SUBPASS_EXTERNAL, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,
            VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT, VK_ACCESS_TRANSFER_READ_BIT, 0};
        VkRenderPassCreateInfo rp{VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO};
        rp.attachmentCount = rp.subpassCount = rp.dependencyCount = 1;
        rp.pAttachments = &color;
        rp.pSubpasses = &subpass;
        rp.pDependencies = &copy;
        VK_OK(vkCreateRenderPass(device, &rp, nullptr, &pass));
        VkFramebufferCreateInfo fb{VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO};
        fb.renderPass = pass;
        fb.attachmentCount = fb.layers = 1;
        fb.pAttachments = &view;
        fb.width = width;
        fb.height = maxHeight;
        VK_OK(vkCreateFramebuffer(device, &fb, nullptr, &framebuffer));
    }

    void createArtwork() {
        VkImageCreateInfo image{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
        image.imageType = VK_IMAGE_TYPE_2D;
        image.format = rgba;
        image.extent = {width, artHeight, 1};
        image.mipLevels = image.arrayLayers = 1;
        image.samples = VK_SAMPLE_COUNT_1_BIT;
        image.tiling = VK_IMAGE_TILING_OPTIMAL;
        image.usage = VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT;
        VK_OK(vkCreateImage(device, &image, nullptr, &artwork));
        VkMemoryRequirements req;
        vkGetImageMemoryRequirements(device, artwork, &req);
        artworkMemory = allocate(req, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
        VK_OK(vkBindImageMemory(device, artwork, artworkMemory, 0));
        VkImageViewCreateInfo iv{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
        iv.image = artwork;
        iv.format = rgba;
        iv.viewType = VK_IMAGE_VIEW_TYPE_2D;
        iv.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        VK_OK(vkCreateImageView(device, &iv, nullptr, &artworkView));
        VkSamplerCreateInfo si{VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO};
        si.magFilter = si.minFilter = VK_FILTER_LINEAR;
        si.addressModeU = si.addressModeV = si.addressModeW = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
        VK_OK(vkCreateSampler(device, &si, nullptr, &sampler));
        constexpr auto type = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
        VkDescriptorSetLayoutBinding binding{0, type, 1, VK_SHADER_STAGE_FRAGMENT_BIT, nullptr};
        VkDescriptorSetLayoutCreateInfo layoutInfo{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
        layoutInfo.bindingCount = 1;
        layoutInfo.pBindings = &binding;
        VK_OK(vkCreateDescriptorSetLayout(device, &layoutInfo, nullptr, &bindings));
        VkDescriptorPoolSize size{type, 1};
        VkDescriptorPoolCreateInfo poolInfo{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
        poolInfo.maxSets = poolInfo.poolSizeCount = 1;
        poolInfo.pPoolSizes = &size;
        VK_OK(vkCreateDescriptorPool(device, &poolInfo, nullptr, &descriptors));
        VkDescriptorSetAllocateInfo setInfo{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
        setInfo.descriptorPool = descriptors;
        setInfo.descriptorSetCount = 1;
        setInfo.pSetLayouts = &bindings;
        VK_OK(vkAllocateDescriptorSets(device, &setInfo, &material));
        VkDescriptorImageInfo tex{sampler, artworkView, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL};
        VkWriteDescriptorSet write{VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET};
        write.dstSet = material;
        write.descriptorCount = 1;
        write.descriptorType = type;
        write.pImageInfo = &tex;
        vkUpdateDescriptorSets(device, 1, &write, 0, nullptr);
    }

    VkShaderModule shader(const char* path) {
        std::ifstream file(path, std::ios::binary | std::ios::ate);
        const auto size = file.tellg();
        check(size > 0 && size%4 == 0, path);
        std::vector<uint32_t> data(size/4);
        file.seekg(0).read(reinterpret_cast<char*>(data.data()), size);
        check(file.good(), path);
        VkShaderModuleCreateInfo desc{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
        desc.codeSize = size;
        desc.pCode = data.data();
        VkShaderModule module;
        VK_OK(vkCreateShaderModule(device, &desc, nullptr, &module));
        return module;
    }

    void createPipeline() {
        VkPushConstantRange range{VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(Push)};
        VkPipelineLayoutCreateInfo li{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
        li.setLayoutCount = 1;
        li.pSetLayouts = &bindings;
        li.pushConstantRangeCount = 1;
        li.pPushConstantRanges = &range;
        VK_OK(vkCreatePipelineLayout(device, &li, nullptr, &layout));
        VkPipelineShaderStageCreateInfo stages[] = {
            {VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO, nullptr, 0,
                VK_SHADER_STAGE_VERTEX_BIT, shader("mre.vert.spv"), "main", nullptr},
            {VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO, nullptr, 0,
                VK_SHADER_STAGE_FRAGMENT_BIT, shader("mre.frag.spv"), "main", nullptr}
        };
        VkPipelineVertexInputStateCreateInfo vertex{VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
        VkPipelineInputAssemblyStateCreateInfo ia{VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO};
        ia.topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
        VkViewport vp{0, 0, width, maxHeight, 0, 1};
        VkRect2D scissor{{0,0}, {width,maxHeight}};
        VkPipelineViewportStateCreateInfo vs{VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO};
        vs.viewportCount = vs.scissorCount = 1;
        vs.pViewports = &vp;
        vs.pScissors = &scissor;
        VkPipelineRasterizationStateCreateInfo rs{VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO};
        rs.lineWidth = 1;
        VkPipelineMultisampleStateCreateInfo ms{VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO};
        ms.rasterizationSamples = VK_SAMPLE_COUNT_1_BIT;
        VkPipelineColorBlendAttachmentState color{};
        color.colorWriteMask = 15;
        VkPipelineColorBlendStateCreateInfo blend{VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO};
        blend.attachmentCount = 1;
        blend.pAttachments = &color;
        VkGraphicsPipelineCreateInfo gp{VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO};
        gp.stageCount = 2;
        gp.pStages = stages;
        gp.pVertexInputState = &vertex;
        gp.pInputAssemblyState = &ia;
        gp.pViewportState = &vs;
        gp.pRasterizationState = &rs;
        gp.pMultisampleState = &ms;
        gp.pColorBlendState = &blend;
        gp.layout = layout;
        gp.renderPass = pass;
        VK_OK(vkCreateGraphicsPipelines(device, VK_NULL_HANDLE, 1, &gp, nullptr, &pipeline));
        for (const auto& stage : stages) vkDestroyShaderModule(device, stage.module, nullptr);
    }

    VkCommandBuffer startCommands() {
        VkCommandBufferAllocateInfo a{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        a.commandPool = pool;
        a.commandBufferCount = 1;
        VkCommandBuffer cmd;
        VK_OK(vkAllocateCommandBuffers(device, &a, &cmd));
        VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        VK_OK(vkBeginCommandBuffer(cmd, &begin));
        return cmd;
    }

    void finishCommands(VkCommandBuffer cmd) {
        VK_OK(vkEndCommandBuffer(cmd));
        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.commandBufferCount = 1;
        submit.pCommandBuffers = &cmd;
        VK_OK(vkQueueSubmit(queue, 1, &submit, VK_NULL_HANDLE));
        VK_OK(vkQueueWaitIdle(queue));
        vkFreeCommandBuffers(device, pool, 1, &cmd);
    }

    // All submissions here are synchronous. Reuse the readback buffer as an
    // upload staging buffer and discard the previous texture on each upload.
    void upload(const Image& image) {
        check(image.size() == width * artHeight, "wrong bitmap size");
        void* mapped;
        VK_OK(vkMapMemory(device, staging, 0, bytes, 0, &mapped));
        std::memcpy(mapped, image.data(), image.size()*sizeof(Pixel));
        vkUnmapMemory(device, staging);
        const auto cmd = startCommands();
        VkImageMemoryBarrier barrier{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        barrier.srcQueueFamilyIndex = barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.image = artwork;
        barrier.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        barrier.dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        barrier.oldLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        barrier.newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT,
                             0, 0, nullptr, 0, nullptr, 1, &barrier);
        VkBufferImageCopy region{};
        region.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        region.imageExtent = {width, artHeight, 1};
        vkCmdCopyBufferToImage(cmd, readback, artwork, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region);
        barrier.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        barrier.dstAccessMask = VK_ACCESS_SHADER_READ_BIT;
        barrier.oldLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        barrier.newLayout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
        vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,
                             0, 0, nullptr, 0, nullptr, 1, &barrier);
        finishCommands(cmd);
    }

    Image draw(const Push& constants) {
        ++renders;
        const auto w = static_cast<uint32_t>(constants[0]);
        const auto h = static_cast<uint32_t>(constants[1]);
        check(w <= width && h <= maxHeight, "render target too small");
        const auto cmd = startCommands();
        VkClearValue clear{};
        VkRenderPassBeginInfo r{VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO};
        r.renderPass = pass;
        r.framebuffer = framebuffer;
        r.renderArea.extent = {width, maxHeight};
        r.clearValueCount = 1;
        r.pClearValues = &clear;
        vkCmdBeginRenderPass(cmd, &r, VK_SUBPASS_CONTENTS_INLINE);
        vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
        vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, layout, 0, 1, &material, 0, nullptr);
        vkCmdPushConstants(cmd, layout, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(constants), constants.data());
        vkCmdDraw(cmd, 3, 1, 0, 0);
        vkCmdEndRenderPass(cmd);
        VkBufferImageCopy region{};
        region.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        region.imageExtent = {width, h, 1};
        vkCmdCopyImageToBuffer(cmd, target, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, readback, 1, &region);
        VkMemoryBarrier barrier{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
        barrier.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        barrier.dstAccessMask = VK_ACCESS_HOST_READ_BIT;
        vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_HOST_BIT,
                             0, 1, &barrier, 0, nullptr, 0, nullptr);
        finishCommands(cmd);
        void* mapped;
        VK_OK(vkMapMemory(device, staging, 0, bytes, 0, &mapped));
        const auto* start = static_cast<Pixel*>(mapped);
        Image image(start, start + width*h);
        vkUnmapMemory(device, staging);
        for (const Pixel& p : image)
            check(std::max({p.r,p.g,p.b}) <= p.a, "output must be premultiplied");
        for (const auto i : {0u, w-1, width*(h-1), width*(h-1)+w-1})
            check(image[i].a == 0, "transparent corners");
        return image;
    }

    ~Offscreen() {
        vkDestroyPipeline(device, pipeline, nullptr);
        vkDestroyPipelineLayout(device, layout, nullptr);
        vkDestroyDescriptorPool(device, descriptors, nullptr);
        vkDestroyDescriptorSetLayout(device, bindings, nullptr);
        vkDestroySampler(device, sampler, nullptr);
        vkDestroyImageView(device, artworkView, nullptr);
        vkDestroyImage(device, artwork, nullptr);
        vkFreeMemory(device, artworkMemory, nullptr);
        vkDestroyFramebuffer(device, framebuffer, nullptr);
        vkDestroyRenderPass(device, pass, nullptr);
        vkDestroyImageView(device, view, nullptr);
        vkDestroyImage(device, target, nullptr);
        vkDestroyBuffer(device, readback, nullptr);
        vkFreeMemory(device, pixels, nullptr);
        vkFreeMemory(device, staging, nullptr);
        vkDestroyCommandPool(device, pool, nullptr);
        vkDestroyDevice(device, nullptr);
        vkDestroyInstance(instance, nullptr);
    }
};

// Compose the readback over a pale or charcoal test backdrop for inspection.
void capture(const Image& image, const std::string& name, bool dark = false,
             const Image* texture = nullptr, uint32_t w = width) {
    std::ofstream out(name, std::ios::binary);
    if (image.size()/width == switchHeight) w = switchWidth;
    out << "P6\n" << w << " " << image.size()/width << "\n255\n";
    const Pixel solid = dark ? Pixel{25,34,52,255} : Pixel{219,239,248,255};
    for (size_t i=0; i<image.size(); ++i) {
        if (i%width >= w) continue;
        const auto p = image[i];
        const auto y = ((i / width) * artHeight + artHeight/2) / (image.size()/width);
        const Pixel bg = texture ? texture->at(width*y + i%width) : solid;
        auto channel = [&](int fg, int back) { out.put(char(fg + (back*(255-p.a)+127)/255)); };
        channel(p.r,bg.r);
        channel(p.g,bg.g);
        channel(p.b,bg.b);
    }
    check(out.good(), "writing capture");
}

struct Control {
    mre::Engine engine;
    int kind;
    uint32_t buttonWidth;
    explicit Control(int k, uint32_t w = pillWidth) : kind(k), buttonWidth(w) {
        engine.reset(1, k == mre::Engine::Menu ? 0.f : .65f);
    }
    Push sample(float target, int phase, int frames, bool dark=false) {
        float f[mre::Engine::kFrameSize]{};
        for (int i=0; i<frames; ++i) engine.step(1.f/60,kind,target,phase,false,f);
        const bool toggle = kind == mre::Engine::Switch;
        const bool button = kind == mre::Engine::Button;
        const bool menu = kind == mre::Engine::Menu;
        return {float(menu ? menuWidth : button ? buttonWidth : toggle ? switchWidth : width),
                float(menu ? menuHeight : button ? buttonHeight : toggle ? switchHeight : kind == 0 ? 212 : 144),
                2.f, float(kind),
                // Match the six vec4s sent by packFrame with default optics.
                f[0], f[1], f[2], f[3], f[7], 0.f, f[6], f[7],
                f[8], f[31], float(dark), f[19], f[22], f[23], f[24], f[25]};
    }
};

int alphaPeak(const Image& image, int x, int y) {
    int peak=0;
    for (int i=-2;i<=2;++i)
        peak=std::max(peak,int(image.at(width*(y+i)+x).a));
    return peak;
}
// Both images have identical colored bands and horizontal rules. Only B has
// vertical white bars. A nonlocal sample can move these bars into pixels whose
// source texels, including all possible bilinear neighbors, did not change.
constexpr uint32_t period = 23;
Image pattern(bool verticalBars) {
    constexpr Pixel colors[] = {{20,95,204,255}, {5,154,169,255}, {118,68,184,255}, {223,74,102,255}};
    Image art(width*artHeight);
    for (uint32_t y=0;y<artHeight;++y)
        for (uint32_t x=0;x<width;++x) {
            const bool rule = y%31 < 3 || (verticalBars && x%period < 3);
            art[y*width+x] = rule ? Pixel{255,255,255,255} : colors[(x/89)%4];
        }
    return art;
}

// Test at 2 px/dp. Compact controls use a smaller crop of the same texture.
struct Lens { const char* name; float cx, cy, rx, ry; };
Lens lens(const Push& p) {
    if (p[3] == float(mre::Engine::Menu)) {
        const float x = 44.f + (p[0]*.5f - 60.f)*p[4];
        const float y = 44.f + (p[1]*.5f - 60.f)*p[4];
        return {"menu", p[0]-16.f-x, 16.f+y, std::min(x*p[18],p[0]*.5f-4.f),
                std::min(y*p[19],p[1]*.5f-4.f)};
    }
    if (p[3] == float(mre::Engine::Button))
        return {p[0] == iconSize ? "icon" : "button", p[0]*.5f + (p[16]-.5f)*8,
                p[1]*.5f - 2.4f*p[6], std::min((p[0]-32)*.5f*p[18],p[0]*.5f-7), 44*p[19]};
    if (p[3] == float(mre::Engine::Switch))
        return {"switch", 56 + 56*p[16], 56 - 2.4f*p[6], 36*p[18], 30*p[19]};
    if (p[3] == float(mre::Engine::Navigation))
        return {"nav", 10 + p[16]*(width-20), 106, (width-20)*p[18]*.5f, 68*p[19]};
    return {"slider", 72 + p[16]*(width-144), 72 - 3.3f*p[6], 54*p[18], 36*p[19]};
}

void verifyDisplacement(const Image& a, const Image& b, const Push& pc) {
    const auto [name,cx,cy,rx,ry] = lens(pc);
    unsigned displaced = 0, leaked = 0;
    for (size_t i=0; i<a.size(); ++i) {
        const int change = std::max({std::abs(a[i].r-b[i].r), std::abs(a[i].g-b[i].g),
                                     std::abs(a[i].b-b[i].b), std::abs(a[i].a-b[i].a)});
        const auto x = i%width;
        const auto dx = std::abs(x+.5f-cx), dy = std::abs(i/width+.5f-cy);
        if (dx > rx+2 || dy > ry+2) leaked += change > 1;
        // Ignore the bars and a two-pixel guard on both sides. Pure alpha
        // compositing or sampling the same UV cannot pass this assertion.
        if (x%period >= 5 && x%period < period-2 && change >= 12) ++displaced;
    }
    std::cout << name << ": " << displaced
              << " nonlocal samples, " << leaked << " changed outside lens bounds" << std::endl;
    check(displaced > 30, "no measurable backdrop displacement");
    check(leaked == 0, "backdrop leaks outside the lens");
}

int difference(Pixel a, Pixel b) {
    return std::max({std::abs(a.r-b.r), std::abs(a.g-b.g), std::abs(a.b-b.b)});
}

// Apply one control at a time to an identical, stationary held pose. The
// slider fill also bends, so sample the clear interior above its track.
void verifyOptics(Offscreen& renderer, const Image& grid, Push held, Push moving) {
    const auto pose = lens(held);
    const std::string name = pose.name;
    const bool toggle = held[3] == float(mre::Engine::Switch);
    const bool menu = held[3] == float(mre::Engine::Menu);
    auto sweep = [&](float refraction, float magnification) {
        auto p = held;
        p[9] = magnification - 1.f;
        p[11] = p[8] * refraction;
        return renderer.draw(p);
    };
    const auto flat = sweep(0,0);
    const auto bevel = sweep(1.5f,0);
    const auto zoom = sweep(0,1.5f);
    capture(flat,name+"-flat.ppm",false,&grid,uint32_t(held[0]));
    capture(bevel,name+"-bevel.ppm",false,&grid,uint32_t(held[0]));
    capture(zoom,name+"-zoom.ppm",false,&grid,uint32_t(held[0]));
    unsigned magnified = 0, refracted = 0;
    for (size_t i=0; i<flat.size(); ++i) {
        const float dx = std::abs(i%width + .5f - pose.cx);
        const float dy = pose.cy - (i/width + .5f);
        if (toggle ? (dx < 15 && std::abs(dy) < 12) : (dx < 25 && dy > 13 && dy < 20)) {
            check(difference(flat[i],bevel[i]) < 3, "refraction changed the clear center");
            magnified += difference(flat[i],zoom[i]) >= 20;
        }
        // The tall menu's side bevel crosses the grid's vertical rules.
        if (menu ? (std::abs(dy) < 30 && dx > pose.rx-12 && dx < pose.rx-2) :
                   (dx < 20 && dy > pose.ry-12 && dy < pose.ry-2))
            refracted += difference(flat[i],bevel[i]) >= 20;
    }
    check(magnified > 8, "magnification did not change central samples");
    check(refracted > 8, "refraction did not change edge samples");

    // Change only the dispersion coefficient for the very same frame.
    check(held[12] == 0 && moving[12] > 0, "dispersion must follow motion");
    moving[22] = held[22];
    moving[23] = held[23];
    moving[12] *= 1.5f;
    const auto prism = renderer.draw(moving);
    moving[12] = 0;
    const auto clear = renderer.draw(moving);
    capture(prism,name+"-prism.ppm",false,&grid,uint32_t(held[0]));
    unsigned separated = 0;
    for (size_t i=0; i<prism.size(); ++i) {
        check(prism[i].a == clear[i].a, "dispersion changed coverage");
        const int red = prism[i].r - clear[i].r;
        const int blue = prism[i].b - clear[i].b;
        separated += std::abs(red - blue) >= 20;
    }
    check(separated > 15, "motion prism did not separate red and blue");
    std::cout << name << ": " << magnified << " center, "
              << refracted << " bevel, " << separated << " prism pixels" << std::endl;
}

void verifyButton(Offscreen& renderer, const Image& bands, const Image& grid, uint32_t w) {
    using E = mre::Engine;
    Control button(E::Button,w);
    const auto center = width*(buttonHeight/2) + w/2;
    const auto idle = button.sample(.5f,E::Release,1);
    const auto rest = renderer.draw(idle);
    const auto dark = renderer.draw(button.sample(.5f,E::Release,1,true));
    check(rest[center].a >= 125 && rest[center].a <= 130 && rest[center].r == rest[center].b,
          "neutral translucent button");
    check(dark[center].a > 140 && dark[center].a < 165 && dark[center].r < 20, "dark button backing");
    check(rest[width*(buttonHeight/2)].a == 0, "no track outside button");

    // Even a dead-center tap expands the aperture and separates the channels.
    const auto pulse = button.sample(.5f,E::Tap,2);
    auto hold = button.sample(.5f,E::Drag,60);
    const auto pressed = renderer.draw(hold);
    const std::string name = lens(hold).name;
    capture(rest,name+"-rest.ppm",false,nullptr,w);
    capture(pressed,name+"-held.ppm",false,nullptr,w);
    check(alphaPeak(pressed,w/2,9) > alphaPeak(rest,w/2,9) + 80, "press must lift the rim");
    const auto release = button.sample(.5f,E::Release,120);
    const auto settled = renderer.draw(release);
    check(release[12] == 0 && !std::memcmp(rest.data(),settled.data(),settled.size()*sizeof(Pixel)),
          "release must restore idle pixels without color bleed");

    hold[22] = float(w)/width;
    hold[23] = 1;
    renderer.upload(bands);
    const auto smooth = renderer.draw(hold);
    renderer.upload(grid);
    const auto ruled = renderer.draw(hold);
    capture(ruled,name+"-grid.ppm",false,&grid,w);
    verifyDisplacement(smooth,ruled,hold);
    verifyOptics(renderer,grid,hold,pulse);
}

// A screen-wide composer should magnify locally. Sampling proportional to
// the width would pull pixels more than 50 px from their original positions.
void verifyWideGlass(Offscreen& renderer) {
    using E = mre::Engine;
    Control header(E::Button,width);
    Image text(width*artHeight,Pixel{255,255,255,255});
    for (uint32_t y=0; y<artHeight; ++y) {
        for (uint32_t x=0; x<width; ++x) {
            if ((x >= 568 && x <= 608) || (x<440 && x%7<3)) text[y*width+x] = Pixel{9,9,9,255};
        }
    }
    renderer.upload(text);
    auto state = header.sample(.5f,E::Release,1);
    state[22] = state[23] = 1.f;
    state[9] = -1.f;
    const auto flat = renderer.draw(state);
    state[9] = .5f;
    const auto zoom = renderer.draw(state);
    const size_t at = width*buttonHeight/2;
    check(difference(flat[at+600], zoom[at+600]) < 2, "excessive field shift in a wide lens");
    check(difference(flat[at+600], flat[at+546]) > 75, "missing contrast in wide lens probe");

    // Even at maximum bend and split, a fast flick cannot drag the clear
    // center when the magnification control is zero.
    state[9] = -1.f;
    state[7] = state[13] = 1.f;
    state[11] = state[12] = 1.5f;
    const auto moving = renderer.draw(state);
    for (size_t x=240; x<420; ++x)
        check(difference(flat[at+x],moving[at+x]) < 2, "moving rim shifted central type");
}
void verifyMenu(Offscreen& renderer, const Image& bands, const Image& grid) {
    using E = mre::Engine;
    Control menu(E::Menu);
    auto inspect = [&](const Push& pc, const char* file) {
        const auto pose = lens(pc);
        const auto pixels = renderer.draw(pc);
        capture(pixels,file,pc[14] != 0,nullptr,menuWidth);
        // Measure the four visible lips, ignoring the softer drop shadow.
        int l = menuWidth, t = int(pc[1]), r = 0, b = 0;
        for (size_t i=0; i<pixels.size(); ++i) {
            if (pixels[i].a < 120) continue;
            const int x = int(i%width), y = int(i/width);
            l = std::min(l,x); r = std::max(r,x+1);
            t = std::min(t,y); b = std::max(b,y+1);
        }
        check(std::abs(l - (pose.cx-pose.rx)) < 3 && std::abs(r - (pose.cx+pose.rx)) < 3 &&
              std::abs(t - (pose.cy-pose.ry)) < 3 && std::abs(b - (pose.cy+pose.ry)) < 3,
              "menu must grow from the top-right trigger with its own scale");
        return pixels;
    };
    const auto closed = inspect(menu.sample(0,E::Release,1),"menu-trigger.ppm");
    check(closed[60*width+428].a > 150 && closed[20*width+388].a < 10 &&
          closed[176*width+244].a == 0, "menu must start as a round 44dp button");
    auto opening = menu.sample(1,E::Release,4);
    inspect(opening,"menu-opening.ppm");
    const auto reversing = menu.sample(0,E::Release,3);
    inspect(reversing,"menu-reversing.ppm");
    check(opening[7] > 0 && reversing[7] < 0 && reversing[4] < opening[4] &&
          opening[6] > 0 && reversing[12] > 0, "menu must reverse its travel and prism");
    const auto returned = renderer.draw(menu.sample(0,E::Release,120));
    check(!std::memcmp(returned.data(),closed.data(),closed.size()*sizeof(Pixel)),
          "menu reversal left residual pixels");

    auto open = menu.sample(1,E::Release,120);
    const auto panel = inspect(open,"menu-open.ppm");
    const auto dark = inspect(menu.sample(1,E::Release,1,true),"menu-dark.ppm");
    const auto center = 176*width + 244;
    check(panel[center].a >= 163 && panel[center].a <= 169 && panel[center].r == panel[center].b,
          "menu backing must remain neutral and translucent");
    check(dark[center].a > 170 && dark[center].a < 185 && dark[center].r < 20,
          "menu must adapt to dark mode");
    check(panel[16*width+16].a == 0 && panel[40*width+40].a > 120 && panel[176*width+20].a < 120,
          "menu must have rounded 24dp corners and a clear rim");
    auto compact = open;
    compact[1] -= 96.f;
    inspect(compact,"menu-compact.ppm");

    open[22] = float(menuWidth)/width;
    open[23] = 1;
    renderer.upload(bands);
    const auto smooth = renderer.draw(open);
    renderer.upload(grid);
    const auto ruled = renderer.draw(open);
    capture(ruled,"menu-grid.ppm",false,&grid,menuWidth);
    verifyDisplacement(smooth,ruled,open);
    verifyOptics(renderer,grid,open,opening);
}
} // namespace

int main() {
    Offscreen renderer;
    const auto bands = pattern(false), grid = pattern(true);
    renderer.upload(bands);
    using E=mre::Engine;
    Control nav(E::Navigation), slider(E::Slider), toggle(E::Switch);
    const auto rest = renderer.draw(nav.sample(1, E::Release, 1));
    auto navPush = nav.sample(1, E::Drag, 60);
    const auto held = renderer.draw(navPush);
    capture(rest, "nav-rest.ppm");
    capture(held, "nav-held.ppm");
    check(rest[106*width+330].a > 100, "navigation rail at center");
    // At 2x density the 68 dp rail spans [38,174]. The lifted 75.4 dp
    // lens reaches y=31 and y=181 while the outer shoulders remain steady.
    for (int y : {31,181}) {
        check(alphaPeak(held,330,y) > alphaPeak(rest,330,y) + 60, "both lens lips must lift");
        check(alphaPeak(held,125,y) < 38, "only the selected section should lift");
    }
    const auto moving = nav.sample(1.7f, E::Drag, 2);
    check(moving[12] > 0, "motion activates dispersion");
    capture(renderer.draw(moving), "nav-moving.ppm");
    const auto dark = renderer.draw(nav.sample(2, E::Release, 120, true));
    capture(dark, "nav-dark.ppm", true);
    check(dark[106*width+330].r + 80 < rest[106*width+330].r, "dark rail");
    const auto idle = renderer.draw(slider.sample(.65f,E::Release,1));
    auto sliderPush = slider.sample(.9f,E::Drag,60);
    const auto high = renderer.draw(sliderPush);
    capture(idle, "slider-rest.ppm");
    capture(high, "slider-held.ppm");
    const auto fill = idle[72*width+120];
    check(fill.b > 180 && fill.r < 80 && fill.a > 240, "blue slider fill");
    check(idle[72*width+475].a < 80 && high[72*width+475].a > 220, "slider follows touch");
    // Slider lens centers are 72 + value*516. Check both a moving outline
    // and an untouched clear patch of the interior above the track.
    check(alphaPeak(idle,407,36)>85 && alphaPeak(idle,407,54)<12, "clear slider lens and bright rim");
    check(alphaPeak(high,536,25)>85 && alphaPeak(high,407,36)<12, "thumb moves and expands");
    const auto off = renderer.draw(toggle.sample(0,E::Release,60));
    const auto on = renderer.draw(toggle.sample(1,E::Release,60));
    auto switchPush = toggle.sample(.5f,E::Drag,60);
    const auto halfway = renderer.draw(switchPush);
    capture(off,"switch-off.ppm");
    capture(on,"switch-on.ppm");
    capture(halfway,"switch-held.ppm");
    // Probe the exposed rail and the center of each resting thumb.
    const auto gray = off[56*width+112], blue = on[56*width+56];
    check(gray.a > 220 && gray.r > 130 && gray.b-gray.r < 40, "off rail is neutral");
    check(blue.a > 240 && blue.r < 40 && blue.b > 235, "on rail is blue");
    check(off[56*width+56].a < 120 && on[56*width+112].a < 120, "switch transmits through thumb");
    check(alphaPeak(halfway,84,18)>85 && alphaPeak(off,84,18)<20, "switch expands on hold");
    // Bind the same opaque artwork to all controls at 1:1 horizontal scale.
    navPush[22] = navPush[23] = sliderPush[22] = sliderPush[23] = 1;
    switchPush[22] = float(switchWidth)/width;
    switchPush[23] = 1;
    const auto navBands = renderer.draw(navPush);
    const auto sliderBands = renderer.draw(sliderPush);
    const auto switchBands = renderer.draw(switchPush);
    renderer.upload(grid);
    const auto navGrid = renderer.draw(navPush);
    const auto sliderGrid = renderer.draw(sliderPush);
    const auto switchGrid = renderer.draw(switchPush);
    capture(navGrid, "nav-grid.ppm", false, &grid);
    capture(sliderGrid, "slider-grid.ppm", false, &grid);
    capture(switchGrid, "switch-grid.ppm", false, &grid);
    capture(held, "nav-disabled.ppm", false, &grid);
    capture(high, "slider-disabled.ppm", false, &grid);
    verifyDisplacement(navBands, navGrid, navPush);
    verifyDisplacement(sliderBands, sliderGrid, sliderPush);
    verifyDisplacement(switchBands, switchGrid, switchPush);
    verifyOptics(renderer,grid,navPush,moving);
    verifyOptics(renderer,grid,sliderPush,slider.sample(.3f,E::Drag,2));
    verifyOptics(renderer,grid,switchPush,toggle.sample(1,E::Drag,2));
    verifyButton(renderer,bands,grid,pillWidth);
    verifyButton(renderer,bands,grid,iconSize);
    verifyMenu(renderer,bands,grid);
    verifyWideGlass(renderer);
    std::cout << "PASS: " << renderer.renders
              << " offscreen frames, alpha, motion, projection and independent optics\n";
}
