#pragma GCC diagnostic push
#pragma GCC diagnostic ignored "-Wmissing-field-initializers"
#include "VulkanRendererContext.h"
#include "VulkanRendererPipelineOpt.h"
#include "vk_dispatch.h"
#include "lsfg/vkr_lsfg.h"
#include "wfg/vkr_wfg.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <dlfcn.h>
#include <inttypes.h>
#include <stdexcept>
#include <utility>

namespace {
VKAPI_ATTR VkBool32 VKAPI_CALL logValidationMessage(
    VkDebugUtilsMessageSeverityFlagBitsEXT severity,
    VkDebugUtilsMessageTypeFlagsEXT,
    const VkDebugUtilsMessengerCallbackDataEXT* data,
    void*) {
    const int priority = (severity & VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT)
        ? ANDROID_LOG_ERROR : ANDROID_LOG_WARN;
    __android_log_print(priority, "Winlator_VulkanValidation", "%s",
                        data && data->pMessage ? data->pMessage : "(no message)");
    return VK_FALSE;
}
}

VulkanRendererContext::VulkanRendererContext(ANativeWindow* win, int cW, int cH,
                                             void* aHandle, bool enableValidation)
    : window(win), surfaceWidth(cW), surfaceHeight(cH),
      containerWidth(cW), containerHeight(cH),
      adrenotoolsHandle(aHandle), validationRequested(enableValidation)
{
    createInstance(); createSurface(); pickPhysicalDevice(); createLogicalDevice();
    createSwapchain(); createRenderPass(); createDSLayout();
    createPipeline(true, pipeline);
#ifdef LUDASHI_NATIVE_X11
    // Compile once at startup, never while processing a game frame. Keep the
    // blended pipeline for the alpha cursor and as a driver-error fallback.
    try { createPipeline(false, opaquePipeline); }
    catch (const std::exception& e) {
        opaquePipeline = VK_NULL_HANDLE;
        RLOG_E("Native opaque pipeline unavailable: %s", e.what());
    }
    opaquePipelineAttempted = true;
#endif
    createFramebuffers(); createCmdPool(); createSampler();
    createWinTexPool(); createCursorDS(); createCmdBufs(); createSyncObjects();
    isRunning = true;
    renderThread = std::thread(&VulkanRendererContext::renderLoop, this);
}

VulkanRendererContext::~VulkanRendererContext() {
    isRunning = false; dirtyCV.notify_all();
    if (renderThread.joinable()) renderThread.join();
    std::lock_guard<std::mutex> lk(renderMutex);
    vk_.DeviceWaitIdle(device);
    VulkanRendererDestroyOpaquePipeline(this);
    for (auto& [id, wt] : texMap) destroyWinTex(wt);
    texMap.clear();

    for (auto& retired : deleteQueue) destroyTexNow(retired);
    deleteQueue.clear();
    destroyFrameGeneration();
    cleanupSwapchain(); cleanupCursorTex();

    vk_.DestroySampler(device, sampler, nullptr);
    vk_.DestroyDescriptorPool(device, winTexPool, nullptr);
    if (sgsrPipeline != VK_NULL_HANDLE) vk_.DestroyPipeline(device, sgsrPipeline, nullptr);
    if (fsr1Pipeline != VK_NULL_HANDLE) vk_.DestroyPipeline(device, fsr1Pipeline, nullptr);
    if (lanczosPipeline != VK_NULL_HANDLE) vk_.DestroyPipeline(device, lanczosPipeline, nullptr);
    if (stretchPipeline != VK_NULL_HANDLE) vk_.DestroyPipeline(device, stretchPipeline, nullptr);
    if (postfxPipeline != VK_NULL_HANDLE) vk_.DestroyPipeline(device, postfxPipeline, nullptr);
    vk_.DestroyPipeline(device, pipeline, nullptr);
#ifdef LUDASHI_NATIVE_X11
    if (opaquePipeline != VK_NULL_HANDLE) vk_.DestroyPipeline(device, opaquePipeline, nullptr);
    if (nativeNoClearPass != VK_NULL_HANDLE) vk_.DestroyRenderPass(device, nativeNoClearPass, nullptr);
#endif
    vk_.DestroyPipelineLayout(device, pipeLayout, nullptr);
    vk_.DestroyDescriptorSetLayout(device, dsLayout, nullptr);
    for (uint32_t i = 0; i < MAX_FRAMES_IN_FLIGHT; i++) {
        vk_.DestroySemaphore(device, imgAvailSems[i], nullptr);
        vk_.DestroyFence(device, inFlightFences[i], nullptr);
    }
    vk_.DestroyCommandPool(device, cmdPool, nullptr);
    if (frameGenRenderPass != VK_NULL_HANDLE)
        vk_.DestroyRenderPass(device, frameGenRenderPass, nullptr);
    vk_.DestroyRenderPass(device, renderPass, nullptr);
#ifdef LUDASHI_NATIVE_X11
    if (nativeGpuQueries != VK_NULL_HANDLE) vk_.DestroyQueryPool(device, nativeGpuQueries, nullptr);
#endif
    vk_.DestroyDevice(device, nullptr);
    vk_.DestroySurfaceKHR(instance, surface, nullptr);
    if (validationMessenger != VK_NULL_HANDLE) {
        auto destroyMessenger = reinterpret_cast<PFN_vkDestroyDebugUtilsMessengerEXT>(
            gipa(instance, "vkDestroyDebugUtilsMessengerEXT"));
        if (destroyMessenger) destroyMessenger(instance, validationMessenger, nullptr);
    }
    vk_.DestroyInstance(instance, nullptr);
    vkd_unload();
    if (adrenotoolsHandle) { dlclose(adrenotoolsHandle); adrenotoolsHandle = nullptr; }
}

void VulkanRendererContext::createInstance() {
    RLOG("createInstance: adrenotoolsHandle=%p (custom driver %s)",
        adrenotoolsHandle, adrenotoolsHandle?"ACTIVE":"NOT SET - using stock driver");

    if (adrenotoolsHandle) {
        gipa = (PFN_vkGetInstanceProcAddr)dlsym(adrenotoolsHandle, "vkGetInstanceProcAddr");
    }
    if (!gipa) {
        void* loaderLib = dlopen("libvulkan.so", RTLD_NOW | RTLD_GLOBAL);
        if (loaderLib)
            gipa = (PFN_vkGetInstanceProcAddr)dlsym(loaderLib, "vkGetInstanceProcAddr");
    }

    if (!gipa) throw std::runtime_error("Vulkan loader unavailable");
    vk_.CreateInstance = (PFN_vkCreateInstance)gipa(nullptr, "vkCreateInstance");
    if (!vk_.CreateInstance) throw std::runtime_error("vkCreateInstance unavailable");
    VkApplicationInfo ai{}; ai.sType=VK_STRUCTURE_TYPE_APPLICATION_INFO;
    ai.pApplicationName="Winlator"; ai.apiVersion=VK_API_VERSION_1_3;
    auto enumerateVersion = reinterpret_cast<PFN_vkEnumerateInstanceVersion>(
        gipa(nullptr, "vkEnumerateInstanceVersion"));
    uint32_t loaderVersion = VK_API_VERSION_1_0;
    if (enumerateVersion && enumerateVersion(&loaderVersion) == VK_SUCCESS)
        ai.apiVersion = std::min(ai.apiVersion, loaderVersion);
    const char* ext[]={"VK_KHR_surface","VK_KHR_android_surface",
                       VK_EXT_DEBUG_UTILS_EXTENSION_NAME, nullptr};
    VkInstanceCreateInfo ci{}; ci.sType=VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    ci.pApplicationInfo=&ai; ci.enabledExtensionCount=2; ci.ppEnabledExtensionNames=ext;

    const char* validationLayer = "VK_LAYER_KHRONOS_validation";
    bool enableValidation = false;
    bool enableDebugUtils = false;
#ifdef LUDASHI_NATIVE_X11
    const VkValidationFeatureEnableEXT syncFeature = VK_VALIDATION_FEATURE_ENABLE_SYNCHRONIZATION_VALIDATION_EXT;
    VkValidationFeaturesEXT validationFeatures{};
#endif
    VkDebugUtilsMessengerCreateInfoEXT debugInfo{};
    if (validationRequested) {
        auto enumerateLayers = reinterpret_cast<PFN_vkEnumerateInstanceLayerProperties>(
            gipa(nullptr, "vkEnumerateInstanceLayerProperties"));
        uint32_t count = 0;
        if (enumerateLayers && enumerateLayers(&count, nullptr) == VK_SUCCESS) {
            std::vector<VkLayerProperties> layers(count);
            if (enumerateLayers(&count, layers.data()) == VK_SUCCESS) {
                enableValidation = std::any_of(layers.begin(), layers.end(),
                    [&](const VkLayerProperties& layer) {
                        return strcmp(layer.layerName, validationLayer) == 0;
                    });
            }
        }
        if (enableValidation) {
            ci.enabledLayerCount = 1;
            ci.ppEnabledLayerNames = &validationLayer;

            auto enumerateExtensions = reinterpret_cast<PFN_vkEnumerateInstanceExtensionProperties>(
                gipa(nullptr, "vkEnumerateInstanceExtensionProperties"));
            auto hasExtension = [&](const char* layerName, const char* name) {
                uint32_t extensionCount = 0;
                if (!enumerateExtensions ||
                    enumerateExtensions(layerName, &extensionCount, nullptr) != VK_SUCCESS)
                    return false;
                std::vector<VkExtensionProperties> extensions(extensionCount);
                return enumerateExtensions(layerName, &extensionCount, extensions.data()) == VK_SUCCESS &&
                    std::any_of(extensions.begin(), extensions.end(), [&](const VkExtensionProperties& e) {
                        return strcmp(e.extensionName, name) == 0;
                    });
            };
            if (hasExtension(nullptr, VK_EXT_DEBUG_UTILS_EXTENSION_NAME) ||
                hasExtension(validationLayer, VK_EXT_DEBUG_UTILS_EXTENSION_NAME)) {
                enableDebugUtils = true;
                ci.enabledExtensionCount = 3;
                debugInfo.sType = VK_STRUCTURE_TYPE_DEBUG_UTILS_MESSENGER_CREATE_INFO_EXT;
                debugInfo.messageSeverity = VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT |
                    VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT;
                debugInfo.messageType = VK_DEBUG_UTILS_MESSAGE_TYPE_GENERAL_BIT_EXT |
                    VK_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT |
                    VK_DEBUG_UTILS_MESSAGE_TYPE_PERFORMANCE_BIT_EXT;
                debugInfo.pfnUserCallback = logValidationMessage;
                ci.pNext = &debugInfo;
            }
#ifdef LUDASHI_NATIVE_X11
            // Explicit validation opt-in only. Core validation alone does not
            // enable the read/write hazard checks needed for stale-frame diagnosis.
            if (hasExtension(validationLayer, VK_EXT_VALIDATION_FEATURES_EXTENSION_NAME) ||
                hasExtension(nullptr, VK_EXT_VALIDATION_FEATURES_EXTENSION_NAME)) {
                ext[ci.enabledExtensionCount++] = VK_EXT_VALIDATION_FEATURES_EXTENSION_NAME;
                validationFeatures.sType = VK_STRUCTURE_TYPE_VALIDATION_FEATURES_EXT;
                validationFeatures.pNext = ci.pNext;
                validationFeatures.enabledValidationFeatureCount = 1;
                validationFeatures.pEnabledValidationFeatures = &syncFeature;
                ci.pNext = &validationFeatures;
            }
#endif
        } else {
            RLOG_E("WINLATOR_VULKAN_VALIDATION requested, but VK_LAYER_KHRONOS_validation is unavailable");
        }
    }

    VkResult result = vk_.CreateInstance(&ci, nullptr, &instance);
    if (result != VK_SUCCESS && enableValidation) {
        RLOG_E("validation instance creation failed (%d), retrying without the layer", result);
        enableValidation = false;
        enableDebugUtils = false;
        ci.enabledLayerCount = 0;
        ci.ppEnabledLayerNames = nullptr;
        ci.enabledExtensionCount = 2;
        ci.pNext = nullptr;
        result = vk_.CreateInstance(&ci, nullptr, &instance);
    }
    if (result != VK_SUCCESS) throw std::runtime_error("instance");

    loadInstanceDispatch();
    if (enableValidation) {
        RLOG_E("VK_LAYER_KHRONOS_validation enabled for Vulkan renderer (debug_utils=%d)",
               enableDebugUtils ? 1 : 0);
        if (enableDebugUtils) {
            auto createMessenger = reinterpret_cast<PFN_vkCreateDebugUtilsMessengerEXT>(
                gipa(instance, "vkCreateDebugUtilsMessengerEXT"));
            if (!createMessenger ||
                createMessenger(instance, &debugInfo, nullptr, &validationMessenger) != VK_SUCCESS) {
                RLOG_E("VK_EXT_debug_utils messenger unavailable; check Android VALIDATION logs");
            }
        }
    }
}


void VulkanRendererContext::renderLoop() {
    while (isRunning) {
        { std::unique_lock<std::mutex> lk(dirtyMutex);
           dirtyCV.wait(lk,[this]{
               return !isRunning||(!surfaceDetached.load()&&
                   (needsRender.load()||fbResized.load()||cursorMoved.load())); }); }
        if (!isRunning) break;
        try { renderFrame(); }
        catch (const std::exception& e) {
            if (!swapchainRetryPending.exchange(true)) RLOG_E("renderFrame failed: %s",e.what());
            { std::lock_guard<std::mutex> lk(renderMutex); pendingFrameSerial=0; }
            fbResized.store(true);
        }
        catch (...) {
            if (!swapchainRetryPending.exchange(true)) RLOG_E("renderFrame failed: unknown exception");
            { std::lock_guard<std::mutex> lk(renderMutex); pendingFrameSerial=0; }
            fbResized.store(true);
        }
        if (swapchainRetryPending.load()) {
            std::unique_lock<std::mutex> lk(dirtyMutex);
            dirtyCV.wait_for(lk,std::chrono::milliseconds(50),[this]{
                return !isRunning||surfaceDetached.load(); });
        }
    }
}


#ifdef LUDASHI_NATIVE_X11
void VulkanRendererContext::prepareNativeGpuTiming(uint32_t slot) {
    if (!nativeGpuAttempted) {
        nativeGpuAttempted = true;
        VkPhysicalDeviceProperties properties{};
        vk_.GetPhysicalDeviceProperties(physicalDevice, &properties);
        nativeTimestampPeriod = properties.limits.timestampPeriod;
        uint32_t count{};
        vk_.GetPhysicalDeviceQueueFamilyProperties(physicalDevice, &count, nullptr);
        std::vector<VkQueueFamilyProperties> queues(count);
        vk_.GetPhysicalDeviceQueueFamilyProperties(physicalDevice, &count, queues.data());
        if (graphicsQueueFamilyIndex < count)
            nativeTimestampBits = queues[graphicsQueueFamilyIndex].timestampValidBits;
        if (nativeTimestampBits && nativeTimestampPeriod > 0.f &&
            vk_.CreateQueryPool && vk_.DestroyQueryPool && vk_.GetQueryPoolResults &&
            vk_.CmdResetQueryPool && vk_.CmdWriteTimestamp) {
            VkQueryPoolCreateInfo info{};
            info.sType = VK_STRUCTURE_TYPE_QUERY_POOL_CREATE_INFO;
            info.queryType = VK_QUERY_TYPE_TIMESTAMP;
            info.queryCount = MAX_FRAMES_IN_FLIGHT * 2;
            if (vk_.CreateQueryPool(device, &info, nullptr, &nativeGpuQueries) != VK_SUCCESS)
                nativeGpuQueries = VK_NULL_HANDLE;
        }
        __android_log_print(ANDROID_LOG_INFO, "Winlator_NativeX11",
            "X11GpuTiming supported=%d timestamp_bits=%u period_ns=%.3f mode=nonblocking device=%s driver=%u",
            nativeGpuQueries != VK_NULL_HANDLE, nativeTimestampBits, nativeTimestampPeriod, properties.deviceName, properties.driverVersion);
    }
    if (!nativeGpuPending[slot]) return;
    nativeGpuPending[slot] = false;
    // Slot fence has already signaled. Never add WAIT_BIT or a driver wait for
    // diagnostics, including when a driver returns an unavailable query.
    uint64_t values[4]{}; // timestamp, availability for each query
    const VkResult result = vk_.GetQueryPoolResults(device, nativeGpuQueries, slot * 2, 2,
        sizeof(values), values, sizeof(uint64_t) * 2,
        VK_QUERY_RESULT_64_BIT | VK_QUERY_RESULT_WITH_AVAILABILITY_BIT);
    if (result == VK_SUCCESS && values[1] && values[3]) {
        const uint64_t mask = nativeTimestampBits >= 64 ? UINT64_MAX :
            ((uint64_t(1) << nativeTimestampBits) - 1);
        const double ns = double((values[2] - values[0]) & mask) * nativeTimestampPeriod;
        if (std::isfinite(ns) && ns >= 0. && ns < double(UINT64_MAX))
            nativeMetrics.gpu.Add(uint64_t(ns));
        else ++nativeMetrics.gpuUnavailable;
    } else ++nativeMetrics.gpuUnavailable;
}
void VulkanRendererContext::beginNativeGpuTiming(VkCommandBuffer cb) {
    if (!nativeDiagnosticsEnabled || nativeGpuQueries == VK_NULL_HANDLE) return;
    vk_.CmdResetQueryPool(cb, nativeGpuQueries, currentFrame * 2, 2);
    vk_.CmdWriteTimestamp(cb, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, nativeGpuQueries, currentFrame * 2);
}
void VulkanRendererContext::endNativeGpuTiming(VkCommandBuffer cb) {
    if (!nativeDiagnosticsEnabled || nativeGpuQueries == VK_NULL_HANDLE) return;
    vk_.CmdWriteTimestamp(cb, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, nativeGpuQueries, currentFrame * 2 + 1);
}

void VulkanRendererContext::reportNativeMetrics() {
    auto& m = nativeMetrics;
    const auto now = NativeVulkanMetrics::Clock::now();
    if (m.window == NativeVulkanMetrics::Clock::time_point{}) m.window = now;
    const double seconds = std::chrono::duration<double>(now - m.window).count();
    if (seconds < 1.) return;
    const auto& s = m.stages;
    __android_log_print(ANDROID_LOG_INFO, "Winlator_NativeX11",
        "X11VulkanMetrics seconds=%.2f frames=%llu opaque=%llu no_clear=%llu "
        "slot_us(avg/max)=%.1f/%.1f acquire_us(avg/max)=%.1f/%.1f "
        "image_wait_us(avg/max)=%.1f/%.1f prepare_us(avg/max)=%.1f/%.1f record_us(avg/max)=%.1f/%.1f "
        "submit_us(avg/max)=%.1f/%.1f present_us(avg/max)=%.1f/%.1f "
        "gpu_span_us(avg/max)=%.1f/%.1f gpu_samples=%llu gpu_unavailable=%llu "
        "cmd_cache_hit=%llu cmd_cache_miss=%llu cmd_cache_bypass=%llu cmd_cache_enabled=%d "
        "cache_layers=%llu cache_upload=%llu cache_transition=%llu cache_non_ahb=%llu cache_effect=%llu cache_layer_limit=4",
        seconds, (unsigned long long)m.frames, (unsigned long long)m.opaque, (unsigned long long)m.noClear,
        s[0].AverageUs(), s[0].MaximumUs(), s[1].AverageUs(), s[1].MaximumUs(),
        s[2].AverageUs(), s[2].MaximumUs(), s[3].AverageUs(), s[3].MaximumUs(),
        s[4].AverageUs(), s[4].MaximumUs(), s[5].AverageUs(), s[5].MaximumUs(),
        s[6].AverageUs(), s[6].MaximumUs(),
        m.gpu.AverageUs(), m.gpu.MaximumUs(), (unsigned long long)m.gpu.count,
        (unsigned long long)m.gpuUnavailable, (unsigned long long)m.cacheHits,
        (unsigned long long)m.cacheMisses, (unsigned long long)m.cacheBypass, nativeCommandCacheEnabled,
        (unsigned long long)m.bypassLayers, (unsigned long long)m.bypassUploads,
        (unsigned long long)m.bypassTransitions, (unsigned long long)m.bypassNonAHB,
        (unsigned long long)m.bypassEffects);
    m = {};
    m.window = now;
}
#endif


void VulkanRendererContext::renderFrame() {
    std::shared_lock<std::shared_mutex> frameLock(frameMutex);
#ifdef LUDASHI_NATIVE_X11
    using NativeClock = NativeVulkanMetrics::Clock;
    const bool nativeTrace = nativeDiagnosticsEnabled;
#endif

    needsRender.store(false,std::memory_order_relaxed);
    cursorMoved.store(false,std::memory_order_relaxed);

    if (surfaceDetached.load(std::memory_order_acquire)) return;
    if (surfaceWidth==0||surfaceHeight==0) { swapchainRetryPending.store(true); return; }

    if (fbResized.load()) {
        for (auto& f:inFlightFences) vk_.WaitForFences(device,1,&f,VK_TRUE,UINT64_MAX);
        vk_.DeviceWaitIdle(device);
        cleanupSwapchain();
        // A successful acquire followed by a failed submit leaves its semaphore
        // signaled. Retire acquire semaphores only while recreating the swapchain.
        VkSemaphoreCreateInfo semInfo{}; semInfo.sType=VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO;
        for (auto& sem:imgAvailSems) {
            if (sem!=VK_NULL_HANDLE) vk_.DestroySemaphore(device,sem,nullptr);
            sem=VK_NULL_HANDLE;
            if (vk_.CreateSemaphore(device,&semInfo,nullptr,&sem)!=VK_SUCCESS)
                throw std::runtime_error("recreate acquire semaphore");
        }
        bool ok=false;
        try{createSwapchain();createFramebuffers();createCmdBufs();imgInFlight.assign(swapchainImages.size(),VK_NULL_HANDLE);ok=true;}
        catch(const std::exception& e){
            if (!swapchainRetryPending.exchange(true)) RLOG_E("swapchain recreate failed: %s",e.what());
        }
        if (ok) {
            fbResized.store(false);
            swapchainRetryPending.store(false);
            needsRender.store(true);
            dirtyCV.notify_one();
        }
        return;
    }

    if (swapchain==VK_NULL_HANDLE || cmdBufs.empty()) {
        fbResized.store(true);
        swapchainRetryPending.store(true);
        return;
    }
    if (currentFrame >= cmdBufs.size() || cmdBufs[currentFrame] == VK_NULL_HANDLE) {
        fbResized.store(true);
        swapchainRetryPending.store(true);
        return;
    }
    bool currentFenceWaited = false;
#ifdef LUDASHI_NATIVE_X11
    const auto nativeSlotStart = nativeTrace ? NativeClock::now() : NativeClock::time_point{};
#endif
    VkResult fenceState=vk_.GetFenceStatus ? vk_.GetFenceStatus(device,inFlightFences[currentFrame]) : VK_NOT_READY;
    if (fenceState==VK_NOT_READY) {
        if (vk_.WaitForFences(device,1,&inFlightFences[currentFrame],VK_TRUE,UINT64_MAX)!=VK_SUCCESS)
            throw std::runtime_error("frame fence wait");
        currentFenceWaited = true;
    } else if (fenceState!=VK_SUCCESS) throw std::runtime_error("frame fence status");
#ifdef LUDASHI_NATIVE_X11
    NativeForgetCompletedImageFence(imgInFlight, inFlightFences[currentFrame]);
    if (nativeTrace) {
        nativeMetrics.RecordStage(NativeVulkanMetrics::Slot, nativeSlotStart);
        prepareNativeGpuTiming(currentFrame);
    } else nativeGpuPending[currentFrame] = false;
#endif
    completedSerial=std::max(completedSerial,slotSerial[currentFrame]);
    if (retirePending.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> lk(renderMutex);
        if (!deleteQueue.empty()) {
            size_t keep=0;
            for (auto& retired:deleteQueue) {
                if (retired.serial<=completedSerial) destroyTexNow(retired);
                else deleteQueue[keep++]=std::move(retired);
            }
            deleteQueue.resize(keep);
        }
        retirePending.store(!deleteQueue.empty(),std::memory_order_release);
    }

    bool useFrameGeneration = frameGenRequested && frameGenerationActive();
    uint32_t generatedCount = 0;
    if (useFrameGeneration && frameGenEngine == 0) {
        vkr_lsfg_set_refresh_rate(frameGen, frameGenRefreshRate);
        generatedCount = std::min({vkr_lsfg_plan(frameGen, frameGenCapacity(),
            frameGenSourceFrames.load(std::memory_order_relaxed)),
            frameGenCapacity(), MAX_FRAMEGEN_GENERATIONS});
    }

    uint32_t imgIdx;
#ifdef LUDASHI_NATIVE_X11
    const auto nativeAcquireStart = nativeTrace ? NativeClock::now() : NativeClock::time_point{};
#endif
    VkResult res=vk_.AcquireNextImageKHR(device,swapchain,UINT64_MAX,imgAvailSems[currentFrame],VK_NULL_HANDLE,&imgIdx);
#ifdef LUDASHI_NATIVE_X11
    if (nativeTrace) nativeMetrics.RecordStage(NativeVulkanMetrics::Acquire, nativeAcquireStart);
#endif
    if (res==VK_ERROR_OUT_OF_DATE_KHR||res==VK_ERROR_SURFACE_LOST_KHR){fbResized.store(true);return;}
    if (res!=VK_SUCCESS&&res!=VK_SUBOPTIMAL_KHR) return;
    if (imgIdx >= swapchainFBs.size() || imgIdx >= swapchainImages.size()) {
        RLOG_E("renderFrame: invalid acquired image index=%u (fb=%zu images=%zu)",
            imgIdx, swapchainFBs.size(), swapchainImages.size());
        return;
    }

#ifdef LUDASHI_NATIVE_X11
    const auto nativeImageWaitStart = nativeTrace ? NativeClock::now() : NativeClock::time_point{};
#endif
    if (imgInFlight.size()!=swapchainImages.size()) imgInFlight.assign(swapchainImages.size(),VK_NULL_HANDLE);
    if (imgInFlight[imgIdx]!=VK_NULL_HANDLE &&
        (!currentFenceWaited || imgInFlight[imgIdx] != inFlightFences[currentFrame])) {
        if (!vk_.GetFenceStatus || vk_.GetFenceStatus(device, imgInFlight[imgIdx]) == VK_NOT_READY)
            vk_.WaitForFences(device,1,&imgInFlight[imgIdx],VK_TRUE,UINT64_MAX);
    }
    imgInFlight[imgIdx]=inFlightFences[currentFrame];

#ifdef LUDASHI_NATIVE_X11
    if (nativeTrace) nativeMetrics.RecordStage(NativeVulkanMetrics::ImageWait, nativeImageWaitStart);
    const auto nativePrepareStart = nativeTrace ? NativeClock::now() : NativeClock::time_point{};
    // Java updates its scene while acquire blocks. The native adapter must also
    // bind the newest retained scene here, rather than pinning a producer buffer
    // throughout a potentially whole-refresh acquire wait.
    try {
        if (nativeFrameReady) nativeFrameReady(nativeFrameReadyData);
    } catch (...) {
        // Acquire already signaled its semaphore. Recover through the existing
        // swapchain path before another acquire can reuse it after an import error.
        fbResized.store(true);
        swapchainRetryPending.store(true);
        throw;
    }
#endif
#ifndef LUDASHI_NATIVE_X11
    vk_.ResetCommandBuffer(cmdBufs[currentFrame],0);
#endif
    // Native command reset is deferred until cache selection.

    float ox,oy,sx,sy,cw,ch;
    short ptrX,ptrY,curHotX,curHotY,curW,curH; bool curVis;
    VkBuffer curUpload=VK_NULL_HANDLE; bool hasCurUpload=false;
    VkRect2D effectiveScissor{{0,0},swapchainExt};
    struct PendingAHBTransition { AHardwareBuffer* ahb; VkImage image; };
    struct PendingTexTransition { int64_t id; VkImage image; };
    std::vector<PendingAHBTransition> pendingAHB;
    std::vector<PendingTexTransition> pendingTex;

    {
        std::lock_guard<std::mutex> lk(renderMutex);

        // WFG samples the committed source count under the same lock as the
        // textures. Java publishes it with content; X++ has finished late latch.
        if (useFrameGeneration && frameGenEngine == 1) {
            generatedCount = std::min({vkr_wfg_plan(wfg, frameGenCapacity(),
                frameGenSourceFrames.load(std::memory_order_relaxed), frameGenRefreshRate),
                frameGenCapacity(), MAX_FRAMEGEN_GENERATIONS});
            if (!vkr_wfg_needs_history(wfg)) useFrameGeneration = false;
        }

        // Pin the draw list before releasing renderMutex: removeWindow may run
        // while commands are recorded but before their submit reaches the GPU.
        pendingFrameSerial=++submittedSerial;

        ox=sceneOffsetX; oy=sceneOffsetY; sx=sceneScaleX; sy=sceneScaleY;
        cw=(float)containerWidth; ch=(float)containerHeight;
        ptrX=(short)pointerX.load(); ptrY=(short)pointerY.load();
        curHotX=cursorHotX; curHotY=cursorHotY;
        curVis=cursorVisible.load();

        if (hasCustomScissor) effectiveScissor = rotateRectLogicalToIdentity(customScissor);

        if (treeDirty) { rebuildRenderListFromTree(); treeDirty = false; }

        frameDraws.clear();
        for (auto& re:renderList) {
            auto it=texMap.find(re.id);
            if (it==texMap.end()) continue;
            WinTex& wt=it->second;
            if (wt.ds==VK_NULL_HANDLE) continue;
            DrawEntry de{wt.img,wt.ds,VK_NULL_HANDLE,re.x,re.y,wt.w,wt.h};
            de.isAHB=wt.isAHB;
            if (wt.isAHB) {
                auto cit=ahbImportCache.find(wt.ahb);
                if (cit!=ahbImportCache.end() && cit->second.img==wt.img &&
                    cit->second.needsTransition &&
                    std::none_of(pendingAHB.begin(),pendingAHB.end(),
                        [&](const PendingAHBTransition& p){return p.image==wt.img;})) {
                    de.needsTransition=true;
                    pendingAHB.push_back({wt.ahb,wt.img});
                }
            } else if (wt.needsTransition &&
                std::none_of(pendingTex.begin(),pendingTex.end(),
                    [&](const PendingTexTransition& p){return p.image==wt.img;})) {
                de.needsTransition=true;
                pendingTex.push_back({re.id,wt.img});
            }
            if (wt.dirty && !wt.isAHB && wt.stg!=VK_NULL_HANDLE) { de.upload=wt.stg; wt.dirty=false; }
            else if (wt.isAHB) { wt.dirty=false; }
            frameDraws.push_back(de);
        }

        if (isCursorImageDirty.load() && !cursorPixels.empty()) {
            if (cursorImg==VK_NULL_HANDLE || cursorTexW!=cursorPendingW || cursorTexH!=cursorPendingH) {
                // The shared cursor descriptor and old image view can still be
                // referenced by either frame slot. Resizes are rare; wait only
                // here, never on pointer motion or same-size cursor updates.
                if (cursorImg!=VK_NULL_HANDLE)
                    for (auto& fence:inFlightFences)
                        if (vk_.WaitForFences(device,1,&fence,VK_TRUE,UINT64_MAX)!=VK_SUCCESS)
                            throw std::runtime_error("cursor resize fence wait");
                ensureCursorTex(cursorPendingW,cursorPendingH);
            }
            VkDeviceSize csz=(VkDeviceSize)cursorTexW*cursorTexH*4;
            ensureCursorStaging(csz,currentFrame);
            memcpy(cursorStgP[currentFrame],cursorPixels.data(),(size_t)csz);
            isCursorImageDirty.store(false); hasCurUpload=true; curUpload=cursorStg[currentFrame];
        }
        curW=cursorTexW; curH=cursorTexH;
    }

#ifdef LUDASHI_NATIVE_X11
    if (nativeTrace) nativeMetrics.RecordStage(NativeVulkanMetrics::Prepare, nativePrepareStart);
    const auto nativeRecordStart = nativeTrace ? NativeClock::now() : NativeClock::time_point{};
#endif
    VkCommandBuffer selectedCommand = cmdBufs[currentFrame];
    bool reuseCommand = false;
#ifdef LUDASHI_NATIVE_X11
    // A game may have static CPU-origin desktop/overlay textures behind it.
    // Reuse their read-only GPU commands too, but never cache uploads/transitions.
    const bool cacheLayers = !frameDraws.empty() && frameDraws.size() <= NATIVE_COMMAND_MAX_LAYERS;
    const bool cacheHasAHB = cacheLayers && std::any_of(frameDraws.begin(), frameDraws.end(), [](const auto& d) { return d.isAHB; });
    const bool cacheTexturesReady = cacheLayers && std::all_of(frameDraws.begin(), frameDraws.end(), [](const auto& d) {
        return d.img != VK_NULL_HANDLE && d.ds != VK_NULL_HANDLE && !d.needsTransition && d.upload == VK_NULL_HANDLE;
    });
    const bool cacheEligible = nativeCommandCacheEnabled && !useFrameGeneration && cacheLayers && cacheHasAHB &&
        cacheTexturesReady && !hasCurUpload && (filterMode == 0 || filterMode == 1) && postFXMode == 0 && stretchMode == 0;
    // A secondary scene buffer keeps cursor motion out of the scene cache key.
    // Hidden cursors keep the existing complete-primary replay fast path.
    const bool splitCursor = cacheEligible && curVis && cursorImg != VK_NULL_HANDLE && cursorDS != VK_NULL_HANDLE;
    nativeSceneCommand = VK_NULL_HANDLE;
    nativeSceneReplay = false;
    NativeCommandKey commandKey;
    NativeCommandCache<VkCommandBuffer, MAX_FRAMES_IN_FLIGHT>::Entry* cacheEntry = nullptr;
    if (cacheEligible) {
        commandKey.Add(nativeTextureEpoch); commandKey.Add(imgIdx);
        commandKey.Add(frameDraws.size());
        for (const auto& d : frameDraws) {
            commandKey.Add(d.img); commandKey.Add(d.ds); commandKey.Add(d.isAHB);
            commandKey.Add(d.x); commandKey.Add(d.y); commandKey.Add(d.w); commandKey.Add(d.h);
        }
        commandKey.Add(filterMode);
        commandKey.Add(ox); commandKey.Add(oy); commandKey.Add(sx); commandKey.Add(sy);
        commandKey.Add(cw); commandKey.Add(ch);
        commandKey.Add(effectiveScissor.offset.x); commandKey.Add(effectiveScissor.offset.y);
        commandKey.Add(effectiveScissor.extent.width); commandKey.Add(effectiveScissor.extent.height);
        commandKey.Add(pipeline); commandKey.Add(opaquePipeline); commandKey.Add(renderPass);
        commandKey.Add(nativeNoClearPass); commandKey.Add(swapRB);
        const auto queryPool = nativeTrace ? nativeGpuQueries : VK_NULL_HANDLE;
        commandKey.Add(queryPool);
        const bool drawsCursor = curVis && cursorImg != VK_NULL_HANDLE && cursorDS != VK_NULL_HANDLE;
        commandKey.Add(drawsCursor); commandKey.Add(splitCursor);
        if (drawsCursor && !splitCursor) {
            commandKey.Add(cursorImg); commandKey.Add(cursorDS);
            commandKey.Add(ptrX); commandKey.Add(ptrY); commandKey.Add(curHotX); commandKey.Add(curHotY);
            commandKey.Add(curW); commandKey.Add(curH);
        }
        const auto cached = nativeCommands.Find(currentFrame, commandKey);
        if (cached != VK_NULL_HANDLE) {
            if (splitCursor) { nativeSceneCommand = cached; nativeSceneReplay = true; }
            else { selectedCommand = cached; reuseCommand = true; }
            if (nativeTrace) ++nativeMetrics.cacheHits;
        } else {
            cacheEntry = &nativeCommands.Replace(currentFrame);
            // Vulkan command-buffer level is fixed at allocation. Eviction may
            // reuse a slot previously occupied by the other cursor path.
            if (cacheEntry->command != VK_NULL_HANDLE && cacheEntry->secondary != splitCursor) {
                vk_.FreeCommandBuffers(device, cmdPool, 1, &cacheEntry->command);
                cacheEntry->command = VK_NULL_HANDLE;
            }
            if (cacheEntry->command == VK_NULL_HANDLE) {
                cacheEntry->secondary = splitCursor;
                VkCommandBufferAllocateInfo allocation{};
                allocation.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
                allocation.commandPool = cmdPool; allocation.level = splitCursor ? VK_COMMAND_BUFFER_LEVEL_SECONDARY : VK_COMMAND_BUFFER_LEVEL_PRIMARY;
                allocation.commandBufferCount = 1;
                if (vk_.AllocateCommandBuffers(device, &allocation, &cacheEntry->command) != VK_SUCCESS) {
                    cacheEntry->command = VK_NULL_HANDLE;
                    cacheEntry = nullptr; // Allocation failure retains the general path.
                }
            }
            if (cacheEntry) {
                if (splitCursor) nativeSceneCommand = cacheEntry->command;
                else selectedCommand = cacheEntry->command;
            }
            if (nativeTrace) ++nativeMetrics.cacheMisses;
        }
    } else if (nativeTrace) {
        ++nativeMetrics.cacheBypass;
        nativeMetrics.bypassLayers += !cacheLayers;
        nativeMetrics.bypassUploads += hasCurUpload || std::any_of(frameDraws.begin(), frameDraws.end(), [](const auto& d) { return d.upload != VK_NULL_HANDLE; });
        nativeMetrics.bypassTransitions += std::any_of(frameDraws.begin(), frameDraws.end(), [](const auto& d) { return d.needsTransition; });
        nativeMetrics.bypassNonAHB += !std::any_of(frameDraws.begin(), frameDraws.end(), [](const auto& d) { return d.isAHB; });
        nativeMetrics.bypassEffects += useFrameGeneration || (filterMode != 0 && filterMode != 1) || postFXMode != 0 || stretchMode != 0;
    }
#endif
    if (!reuseCommand) {
#ifdef LUDASHI_NATIVE_X11
        vk_.ResetCommandBuffer(selectedCommand, 0);
#endif
        recordCmdBuf(selectedCommand,imgIdx,frameDraws,
            frameAhbTransitions,framePreUpload,framePostUpload,
            curUpload,hasCurUpload,
            ox,oy,sx,sy,cw,ch,ptrX,ptrY,curHotX,curHotY,curW,curH,curVis,
            effectiveScissor, generatedCount, useFrameGeneration);
#ifdef LUDASHI_NATIVE_X11
        if (cacheEntry) { cacheEntry->key = commandKey; cacheEntry->valid = true; }
#endif
    }
#ifdef LUDASHI_NATIVE_X11
    if (nativeTrace) nativeMetrics.RecordStage(NativeVulkanMetrics::Record, nativeRecordStart);
#endif

    VkSemaphore wSem[]={imgAvailSems[currentFrame]};
    VkSemaphore sSem[]={useFrameGeneration ? frameGenRenderDoneSems[imgIdx] : renderDoneSems[imgIdx]};
    VkPipelineStageFlags waitStage=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
    if (useFrameGeneration) {
        waitStage=VK_PIPELINE_STAGE_TRANSFER_BIT;
        if (frameGenSwapchainStorage) waitStage|=VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT;
    }
    VkPipelineStageFlags wStage[]={waitStage};
    VkSubmitInfo si{}; si.sType=VK_STRUCTURE_TYPE_SUBMIT_INFO;
    si.waitSemaphoreCount=1; si.pWaitSemaphores=wSem; si.pWaitDstStageMask=wStage;
    si.commandBufferCount=1; si.pCommandBuffers=&selectedCommand;
    si.signalSemaphoreCount=1; si.pSignalSemaphores=sSem;

    vk_.ResetFences(device,1,&inFlightFences[currentFrame]);
#ifdef LUDASHI_NATIVE_X11
    const auto nativeSubmitStart = nativeTrace ? NativeClock::now() : NativeClock::time_point{};
#endif
    const VkResult submitResult = vk_.QueueSubmit(graphicsQueue,1,&si,inFlightFences[currentFrame]);
#ifdef LUDASHI_NATIVE_X11
    if (nativeTrace) nativeMetrics.RecordStage(NativeVulkanMetrics::Submit, nativeSubmitStart);
#endif
    if (submitResult!=VK_SUCCESS) {
        { std::lock_guard<std::mutex> lk(renderMutex);
          pendingFrameSerial=0;
          if (hasCurUpload) isCursorImageDirty.store(true);
        }
        vk_.DestroyFence(device,inFlightFences[currentFrame],nullptr);
        VkFenceCreateInfo fi{}; fi.sType=VK_STRUCTURE_TYPE_FENCE_CREATE_INFO; fi.flags=VK_FENCE_CREATE_SIGNALED_BIT;
        vk_.CreateFence(device,&fi,nullptr,&inFlightFences[currentFrame]);
        fbResized.store(true);
        swapchainRetryPending.store(true);
        return;
    }
#ifdef LUDASHI_NATIVE_X11
    nativeGpuPending[currentFrame] = nativeTrace && nativeGpuQueries != VK_NULL_HANDLE;
#endif
    {
        std::lock_guard<std::mutex> lk(renderMutex);
        slotSerial[currentFrame]=pendingFrameSerial;
        pendingFrameSerial=0;
        for (const auto& p:pendingAHB) {
            auto it=ahbImportCache.find(p.ahb);
            if (it!=ahbImportCache.end() && it->second.img==p.image)
                it->second.needsTransition=false;
        }
        for (const auto& p:pendingTex) {
            auto it=texMap.find(p.id);
            if (it!=texMap.end() && it->second.img==p.image)
                it->second.needsTransition=false;
        }
    }
    VkSwapchainKHR scs[]={swapchain};
    VkPresentInfoKHR pi{}; pi.sType=VK_STRUCTURE_TYPE_PRESENT_INFO_KHR;
    pi.waitSemaphoreCount=1; pi.pWaitSemaphores=sSem; pi.swapchainCount=1; pi.pSwapchains=scs; pi.pImageIndices=&imgIdx;

#ifdef LUDASHI_NATIVE_X11
    const auto nativePresentStart = nativeTrace ? NativeClock::now() : NativeClock::time_point{};
#endif
    res = vk_.QueuePresentKHR(graphicsQueue, &pi);
#ifdef LUDASHI_NATIVE_X11
    if (nativeTrace) {
        nativeMetrics.RecordStage(NativeVulkanMetrics::Present, nativePresentStart);
        ++nativeMetrics.frames;
        reportNativeMetrics();
    }
#endif

    bool recreateSwapchain = res==VK_ERROR_OUT_OF_DATE_KHR || res==VK_ERROR_SURFACE_LOST_KHR || res==VK_SUBOPTIMAL_KHR;
    const bool firstPresented = res==VK_SUCCESS || res==VK_SUBOPTIMAL_KHR;
    if (useFrameGeneration && generatedCount > 0 && firstPresented)
        frameGenGeneratedFrames.fetch_add(1, std::memory_order_relaxed);
    auto presentImage = [&](uint32_t index, VkSemaphore semaphore) -> bool {
        VkPresentInfoKHR pi{}; pi.sType=VK_STRUCTURE_TYPE_PRESENT_INFO_KHR;
        pi.waitSemaphoreCount=1; pi.pWaitSemaphores=&semaphore;
        pi.swapchainCount=1; pi.pSwapchains=&swapchain; pi.pImageIndices=&index;
        const VkResult result=vk_.QueuePresentKHR(graphicsQueue,&pi);
        if (result==VK_ERROR_OUT_OF_DATE_KHR || result==VK_ERROR_SURFACE_LOST_KHR || result==VK_SUBOPTIMAL_KHR)
            recreateSwapchain=true;
        const bool queued=result==VK_SUCCESS || result==VK_SUBOPTIMAL_KHR;
        return queued;
    };
    // Some Android WSI implementations expose several swapchain images but
    // permit only one image to be dequeued at a time.  Present each output
    // before acquiring the next one.  With storage-capable swapchains,
    // interpolated outputs are generated directly into the acquired image;
    // the final output is the real frame and needs only one image copy.
    if (useFrameGeneration && generatedCount > 0 && firstPresented &&
        !recreateSwapchain) {
        for (uint32_t output = 1; output <= generatedCount; ++output) {
            const uint32_t slot = output - 1;
            if (!vk_.GetFenceStatus ||
                vk_.GetFenceStatus(device, inFlightFences[currentFrame]) == VK_NOT_READY) {
                vk_.WaitForFences(device, 1, &inFlightFences[currentFrame],
                                  VK_TRUE, UINT64_MAX);
            }

            uint32_t nextIndex = 0;
            const VkResult acquireResult = vk_.AcquireNextImageKHR(
                device, swapchain, UINT64_MAX,
                frameGenAcquireSems[currentFrame][slot], VK_NULL_HANDLE, &nextIndex);
            if (acquireResult == VK_ERROR_OUT_OF_DATE_KHR ||
                acquireResult == VK_ERROR_SURFACE_LOST_KHR) {
                recreateSwapchain = true;
                break;
            }
            if ((acquireResult != VK_SUCCESS && acquireResult != VK_SUBOPTIMAL_KHR) ||
                nextIndex >= swapchainImages.size()) {
                FGLOG_E("Frame generation sequential acquire %u/%u failed: %d index=%u",
                       output, generatedCount, (int)acquireResult, nextIndex);
                recreateSwapchain = true;
                break;
            }

            VkFence imageFence = imgInFlight[nextIndex];
            if (imageFence != VK_NULL_HANDLE &&
                imageFence != inFlightFences[currentFrame] &&
                (!vk_.GetFenceStatus || vk_.GetFenceStatus(device, imageFence) == VK_NOT_READY)) {
                vk_.WaitForFences(device, 1, &imageFence, VK_TRUE, UINT64_MAX);
            }

            VkCommandBuffer presentCmd = frameGenPresentCmdBufs[currentFrame][slot];
            vk_.ResetCommandBuffer(presentCmd, 0);
            recordFrameGenOutputCmd(presentCmd, output, generatedCount, nextIndex);

            VkPipelineStageFlags waitStage =
                frameGenSwapchainStorage && output < generatedCount
                    ? VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT
                    : VK_PIPELINE_STAGE_TRANSFER_BIT;
            VkSemaphore waitSemaphore = frameGenAcquireSems[currentFrame][slot];
            VkSemaphore signalSemaphore = frameGenRenderDoneSems[nextIndex];
            VkSubmitInfo presentSubmit{};
            presentSubmit.sType = VK_STRUCTURE_TYPE_SUBMIT_INFO;
            presentSubmit.waitSemaphoreCount = 1;
            presentSubmit.pWaitSemaphores = &waitSemaphore;
            presentSubmit.pWaitDstStageMask = &waitStage;
            presentSubmit.commandBufferCount = 1;
            presentSubmit.pCommandBuffers = &presentCmd;
            presentSubmit.signalSemaphoreCount = 1;
            presentSubmit.pSignalSemaphores = &signalSemaphore;

            vk_.ResetFences(device, 1, &inFlightFences[currentFrame]);
            imgInFlight[nextIndex] = inFlightFences[currentFrame];
            if (vk_.QueueSubmit(graphicsQueue, 1, &presentSubmit,
                                inFlightFences[currentFrame]) != VK_SUCCESS) {
                vk_.DestroyFence(device, inFlightFences[currentFrame], nullptr);
                VkFenceCreateInfo fi{}; fi.sType=VK_STRUCTURE_TYPE_FENCE_CREATE_INFO;
                fi.flags=VK_FENCE_CREATE_SIGNALED_BIT;
                vk_.CreateFence(device, &fi, nullptr, &inFlightFences[currentFrame]);
                fbResized.store(true);
                swapchainRetryPending.store(true);
                return;
            }
            const bool outputPresented = presentImage(nextIndex, signalSemaphore);
            if (output < generatedCount && outputPresented)
                frameGenGeneratedFrames.fetch_add(1, std::memory_order_relaxed);
            if (!outputPresented || recreateSwapchain) break;
        }
    }

    if (recreateSwapchain) {
        fbResized.store(true);
        dirtyCV.notify_one();
    }
    currentFrame=(currentFrame+1)%MAX_FRAMES_IN_FLIGHT;
}

#pragma GCC diagnostic pop
