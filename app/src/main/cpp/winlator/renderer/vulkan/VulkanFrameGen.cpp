#pragma GCC diagnostic push
#pragma GCC diagnostic ignored "-Wmissing-field-initializers"
#include "VulkanRendererContext.h"
#include "lsfg/vkr_lsfg.h"
#include "wfg/vkr_wfg.h"
#include <algorithm>
#include <stdexcept>

uint32_t VulkanRendererContext::desiredFrameGenGenerations() const {
    if (!frameGenRequested) return 0;
    if (frameGenTargetRate != 0) return MAX_FRAMEGEN_GENERATIONS;
    const uint32_t multiplier = std::clamp(frameGenMultiplier, 2u, 4u);
    return std::min(multiplier - 1u, MAX_FRAMEGEN_GENERATIONS);
}

uint32_t VulkanRendererContext::frameGenCapacity() const {
    if (swapchainImages.empty()) return 0;
    return std::min(desiredFrameGenGenerations(), MAX_FRAMEGEN_GENERATIONS);
}

bool VulkanRendererContext::frameGenerationActive() const {
    if (!frameGenRequested || !frameGenerationDeviceSupported() || !frameGenSurfaceSupported ||
        !frameGenPrepared || (frameGenEngine == 1 ? !wfg : !frameGen) || frameGenCapacity() == 0 ||
        frameGenRenderDoneSems.size() != swapchainImages.size()) {
        return false;
    }
    for (const auto& buffers : frameGenPresentCmdBufs)
        for (uint32_t i = 0; i < frameGenCapacity(); ++i)
            if (buffers[i] == VK_NULL_HANDLE) return false;
    const uint32_t requiredTargets = MAX_FRAMES_IN_FLIGHT +
        (frameGenSwapchainStorage ? 0u : frameGenCapacity());
    return frameGenTargets.size() >= requiredTargets;
}

bool VulkanRendererContext::createFrameGenTargets(uint32_t count) {
    if (count < MAX_FRAMES_IN_FLIGHT || count > MAX_FRAMEGEN_TARGETS ||
        swapchainExt.width == 0 || swapchainExt.height == 0 ||
        frameGenRenderPass == VK_NULL_HANDLE) {
        return false;
    }
    if (frameGenTargets.size() == count && !frameGenTargets.empty() &&
        frameGenTargets[0].width == swapchainExt.width &&
        frameGenTargets[0].height == swapchainExt.height) {
        return true;
    }

    destroyFrameGenTargets();
    frameGenTargets.resize(count);
    try {
        for (FrameGenTarget& target : frameGenTargets) {
            target.width = swapchainExt.width;
            target.height = swapchainExt.height;

            VkImageCreateInfo imageInfo{};
            imageInfo.sType = VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO;
            imageInfo.imageType = VK_IMAGE_TYPE_2D;
            imageInfo.format = swapchainFmt;
            imageInfo.extent = {target.width, target.height, 1};
            imageInfo.mipLevels = 1;
            imageInfo.arrayLayers = 1;
            imageInfo.samples = VK_SAMPLE_COUNT_1_BIT;
            imageInfo.tiling = VK_IMAGE_TILING_OPTIMAL;
            imageInfo.usage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT |
                              VK_IMAGE_USAGE_SAMPLED_BIT |
                              VK_IMAGE_USAGE_STORAGE_BIT |
                              VK_IMAGE_USAGE_TRANSFER_SRC_BIT;
            imageInfo.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
            imageInfo.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
            if (vk_.CreateImage(device, &imageInfo, nullptr, &target.image) != VK_SUCCESS)
                throw std::runtime_error("framegen image");

            VkMemoryRequirements requirements{};
            vk_.GetImageMemoryRequirements(device, target.image, &requirements);
            VkMemoryAllocateInfo memoryInfo{};
            memoryInfo.sType = VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO;
            memoryInfo.allocationSize = requirements.size;
            memoryInfo.memoryTypeIndex = findMemType(
                requirements.memoryTypeBits, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
            if (vk_.AllocateMemory(device, &memoryInfo, nullptr, &target.memory) != VK_SUCCESS ||
                vk_.BindImageMemory(device, target.image, target.memory, 0) != VK_SUCCESS) {
                throw std::runtime_error("framegen image memory");
            }

            VkImageViewCreateInfo viewInfo{};
            viewInfo.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
            viewInfo.image = target.image;
            viewInfo.viewType = VK_IMAGE_VIEW_TYPE_2D;
            viewInfo.format = swapchainFmt;
            viewInfo.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
            if (vk_.CreateImageView(device, &viewInfo, nullptr, &target.view) != VK_SUCCESS)
                throw std::runtime_error("framegen image view");

            VkFramebufferCreateInfo framebufferInfo{};
            framebufferInfo.sType = VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO;
            framebufferInfo.renderPass = frameGenRenderPass;
            framebufferInfo.attachmentCount = 1;
            framebufferInfo.pAttachments = &target.view;
            framebufferInfo.width = target.width;
            framebufferInfo.height = target.height;
            framebufferInfo.layers = 1;
            if (vk_.CreateFramebuffer(device, &framebufferInfo, nullptr,
                                      &target.framebuffer) != VK_SUCCESS) {
                throw std::runtime_error("framegen framebuffer");
            }
        }
    } catch (...) {
        destroyFrameGenTargets();
        return false;
    }
    return true;
}

void VulkanRendererContext::destroyFrameGenTargets() {
    if (frameGen) vkr_lsfg_forget_targets(frameGen);
    if (wfg) vkr_wfg_forget_targets(wfg);
    for (FrameGenTarget& target : frameGenTargets) {
        if (target.framebuffer != VK_NULL_HANDLE)
            vk_.DestroyFramebuffer(device, target.framebuffer, nullptr);
        if (target.view != VK_NULL_HANDLE)
            vk_.DestroyImageView(device, target.view, nullptr);
        if (target.image != VK_NULL_HANDLE)
            vk_.DestroyImage(device, target.image, nullptr);
        if (target.memory != VK_NULL_HANDLE)
            vk_.FreeMemory(device, target.memory, nullptr);
    }
    frameGenTargets.clear();
    frameGenPrepared = false;
}

void VulkanRendererContext::destroyFrameGeneration() {
    destroyFrameGenTargets();
    if (frameGen) {
        vkr_lsfg_destroy(frameGen);
        frameGen = nullptr;
    }
    frameGenPrepared = false;
    if (wfg) { vkr_wfg_destroy(wfg); wfg = nullptr; }
    frameGenGeneratedFrames.store(0, std::memory_order_relaxed);
}

bool VulkanRendererContext::ensureFrameGenerationResources() {
    if (!frameGenRequested || !frameGenerationDeviceSupported() || !frameGenSurfaceSupported ||
        (frameGenEngine == 0 && frameGenCachePath.empty()) || frameGenCapacity() == 0) {
        frameGenPrepared = false;
        return false;
    }

    if (frameGenEngine == 1) {
        if (!wfgDispatchReady) {
            wfgDispatchReady = vkr_wfg_bind_dispatch(gipa, instance);
            if (!wfgDispatchReady) return false;
        }
        if (!wfg) wfg = vkr_wfg_create(device, physicalDevice);
        if (!wfg) return false;
        vkr_wfg_configure(wfg, frameGenMultiplier, frameGenTargetRate,
                          static_cast<uint32_t>(std::lround(frameGenFlowScale * 100.f)),
                          frameGenRefreshRate);
        const uint32_t count = MAX_FRAMES_IN_FLIGHT +
            (frameGenSwapchainStorage ? 0u : frameGenCapacity());
        if (!createFrameGenTargets(count)) return false;
        vkr_wfg_forget_targets(wfg);
        frameGenPrepared = vkr_wfg_prepare(wfg, swapchainExt.width, swapchainExt.height, swapchainFmt);
        return frameGenPrepared;
    }

    // Keep the LSFG dispatch unloaded until a real enable request.
    if (!frameGenDispatchReady) {
        frameGenDispatchReady = vkd_init_from_gipa(gipa) && vkd_load_instance(instance);
        if (!frameGenDispatchReady) return false;
    }
    if (!frameGen) {
        std::string firstPath = frameGenCachePath;
        const std::string fp16Name = "shaders-fp16.cache";
        const size_t fp16At = firstPath.rfind(fp16Name);
        if (!frameGenShaderFloat16 && fp16At != std::string::npos)
            firstPath.replace(fp16At, fp16Name.size(), "shaders-fp32.cache");

        frameGen = vkr_lsfg_create(device, physicalDevice, firstPath.c_str(), frameGenShaderFloat16);
        if (!frameGen && firstPath != frameGenCachePath)
            frameGen = vkr_lsfg_create(device, physicalDevice, frameGenCachePath.c_str(), frameGenShaderFloat16);
        if (!frameGen && fp16At != std::string::npos && firstPath == frameGenCachePath) {
            std::string fallback = frameGenCachePath;
            fallback.replace(fp16At, fp16Name.size(), "shaders-fp32.cache");
            frameGen = vkr_lsfg_create(device, physicalDevice, fallback.c_str(), frameGenShaderFloat16);
        }
        if (!frameGen) return false;
    }

    vkr_lsfg_configure(frameGen, frameGenMultiplier, frameGenTargetRate,
                       frameGenFlowScale, frameGenRefreshRate);
    vkr_lsfg_set_guest_extent(frameGen, static_cast<uint32_t>(std::max(containerWidth, 1)),
                              static_cast<uint32_t>(std::max(containerHeight, 1)));

    const uint32_t targetCount = MAX_FRAMES_IN_FLIGHT +
        (frameGenSwapchainStorage ? 0u : frameGenCapacity());
    if (!createFrameGenTargets(targetCount)) return false;

    vkr_lsfg_forget_targets(frameGen);
    frameGenPrepared = vkr_lsfg_prepare(frameGen, swapchainExt.width,
                                        swapchainExt.height, swapchainFmt);
    return frameGenPrepared;
}

void VulkanRendererContext::copyFrameGenTarget(VkCommandBuffer cb,
                                                const FrameGenTarget& src,
                                                VkImage dst) {
    transition(cb, dst, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
               0, VK_ACCESS_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,
               VK_PIPELINE_STAGE_TRANSFER_BIT);

    VkImageCopy copy{};
    copy.srcSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    copy.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    copy.extent = {swapchainExt.width, swapchainExt.height, 1};
    vk_.CmdCopyImage(cb, src.image, VK_IMAGE_LAYOUT_GENERAL,
                     dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &copy);

    transition(cb, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR,
               VK_ACCESS_TRANSFER_WRITE_BIT, 0, VK_PIPELINE_STAGE_TRANSFER_BIT,
               VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT);
}

void VulkanRendererContext::recordFrameGenOutputCmd(VkCommandBuffer cb,
                                                     uint32_t output,
                                                     uint32_t generatedCount,
                                                     uint32_t swapchainIndex) {
    VkCommandBufferBeginInfo begin{};
    begin.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO;
    begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    if (vk_.BeginCommandBuffer(cb, &begin) != VK_SUCCESS)
        throw std::runtime_error("begin framegen output cmdbuf");

    if (frameGenSwapchainStorage && output < generatedCount) {
        // Every preceding generated submission is fenced before this command
        // is recorded, so one descriptor target can be rebound safely.  This
        // keeps the direct path independent of the swapchain image count.
        generateFrameGeneration(cb, output, 0, swapchainImages[swapchainIndex],
                                swapchainViews[swapchainIndex]);
        transitionGeneratedSwapchainImage(cb, swapchainImages[swapchainIndex]);
    } else {
        const FrameGenTarget& src = output < generatedCount
            ? frameGenTargets[MAX_FRAMES_IN_FLIGHT + output]
            : frameGenTargets[currentFrame];

        VkImageMemoryBarrier sourceReady{};
        sourceReady.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER;
        sourceReady.srcAccessMask = VK_ACCESS_SHADER_WRITE_BIT |
                                    VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
        sourceReady.dstAccessMask = VK_ACCESS_TRANSFER_READ_BIT;
        sourceReady.oldLayout = VK_IMAGE_LAYOUT_GENERAL;
        sourceReady.newLayout = VK_IMAGE_LAYOUT_GENERAL;
        sourceReady.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        sourceReady.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        sourceReady.image = src.image;
        sourceReady.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        vk_.CmdPipelineBarrier(cb,
            VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT |
                VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,
            VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0, nullptr, 0, nullptr, 1, &sourceReady);

        copyFrameGenTarget(cb, src, swapchainImages[swapchainIndex]);
    }
    if (vk_.EndCommandBuffer(cb) != VK_SUCCESS)
        throw std::runtime_error("end framegen output cmdbuf");
}

void VulkanRendererContext::transitionGeneratedSwapchainImage(VkCommandBuffer cb,
                                                               VkImage image) {
    transition(cb, image, VK_IMAGE_LAYOUT_GENERAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR,
               VK_ACCESS_SHADER_WRITE_BIT, 0, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
               VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT);
}


void VulkanRendererContext::configureFrameGeneration(bool enabled, const char* cachePath,
                                                       int multiplier, int targetRate,
                                                       int flowScalePercent,
                                                       float refreshRate) {
    const uint32_t newMultiplier = static_cast<uint32_t>(std::clamp(multiplier, 2, 4));
    const uint32_t newTargetRate = static_cast<uint32_t>(std::max(targetRate, 0));
    const float newFlowScale = static_cast<float>(
        std::clamp(flowScalePercent, 25, 100)) / 100.0f;
    const float newRefreshRate = refreshRate > 0.0f ? refreshRate : 0.0f;
    const std::string newCachePath = cachePath ? cachePath : "";

    std::unique_lock<std::shared_mutex> frameLock(frameMutex);
    std::lock_guard<std::mutex> renderLock(renderMutex);

    const uint32_t oldExtra = desiredFrameGenGenerations();
    const bool requestChanged = frameGenRequested != enabled;
    const bool cacheChanged = frameGenCachePath != newCachePath;
    const bool settingsChanged = frameGenMultiplier != newMultiplier ||
        frameGenTargetRate != newTargetRate || frameGenFlowScale != newFlowScale ||
        frameGenRefreshRate != newRefreshRate;

    frameGenRequested = enabled;
    frameGenCachePath = newCachePath;
    frameGenMultiplier = newMultiplier;
    frameGenTargetRate = newTargetRate;
    frameGenFlowScale = newFlowScale;
    frameGenRefreshRate = newRefreshRate;
    const bool topologyChanged = requestChanged ||
        (enabled && oldExtra != desiredFrameGenGenerations());

    if (!requestChanged && !cacheChanged && !settingsChanged &&
        (!enabled || frameGenerationActive())) return;
    // Disabled settings are only pending CPU state; no GPU drain or repaint.
    if ((!enabled && !requestChanged) || device == VK_NULL_HANDLE) return;

    vk_.DeviceWaitIdle(device);
    if (!enabled || cacheChanged) destroyFrameGeneration();

    if (topologyChanged && swapchain != VK_NULL_HANDLE) {
        cleanupSwapchain();
        try {
            createSwapchain();
            createFramebuffers();
            createCmdBufs();
            imgInFlight.assign(swapchainImages.size(), VK_NULL_HANDLE);
            if (enabled && !frameGenerationActive())
                throw std::runtime_error("frame generation resources");
            fbResized.store(false);
        } catch (const std::exception& error) {
            FGLOG_E("Frame generation: swapchain rebuild failed while applying settings: %s; "
                    "restoring direct renderer", error.what());
            frameGenRequested = false;
            destroyFrameGeneration();
            cleanupSwapchain();
            try {
                createSwapchain();
                createFramebuffers();
                createCmdBufs();
                imgInFlight.assign(swapchainImages.size(), VK_NULL_HANDLE);
                fbResized.store(false);
            } catch (const std::exception& fallbackError) {
                RLOG_E("Direct renderer swapchain restore failed: %s", fallbackError.what());
                fbResized.store(true);
            }
        }
    } else if (enabled && swapchain != VK_NULL_HANDLE) {
        if (!ensureFrameGenerationResources()) {
            FGLOG_E("Frame generation: unable to apply settings");
            frameGenRequested = false;
            destroyFrameGeneration();
            cleanupSwapchain();
            try {
                createSwapchain();
                createFramebuffers();
                createCmdBufs();
                imgInFlight.assign(swapchainImages.size(), VK_NULL_HANDLE);
                fbResized.store(false);
            } catch (const std::exception& fallbackError) {
                RLOG_E("Direct renderer swapchain restore failed: %s", fallbackError.what());
                fbResized.store(true);
            }
        }
    }

    needsRender.store(true, std::memory_order_release);
    dirtyCV.notify_one();
}

void VulkanRendererContext::setFrameGenerationSourceCount(uint64_t count) {
#ifndef LUDASHI_NATIVE_X11
    // Java sends its count immediately before the content JNI call. Do not
    // expose that count to WFG until the matching image is installed.
    if (frameGenEngine == 1) {
        wfgPendingSourceFrames.store(count, std::memory_order_relaxed);
        return;
    }
#endif
    frameGenSourceFrames.store(count, std::memory_order_relaxed);
}

bool VulkanRendererContext::isFrameGenerationSupported() const {
    return frameGenerationDeviceSupported() && frameGenSurfaceSupported;
}

bool VulkanRendererContext::isFrameGenerationEnabled() const {
    return frameGenerationActive();
}

uint64_t VulkanRendererContext::getGeneratedFrameCount() const {
    return frameGenGeneratedFrames.load(std::memory_order_relaxed);
}

#pragma GCC diagnostic pop
