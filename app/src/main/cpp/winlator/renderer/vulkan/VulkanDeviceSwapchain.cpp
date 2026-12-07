#pragma GCC diagnostic push
#pragma GCC diagnostic ignored "-Wmissing-field-initializers"
#include "VulkanRendererContext.h"
#include "vk_dispatch.h"
#include "lsfg/vkr_lsfg.h"
#include "wfg/vkr_wfg.h"
#include <algorithm>
#include <cstring>
#include <stdexcept>
#include <string>
#include <vector>

void VulkanRendererContext::loadInstanceDispatch() {
    auto i = [&](const char* name) { return gipa ? gipa(instance, name) : nullptr; };
#define LOAD_I2(fn) vk_.fn = (PFN_vk##fn)i("vk"#fn)
    LOAD_I2(DestroyInstance);
    LOAD_I2(EnumeratePhysicalDevices);
    LOAD_I2(GetPhysicalDeviceProperties);
    LOAD_I2(GetPhysicalDeviceMemoryProperties);
    LOAD_I2(GetPhysicalDeviceFeatures2);
    LOAD_I2(GetPhysicalDeviceFormatProperties);
    LOAD_I2(GetPhysicalDeviceSurfaceCapabilitiesKHR);
    LOAD_I2(GetPhysicalDeviceSurfaceFormatsKHR);
    LOAD_I2(GetPhysicalDeviceSurfacePresentModesKHR);
    LOAD_I2(GetPhysicalDeviceQueueFamilyProperties);
    LOAD_I2(GetPhysicalDeviceSurfaceSupportKHR);
    LOAD_I2(CreateDevice);
    LOAD_I2(DestroySurfaceKHR);
    LOAD_I2(CreateAndroidSurfaceKHR);
    LOAD_I2(GetDeviceProcAddr);
}

void VulkanRendererContext::loadDeviceDispatch() {
    auto d = [&](const char* name) -> PFN_vkVoidFunction {
        return vk_.GetDeviceProcAddr ? vk_.GetDeviceProcAddr(device, name) : nullptr;
    };
#define LOAD_D2(fn) vk_.fn = (PFN_vk##fn)d("vk"#fn)
    LOAD_D2(DestroyDevice);
    LOAD_D2(GetDeviceQueue);
    LOAD_D2(DeviceWaitIdle);
    LOAD_D2(CreateSwapchainKHR);
    LOAD_D2(DestroySwapchainKHR);
    LOAD_D2(GetSwapchainImagesKHR);
    LOAD_D2(AcquireNextImageKHR);
    LOAD_D2(QueuePresentKHR);
    LOAD_D2(QueueSubmit);
    LOAD_D2(CreateRenderPass);
    LOAD_D2(DestroyRenderPass);
    LOAD_D2(CreateFramebuffer);
    LOAD_D2(DestroyFramebuffer);
    LOAD_D2(CreateImageView);
    LOAD_D2(DestroyImageView);
    LOAD_D2(CreateImage);
    LOAD_D2(DestroyImage);
    LOAD_D2(CreateBuffer);
    LOAD_D2(DestroyBuffer);
    LOAD_D2(AllocateMemory);
    LOAD_D2(FreeMemory);
    LOAD_D2(MapMemory);
    LOAD_D2(FlushMappedMemoryRanges);
    LOAD_D2(BindBufferMemory);
    LOAD_D2(BindImageMemory);
    LOAD_D2(GetBufferMemoryRequirements);
    LOAD_D2(GetImageMemoryRequirements);
    LOAD_D2(CreateDescriptorSetLayout);
    LOAD_D2(DestroyDescriptorSetLayout);
    LOAD_D2(CreateDescriptorPool);
    LOAD_D2(DestroyDescriptorPool);
    LOAD_D2(AllocateDescriptorSets);
    LOAD_D2(FreeDescriptorSets);
    LOAD_D2(UpdateDescriptorSets);
    LOAD_D2(CreatePipelineLayout);
    LOAD_D2(DestroyPipelineLayout);
    LOAD_D2(CreateShaderModule);
    LOAD_D2(DestroyShaderModule);
    LOAD_D2(CreateGraphicsPipelines);
    LOAD_D2(DestroyPipeline);
    LOAD_D2(CreateCommandPool);
    LOAD_D2(DestroyCommandPool);
    LOAD_D2(AllocateCommandBuffers);
    LOAD_D2(FreeCommandBuffers);
    LOAD_D2(BeginCommandBuffer);
    LOAD_D2(EndCommandBuffer);
    LOAD_D2(ResetCommandBuffer);
    LOAD_D2(CmdBeginRenderPass);
    LOAD_D2(CmdEndRenderPass);
    LOAD_D2(CmdBindPipeline);
    LOAD_D2(CmdBindDescriptorSets);
    LOAD_D2(CmdDraw);
    LOAD_D2(CmdExecuteCommands);
    LOAD_D2(CmdPushConstants);
    LOAD_D2(CmdSetViewport);
    LOAD_D2(CmdSetScissor);
    LOAD_D2(CmdPipelineBarrier);
    LOAD_D2(CmdCopyImage);
    LOAD_D2(CmdCopyBufferToImage);
    LOAD_D2(CreateSampler);
    LOAD_D2(DestroySampler);
    LOAD_D2(CreateSemaphore);
    LOAD_D2(DestroySemaphore);
    LOAD_D2(CreateFence);
    LOAD_D2(DestroyFence);
    LOAD_D2(WaitForFences);
    LOAD_D2(ResetFences);
    LOAD_D2(GetFenceStatus);
#ifdef LUDASHI_NATIVE_X11
    LOAD_D2(CreateQueryPool);
    LOAD_D2(DestroyQueryPool);
    LOAD_D2(GetQueryPoolResults);
    LOAD_D2(CmdResetQueryPool);
    LOAD_D2(CmdWriteTimestamp);
#endif

    vk_.GetAndroidHardwareBufferPropertiesANDROID =
        (PFN_vkGetAndroidHardwareBufferPropertiesANDROID)d("vkGetAndroidHardwareBufferPropertiesANDROID");
}


void VulkanRendererContext::createSurface() {
    VkAndroidSurfaceCreateInfoKHR ci{}; ci.sType=VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR;
    ci.window=window;
    if (vk_.CreateAndroidSurfaceKHR(instance,&ci,nullptr,&surface)!=VK_SUCCESS) throw std::runtime_error("surface");
}

void VulkanRendererContext::pickPhysicalDevice() {
    uint32_t n=0; vk_.EnumeratePhysicalDevices(instance,&n,nullptr);
    std::vector<VkPhysicalDevice> devs(n); vk_.EnumeratePhysicalDevices(instance,&n,devs.data());
    physicalDevice = VK_NULL_HANDLE;
    graphicsQueueFamilyIndex = 0;
    for (auto d : devs) {
        uint32_t qCount = 0;
        vk_.GetPhysicalDeviceQueueFamilyProperties(d, &qCount, nullptr);
        std::vector<VkQueueFamilyProperties> qProps(qCount);
        vk_.GetPhysicalDeviceQueueFamilyProperties(d, &qCount, qProps.data());
        for (uint32_t i = 0; i < qCount; i++) {
            VkBool32 present = VK_FALSE;
            vk_.GetPhysicalDeviceSurfaceSupportKHR(d, i, surface, &present);
            if ((qProps[i].queueFlags & VK_QUEUE_GRAPHICS_BIT) && present) {
                physicalDevice = d;
                graphicsQueueFamilyIndex = i;
                graphicsQueueSupportsCompute = (qProps[i].queueFlags & VK_QUEUE_COMPUTE_BIT) != 0;
                return;
            }
        }
    }
    if (n > 0) physicalDevice = devs[0];
}

void VulkanRendererContext::createLogicalDevice() {
    float p=1.f;
    VkDeviceQueueCreateInfo qi{}; qi.sType=VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO;
    qi.queueFamilyIndex=graphicsQueueFamilyIndex; qi.queueCount=1; qi.pQueuePriorities=&p;

    PFN_vkEnumerateDeviceExtensionProperties enumDevExts =
        (PFN_vkEnumerateDeviceExtensionProperties)gipa(instance, "vkEnumerateDeviceExtensionProperties");
    if (!enumDevExts)
        throw std::runtime_error("vkEnumerateDeviceExtensionProperties unavailable");

    uint32_t extCount = 0;
    if (enumDevExts(physicalDevice, nullptr, &extCount, nullptr) != VK_SUCCESS)
        throw std::runtime_error("enumerating Vulkan device extensions");
    std::vector<VkExtensionProperties> availableExts(extCount);
    if (enumDevExts(physicalDevice, nullptr, &extCount, availableExts.data()) != VK_SUCCESS)
        throw std::runtime_error("reading Vulkan device extensions");

    bool hasForeignQueue = false;
    for (const auto& ext : availableExts) {
        RLOG("Available Vulkan device extension: %s (specVersion=%u)",
             ext.extensionName, ext.specVersion);
        if (strcmp(ext.extensionName, VK_EXT_QUEUE_FAMILY_FOREIGN_EXTENSION_NAME) == 0)
            hasForeignQueue = true;
    }
    if (!hasForeignQueue) {
        RLOG_E("AHB requires VK_EXT_queue_family_foreign, but the selected Vulkan device does not advertise it");
        throw std::runtime_error("AHB Vulkan extension dependency unavailable");
    }

    std::vector<const char*> extList = {
        VK_KHR_SWAPCHAIN_EXTENSION_NAME,
        VK_ANDROID_EXTERNAL_MEMORY_ANDROID_HARDWARE_BUFFER_EXTENSION_NAME,
        VK_EXT_QUEUE_FAMILY_FOREIGN_EXTENSION_NAME
    };
    for (const char* ext : extList)
        RLOG("Enabled Vulkan device extension: %s", ext);

    VkPhysicalDeviceProperties props{};
    vk_.GetPhysicalDeviceProperties(physicalDevice, &props);

    VkPhysicalDeviceShaderFloat16Int8Features float16Probe{};
    float16Probe.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SHADER_FLOAT16_INT8_FEATURES;
    VkPhysicalDeviceVulkanMemoryModelFeatures memoryModelProbe{};
    memoryModelProbe.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_MEMORY_MODEL_FEATURES;
    memoryModelProbe.pNext = &float16Probe;
    VkPhysicalDeviceFeatures2 featureProbe{};
    featureProbe.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2;
    featureProbe.pNext = props.apiVersion >= VK_API_VERSION_1_3 ? &memoryModelProbe : nullptr;
    if (vk_.GetPhysicalDeviceFeatures2)
        vk_.GetPhysicalDeviceFeatures2(physicalDevice, &featureProbe);

    const VkFormat requiredFormats[] = {
        VK_FORMAT_R8G8B8A8_UNORM,
        VK_FORMAT_R8_UNORM,
        VK_FORMAT_R16G16B16A16_SFLOAT,
    };
    bool formatsSupported = vk_.GetPhysicalDeviceFormatProperties != nullptr;
    for (VkFormat format : requiredFormats) {
        VkFormatProperties formatProps{};
        if (formatsSupported)
            vk_.GetPhysicalDeviceFormatProperties(physicalDevice, format, &formatProps);
        const VkFormatFeatureFlags required =
            VK_FORMAT_FEATURE_STORAGE_IMAGE_BIT | VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT;
        if (format == VK_FORMAT_R8G8B8A8_UNORM) {
            const VkFormatFeatureFlags compositeRequired = required |
                VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT | VK_FORMAT_FEATURE_TRANSFER_SRC_BIT |
                VK_FORMAT_FEATURE_TRANSFER_DST_BIT;
            frameGenCompositeFormatSupported =
                (formatProps.optimalTilingFeatures & compositeRequired) == compositeRequired;
        }
        if ((formatProps.optimalTilingFeatures & required) != required) {
            formatsSupported = false;
            break;
        }
    }

    frameGenDeviceSupported = props.apiVersion >= VK_API_VERSION_1_3 && graphicsQueueSupportsCompute &&
        formatsSupported && memoryModelProbe.vulkanMemoryModel == VK_TRUE &&
        featureProbe.features.shaderStorageImageWriteWithoutFormat == VK_TRUE &&
        featureProbe.features.shaderStorageImageExtendedFormats == VK_TRUE;

    // WFG's embedded SPIR-V 1.3 shaders use typed storage images and FP32
    // arithmetic. The LSFG Vulkan-1.3/memory-model gate must not reject WFG.
    wfgDeviceSupported = props.apiVersion >= VK_API_VERSION_1_1 && graphicsQueueSupportsCompute &&
        frameGenCompositeFormatSupported &&
        featureProbe.features.shaderStorageImageExtendedFormats == VK_TRUE;

    VkPhysicalDeviceFeatures enabledFeatures{};
    if (wfgDeviceSupported)
        enabledFeatures.shaderStorageImageExtendedFormats = VK_TRUE;
    VkPhysicalDeviceVulkanMemoryModelFeatures memoryModelEnable{};
    memoryModelEnable.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_MEMORY_MODEL_FEATURES;
    VkPhysicalDeviceShaderFloat16Int8Features float16Enable{};
    float16Enable.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SHADER_FLOAT16_INT8_FEATURES;
    void* featureChain = nullptr;
    if (frameGenDeviceSupported) {
        enabledFeatures.shaderStorageImageWriteWithoutFormat = VK_TRUE;
        enabledFeatures.shaderStorageImageExtendedFormats = VK_TRUE;
        memoryModelEnable.vulkanMemoryModel = VK_TRUE;
        memoryModelEnable.pNext = featureChain;
        featureChain = &memoryModelEnable;
        if (float16Probe.shaderFloat16 == VK_TRUE) {
            float16Enable.shaderFloat16 = VK_TRUE;
            float16Enable.pNext = featureChain;
            featureChain = &float16Enable;
            frameGenShaderFloat16 = true;
        }
    }

    VkDeviceCreateInfo ci{}; ci.sType=VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO;
    ci.pQueueCreateInfos=&qi; ci.queueCreateInfoCount=1;
    ci.enabledExtensionCount=(uint32_t)extList.size(); ci.ppEnabledExtensionNames=extList.data();
    ci.pEnabledFeatures = &enabledFeatures;
    ci.pNext = featureChain;
    if (vk_.CreateDevice(physicalDevice,&ci,nullptr,&device)!=VK_SUCCESS) throw std::runtime_error("device");
    vk_.GetDeviceProcAddr = (PFN_vkGetDeviceProcAddr)gipa(instance, "vkGetDeviceProcAddr");
    loadDeviceDispatch();
    vk_.GetDeviceQueue(device,graphicsQueueFamilyIndex,0,&graphicsQueue);

    vk_.GetPhysicalDeviceMemoryProperties(physicalDevice, &memProperties);

    maxAnisotropy = props.limits.maxSamplerAnisotropy;
}

void VulkanRendererContext::createSwapchain() {
    VkSurfaceCapabilitiesKHR caps;
    vk_.GetPhysicalDeviceSurfaceCapabilitiesKHR(physicalDevice,surface,&caps);

    VkExtent2D logicalExt;
    if (caps.currentExtent.width != 0xFFFFFFFF) {
        logicalExt = caps.currentExtent;
    } else if (window) {
        int winW = ANativeWindow_getWidth(window);
        int winH = ANativeWindow_getHeight(window);
        logicalExt = {
            (uint32_t)std::clamp(winW, (int)caps.minImageExtent.width, (int)caps.maxImageExtent.width),
            (uint32_t)std::clamp(winH, (int)caps.minImageExtent.height, (int)caps.maxImageExtent.height)
        };
    } else {
        logicalExt = {(uint32_t)surfaceWidth, (uint32_t)surfaceHeight};
    }

    VkSurfaceTransformFlagBitsKHR pre;
    switch (caps.currentTransform) {
        case VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR:
        case VK_SURFACE_TRANSFORM_ROTATE_90_BIT_KHR:
        case VK_SURFACE_TRANSFORM_ROTATE_180_BIT_KHR:
        case VK_SURFACE_TRANSFORM_ROTATE_270_BIT_KHR:
            pre = caps.currentTransform;
            break;
        default:

            RLOG_E("createSwapchain: currentTransform inesperado (0x%x), usando IDENTITY",
                (unsigned)caps.currentTransform);
            pre = VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR;
            break;
    }
    surfaceTransform = pre;

    if (pre == VK_SURFACE_TRANSFORM_ROTATE_90_BIT_KHR || pre == VK_SURFACE_TRANSFORM_ROTATE_270_BIT_KHR) {
        swapchainExt = { logicalExt.height, logicalExt.width };
    } else {
        swapchainExt = logicalExt;
    }

    uint32_t fmtN=0; vk_.GetPhysicalDeviceSurfaceFormatsKHR(physicalDevice,surface,&fmtN,nullptr);
    std::vector<VkSurfaceFormatKHR> fmts(fmtN); vk_.GetPhysicalDeviceSurfaceFormatsKHR(physicalDevice,surface,&fmtN,fmts.data());
    swapchainFmt = VK_FORMAT_R8G8B8A8_UNORM;
    VkColorSpaceKHR colorSpace = VK_COLOR_SPACE_SRGB_NONLINEAR_KHR;
    for (const auto& format : fmts) {
        if (format.format == swapchainFmt) {
            colorSpace = format.colorSpace;
            break;
        }
    }

    const bool transferDstSupported =
        (caps.supportedUsageFlags & VK_IMAGE_USAGE_TRANSFER_DST_BIT) != 0;
    const bool storageUsageSupported =
        (caps.supportedUsageFlags & VK_IMAGE_USAGE_STORAGE_BIT) != 0;
    frameGenSurfaceSupported = transferDstSupported &&
                               frameGenCompositeFormatSupported;
    const bool wantsFrameGen = frameGenRequested && frameGenerationDeviceSupported() && frameGenSurfaceSupported;

    uint32_t imgCount=caps.minImageCount+1;
    if (caps.maxImageCount>0&&imgCount>caps.maxImageCount) imgCount=caps.maxImageCount;

    uint32_t pmCount=0;
    vk_.GetPhysicalDeviceSurfacePresentModesKHR(physicalDevice,surface,&pmCount,nullptr);
    availablePresentModes.resize(pmCount);
    vk_.GetPhysicalDeviceSurfacePresentModesKHR(physicalDevice,surface,&pmCount,availablePresentModes.data());
    VkPresentModeKHR presentMode=VK_PRESENT_MODE_FIFO_KHR;
    if (!wantsFrameGen) {
        for (auto pm:availablePresentModes) if(pm==requestedPresentMode){presentMode=pm;break;}
    }
    if(verboseLog){
        std::string pmList;
        for(auto pm:availablePresentModes) pmList+=std::to_string((int)pm)+" ";
        RLOG("createSwapchain: logical=%dx%d identity=%dx%d fmt=%d preTransform=0x%x supportedPresentModes=[%s] chosen=%d req=%d",
            logicalExt.width,logicalExt.height,swapchainExt.width,swapchainExt.height,
            (int)swapchainFmt,(unsigned)pre,pmList.c_str(),(int)presentMode,(int)requestedPresentMode);
    }

    VkCompositeAlphaFlagBitsKHR compositeAlpha=
        (caps.supportedCompositeAlpha&VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR)?
        VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR:VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR;

    VkSwapchainKHR oldSwapchain=swapchain;

    VkSwapchainCreateInfoKHR ci{}; ci.sType=VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR;
    ci.surface=surface; ci.minImageCount=imgCount; ci.imageFormat=swapchainFmt;
    ci.imageColorSpace=colorSpace; ci.imageExtent=swapchainExt;
    ci.imageArrayLayers=1; ci.imageUsage=VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
    if (wantsFrameGen) ci.imageUsage |= VK_IMAGE_USAGE_TRANSFER_DST_BIT;
    // Direct storage writes remove the intermediate generated images and their
    // copies.  Acquisition remains strictly sequential because Android
    // BufferQueue implementations may allow only one dequeued image.
    frameGenSwapchainStorage = wantsFrameGen && storageUsageSupported &&
                               !frameGenSwapchainStorageRejected;
    if (frameGenSwapchainStorage) ci.imageUsage |= VK_IMAGE_USAGE_STORAGE_BIT;
    ci.imageSharingMode=VK_SHARING_MODE_EXCLUSIVE; ci.preTransform=pre;
    ci.compositeAlpha=compositeAlpha; ci.presentMode=presentMode; ci.clipped=VK_TRUE;
    ci.oldSwapchain=oldSwapchain;
    VkSwapchainKHR newSwapchain = VK_NULL_HANDLE;
    VkResult swapchainResult = vk_.CreateSwapchainKHR(device,&ci,nullptr,&newSwapchain);
    if (swapchainResult != VK_SUCCESS && wantsFrameGen && frameGenSwapchainStorage) {
        FGLOG_E("Frame generation fast swapchain failed result=%d usage=0x%x supportedUsage=0x%x; "
                "retrying without STORAGE",
                (int)swapchainResult, (unsigned)ci.imageUsage,
                (unsigned)caps.supportedUsageFlags);
        frameGenSwapchainStorage = false;
        frameGenSwapchainStorageRejected = true;
        ci.imageUsage &= ~VK_IMAGE_USAGE_STORAGE_BIT;
        newSwapchain = VK_NULL_HANDLE;
        swapchainResult = vk_.CreateSwapchainKHR(device,&ci,nullptr,&newSwapchain);
    }
    if (swapchainResult != VK_SUCCESS) {
        FGLOG_E("createSwapchain failed result=%d requested=%d usage=0x%x "
                "supportedUsage=0x%x images=%u min=%u max=%u extent=%ux%u",
                (int)swapchainResult, (int)frameGenRequested, (unsigned)ci.imageUsage,
                (unsigned)caps.supportedUsageFlags, imgCount, caps.minImageCount,
                caps.maxImageCount, swapchainExt.width, swapchainExt.height);
        throw std::runtime_error("swapchain");
    }
    swapchain = newSwapchain;
    RLOG("swapchain created: %dx%d format=%d presentMode=%d compositeAlpha=%d imgCount=%u",
        swapchainExt.width,swapchainExt.height,(int)swapchainFmt,(int)presentMode,(int)compositeAlpha,imgCount);
    if (oldSwapchain!=VK_NULL_HANDLE) vk_.DestroySwapchainKHR(device,oldSwapchain,nullptr);
    vk_.GetSwapchainImagesKHR(device,swapchain,&imgCount,nullptr);
    swapchainImages.resize(imgCount); vk_.GetSwapchainImagesKHR(device,swapchain,&imgCount,swapchainImages.data());
    swapchainImages.resize(imgCount);
    RLOG("swapchain created: %dx%d format=%d presentMode=%d compositeAlpha=%d imgCount=%u",
        swapchainExt.width,swapchainExt.height,(int)swapchainFmt,(int)presentMode,(int)compositeAlpha,imgCount);
    swapchainViews.resize(imgCount);
    for (size_t i=0;i<imgCount;i++) {
        VkImageViewCreateInfo vi{}; vi.sType=VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
        vi.image=swapchainImages[i]; vi.viewType=VK_IMAGE_VIEW_TYPE_2D; vi.format=swapchainFmt;
        vi.subresourceRange={VK_IMAGE_ASPECT_COLOR_BIT,0,1,0,1};
        VkComponentMapping mapping{};
        mapping.r = VK_COMPONENT_SWIZZLE_IDENTITY;
        mapping.g = VK_COMPONENT_SWIZZLE_IDENTITY;
        mapping.b = VK_COMPONENT_SWIZZLE_IDENTITY;
        mapping.a = VK_COMPONENT_SWIZZLE_IDENTITY;
        vi.components = mapping;
        if (vk_.CreateImageView(device,&vi,nullptr,&swapchainViews[i])!=VK_SUCCESS) throw std::runtime_error("imgview");
    }
    renderDoneSems.resize(imgCount, VK_NULL_HANDLE);
    VkSemaphoreCreateInfo si{}; si.sType=VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO;
    for (auto& sem : renderDoneSems)
        if (vk_.CreateSemaphore(device,&si,nullptr,&sem)!=VK_SUCCESS) throw std::runtime_error("present semaphore");
}

void VulkanRendererContext::createRenderPass() {
    VkAttachmentDescription att{}; att.format=swapchainFmt; att.samples=VK_SAMPLE_COUNT_1_BIT;
    att.loadOp=VK_ATTACHMENT_LOAD_OP_CLEAR; att.storeOp=VK_ATTACHMENT_STORE_OP_STORE;
    att.stencilLoadOp=VK_ATTACHMENT_LOAD_OP_DONT_CARE; att.stencilStoreOp=VK_ATTACHMENT_STORE_OP_DONT_CARE;
    att.initialLayout=VK_IMAGE_LAYOUT_UNDEFINED; att.finalLayout=VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
    VkAttachmentReference ref{0,VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};
    VkSubpassDescription sub{}; sub.pipelineBindPoint=VK_PIPELINE_BIND_POINT_GRAPHICS;
    sub.colorAttachmentCount=1; sub.pColorAttachments=&ref;
    VkSubpassDependency dep{}; dep.srcSubpass=VK_SUBPASS_EXTERNAL; dep.dstSubpass=0;
    dep.srcStageMask=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT; dep.srcAccessMask=0;
    dep.dstStageMask=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
    dep.dstAccessMask=VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
    VkRenderPassCreateInfo ci{}; ci.sType=VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO;
    ci.attachmentCount=1; ci.pAttachments=&att; ci.subpassCount=1; ci.pSubpasses=&sub;
    ci.dependencyCount=1; ci.pDependencies=&dep;
    if (vk_.CreateRenderPass(device,&ci,nullptr,&renderPass)!=VK_SUCCESS) throw std::runtime_error("renderpass");
#ifdef LUDASHI_NATIVE_X11
    // Load/store operations do not affect render-pass compatibility. The same
    // framebuffers/pipelines can use this pass when an opaque draw covers them.
    att.loadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
    if (vk_.CreateRenderPass(device,&ci,nullptr,&nativeNoClearPass)!=VK_SUCCESS) {
        nativeNoClearPass = VK_NULL_HANDLE;
        RLOG_E("Native no-clear render pass unavailable; using CLEAR");
    }
#endif
}

void VulkanRendererContext::createFrameGenRenderPass() {
    if (frameGenRenderPass != VK_NULL_HANDLE) return;
    VkAttachmentDescription att{}; att.format=swapchainFmt; att.samples=VK_SAMPLE_COUNT_1_BIT;
    att.loadOp=VK_ATTACHMENT_LOAD_OP_CLEAR; att.storeOp=VK_ATTACHMENT_STORE_OP_STORE;
    att.stencilLoadOp=VK_ATTACHMENT_LOAD_OP_DONT_CARE; att.stencilStoreOp=VK_ATTACHMENT_STORE_OP_DONT_CARE;
    att.initialLayout=VK_IMAGE_LAYOUT_UNDEFINED; att.finalLayout=VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
    VkAttachmentReference ref{0,VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};
    VkSubpassDescription sub{}; sub.pipelineBindPoint=VK_PIPELINE_BIND_POINT_GRAPHICS;
    sub.colorAttachmentCount=1; sub.pColorAttachments=&ref;
    VkSubpassDependency dep{}; dep.srcSubpass=VK_SUBPASS_EXTERNAL; dep.dstSubpass=0;
    dep.srcStageMask=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT; dep.srcAccessMask=0;
    dep.dstStageMask=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
    dep.dstAccessMask=VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
    VkRenderPassCreateInfo ci{}; ci.sType=VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO;
    ci.attachmentCount=1; ci.pAttachments=&att; ci.subpassCount=1; ci.pSubpasses=&sub;
    ci.dependencyCount=1; ci.pDependencies=&dep;
    att.finalLayout = VK_IMAGE_LAYOUT_GENERAL;
    VkSubpassDependency frameGenDeps[2]{};
    frameGenDeps[0].srcSubpass = VK_SUBPASS_EXTERNAL;
    frameGenDeps[0].dstSubpass = 0;
    frameGenDeps[0].srcStageMask = VK_PIPELINE_STAGE_TRANSFER_BIT |
                                        VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT;
    frameGenDeps[0].dstStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
    frameGenDeps[0].srcAccessMask = VK_ACCESS_TRANSFER_READ_BIT | VK_ACCESS_SHADER_READ_BIT;
    frameGenDeps[0].dstAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
    frameGenDeps[1].srcSubpass = 0;
    frameGenDeps[1].dstSubpass = VK_SUBPASS_EXTERNAL;
    frameGenDeps[1].srcStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
    frameGenDeps[1].dstStageMask = VK_PIPELINE_STAGE_TRANSFER_BIT |
                                        VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT;
    frameGenDeps[1].srcAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
    frameGenDeps[1].dstAccessMask = VK_ACCESS_TRANSFER_READ_BIT | VK_ACCESS_SHADER_READ_BIT;
    ci.dependencyCount = 2;
    ci.pDependencies = frameGenDeps;
    if (vk_.CreateRenderPass(device, &ci, nullptr, &frameGenRenderPass) != VK_SUCCESS)
        throw std::runtime_error("framegen renderpass");
}


void VulkanRendererContext::createFramebuffers() {
    swapchainFBs.resize(swapchainViews.size());
    for (size_t i=0;i<swapchainViews.size();i++) {
        VkImageView att[]={swapchainViews[i]};
        VkFramebufferCreateInfo fi{}; fi.sType=VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO;
        fi.renderPass=renderPass; fi.attachmentCount=1; fi.pAttachments=att;
        fi.width=swapchainExt.width; fi.height=swapchainExt.height; fi.layers=1;
        if (vk_.CreateFramebuffer(device,&fi,nullptr,&swapchainFBs[i])!=VK_SUCCESS) throw std::runtime_error("fb");
    }

    if (frameGenRequested && frameGenSurfaceSupported) {
        createFrameGenRenderPass();
        frameGenRenderDoneSems.resize(swapchainImages.size(), VK_NULL_HANDLE);
        VkSemaphoreCreateInfo si{};
        si.sType = VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO;
        for (VkSemaphore& semaphore : frameGenRenderDoneSems) {
            if (vk_.CreateSemaphore(device, &si, nullptr, &semaphore) != VK_SUCCESS)
                throw std::runtime_error("framegen present semaphore");
        }
        if (!ensureFrameGenerationResources())
            FGLOG_E("Frame generation resources unavailable; renderer will use the direct path");
    }
}

void VulkanRendererContext::createCmdPool() {
    VkCommandPoolCreateInfo ci{}; ci.sType=VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO;
    ci.flags=VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT; ci.queueFamilyIndex=graphicsQueueFamilyIndex;
    if (vk_.CreateCommandPool(device,&ci,nullptr,&cmdPool)!=VK_SUCCESS) throw std::runtime_error("cmdpool");
}


void VulkanRendererContext::createCmdBufs() {
    cmdBufs.resize(MAX_FRAMES_IN_FLIGHT);
    VkCommandBufferAllocateInfo ai{}; ai.sType=VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
    ai.commandPool=cmdPool; ai.level=VK_COMMAND_BUFFER_LEVEL_PRIMARY; ai.commandBufferCount=MAX_FRAMES_IN_FLIGHT;
    if (vk_.AllocateCommandBuffers(device,&ai,cmdBufs.data())!=VK_SUCCESS) throw std::runtime_error("cmdbuf");

#ifdef LUDASHI_NATIVE_X11
    ai.level = VK_COMMAND_BUFFER_LEVEL_SECONDARY;
    if (vk_.AllocateCommandBuffers(device, &ai, nativeCursorCommands.data()) != VK_SUCCESS)
        throw std::runtime_error("native cursor cmdbuf");
    ai.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
#endif
    if (frameGenRequested && frameGenSurfaceSupported) {
        VkSemaphoreCreateInfo si{}; si.sType=VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO;
        for (auto& semaphores : frameGenAcquireSems)
            for (auto& semaphore : semaphores)
                if (vk_.CreateSemaphore(device, &si, nullptr, &semaphore) != VK_SUCCESS)
                    throw std::runtime_error("framegen acquire semaphore");
        ai.commandBufferCount = MAX_FRAMEGEN_GENERATIONS;
        for (auto& buffers : frameGenPresentCmdBufs) {
            if (vk_.AllocateCommandBuffers(device, &ai, buffers.data()) != VK_SUCCESS)
                throw std::runtime_error("framegen present cmdbuf");
        }
    }
}

void VulkanRendererContext::createSyncObjects() {
    imgAvailSems.resize(MAX_FRAMES_IN_FLIGHT); inFlightFences.resize(MAX_FRAMES_IN_FLIGHT);
    VkSemaphoreCreateInfo si{}; si.sType=VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO;
    VkFenceCreateInfo fi{}; fi.sType=VK_STRUCTURE_TYPE_FENCE_CREATE_INFO; fi.flags=VK_FENCE_CREATE_SIGNALED_BIT;
    for (uint32_t i=0;i<MAX_FRAMES_IN_FLIGHT;i++) {
        if (vk_.CreateSemaphore(device,&si,nullptr,&imgAvailSems[i])!=VK_SUCCESS||
            vk_.CreateFence(device,&fi,nullptr,&inFlightFences[i])!=VK_SUCCESS) throw std::runtime_error("sync");
    }
}

void VulkanRendererContext::cleanupSwapchain() {
#ifdef LUDASHI_NATIVE_X11
    // All callers drain GPU work before destroying the swapchain.
    nativeCommands.Clear([&](VkCommandBuffer cb) { vk_.FreeCommandBuffers(device, cmdPool, 1, &cb); });
    for (auto& cb : nativeCursorCommands) if (cb != VK_NULL_HANDLE) {
        vk_.FreeCommandBuffers(device, cmdPool, 1, &cb); cb = VK_NULL_HANDLE;
    }
    nativeSceneCommand = VK_NULL_HANDLE;
    nativeGpuPending.fill(false);
#endif
    for (auto& semaphores : frameGenAcquireSems)
        for (auto& semaphore : semaphores) {
            if (semaphore != VK_NULL_HANDLE) vk_.DestroySemaphore(device, semaphore, nullptr);
            semaphore = VK_NULL_HANDLE;
        }
    destroyFrameGenTargets();
    for (VkSemaphore semaphore : frameGenRenderDoneSems)
        if (semaphore != VK_NULL_HANDLE) vk_.DestroySemaphore(device, semaphore, nullptr);
    frameGenRenderDoneSems.clear();
    for (auto fb:swapchainFBs)
        if (fb != VK_NULL_HANDLE) vk_.DestroyFramebuffer(device,fb,nullptr);
    swapchainFBs.clear();
    for (auto iv:swapchainViews)
        if (iv != VK_NULL_HANDLE) vk_.DestroyImageView(device,iv,nullptr);
    swapchainViews.clear();
    for (auto sem:renderDoneSems) if (sem!=VK_NULL_HANDLE) vk_.DestroySemaphore(device,sem,nullptr);
    renderDoneSems.clear();
    if (!cmdBufs.empty()){vk_.FreeCommandBuffers(device,cmdPool,(uint32_t)cmdBufs.size(),cmdBufs.data());cmdBufs.clear();}
    for (auto& buffers : frameGenPresentCmdBufs) {
        if (buffers[0] != VK_NULL_HANDLE)
            vk_.FreeCommandBuffers(device, cmdPool, MAX_FRAMEGEN_GENERATIONS, buffers.data());
        buffers.fill(VK_NULL_HANDLE);
    }
    if (swapchain!=VK_NULL_HANDLE) {
        vk_.DestroySwapchainKHR(device,swapchain,nullptr);
        swapchain=VK_NULL_HANDLE;
    }
    swapchainImages.clear();
    imgInFlight.clear();
    frameGenSwapchainStorage = false;
}


void VulkanRendererContext::onSurfaceResized(int w, int h) {
    std::lock_guard<std::mutex> lk(renderMutex);
    if (w==0||h==0) return;
    surfaceWidth=w; surfaceHeight=h; fbResized.store(true); dirtyCV.notify_one();
}

void VulkanRendererContext::detachSurface() {
    surfaceDetached.store(true, std::memory_order_release);
    dirtyCV.notify_all();
    { std::unique_lock<std::shared_mutex> frameLock(frameMutex); }
    vk_.DeviceWaitIdle(device);
    cleanupSwapchain();
    if (surface != VK_NULL_HANDLE) {
        vk_.DestroySurfaceKHR(instance, surface, nullptr);
        surface = VK_NULL_HANDLE;
    }
    if (window) { ANativeWindow_release(window); window = nullptr; }
}

bool VulkanRendererContext::reattachSurface(ANativeWindow* newWindow) {
    if (window) { ANativeWindow_release(window); window = nullptr; }
    window = newWindow;
    VkAndroidSurfaceCreateInfoKHR ci{};
    ci.sType  = VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR;
    ci.window = window;
    if (vk_.CreateAndroidSurfaceKHR(instance, &ci, nullptr, &surface) != VK_SUCCESS) {
        __android_log_print(ANDROID_LOG_ERROR, "Winlator_Renderer", "reattachSurface: CreateAndroidSurface failed");
        ANativeWindow_release(window); window = nullptr;
        return false;
    }
    {
        std::unique_lock<std::shared_mutex> frameLock(frameMutex);
        try {
            createSwapchain();
            createFramebuffers();
            createCmdBufs();
            imgInFlight.assign(swapchainImages.size(), VK_NULL_HANDLE);
        } catch (...) {
            __android_log_print(ANDROID_LOG_ERROR, "Winlator_Renderer", "reattachSurface: swapchain recreate failed");
            return false;
        }

        surfaceWidth  = ANativeWindow_getWidth(window);
        surfaceHeight = ANativeWindow_getHeight(window);
        swapchainRetryPending.store(false);
        surfaceDetached.store(false, std::memory_order_release);
    }
    needsRender.store(true, std::memory_order_release);
    dirtyCV.notify_all();
    __android_log_print(ANDROID_LOG_DEBUG, "Winlator_Renderer", "reattachSurface: OK");
    return true;
}


void VulkanRendererContext::dumpRendererInfo() {
    VkPhysicalDeviceProperties props{};
    vk_.GetPhysicalDeviceProperties(physicalDevice,&props);
    __android_log_print(ANDROID_LOG_DEBUG,WLOG_TAG,"=== RENDERER INFO ===");
    __android_log_print(ANDROID_LOG_DEBUG,WLOG_TAG,
        "GPU: %s vendorID=0x%x driverVersion=0x%x apiVersion=%d.%d.%d",
        props.deviceName,props.vendorID,props.driverVersion,
        VK_VERSION_MAJOR(props.apiVersion),VK_VERSION_MINOR(props.apiVersion),VK_VERSION_PATCH(props.apiVersion));
    __android_log_print(ANDROID_LOG_DEBUG,WLOG_TAG,
        "Swapchain: %dx%d fmt=%d",swapchainExt.width,swapchainExt.height,(int)swapchainFmt);
    std::string pmList;
    for(auto pm:availablePresentModes) pmList+=std::to_string((int)pm)+" ";
    __android_log_print(ANDROID_LOG_DEBUG,WLOG_TAG,
        "SupportedPresentModes: [%s] current=%d",pmList.c_str(),(int)requestedPresentMode);
    __android_log_print(ANDROID_LOG_DEBUG,WLOG_TAG,
        "Filter: mode=%d (%s)",
        filterMode, filterMode==5?"COLOR_BOOST":filterMode==4?"LANCZOS2":filterMode==3?"FSR":filterMode==2?"SGSR":filterMode==1?"NEAREST":"LINEAR");
    __android_log_print(ANDROID_LOG_DEBUG,WLOG_TAG,
        "Surface: %dx%d container: %dx%d",surfaceWidth,surfaceHeight,containerWidth,containerHeight);
    __android_log_print(ANDROID_LOG_DEBUG,WLOG_TAG,"=== END RENDERER INFO ===");
}


void VulkanRendererContext::setPresentMode(VkPresentModeKHR mode) {
    bool supported = false;
    for (auto pm : availablePresentModes) if (pm == mode) { supported = true; break; }
    VkPresentModeKHR target = supported ? mode : VK_PRESENT_MODE_FIFO_KHR;
    RLOG("setPresentMode: requested=%d supported=%d -> applying=%d",(int)mode,(int)supported,(int)target);
    if (requestedPresentMode==target) { RLOG("setPresentMode: already set, skipping"); return; }
    requestedPresentMode=target;
    fbResized.store(true); dirtyCV.notify_one();
}


std::vector<int> VulkanRendererContext::getSupportedPresentModes() const {
    std::vector<int> out;
    for (auto pm:availablePresentModes) out.push_back((int)pm);
    return out;
}

#pragma GCC diagnostic pop
