// Linux Vulkan 1.0 offscreen smoke test, independent of Android's WSI.
// The production vertex and fragment shaders run on the selected Vulkan ICD.
// Pixels are read back only here, never in the app.
#include "mre.h"
#include <vulkan/vulkan.h>
#include <algorithm>
#include <array>
#include <cstdint>
#include <cstdlib>
#include <fstream>
#include <iostream>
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

using Push = std::array<float, 20>;
struct Pixel { uint8_t r, g, b, a; };
static_assert(sizeof(Pixel) == 4);
using Image = std::vector<Pixel>;
constexpr uint32_t width = 660;
constexpr uint32_t maxHeight = 212;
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
        buf.usage = VK_BUFFER_USAGE_TRANSFER_DST_BIT;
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

    Image draw(const Push& constants) {
        const auto h = static_cast<uint32_t>(constants[1]);
        check(h <= maxHeight, "render target too small");
        VkCommandBufferAllocateInfo a{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        a.commandPool = pool;
        a.commandBufferCount = 1;
        VkCommandBuffer cmd;
        VK_OK(vkAllocateCommandBuffers(device, &a, &cmd));
        VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        VK_OK(vkBeginCommandBuffer(cmd, &begin));
        VkClearValue clear{};
        VkRenderPassBeginInfo r{VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO};
        r.renderPass = pass;
        r.framebuffer = framebuffer;
        r.renderArea.extent = {width, maxHeight};
        r.clearValueCount = 1;
        r.pClearValues = &clear;
        vkCmdBeginRenderPass(cmd, &r, VK_SUBPASS_CONTENTS_INLINE);
        vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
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
        VK_OK(vkEndCommandBuffer(cmd));
        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.commandBufferCount = 1;
        submit.pCommandBuffers = &cmd;
        VK_OK(vkQueueSubmit(queue, 1, &submit, VK_NULL_HANDLE));
        VK_OK(vkQueueWaitIdle(queue));
        vkFreeCommandBuffers(device, pool, 1, &cmd);
        void* mapped;
        VK_OK(vkMapMemory(device, staging, 0, bytes, 0, &mapped));
        const auto* start = static_cast<Pixel*>(mapped);
        Image image(start, start + width*h);
        vkUnmapMemory(device, staging);
        for (const Pixel& p : image)
            check(std::max({p.r,p.g,p.b}) <= p.a, "output must be premultiplied");
        for (const auto i : {0u, width-1, width*(h-1), width*h-1})
            check(image[i].a == 0, "transparent corners");
        return image;
    }

    ~Offscreen() {
        vkDestroyPipeline(device, pipeline, nullptr);
        vkDestroyPipelineLayout(device, layout, nullptr);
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
void capture(const Image& image, const char* name, bool dark = false) {
    std::ofstream out(name, std::ios::binary);
    out << "P6\n" << width << " " << image.size()/width << "\n255\n";
    const Pixel bg = dark ? Pixel{25,34,52,255} : Pixel{219,239,248,255};
    for (Pixel p : image) {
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
    explicit Control(int k) : kind(k) { engine.reset(1, .65f); }
    Push sample(float target, int phase, int frames, bool dark=false) {
        float f[mre::Engine::kFrameSize]{};
        for (int i=0; i<frames; ++i) engine.step(1.f/60,kind,target,phase,false,f);
        return {width, kind == 0 ? 212.f : 144.f, 2.f, float(kind),
                f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7],
                f[8], f[31], float(dark), f[19], f[22], f[23], f[24], f[25]};
    }
};

int alphaPeak(const Image& image, int x, int y) {
    int peak=0;
    for (int i=-2;i<=2;++i)
        peak=std::max(peak,int(image.at(width*(y+i)+x).a));
    return peak;
}
} // namespace

int main() {
    Offscreen renderer;
    using E=mre::Engine;
    Control nav(E::Navigation), slider(E::Slider);
    const auto rest = renderer.draw(nav.sample(1, E::Release, 1));
    const auto held = renderer.draw(nav.sample(1, E::Drag, 60));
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
    const auto high = renderer.draw(slider.sample(.9f,E::Drag,60));
    capture(idle, "slider-rest.ppm");
    capture(high, "slider-held.ppm");
    const auto fill = idle[72*width+120];
    check(fill.b > 180 && fill.r < 80 && fill.a > 240, "blue slider fill");
    check(idle[72*width+475].a < 80 && high[72*width+475].a > 220, "slider follows touch");
    // Slider lens centers are 72 + value*516. Check both a moving outline
    // and an untouched clear patch of the interior above the track.
    check(alphaPeak(idle,407,36)>85 && alphaPeak(idle,407,54)<12, "clear slider lens and bright rim");
    check(alphaPeak(high,536,25)>85 && alphaPeak(high,407,36)<12, "thumb moves and expands");
    std::cout << "PASS: six offscreen frames, alpha, nav lift, motion, dark rail, slider fill and thumb\n";
}
