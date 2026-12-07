#pragma once

#include <android/hardware_buffer.h>
#include <mutex>

#include "renderer_jni.hpp"

struct GLTexture {
    int id;
    bool isDirty;
    EGLImageKHR eglImage;
    bool sizeChanged;
};

struct ComposerTexture {
    bool sizeChanged;
    AHardwareBuffer *srcBuffer;
    VkImage srcImage;
    VkImageView srcImageView;
    VkDeviceMemory srcMemory;
    VkSampler srcSampler;
    AHardwareBuffer *dstBuffer;
    VkImage dstImage;
    VkImageView dstImageView;
    VkDeviceMemory dstMemory;
    VkImageLayout srcImageLayout;
    VkPipelineStageFlagBits srcPipelineStage;
    VkAccessFlagBits srcAccessFlags;
    VkImageLayout dstImageLayout;
    VkPipelineStageFlagBits dstPipelineStage;
    VkAccessFlagBits dstAccessFlags;
    VkDescriptorSet vkDescriptorSet;
};

struct Drawable { 
    int id = 0;
    int width = 0;
    int format = 0;
    int height = 0;
    int stride = 0;
    std::unique_ptr<GLTexture> glTexture;
    std::unique_ptr<ComposerTexture> composerTexture;
    bool isDirectContent = false;
    bool isDisplayX = false;
    void *data = nullptr;
    jobject drawableObj = nullptr;
    AHardwareBuffer *ahb = nullptr;
    int sync_fence = -1;

    ~Drawable() {
        if (ahb) {
            AHardwareBuffer_release(ahb);
            ahb = nullptr;
        }
    }
};