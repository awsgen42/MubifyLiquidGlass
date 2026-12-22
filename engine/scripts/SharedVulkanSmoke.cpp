// Exercise the production resource ownership and swapchain code on a Linux
// Vulkan ICD. Only the Android window bridge and error injections are local.
#define MRE_HEADLESS_VALIDATION 1
#define VK_USE_PLATFORM_ANDROID_KHR 1
#include <vulkan/vulkan.h>
#include <array>
#include <cstdlib>
#include <cstdio>

namespace {
void check(bool condition, const char* message) {
    if (!condition) {
        std::fprintf(stderr, "FAILED: %s\n", message);
        std::exit(1);
    }
}
int pipelines = 0;
int submissions = 0;
bool injectLoss = false;
bool failSurface = false;
int expectedErrors = 0;
}
struct ANativeWindow { int references{}; };
static void ANativeWindow_acquire(ANativeWindow* window) { ++window->references; }
static void ANativeWindow_release(ANativeWindow* window) { --window->references; }
constexpr int ANDROID_LOG_WARN = 5;
static void __android_log_print(int, const char*, const char*, const char*, int status) {
    if (status == VK_ERROR_DEVICE_LOST || status == VK_ERROR_SURFACE_LOST_KHR) ++expectedErrors;
    else std::fprintf(stderr, "Vulkan status %d\n", status);
}

static VkResult createWindow(VkInstance instance, const VkAndroidSurfaceCreateInfoKHR*,
                             const VkAllocationCallbacks* allocator, VkSurfaceKHR* surface) {
    if (failSurface) return VK_ERROR_SURFACE_LOST_KHR;
    auto create = reinterpret_cast<PFN_vkCreateHeadlessSurfaceEXT>(
        vkGetInstanceProcAddr(instance, "vkCreateHeadlessSurfaceEXT"));
    check(create != nullptr, "VK_EXT_headless_surface required");
    VkHeadlessSurfaceCreateInfoEXT spec{};
    spec.sType = VK_STRUCTURE_TYPE_HEADLESS_SURFACE_CREATE_INFO_EXT;
    return create(instance, &spec, allocator, surface);
}

static VkResult countedPipeline(VkDevice device, VkPipelineCache cache, uint32_t count,
                                const VkGraphicsPipelineCreateInfo* specs,
                                const VkAllocationCallbacks* allocator, VkPipeline* pipeline) {
    pipelines += count;
    return vkCreateGraphicsPipelines(device, cache, count, specs, allocator, pipeline);
}

static VkResult countedSubmit(VkQueue queue, uint32_t n, const VkSubmitInfo* info, VkFence fence) {
    ++submissions;
    return vkQueueSubmit(queue, n, info, fence);
}

static VkResult testPresent(VkQueue queue, const VkPresentInfoKHR* spec) {
    auto result = vkQueuePresentKHR(queue, spec);
    return injectLoss && result == VK_SUCCESS ? VK_ERROR_DEVICE_LOST : result;
}

#undef VK_KHR_ANDROID_SURFACE_EXTENSION_NAME
#define VK_KHR_ANDROID_SURFACE_EXTENSION_NAME VK_EXT_HEADLESS_SURFACE_EXTENSION_NAME
#define vkCreateAndroidSurfaceKHR createWindow
#define vkCreateGraphicsPipelines countedPipeline
#define vkQueueSubmit countedSubmit
#define vkQueuePresentKHR testPresent
#include "../mre/src/main/cpp/vulkan.cpp"

int main() {
    using namespace mre;
    ANativeWindow first{}, second{}, third{}, fourth{};
    auto* a = createVulkan(&first);
    auto* b = createVulkan(&second);
    check(a && b && pipelines == 1, "share a graphics pipeline across two surfaces");
    auto context = workerContext.lock();
    check(context && context->devices.size() == 1, "one live device");
    auto firstGroup = context->devices.front();
    check(firstGroup.use_count() == 2, "two surface owners");
    context.reset();
    std::array<float,24> push{160,96,2,3, .5f,0,0,0, 1,.05f,0,1, 0,0,0,1, .5f,.5f,1,1, 0,0,1,1};
    std::array<uint32_t,64> art{};
    for (unsigned i = 0; i < 6; ++i) {
        art.fill(0xff224488u + i);
        check(stageVulkan(a, art.data(), 8, 8, 32) && drawVulkan(a, push.data()), "live upload");
        check(drawVulkan(b, push.data()), "independent presentation");
    }
    destroyVulkan(a);
    check(first.references == 0 && firstGroup.use_count() == 1, "detach one surface");
    failSurface = true;
    check(!createVulkan(&third) && third.references == 0, "unwind a failed attachment");
    failSurface = false;
    push[0] += 16;
    check(drawVulkan(b, push.data()), "resize surviving surface");
    auto* c = createVulkan(&third);
    check(c && pipelines == 1 && firstGroup.use_count() == 2, "reuse resources after resize");
    injectLoss = true;
    check(!drawVulkan(c, push.data()), "propagate injected device loss");
    injectLoss = false;
    const int submitted = submissions;
    check(!drawVulkan(b, push.data()) && submissions == submitted, "stop a lost sibling");
    auto* d = createVulkan(&fourth);
    check(d && pipelines == 2 && drawVulkan(d, push.data()), "replace lost device");
    destroyVulkan(b);
    destroyVulkan(c);
    check(firstGroup.expired() && drawVulkan(d, push.data()), "retire only the failed group");
    destroyVulkan(d);
    check(workerContext.expired(), "release final instance");
    check(!second.references && !third.references && !fourth.references, "release windows");
    check(expectedErrors == 2, "surface and device loss observed");
    std::printf("PASS: shared Vulkan lifetime, resize, error isolation and recovery (%d submits)\n",
                submissions);
}
