// Open, presentation and disposal share one serial Android render worker.
// Vulkan queues require external host synchronization. Keep each handle on
// its owning worker and never hold a UI lock while presenting a frame.
#define VK_USE_PLATFORM_ANDROID_KHR 1
#ifndef MRE_HEADLESS_VALIDATION
#include <android/native_window.h>
#include <android/log.h>
#endif
#include <vulkan/vulkan.h>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <memory>
#include <new>
#include <vector>
#include "mre_shaders.h"

namespace mre {
namespace {
constexpr uint32_t kPushBytes = 24 * sizeof(float);
constexpr uint64_t kWaitNs = 250'000'000; // Never block the render thread indefinitely on acquire.
constexpr uint32_t kSlots = 2;

template<typename T>
T info(VkStructureType type) {
    T result{};
    result.sType = type;
    return result;
}

bool report(VkResult result, const char* stage) {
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

// One host-visible transfer buffer per flight slot. Reusing it needs only
// the matching submission fence, including during consecutive bitmap updates.
struct Upload {
    VkBuffer buffer{};
    VkDeviceMemory memory{};
    void* mapped{};
    VkDeviceSize bytes{};
    bool coherent{};
    uint32_t idleUses{};
    void clear(VkDevice device) {
        if (mapped) vkUnmapMemory(device, memory);
        if (buffer) vkDestroyBuffer(device, buffer, nullptr);
        if (memory) vkFreeMemory(device, memory, nullptr);
        *this = {};
    }
};

struct Slot {
    Upload upload{};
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

// Programs are immutable after successful creation. Both swapchain formats
// use the same descriptor interface, dynamic viewport and scissor.
struct Program {
    VkRenderPass pass{};
    VkPipelineLayout layout{};
    VkPipeline pipeline{};

    void clear(VkDevice device) {
        if (pipeline) vkDestroyPipeline(device, pipeline, nullptr);
        if (layout) vkDestroyPipelineLayout(device, layout, nullptr);
        if (pass) vkDestroyRenderPass(device, pass, nullptr);
        *this = {};
    }
};

struct SharedDevice {
    VkPhysicalDevice gpu{};
    uint32_t family{};
    VkDevice device{};
    VkQueue queue{};
    VkPhysicalDeviceMemoryProperties memoryProps{};
    uint32_t imageLimit{};
    VkDescriptorSetLayout setLayout{};
    VkSampler sampler{};
    Program programs[2]{};
    bool lost{};

    ~SharedDevice() {
        // Each renderer drains its presentation work before detaching.
        for (auto& program : programs) program.clear(device);
        if (sampler) vkDestroySampler(device, sampler, nullptr);
        if (setLayout) vkDestroyDescriptorSetLayout(device, setLayout, nullptr);
        if (device) vkDestroyDevice(device, nullptr);
    }
};

struct SharedInstance {
    VkInstance instance{};
    std::vector<std::weak_ptr<SharedDevice>> devices;

    ~SharedInstance() {
        if (instance) vkDestroyInstance(instance, nullptr);
    }
};

// A second render worker, e.g. during an Activity handoff, has a separate
// queue. Weak references do not retain a GPU when the final surface closes.
thread_local std::weak_ptr<SharedInstance> workerContext;

bool canPresent(VkPhysicalDevice gpu, uint32_t family, VkSurfaceKHR surface) {
    VkBool32 present = VK_FALSE;
    return vkGetPhysicalDeviceSurfaceSupportKHR(gpu, family, surface, &present) == VK_SUCCESS &&
        present;
}

class Renderer {
public:
    bool init(ANativeWindow* source);
    bool draw(const float* push);
    bool stage(const void* data, uint32_t width, uint32_t height, uint32_t stride);
    // If a queued frame races the asynchronous UI fallback, never reuse a
    // partially initialized image, a lost swapchain or an unsignaled fence.
    bool failed{};
    ~Renderer();
private:
    bool chooseDevice();
    bool createProgram(Program& program);
    bool initSharedResources();
    bool ok(VkResult result, const char* stage) const {
        // Device loss affects every client. Other errors (e.g. a detached
        // Android surface) leave siblings and their pipelines usable.
        if (result == VK_ERROR_DEVICE_LOST && group) group->lost = true;
        return report(result, stage);
    }
    bool createDescriptors();
    bool makeTexture(uint32_t width, uint32_t height);
    bool makeUpload(Upload& staging, VkDeviceSize bytes);
    void copyTexture(VkCommandBuffer cmd) const;
    void clearTexture();
    uint32_t memoryType(uint32_t mask, VkMemoryPropertyFlags required,
                        VkMemoryPropertyFlags preferred) const;
    // Declaration order ensures the last logical device is released before
    // the last instance. The pool and bound texture are surface-local.
    std::shared_ptr<SharedInstance> context;
    std::shared_ptr<SharedDevice> group;
    Program* program{};
    VkDescriptorPool descriptors{};
    VkDescriptorSet backdrop{};
    VkImage image{};
    VkImageView texture{};
    VkDeviceMemory imageMemory{};
    VkExtent2D textureExtent{};
    bool uploaded{};
    bool pendingUpload{};
    bool createChain(uint32_t width, uint32_t height);
    void clearChain();
    bool record(VkCommandBuffer cmd, const Target& dst, const float* push) const;
    ANativeWindow* window{};
    VkSurfaceKHR surface{};
    VkDevice device{}; // Borrowed from group.
    VkSurfaceFormatKHR format{};
    VkCommandPool pool{};
    Slot slots[kSlots]{};
    uint32_t cursor{};
    VkSwapchainKHR chain{};
    std::vector<Target> targets;
    VkExtent2D extent{};
    VkExtent2D requested{};
};

bool Renderer::chooseDevice() {
    auto& devices = context->devices;
    devices.erase(std::remove_if(devices.begin(), devices.end(),
        [](const auto& entry) {
            const auto existing = entry.lock();
            return !existing || existing->lost;
        }), devices.end());
    // A new window must support this exact queue family and surface format.
    for (const auto& entry : devices) {
        const auto existing = entry.lock();
        if (existing && canPresent(existing->gpu, existing->family, surface) &&
            surfaceFormat(existing->gpu, surface, format)) {
            group = existing;
            device = group->device;
            return true;
        }
    }
    const auto instance = context->instance;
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
            if (!canPresent(candidate, i, surface)) continue;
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
            group = std::make_shared<SharedDevice>();
            group->gpu = candidate;
            group->family = i;
            device = group->device = logical;
            vkGetDeviceQueue(device, i, 0, &group->queue);
            if (!initSharedResources()) {
                group.reset();
                device = VK_NULL_HANDLE;
                continue;
            }
            devices.emplace_back(group);
            return true;
        }
    }
    return false;
}

bool Renderer::init(ANativeWindow* source) {
    if (!source) return false;
    ANativeWindow_acquire(source);
    window = source;
    context = workerContext.lock();
    if (!context) {
        context = std::make_shared<SharedInstance>();
        auto app = info<VkApplicationInfo>(VK_STRUCTURE_TYPE_APPLICATION_INFO);
        app.pApplicationName = "MRE Lab";
        app.pEngineName = "Mubify Render Engine";
        app.apiVersion = VK_API_VERSION_1_0;
        const char* extensions[]{VK_KHR_SURFACE_EXTENSION_NAME, VK_KHR_ANDROID_SURFACE_EXTENSION_NAME};
        auto ic = info<VkInstanceCreateInfo>(VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO);
        ic.pApplicationInfo = &app;
        ic.enabledExtensionCount = 2;
        ic.ppEnabledExtensionNames = extensions;
        if (!ok(vkCreateInstance(&ic, nullptr, &context->instance), "instance")) return false;
        workerContext = context;
    }
    auto sc = info<VkAndroidSurfaceCreateInfoKHR>(VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR);
    sc.window = window;
    if (!ok(vkCreateAndroidSurfaceKHR(context->instance, &sc, nullptr, &surface), "Android surface") ||
        !chooseDevice() || !createDescriptors()) return false;
    program = &group->programs[format.format == VK_FORMAT_R8G8B8A8_UNORM ? 0 : 1];
    if (!program->pipeline && !createProgram(*program)) {
        // Never publish a partially constructed program to the next client.
        program->clear(device);
        return false;
    }

    auto pc = info<VkCommandPoolCreateInfo>(VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO);
    pc.queueFamilyIndex = group->family;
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

bool Renderer::initSharedResources() {
    const auto gpu = group->gpu;
    VkFormatProperties props{};
    vkGetPhysicalDeviceFormatProperties(gpu, VK_FORMAT_R8G8B8A8_UNORM, &props);
    constexpr VkFormatFeatureFlags need = VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT |
        VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT;
    if ((props.optimalTilingFeatures & need) != need) return false;
    vkGetPhysicalDeviceMemoryProperties(gpu, &group->memoryProps);
    VkPhysicalDeviceProperties limits{};
    vkGetPhysicalDeviceProperties(gpu, &limits);
    group->imageLimit = limits.limits.maxImageDimension2D;
    const VkDescriptorSetLayoutBinding binding{0, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,
                                               1, VK_SHADER_STAGE_FRAGMENT_BIT, nullptr};
    auto sl = info<VkDescriptorSetLayoutCreateInfo>(VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO);
    sl.bindingCount = 1;
    sl.pBindings = &binding;
    if (!ok(vkCreateDescriptorSetLayout(device, &sl, nullptr, &group->setLayout), "backdrop layout"))
        return false;
    auto sc = info<VkSamplerCreateInfo>(VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO);
    sc.magFilter = sc.minFilter = VK_FILTER_LINEAR;
    sc.mipmapMode = VK_SAMPLER_MIPMAP_MODE_NEAREST;
    sc.addressModeU = sc.addressModeV = sc.addressModeW = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
    return ok(vkCreateSampler(device, &sc, nullptr, &group->sampler), "backdrop sampler");
}

bool Renderer::createDescriptors() {
    const VkDescriptorPoolSize size{VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 1};
    auto dp = info<VkDescriptorPoolCreateInfo>(VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO);
    dp.maxSets = dp.poolSizeCount = 1;
    dp.pPoolSizes = &size;
    if (!ok(vkCreateDescriptorPool(device, &dp, nullptr, &descriptors), "backdrop pool"))
        return false;
    auto set = info<VkDescriptorSetAllocateInfo>(VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO);
    set.descriptorPool = descriptors;
    set.descriptorSetCount = 1;
    set.pSetLayouts = &group->setLayout;
    return ok(vkAllocateDescriptorSets(device, &set, &backdrop), "backdrop set");
}

uint32_t Renderer::memoryType(uint32_t mask, VkMemoryPropertyFlags required,
                              VkMemoryPropertyFlags preferred) const {
    uint32_t fallback = UINT32_MAX;
    for (uint32_t i = 0; i < group->memoryProps.memoryTypeCount; ++i) {
        const auto flags = group->memoryProps.memoryTypes[i].propertyFlags;
        if (!(mask & (1U << i)) || (flags & required) != required) continue;
        if ((flags & preferred) == preferred) return i;
        fallback = i;
    }
    return fallback;
}

void Renderer::clearTexture() {
    if (texture) vkDestroyImageView(device, texture, nullptr);
    if (image) vkDestroyImage(device, image, nullptr);
    if (imageMemory) vkFreeMemory(device, imageMemory, nullptr);
    texture = VK_NULL_HANDLE;
    image = VK_NULL_HANDLE;
    imageMemory = VK_NULL_HANDLE;
    textureExtent = {};
    uploaded = pendingUpload = false;
}

bool Renderer::makeTexture(uint32_t width, uint32_t height) {
    if (texture) {
        // Replacing the descriptor is only necessary on a size change. Do
        // not touch it until all earlier reads from both slots are complete.
        VkFence readers[kSlots]{};
        for (uint32_t i = 0; i < kSlots; ++i) readers[i] = slots[i].submitted;
        if (!ok(vkWaitForFences(device, kSlots, readers, VK_TRUE, kWaitNs), "resize image"))
            return false;
        clearTexture();
    }
    auto create = info<VkImageCreateInfo>(VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO);
    create.imageType = VK_IMAGE_TYPE_2D;
    create.format = VK_FORMAT_R8G8B8A8_UNORM;
    create.extent = {width, height, 1};
    create.mipLevels = create.arrayLayers = 1;
    create.samples = VK_SAMPLE_COUNT_1_BIT;
    create.tiling = VK_IMAGE_TILING_OPTIMAL;
    create.usage = VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
    create.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
    create.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    if (!ok(vkCreateImage(device, &create, nullptr, &image), "backdrop image")) return false;
    VkMemoryRequirements requirements{};
    vkGetImageMemoryRequirements(device, image, &requirements);
    auto mem = info<VkMemoryAllocateInfo>(VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO);
    mem.allocationSize = requirements.size;
    mem.memoryTypeIndex = memoryType(requirements.memoryTypeBits, 0, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
    if (mem.memoryTypeIndex == UINT32_MAX ||
        !ok(vkAllocateMemory(device, &mem, nullptr, &imageMemory), "image memory") ||
        !ok(vkBindImageMemory(device, image, imageMemory, 0), "bind image")) return false;

    auto view = info<VkImageViewCreateInfo>(VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO);
    view.viewType = VK_IMAGE_VIEW_TYPE_2D;
    view.format = create.format;
    view.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    view.image = image;
    if (!ok(vkCreateImageView(device, &view, nullptr, &texture), "texture view")) return false;
    VkDescriptorImageInfo spec{group->sampler, texture, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL};
    auto write = info<VkWriteDescriptorSet>(VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET);
    write.dstSet = backdrop;
    write.descriptorCount = 1;
    write.descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
    write.pImageInfo = &spec;
    vkUpdateDescriptorSets(device, 1, &write, 0, nullptr);
    textureExtent = {width, height};
    return true;
}

bool Renderer::makeUpload(Upload& staging, VkDeviceSize bytes) {
    if (staging.bytes >= bytes) return true;
    staging.clear(device);
    auto create = info<VkBufferCreateInfo>(VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO);
    create.size = bytes;
    create.usage = VK_BUFFER_USAGE_TRANSFER_SRC_BIT;
    create.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
    if (!ok(vkCreateBuffer(device, &create, nullptr, &staging.buffer), "upload buffer"))
        return false;
    VkMemoryRequirements req{};
    vkGetBufferMemoryRequirements(device, staging.buffer, &req);
    auto mem = info<VkMemoryAllocateInfo>(VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO);
    mem.allocationSize = req.size;
    mem.memoryTypeIndex = memoryType(req.memoryTypeBits, VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT,
                                     VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
    if (mem.memoryTypeIndex == UINT32_MAX ||
        !ok(vkAllocateMemory(device, &mem, nullptr, &staging.memory), "upload memory") ||
        !ok(vkBindBufferMemory(device, staging.buffer, staging.memory, 0), "bind upload") ||
        !ok(vkMapMemory(device, staging.memory, 0, VK_WHOLE_SIZE, 0, &staging.mapped), "map upload"))
        return false;
    staging.coherent = (group->memoryProps.memoryTypes[mem.memoryTypeIndex].propertyFlags &
                        VK_MEMORY_PROPERTY_HOST_COHERENT_BIT) != 0;
    staging.bytes = bytes;
    return true;
}

bool Renderer::stage(const void* data, uint32_t width, uint32_t height, uint32_t stride) {
    if (group->lost || !data || !width || !height || width > group->imageLimit || height > group->imageLimit ||
        width > stride / 4 || size_t(stride) > SIZE_MAX / height)
        return false;
    if ((width != textureExtent.width || height != textureExtent.height) &&
        !makeTexture(width, height)) return false;
    auto& slot = slots[cursor];
    if (!ok(vkWaitForFences(device, 1, &slot.submitted, VK_TRUE, kWaitNs), "upload wait"))
        return false;
    auto& staging = slot.upload;
    staging.idleUses = 0;
    const size_t row = size_t(width) * 4;
    if (!makeUpload(staging, row * height)) return false;
    auto* dst = static_cast<uint8_t*>(staging.mapped);
    const auto* src = static_cast<const uint8_t*>(data);
    if (row == stride) std::memcpy(dst, src, row * height);
    else for (size_t y = 0; y < height; ++y)
        std::memcpy(dst + y * row, src + y * stride, row);
    if (!staging.coherent) {
        auto range = info<VkMappedMemoryRange>(VK_STRUCTURE_TYPE_MAPPED_MEMORY_RANGE);
        range.memory = staging.memory;
        range.size = VK_WHOLE_SIZE;
        if (!ok(vkFlushMappedMemoryRanges(device, 1, &range), "flush upload")) return false;
    }
    pendingUpload = true;
    return true;
}

void Renderer::copyTexture(VkCommandBuffer cmd) const {
    // A single graphics queue orders transfers and draws. Subsequent updates
    // wait for previous fragment reads before overwriting the resident image.
    auto barrier = info<VkImageMemoryBarrier>(VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER);
    barrier.srcQueueFamilyIndex = barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
    barrier.image = image;
    barrier.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    barrier.oldLayout = uploaded ? VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL : VK_IMAGE_LAYOUT_UNDEFINED;
    barrier.newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    barrier.srcAccessMask = uploaded ? VK_ACCESS_SHADER_READ_BIT : 0;
    barrier.dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
    vkCmdPipelineBarrier(cmd, uploaded ? VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT :
        VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0, nullptr, 0,
        nullptr, 1, &barrier);
    VkBufferImageCopy copy{};
    copy.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    copy.imageExtent = {textureExtent.width, textureExtent.height, 1};
    vkCmdCopyBufferToImage(cmd, slots[cursor].upload.buffer, image, barrier.newLayout, 1, &copy);
    barrier.oldLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    barrier.newLayout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
    barrier.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
    barrier.dstAccessMask = VK_ACCESS_SHADER_READ_BIT;
    vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,
                         0, 0, nullptr, 0, nullptr, 1, &barrier);
}

bool Renderer::createProgram(Program& target) {
    auto& pass = target.pass;
    auto& layout = target.layout;
    auto& pipeline = target.pipeline;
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
    lc.setLayoutCount = 1;
    lc.pSetLayouts = &group->setLayout;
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
        if (!ok(vkQueueWaitIdle(group->queue), "swapchain drain")) return false;
        clearChain();
    }
    VkSurfaceCapabilitiesKHR caps{};
    if (!ok(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(group->gpu, surface, &caps), "surface capabilities"))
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
    fb.renderPass = program->pass;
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
    if (pendingUpload) copyTexture(cmd);
    auto start = info<VkRenderPassBeginInfo>(VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO);
    const VkClearValue clear{};
    start.renderPass = program->pass;
    start.framebuffer = dst.framebuffer;
    start.renderArea = {{0, 0}, extent};
    start.clearValueCount = 1;
    start.pClearValues = &clear;
    vkCmdBeginRenderPass(cmd, &start, VK_SUBPASS_CONTENTS_INLINE);
    const VkViewport viewport{0.f, 0.f, float(extent.width), float(extent.height), 0.f, 1.f};
    vkCmdSetViewport(cmd, 0, 1, &viewport);
    vkCmdSetScissor(cmd, 0, 1, &start.renderArea);
    vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, program->pipeline);
    vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, program->layout, 0, 1,
                            &backdrop, 0, nullptr);
    float data[kPushBytes / sizeof(float)];
    std::memcpy(data, push, kPushBytes);
    data[0] = viewport.width;
    data[1] = viewport.height;
    vkCmdPushConstants(cmd, program->layout, VK_SHADER_STAGE_FRAGMENT_BIT, 0, kPushBytes, data);
    vkCmdDraw(cmd, 3, 1, 0, 0);
    vkCmdEndRenderPass(cmd);
    return ok(vkEndCommandBuffer(cmd), "end commands");
}

bool Renderer::draw(const float* push) {
    if (group->lost || !push || !(push[0] >= 1 && push[0] <= 65536 && push[1] >= 1 && push[1] <= 65536))
        return false;
    const uint32_t width = uint32_t(push[0]), height = uint32_t(push[1]);
    // Bind a valid transparent texture even before the first Android bitmap.
    constexpr uint32_t clearPixel = 0;
    if (!texture && !stage(&clearPixel, 1, 1, 4)) return false;
    // Retry one OUT_OF_DATE even for a static final frame. Other failures are
    // terminal for this surface. Kotlin then disposes us and shows Canvas.
    for (int attempt = 0; attempt < 2; ++attempt) {
        if ((!chain || attempt || requested.width != width || requested.height != height) &&
            !createChain(width, height)) return false;
        auto& slot = slots[cursor];
        // stage() already waited on this slot before mapping an upload.
        // The cursor advances only after a successful submission.
        if (!pendingUpload &&
            !ok(vkWaitForFences(device, 1, &slot.submitted, VK_TRUE, kWaitNs), "slot wait"))
            return false;
        // A large photograph can otherwise leave a full-size staging copy
        // in each of two slots on every control. The matching fence has
        // already signalled. Leave the sampled texture and any pending
        // transfer alone, and keep scratch space for frequently updated art.
        auto& scratch = slot.upload;
        if (!pendingUpload && scratch.bytes >= 4u * 1024u * 1024u &&
            ++scratch.idleUses >= 12) scratch.clear(device);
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
            !ok(vkQueueSubmit(group->queue, 1, &submit, slot.submitted), "queue submit")) return false;
        // A presentation retry after this point uses the texture already
        // submitted on this queue. A retry before submission keeps the upload.
        uploaded = true;
        pendingUpload = false;
        cursor = (cursor + 1) % kSlots;
        auto present = info<VkPresentInfoKHR>(VK_STRUCTURE_TYPE_PRESENT_INFO_KHR);
        present.waitSemaphoreCount = 1;
        present.pWaitSemaphores = &dst.rendered;
        present.swapchainCount = 1;
        present.pSwapchains = &chain;
        present.pImageIndices = &index;
        const auto result = vkQueuePresentKHR(group->queue, &present);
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
        if (chain) ok(vkQueueWaitIdle(group->queue), "closing surface");
        if (pool) vkDestroyCommandPool(device, pool, nullptr);
        clearChain();
        for (auto& slot : slots) {
            slot.upload.clear(device);
            if (slot.submitted) vkDestroyFence(device, slot.submitted, nullptr);
            if (slot.acquired) vkDestroySemaphore(device, slot.acquired, nullptr);
        }
        if (descriptors) vkDestroyDescriptorPool(device, descriptors, nullptr);
        clearTexture();
    }
    if (surface) vkDestroySurfaceKHR(context->instance, surface, nullptr);
    if (window) ANativeWindow_release(window);
}

} // namespace

void* createVulkan(ANativeWindow* window) {
    auto* renderer = new (std::nothrow) Renderer;
    if (renderer && renderer->init(window)) return renderer;
    delete renderer;
    return nullptr;
}

bool stageVulkan(void* handle, const void* data, uint32_t width, uint32_t height,
                 uint32_t stride) {
    auto* renderer = static_cast<Renderer*>(handle);
    if (!renderer || renderer->failed) return false;
    renderer->failed = !renderer->stage(data, width, height, stride);
    return !renderer->failed;
}

bool drawVulkan(void* handle, const float* push) {
    auto* renderer = static_cast<Renderer*>(handle);
    if (!renderer || renderer->failed) return false;
    renderer->failed = !renderer->draw(push);
    return !renderer->failed;
}

void destroyVulkan(void* handle) {
    delete static_cast<Renderer*>(handle);
}

} // namespace mre
