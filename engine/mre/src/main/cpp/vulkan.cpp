// Phase 02. The owner serializes creation, drawing and disposal on its render
// thread. No View, SurfaceTexture or JNI local reference is retained here.
#define VK_USE_PLATFORM_ANDROID_KHR 1
#include <android/native_window.h>
#include <android/log.h>
#include <vulkan/vulkan.h>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <new>
#include <vector>
#include "mre_shaders.h"

namespace mre {
namespace {
constexpr uint32_t kPushBytes = 20 * sizeof(float);
constexpr uint64_t kWaitNs = 250'000'000; // Never block the render thread indefinitely on acquire.
constexpr uint32_t kSlots = 2;

template<typename T>
T info(VkStructureType type) {
    T result{};
    result.sType = type;
    return result;
}

bool ok(VkResult result, const char* stage) {
    if (result == VK_SUCCESS) return true;
    __android_log_print(ANDROID_LOG_WARN, "MRE", "%s failed (%d)", stage, int(result));
    return false;
}

bool surfaceFormat(VkPhysicalDevice gpu, VkSurfaceKHR surface, VkSurfaceFormatKHR& chosen) {
    uint32_t n = 0;
    if (vkGetPhysicalDeviceSurfaceFormatsKHR(gpu, surface, &n, nullptr) != VK_SUCCESS || !n)
        return false;
    std::vector<VkSurfaceFormatKHR> formats(n);
    if (vkGetPhysicalDeviceSurfaceFormatsKHR(gpu, surface, &n, formats.data()) != VK_SUCCESS)
        return false;
    // Output from the fragment shader is already gamma-encoded and premultiplied.
    for (auto preference : {VK_FORMAT_R8G8B8A8_UNORM, VK_FORMAT_B8G8R8A8_UNORM}) {
        for (const auto& available : formats) {
            if (available.colorSpace == VK_COLOR_SPACE_SRGB_NONLINEAR_KHR &&
                (available.format == preference || available.format == VK_FORMAT_UNDEFINED)) {
                chosen = {preference, available.colorSpace};
                return true;
            }
        }
    }
    return false;
}

struct Slot {
    VkCommandBuffer commands{};
    VkSemaphore acquired{};
    VkFence submitted{};
};

struct Target {
    VkImageView view{};
    VkFramebuffer framebuffer{};
    // Presentation can still be waiting on a semaphore after the submission
    // fence signals. Reuse it only after this same image has been reacquired.
    VkSemaphore rendered{};
};

class Renderer {
public:
    bool init(ANativeWindow* source);
    bool draw(const float* push);
    ~Renderer();
private:
    bool chooseDevice();
    bool createPipeline();
    bool createChain(uint32_t width, uint32_t height);
    void clearChain();
    bool record(VkCommandBuffer cmd, const Target& dst, const float* push) const;
    ANativeWindow* window{};
    VkInstance instance{};
    VkSurfaceKHR surface{};
    VkPhysicalDevice gpu{};
    uint32_t family{};
    VkDevice device{};
    VkQueue queue{};
    VkSurfaceFormatKHR format{};
    VkRenderPass pass{};
    VkPipelineLayout layout{};
    VkPipeline pipeline{};
    VkCommandPool pool{};
    Slot slots[kSlots]{};
    uint32_t cursor{};
    VkSwapchainKHR chain{};
    std::vector<Target> targets;
    VkExtent2D extent{};
    VkExtent2D requested{};
};

bool Renderer::chooseDevice() {
    uint32_t count = 0;
    if (!ok(vkEnumeratePhysicalDevices(instance, &count, nullptr), "GPU count") || !count)
        return false;
    std::vector<VkPhysicalDevice> candidates(count);
    if (!ok(vkEnumeratePhysicalDevices(instance, &count, candidates.data()), "GPU list"))
        return false;
    for (const auto candidate : candidates) {
        if (!surfaceFormat(candidate, surface, format)) continue;
        uint32_t n = 0;
        vkGetPhysicalDeviceQueueFamilyProperties(candidate, &n, nullptr);
        std::vector<VkQueueFamilyProperties> families(n);
        vkGetPhysicalDeviceQueueFamilyProperties(candidate, &n, families.data());
        for (uint32_t i = 0; i < n; ++i) {
            if (!families[i].queueCount || !(families[i].queueFlags & VK_QUEUE_GRAPHICS_BIT))
                continue;
            VkBool32 present = VK_FALSE;
            if (vkGetPhysicalDeviceSurfaceSupportKHR(candidate, i, surface, &present) != VK_SUCCESS ||
                !present) continue;
            const float priority = 1.f;
            auto q = info<VkDeviceQueueCreateInfo>(VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO);
            q.queueFamilyIndex = i;
            q.queueCount = 1;
            q.pQueuePriorities = &priority;
            const char* extension = VK_KHR_SWAPCHAIN_EXTENSION_NAME;
            auto create = info<VkDeviceCreateInfo>(VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO);
            create.queueCreateInfoCount = 1;
            create.pQueueCreateInfos = &q;
            create.enabledExtensionCount = 1;
            create.ppEnabledExtensionNames = &extension;
            VkDevice logical{};
            if (vkCreateDevice(candidate, &create, nullptr, &logical) != VK_SUCCESS) continue;
            gpu = candidate;
            family = i;
            device = logical;
            vkGetDeviceQueue(device, family, 0, &queue);
            return true;
        }
    }
    return false;
}

bool Renderer::init(ANativeWindow* source) {
    if (!source) return false;
    ANativeWindow_acquire(source);
    window = source;
    auto app = info<VkApplicationInfo>(VK_STRUCTURE_TYPE_APPLICATION_INFO);
    app.pApplicationName = "MRE Lab";
    app.pEngineName = "Mubify Render Engine";
    app.apiVersion = VK_API_VERSION_1_0;
    const char* extensions[]{VK_KHR_SURFACE_EXTENSION_NAME, VK_KHR_ANDROID_SURFACE_EXTENSION_NAME};
    auto ic = info<VkInstanceCreateInfo>(VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO);
    ic.pApplicationInfo = &app;
    ic.enabledExtensionCount = 2;
    ic.ppEnabledExtensionNames = extensions;
    if (!ok(vkCreateInstance(&ic, nullptr, &instance), "instance")) return false;
    auto sc = info<VkAndroidSurfaceCreateInfoKHR>(VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR);
    sc.window = window;
    if (!ok(vkCreateAndroidSurfaceKHR(instance, &sc, nullptr, &surface), "Android surface") ||
        !chooseDevice() || !createPipeline()) return false;

    auto pc = info<VkCommandPoolCreateInfo>(VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO);
    pc.queueFamilyIndex = family;
    pc.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
    if (!ok(vkCreateCommandPool(device, &pc, nullptr, &pool), "command pool")) return false;
    auto alloc = info<VkCommandBufferAllocateInfo>(VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO);
    alloc.commandPool = pool;
    alloc.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
    alloc.commandBufferCount = 1;
    const auto sem = info<VkSemaphoreCreateInfo>(VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO);
    auto fence = info<VkFenceCreateInfo>(VK_STRUCTURE_TYPE_FENCE_CREATE_INFO);
    fence.flags = VK_FENCE_CREATE_SIGNALED_BIT;
    for (auto& slot : slots) {
        if (!ok(vkAllocateCommandBuffers(device, &alloc, &slot.commands), "command buffer") ||
            !ok(vkCreateSemaphore(device, &sem, nullptr, &slot.acquired), "acquire semaphore") ||
            !ok(vkCreateFence(device, &fence, nullptr, &slot.submitted), "submit fence")) return false;
    }
    return true;
}

bool Renderer::createPipeline() {
    VkAttachmentDescription color{};
    color.format = format.format;
    color.samples = VK_SAMPLE_COUNT_1_BIT;
    color.loadOp = VK_ATTACHMENT_LOAD_OP_CLEAR;
    color.storeOp = VK_ATTACHMENT_STORE_OP_STORE;
    color.stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
    color.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
    color.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    color.finalLayout = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
    VkAttachmentReference ref{0, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};
    VkSubpassDescription sub{};
    sub.pipelineBindPoint = VK_PIPELINE_BIND_POINT_GRAPHICS;
    sub.colorAttachmentCount = 1;
    sub.pColorAttachments = &ref;
    VkSubpassDependency dep{};
    dep.srcSubpass = VK_SUBPASS_EXTERNAL;
    dep.dstSubpass = 0;
    dep.srcStageMask = dep.dstStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
    dep.dstAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
    auto rp = info<VkRenderPassCreateInfo>(VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO);
    rp.attachmentCount = 1;
    rp.pAttachments = &color;
    rp.subpassCount = 1;
    rp.pSubpasses = &sub;
    rp.dependencyCount = 1;
    rp.pDependencies = &dep;
    if (!ok(vkCreateRenderPass(device, &rp, nullptr, &pass), "render pass")) return false;

    VkPushConstantRange range{VK_SHADER_STAGE_FRAGMENT_BIT, 0, kPushBytes};
    auto lc = info<VkPipelineLayoutCreateInfo>(VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO);
    lc.pushConstantRangeCount = 1;
    lc.pPushConstantRanges = &range;
    if (!ok(vkCreatePipelineLayout(device, &lc, nullptr, &layout), "pipeline layout")) return false;
    const auto shader = [&](const uint32_t* words, size_t bytes, VkShaderModule& module) {
        auto code = info<VkShaderModuleCreateInfo>(VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO);
        code.codeSize = bytes;
        code.pCode = words;
        return ok(vkCreateShaderModule(device, &code, nullptr, &module), "shader module");
    };
    VkShaderModule vert{}, frag{};
    if (!shader(mreVert, sizeof(mreVert), vert)) return false;
    if (!shader(mreFrag, sizeof(mreFrag), frag)) {
        vkDestroyShaderModule(device, vert, nullptr);
        return false;
    }
    auto vs = info<VkPipelineShaderStageCreateInfo>(VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO);
    vs.stage = VK_SHADER_STAGE_VERTEX_BIT;
    vs.module = vert;
    vs.pName = "main";
    auto fs = vs;
    fs.stage = VK_SHADER_STAGE_FRAGMENT_BIT;
    fs.module = frag;
    const VkPipelineShaderStageCreateInfo stages[]{vs, fs};
    const auto vi = info<VkPipelineVertexInputStateCreateInfo>(
        VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO);
    auto ia = info<VkPipelineInputAssemblyStateCreateInfo>(
        VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO);
    ia.topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
    auto viewport = info<VkPipelineViewportStateCreateInfo>(
        VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO);
    viewport.viewportCount = viewport.scissorCount = 1;
    auto raster = info<VkPipelineRasterizationStateCreateInfo>(
        VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO);
    raster.polygonMode = VK_POLYGON_MODE_FILL;
    raster.cullMode = VK_CULL_MODE_NONE;
    raster.frontFace = VK_FRONT_FACE_COUNTER_CLOCKWISE;
    raster.lineWidth = 1.f;
    auto ms = info<VkPipelineMultisampleStateCreateInfo>(
        VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO);
    ms.rasterizationSamples = VK_SAMPLE_COUNT_1_BIT;
    VkPipelineColorBlendAttachmentState write{};
    write.colorWriteMask = VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT |
                           VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT;
    auto blend = info<VkPipelineColorBlendStateCreateInfo>(
        VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO);
    blend.attachmentCount = 1;
    blend.pAttachments = &write;
    const VkDynamicState dynamic[]{VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR};
    auto dc = info<VkPipelineDynamicStateCreateInfo>(VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO);
    dc.dynamicStateCount = 2;
    dc.pDynamicStates = dynamic;
    auto pipe = info<VkGraphicsPipelineCreateInfo>(VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO);
    pipe.stageCount = 2;
    pipe.pStages = stages;
    pipe.pVertexInputState = &vi;
    pipe.pInputAssemblyState = &ia;
    pipe.pViewportState = &viewport;
    pipe.pRasterizationState = &raster;
    pipe.pMultisampleState = &ms;
    pipe.pColorBlendState = &blend;
    pipe.pDynamicState = &dc;
    pipe.layout = layout;
    pipe.renderPass = pass;
    const auto status = vkCreateGraphicsPipelines(device, VK_NULL_HANDLE, 1, &pipe, nullptr, &pipeline);
    vkDestroyShaderModule(device, frag, nullptr);
    vkDestroyShaderModule(device, vert, nullptr);
    return ok(status, "graphics pipeline");
}

bool Renderer::createChain(uint32_t width, uint32_t height) {
    // Only resize/recovery and destruction drain the queue. Normal frames
    // synchronize their own slot, never the entire device.
    if (chain) {
        if (!ok(vkDeviceWaitIdle(device), "swapchain drain")) return false;
        clearChain();
    }
    VkSurfaceCapabilitiesKHR caps{};
    if (!ok(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(gpu, surface, &caps), "surface capabilities"))
        return false;
    if (!(caps.supportedUsageFlags & VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT)) return false;
    VkCompositeAlphaFlagBitsKHR alpha;
    if (caps.supportedCompositeAlpha & VK_COMPOSITE_ALPHA_PRE_MULTIPLIED_BIT_KHR)
        alpha = VK_COMPOSITE_ALPHA_PRE_MULTIPLIED_BIT_KHR;
    else if (caps.supportedCompositeAlpha & VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR)
        alpha = VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR;
    else return false;
    requested = {width, height};
    extent = caps.currentExtent;
    if (extent.width == UINT32_MAX) {
        extent.width = std::clamp(width, caps.minImageExtent.width, caps.maxImageExtent.width);
        extent.height = std::clamp(height, caps.minImageExtent.height, caps.maxImageExtent.height);
    }
    if (!extent.width || !extent.height) return false;
    auto sc = info<VkSwapchainCreateInfoKHR>(VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR);
    sc.surface = surface;
    sc.minImageCount = caps.minImageCount + 1;
    if (caps.maxImageCount) sc.minImageCount = std::min(sc.minImageCount, caps.maxImageCount);
    sc.imageFormat = format.format;
    sc.imageColorSpace = format.colorSpace;
    sc.imageExtent = extent;
    sc.imageArrayLayers = 1;
    sc.imageUsage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
    sc.imageSharingMode = VK_SHARING_MODE_EXCLUSIVE;
    sc.preTransform = caps.currentTransform;
    sc.compositeAlpha = alpha;
    sc.presentMode = VK_PRESENT_MODE_FIFO_KHR;
    sc.clipped = VK_TRUE;
    if (!ok(vkCreateSwapchainKHR(device, &sc, nullptr, &chain), "swapchain")) return false;
    uint32_t count = 0;
    if (!ok(vkGetSwapchainImagesKHR(device, chain, &count, nullptr), "image count") || !count)
        return false;
    std::vector<VkImage> images(count);
    if (!ok(vkGetSwapchainImagesKHR(device, chain, &count, images.data()), "images"))
        return false;

    const auto sem = info<VkSemaphoreCreateInfo>(VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO);
    auto view = info<VkImageViewCreateInfo>(VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO);
    view.viewType = VK_IMAGE_VIEW_TYPE_2D;
    view.format = format.format;
    view.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    auto fb = info<VkFramebufferCreateInfo>(VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO);
    fb.renderPass = pass;
    fb.attachmentCount = 1;
    fb.width = extent.width;
    fb.height = extent.height;
    fb.layers = 1;
    targets.resize(count);
    for (uint32_t i = 0; i < count; ++i) {
        Target& target = targets[i];
        view.image = images[i];
        fb.pAttachments = &target.view;
        if (!ok(vkCreateImageView(device, &view, nullptr, &target.view), "image view") ||
            !ok(vkCreateFramebuffer(device, &fb, nullptr, &target.framebuffer), "framebuffer") ||
            !ok(vkCreateSemaphore(device, &sem, nullptr, &target.rendered), "present semaphore"))
            return false;
    }
    return true;
}

bool Renderer::record(VkCommandBuffer cmd, const Target& dst, const float* push) const {
    if (!ok(vkResetCommandBuffer(cmd, 0), "reset commands")) return false;
    auto begin = info<VkCommandBufferBeginInfo>(VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO);
    begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    if (!ok(vkBeginCommandBuffer(cmd, &begin), "begin commands")) return false;
    auto start = info<VkRenderPassBeginInfo>(VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO);
    const VkClearValue clear{};
    start.renderPass = pass;
    start.framebuffer = dst.framebuffer;
    start.renderArea = {{0, 0}, extent};
    start.clearValueCount = 1;
    start.pClearValues = &clear;
    vkCmdBeginRenderPass(cmd, &start, VK_SUBPASS_CONTENTS_INLINE);
    const VkViewport viewport{0.f, 0.f, float(extent.width), float(extent.height), 0.f, 1.f};
    vkCmdSetViewport(cmd, 0, 1, &viewport);
    vkCmdSetScissor(cmd, 0, 1, &start.renderArea);
    vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
    float data[kPushBytes / sizeof(float)];
    std::memcpy(data, push, kPushBytes);
    data[0] = viewport.width;
    data[1] = viewport.height;
    vkCmdPushConstants(cmd, layout, VK_SHADER_STAGE_FRAGMENT_BIT, 0, kPushBytes, data);
    vkCmdDraw(cmd, 3, 1, 0, 0);
    vkCmdEndRenderPass(cmd);
    return ok(vkEndCommandBuffer(cmd), "end commands");
}

bool Renderer::draw(const float* push) {
    if (!push || !(push[0] >= 1 && push[0] <= 65536 && push[1] >= 1 && push[1] <= 65536))
        return false;
    const uint32_t width = uint32_t(push[0]), height = uint32_t(push[1]);
    // Retry one OUT_OF_DATE even for a static final frame. Other failures are
    // terminal for this surface. Kotlin then disposes us and shows Canvas.
    for (int attempt = 0; attempt < 2; ++attempt) {
        if ((!chain || attempt || requested.width != width || requested.height != height) &&
            !createChain(width, height)) return false;
        auto& slot = slots[cursor];
        if (!ok(vkWaitForFences(device, 1, &slot.submitted, VK_TRUE, kWaitNs), "slot wait"))
            return false;
        uint32_t index = 0;
        const auto acquired = vkAcquireNextImageKHR(device, chain, kWaitNs,
                                                    slot.acquired, VK_NULL_HANDLE, &index);
        if (acquired == VK_ERROR_OUT_OF_DATE_KHR) continue;
        if (acquired != VK_SUBOPTIMAL_KHR && !ok(acquired, "acquire")) return false;
        if (index >= targets.size()) return false;
        const auto& dst = targets[index];
        if (!record(slot.commands, dst, push)) return false;
        const VkPipelineStageFlags stage = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
        auto submit = info<VkSubmitInfo>(VK_STRUCTURE_TYPE_SUBMIT_INFO);
        submit.waitSemaphoreCount = 1;
        submit.pWaitSemaphores = &slot.acquired;
        submit.pWaitDstStageMask = &stage;
        submit.commandBufferCount = 1;
        submit.pCommandBuffers = &slot.commands;
        submit.signalSemaphoreCount = 1;
        submit.pSignalSemaphores = &dst.rendered;
        // Reset only after successful acquisition so a resized surface cannot
        // leave an unsignaled fence behind when the loop retries.
        if (!ok(vkResetFences(device, 1, &slot.submitted), "reset fence") ||
            !ok(vkQueueSubmit(queue, 1, &submit, slot.submitted), "queue submit")) return false;
        cursor = (cursor + 1) % kSlots;
        auto present = info<VkPresentInfoKHR>(VK_STRUCTURE_TYPE_PRESENT_INFO_KHR);
        present.waitSemaphoreCount = 1;
        present.pWaitSemaphores = &dst.rendered;
        present.swapchainCount = 1;
        present.pSwapchains = &chain;
        present.pImageIndices = &index;
        const auto result = vkQueuePresentKHR(queue, &present);
        if (result == VK_ERROR_OUT_OF_DATE_KHR) continue;
        return result == VK_SUBOPTIMAL_KHR || ok(result, "presentation");
    }
    return false;
}

void Renderer::clearChain() {
    for (auto& t : targets) {
        if (t.framebuffer) vkDestroyFramebuffer(device, t.framebuffer, nullptr);
        if (t.view) vkDestroyImageView(device, t.view, nullptr);
        if (t.rendered) vkDestroySemaphore(device, t.rendered, nullptr);
    }
    targets.clear();
    if (chain) vkDestroySwapchainKHR(device, chain, nullptr);
    chain = VK_NULL_HANDLE;
}

Renderer::~Renderer() {
    if (device) {
        vkDeviceWaitIdle(device);
        if (pool) vkDestroyCommandPool(device, pool, nullptr);
        clearChain();
        for (auto& slot : slots) {
            if (slot.submitted) vkDestroyFence(device, slot.submitted, nullptr);
            if (slot.acquired) vkDestroySemaphore(device, slot.acquired, nullptr);
        }
        if (pipeline) vkDestroyPipeline(device, pipeline, nullptr);
        if (layout) vkDestroyPipelineLayout(device, layout, nullptr);
        if (pass) vkDestroyRenderPass(device, pass, nullptr);
        vkDestroyDevice(device, nullptr);
    }
    if (surface) vkDestroySurfaceKHR(instance, surface, nullptr);
    if (instance) vkDestroyInstance(instance, nullptr);
    if (window) ANativeWindow_release(window);
}

} // namespace

void* createVulkan(ANativeWindow* window) {
    auto* renderer = new (std::nothrow) Renderer;
    if (renderer && renderer->init(window)) return renderer;
    delete renderer;
    return nullptr;
}

bool drawVulkan(void* handle, const float* push) {
    return handle && static_cast<Renderer*>(handle)->draw(push);
}

void destroyVulkan(void* handle) {
    delete static_cast<Renderer*>(handle);
}

} // namespace mre
