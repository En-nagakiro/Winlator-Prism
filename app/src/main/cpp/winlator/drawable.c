#include <jni.h>
#include <string.h>
#include <malloc.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>
#include <math.h>

#include <android/hardware_buffer.h>
#include <android/bitmap.h>
#include <android/log.h>

#define WHITE 0xffffff
#define BLACK 0x000000
#define printf(...) __android_log_print(ANDROID_LOG_DEBUG, "Drawable", __VA_ARGS__);
#define HAL_PIXEL_FORMAT_BGRA_8888 5

enum GCFunction {GCF_CLEAR, GCF_AND, GCF_AND_REVERSE, GCF_COPY, GCF_AND_INVERTED, GCF_NO_OP, GCF_XOR, GCF_OR, GCF_NOR, GCF_EQUIV, GCF_INVERT, GCF_OR_REVERSE, GCF_COPY_INVERTED, GCF_OR_INVERTED, GCF_NAND, GCF_SET};

static int packColor(int8_t r, int8_t g, int8_t b) {
    return ((r & 0xff) << 16) | ((g & 0xff) << 8) | (b & 0xff);
}

static void unpackColor(int color, uint8_t *rgba) {
    rgba[2] = (color >> 16) & 255;
    rgba[1] = (color >> 8) & 255;
    rgba[0] = color & 255;
    rgba[3] = 255;
}

static int8_t getBit(uint8_t *line, int x) {
    uint8_t mask = (1 << (x & 7));
    line += (x >> 3);
    return (*line & mask) ? 1 : 0;
}

static int getBitmapBytePad(int width) {
    return ((width + 32 - 1) >> 5) << 2;
}

static int setPixelOp(int srcColor, int dstColor, enum GCFunction gcFunction) {
    switch (gcFunction) {
        case GCF_CLEAR:
            return BLACK;
        case GCF_AND:
            return srcColor & dstColor;
        case GCF_AND_REVERSE:
            return srcColor & ~dstColor;
        case GCF_COPY:
            return srcColor;
        case GCF_AND_INVERTED:
            return ~srcColor & dstColor;
        case GCF_XOR:
            return srcColor ^ dstColor;
        case GCF_OR:
            return srcColor | dstColor;
        case GCF_NOR:
            return ~srcColor & ~dstColor;
        case GCF_EQUIV:
            return ~srcColor ^ dstColor;
        case GCF_INVERT:
            return ~dstColor;
        case GCF_OR_REVERSE:
            return srcColor | ~dstColor;
        case GCF_COPY_INVERTED:
            return ~srcColor;
        case GCF_OR_INVERTED:
            return ~srcColor | dstColor;
        case GCF_NAND:
            return ~srcColor | ~dstColor;
        case GCF_SET:
            return WHITE;
        case GCF_NO_OP:
        default:
            return dstColor;
    }
}

JNIEXPORT void JNICALL
Java_com_winlator_cmod_xserver_Drawable_drawBitmap(JNIEnv *env, jclass obj,
                                                   jshort width, jshort height,
                                                   jobject srcData, jshort dstStride,
                                                   jlong dstData) {
    (void)obj;
    if (!dstData || !srcData || width <= 0 || height <= 0 || dstStride <= 0)
        return;

    int *dstDataAddr = NULL;
    AHardwareBuffer *hardwareBuffer = (AHardwareBuffer *)dstData;
    int ret = AHardwareBuffer_lock(hardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1, NULL, (void **)&dstDataAddr);
    if (ret != 0)
        return;

    uint8_t *srcDataAddr = (*env)->GetDirectBufferAddress(env, srcData);
    if (!srcDataAddr || !dstDataAddr) {
        printf("Error: NULL buffer address in drawBitmap\n");
        goto cleanup;
    }

    int stride = getBitmapBytePad(width);
    for (int16_t y = 0; y < height; y++) {
        int *dst = dstDataAddr + ((size_t)y * (size_t)dstStride);
        for (int16_t x = 0; x < width; x++) {
            dst[x] = getBit(srcDataAddr, x) ? WHITE : BLACK;
        }
        srcDataAddr += stride;
    }

cleanup:
    AHardwareBuffer_unlock(hardwareBuffer, NULL);
}

JNIEXPORT void JNICALL
Java_com_winlator_cmod_xserver_Drawable_copyArea1(JNIEnv *env, jclass obj, jshort srcX,
                                                  jshort srcY, jshort dstX, jshort dstY,
                                                  jshort width, jshort height,
                                                  jshort srcStride, jshort dstStride,
                                                  jobject srcData, jlong dstData) {
    (void)obj;
    if (!dstData || !srcData || width <= 0 || height <= 0 ||
        srcX < 0 || srcY < 0 || dstX < 0 || dstY < 0 || srcStride <= 0 || dstStride <= 0)
        return;

    uint8_t *dstDataAddr = NULL;
    AHardwareBuffer *hardwareBuffer = (AHardwareBuffer *)dstData;
    int ret = AHardwareBuffer_lock(hardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1, NULL, (void **)&dstDataAddr);
    if (ret != 0)
        return;

    uint8_t *srcDataAddr = (*env)->GetDirectBufferAddress(env, srcData);
    if (!srcDataAddr || !dstDataAddr) {
        printf("Error: NULL buffer address in copyArea1\n");
        goto cleanup;
    }

    size_t copyAmount = (size_t)width * 4;
    for (int16_t y = 0; y < height; y++) {
        memcpy(dstDataAddr + ((size_t)dstX + (size_t)(y + dstY) * (size_t)dstStride) * 4,
               srcDataAddr + ((size_t)srcX + (size_t)(y + srcY) * (size_t)srcStride) * 4,
               copyAmount);
    }

cleanup:
    AHardwareBuffer_unlock(hardwareBuffer, NULL);
}

JNIEXPORT void JNICALL
Java_com_winlator_cmod_xserver_Drawable_copyArea2(JNIEnv *env, jclass obj, jshort srcX,
                                                  jshort srcY, jshort dstX, jshort dstY,
                                                  jshort width, jshort height, jshort srcStride,
                                                  jshort dstStride, jlong srcData,
                                                  jobject dstData) {
    (void)obj;
    if (!srcData || !dstData || width <= 0 || height <= 0 ||
        srcX < 0 || srcY < 0 || dstX < 0 || dstY < 0 || srcStride <= 0 || dstStride <= 0)
        return;

    uint8_t *srcDataAddr = NULL;
    AHardwareBuffer *hardwareBuffer = (AHardwareBuffer *)srcData;
    int ret = AHardwareBuffer_lock(hardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, NULL, (void **)&srcDataAddr);
    if (ret != 0)
        return;

    uint8_t *dstDataAddr = (*env)->GetDirectBufferAddress(env, dstData);
    if (!srcDataAddr || !dstDataAddr) {
        printf("Error: NULL buffer address in copyArea2\n");
        goto cleanup;
    }

    size_t copyAmount = (size_t)width * 4;
    for (int16_t y = 0; y < height; y++) {
        memcpy(dstDataAddr + ((size_t)dstX + (size_t)(y + dstY) * (size_t)dstStride) * 4,
               srcDataAddr + ((size_t)srcX + (size_t)(y + srcY) * (size_t)srcStride) * 4,
               copyAmount);
    }

cleanup:
    AHardwareBuffer_unlock(hardwareBuffer, NULL);
}

JNIEXPORT void JNICALL
Java_com_winlator_cmod_xserver_Drawable_copyArea3(JNIEnv *env, jclass obj, jshort srcX,
                                                  jshort srcY, jshort dstX, jshort dstY,
                                                  jshort width, jshort height, jshort srcStride,
                                                  jshort dstStride, jlong srcData,
                                                  jlong dstData) {
    (void)env; (void)obj;
    if (!srcData || !dstData || width <= 0 || height <= 0 ||
        srcX < 0 || srcY < 0 || dstX < 0 || dstY < 0 || srcStride <= 0 || dstStride <= 0)
        return;

    AHardwareBuffer *srcHardwareBuffer = (AHardwareBuffer *)srcData;
    AHardwareBuffer *dstHardwareBuffer = (AHardwareBuffer *)dstData;
    uint8_t *srcDataAddr = NULL;
    uint8_t *dstDataAddr = NULL;
    bool srcLocked = false;
    bool dstLocked = false;
    size_t copyAmount = (size_t)width * 4;

    if (srcHardwareBuffer == dstHardwareBuffer) {
        if (AHardwareBuffer_lock(srcHardwareBuffer,
                AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN | AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN,
                -1, NULL, (void **)&srcDataAddr) != 0)
            return;
        srcLocked = true;
        dstDataAddr = srcDataAddr;
        if (!srcDataAddr) {
            printf("Error: NULL buffer address in copyArea3 (self)\n");
            goto cleanup;
        }
        if (dstY > srcY) {
            for (int16_t y = height - 1; y >= 0; y--) {
                memmove(dstDataAddr + ((size_t)dstX + (size_t)(y + dstY) * (size_t)dstStride) * 4,
                        srcDataAddr + ((size_t)srcX + (size_t)(y + srcY) * (size_t)srcStride) * 4,
                        copyAmount);
            }
        } else {
            for (int16_t y = 0; y < height; y++) {
                memmove(dstDataAddr + ((size_t)dstX + (size_t)(y + dstY) * (size_t)dstStride) * 4,
                        srcDataAddr + ((size_t)srcX + (size_t)(y + srcY) * (size_t)srcStride) * 4,
                        copyAmount);
            }
        }
        goto cleanup;
    }

    if (AHardwareBuffer_lock(srcHardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, NULL, (void **)&srcDataAddr) != 0)
        return;
    srcLocked = true;

    if (AHardwareBuffer_lock(dstHardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1, NULL, (void **)&dstDataAddr) != 0)
        goto cleanup;
    dstLocked = true;

    if (!srcDataAddr || !dstDataAddr) {
        printf("Error: NULL buffer address in copyArea3\n");
        goto cleanup;
    }

    for (int16_t y = 0; y < height; y++) {
        memcpy(dstDataAddr + ((size_t)dstX + (size_t)(y + dstY) * (size_t)dstStride) * 4,
               srcDataAddr + ((size_t)srcX + (size_t)(y + srcY) * (size_t)srcStride) * 4,
               copyAmount);
    }

cleanup:
    if (dstLocked) AHardwareBuffer_unlock(dstHardwareBuffer, NULL);
    if (srcLocked) AHardwareBuffer_unlock(srcHardwareBuffer, NULL);
}

JNIEXPORT void JNICALL
Java_com_winlator_cmod_xserver_Drawable_copyAreaOp(JNIEnv *env, jclass obj, jshort srcX,
                                                   jshort srcY, jshort dstX, jshort dstY,
                                                   jshort width, jshort height, jshort srcStride,
                                                   jshort dstStride, jlong srcData,
                                                   jlong dstData, jint gcFunction) {
    (void)env; (void)obj;
    if (!srcData || !dstData || width <= 0 || height <= 0 ||
        srcX < 0 || srcY < 0 || dstX < 0 || dstY < 0 || srcStride <= 0 || dstStride <= 0)
        return;

    AHardwareBuffer *srcHardwareBuffer = (AHardwareBuffer *)srcData;
    AHardwareBuffer *dstHardwareBuffer = (AHardwareBuffer *)dstData;
    uint8_t *srcDataAddr = NULL;
    uint8_t *dstDataAddr = NULL;
    bool srcLocked = false;
    bool dstLocked = false;
    bool sameBuffer = (srcHardwareBuffer == dstHardwareBuffer);

    if (sameBuffer) {
        if (AHardwareBuffer_lock(srcHardwareBuffer,
                AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN | AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN,
                -1, NULL, (void **)&srcDataAddr) != 0)
            return;
        srcLocked = true;
        dstDataAddr = srcDataAddr;
    } else {
        if (AHardwareBuffer_lock(srcHardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, NULL, (void **)&srcDataAddr) != 0)
            return;
        srcLocked = true;

        if (AHardwareBuffer_lock(dstHardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1, NULL, (void **)&dstDataAddr) != 0)
            goto cleanup;
        dstLocked = true;
    }

    if (!srcDataAddr || !dstDataAddr) {
        printf("Error: NULL buffer address in copyAreaOp\n");
        goto cleanup;
    }

    bool reverseY = sameBuffer && (dstY > srcY);
    bool reverseX = sameBuffer && (dstY == srcY) && (dstX > srcX);

    for (int16_t yi = 0; yi < height; yi++) {
        int16_t y = reverseY ? (int16_t)(height - 1 - yi) : yi;
        for (int16_t xi = 0; xi < width; xi++) {
            int16_t x = reverseX ? (int16_t)(width - 1 - xi) : xi;
            size_t i = ((size_t)(x + srcX) + (size_t)(y + srcY) * (size_t)srcStride) * 4;
            size_t j = ((size_t)(x + dstX) + (size_t)(y + dstY) * (size_t)dstStride) * 4;
            int srcColor = (srcDataAddr[i] << 16) | (srcDataAddr[i + 1] << 8) | srcDataAddr[i + 2];
            int dstColor = (dstDataAddr[j] << 16) | (dstDataAddr[j + 1] << 8) | dstDataAddr[j + 2];

            dstColor = setPixelOp(srcColor, dstColor, (enum GCFunction)gcFunction);

            dstDataAddr[j] = (uint8_t)((dstColor >> 16) & 0xff);
            dstDataAddr[j + 1] = (uint8_t)((dstColor >> 8) & 0xff);
            dstDataAddr[j + 2] = (uint8_t)(dstColor & 0xff);
        }
    }

cleanup:
    if (dstLocked) AHardwareBuffer_unlock(dstHardwareBuffer, NULL);
    if (srcLocked) AHardwareBuffer_unlock(srcHardwareBuffer, NULL);
}

JNIEXPORT void JNICALL
Java_com_winlator_cmod_xserver_Drawable_fillRect(JNIEnv *env, jclass obj, jshort x, jshort y,
                                                 jshort width, jshort height, jint color, jshort stride,
                                                 jlong data) {
    (void)env; (void)obj;
    if (!data || width <= 0 || height <= 0 || x < 0 || y < 0 || stride <= 0)
        return;

    uint8_t *dataAddr = NULL;
    uint8_t *row = NULL;
    AHardwareBuffer *hardwareBuffer = (AHardwareBuffer *)data;
    if (AHardwareBuffer_lock(hardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1, NULL, (void **)&dataAddr) != 0)
        return;

    if (!dataAddr) {
        printf("Error: NULL buffer address in fillRect\n");
        goto cleanup;
    }

    uint8_t rgba[4];
    unpackColor(color, rgba);

    size_t rowSize = (size_t)width * 4;
    row = malloc(rowSize);
    if (!row) {
        printf("Error: Failed to allocate memory for row\n");
        goto cleanup;
    }

    for (size_t i = 0; i < rowSize; i += 4) {
        memcpy(row + i, rgba, 4);
    }
    for (int16_t i = 0; i < height; i++) {
        memcpy(dataAddr + ((size_t)x + (size_t)(i + y) * (size_t)stride) * 4, row, rowSize);
    }

cleanup:
    free(row);
    AHardwareBuffer_unlock(hardwareBuffer, NULL);
}

JNIEXPORT void JNICALL
Java_com_winlator_cmod_xserver_Drawable_drawLine(JNIEnv *env, jclass obj, jshort x0, jshort y0,
                                                 jshort x1, jshort y1, jint color, jshort lineWidth,
                                                 jshort stride, jlong data) {
    (void)env; (void)obj;
    if (!data || lineWidth <= 0 || stride <= 0 || x0 < 0 || y0 < 0 || x1 < 0 || y1 < 0)
        return;

    uint8_t *dataAddr = NULL;
    uint8_t *row = NULL;
    AHardwareBuffer *hardwareBuffer = (AHardwareBuffer *)data;
    if (AHardwareBuffer_lock(hardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1, NULL, (void **)&dataAddr) != 0)
        return;

    if (!dataAddr) {
        printf("Error: NULL buffer address in drawLine\n");
        goto cleanup;
    }

    int dx = abs(x1 - x0);
    int dy = -abs(y1 - y0);
    int8_t sx = x0 < x1 ? 1 : -1;
    int8_t sy = y0 < y1 ? 1 : -1;
    int e1 = dx + dy, e2;

    uint8_t rgba[4];
    unpackColor(color, rgba);

    size_t rowSize = (size_t)lineWidth * 4;
    row = malloc(rowSize);
    if (!row) {
        printf("Error: Failed to allocate memory for row\n");
        goto cleanup;
    }

    for (size_t i = 0; i < rowSize; i += 4) {
        memcpy(row + i, rgba, 4);
    }

    while (true) {
        for (int16_t i = 0; i < lineWidth; i++) {
            memcpy(dataAddr + ((size_t)x0 + (size_t)(i + y0) * (size_t)stride) * 4, row, rowSize);
        }
        if (x0 == x1 && y0 == y1) break;

        e2 = e1 * 2;
        if (e2 >= dy) {
            e1 += dy;
            x0 += sx;
        }
        if (e2 <= dx) {
            e1 += dx;
            y0 += sy;
        }
    }

cleanup:
    free(row);
    AHardwareBuffer_unlock(hardwareBuffer, NULL);
}

JNIEXPORT void JNICALL
Java_com_winlator_cmod_xserver_Drawable_drawAlphaMaskedBitmap(JNIEnv *env, jclass obj,
                                                              jbyte foreRed, jbyte foreGreen,
                                                              jbyte foreBlue, jbyte backRed,
                                                              jbyte backGreen, jbyte backBlue,
                                                              jlong srcData, jshort srcStride,
                                                              jlong maskData, jshort maskStride,
                                                              jshort width, jshort height,
                                                              jshort stride, jlong dstData) {
    (void)env; (void)obj;
    if (!srcData || !maskData || !dstData || width <= 0 || height <= 0 ||
        srcStride <= 0 || maskStride <= 0 || stride <= 0)
        return;

    int *srcDataAddr = NULL;
    int *maskDataAddr = NULL;
    int *dstDataAddr = NULL;
    bool srcLocked = false;
    bool maskLocked = false;
    bool dstLocked = false;

    AHardwareBuffer *srcHardwareBuffer = (AHardwareBuffer *)srcData;
    AHardwareBuffer *maskHardwareBuffer = (AHardwareBuffer *)maskData;
    AHardwareBuffer *dstHardwareBuffer = (AHardwareBuffer *)dstData;

    if (AHardwareBuffer_lock(srcHardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, NULL, (void **)&srcDataAddr) != 0)
        return;
    srcLocked = true;

    if (maskHardwareBuffer == srcHardwareBuffer) {
        maskDataAddr = srcDataAddr;
    } else {
        if (AHardwareBuffer_lock(maskHardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, NULL, (void **)&maskDataAddr) != 0)
            goto cleanup;
        maskLocked = true;
    }

    if (AHardwareBuffer_lock(dstHardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1, NULL, (void **)&dstDataAddr) != 0)
        goto cleanup;
    dstLocked = true;

    if (!srcDataAddr || !maskDataAddr || !dstDataAddr) {
        printf("Error: NULL buffer address in drawAlphaMaskedBitmap\n");
        goto cleanup;
    }

    int foreColor = packColor(foreRed, foreGreen, foreBlue);
    int backColor = packColor(backRed, backGreen, backBlue);

    for (int16_t y = 0; y < height; y++) {
        size_t rowStart = (size_t)y * (size_t)stride;
        size_t srcStart = (size_t)y * (size_t)srcStride;
        size_t maskStart = (size_t)y * (size_t)maskStride;
        for (int16_t x = 0; x < width; x++) {
            size_t srcIdx = (size_t)x + srcStart;
            size_t dstIdx = (size_t)x + rowStart;
            size_t maskIdx = (size_t)x + maskStart;
            dstDataAddr[dstIdx] = maskDataAddr[maskIdx] == WHITE
                ? ((srcDataAddr[srcIdx] == WHITE ? foreColor : backColor) | (int)0xff000000)
                : 0x00000000;
        }
    }

cleanup:
    if (dstLocked) AHardwareBuffer_unlock(dstHardwareBuffer, NULL);
    if (maskLocked) AHardwareBuffer_unlock(maskHardwareBuffer, NULL);
    if (srcLocked) AHardwareBuffer_unlock(srcHardwareBuffer, NULL);
}

JNIEXPORT void JNICALL
Java_com_winlator_cmod_xserver_Pixmap_toBitmap(JNIEnv *env, jclass obj,
                                               jshort colorStride, jlong colorData,
                                               jshort maskStride, jlong maskData,
                                               jobject bitmap) {
    (void)obj;
    if (!colorData || !bitmap || colorStride <= 0)
        return;

    char *colorDataAddr = NULL;
    char *maskDataAddr = NULL;
    uint8_t *pixels = NULL;
    bool colorLocked = false;
    bool maskLocked = false;
    bool pixelsLocked = false;

    AHardwareBuffer *colorHardwareBuffer = (AHardwareBuffer *)colorData;
    AHardwareBuffer *maskHardwareBuffer = (AHardwareBuffer *)maskData;

    if (AHardwareBuffer_lock(colorHardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, NULL, (void **)&colorDataAddr) != 0)
        return;
    colorLocked = true;

    if (!colorDataAddr) {
        printf("Error: NULL color data address in toBitmap\n");
        goto cleanup;
    }

    if (maskHardwareBuffer != NULL) {
        if (maskHardwareBuffer == colorHardwareBuffer) {
            maskDataAddr = colorDataAddr;
        } else {
            if (AHardwareBuffer_lock(maskHardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, NULL, (void **)&maskDataAddr) != 0)
                goto cleanup;
            maskLocked = true;
            if (!maskDataAddr) {
                printf("Error: NULL mask data address in toBitmap\n");
                goto cleanup;
            }
        }
    }

    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0) {
        printf("Error: Failed to get bitmap info in toBitmap\n");
        goto cleanup;
    }
    if (AndroidBitmap_lockPixels(env, bitmap, (void **)&pixels) < 0 || !pixels) {
        printf("Error: Failed to lock bitmap pixels in toBitmap\n");
        goto cleanup;
    }
    pixelsLocked = true;

    for (uint32_t y = 0; y < info.height; y++) {
        size_t srcStart = (size_t)y * (size_t)colorStride;
        size_t dstStart = (size_t)y * (size_t)info.width;
        size_t maskStart = maskDataAddr ? ((size_t)y * (size_t)maskStride) : 0;
        for (uint32_t x = 0; x < info.width; x++) {
            size_t srcIdx = ((size_t)x + srcStart) * 4;
            size_t dstIdx = ((size_t)x + dstStart) * 4;
            size_t maskIdx = ((size_t)x + maskStart) * 4;
            pixels[dstIdx + 2] = (uint8_t)colorDataAddr[srcIdx + 0];
            pixels[dstIdx + 1] = (uint8_t)colorDataAddr[srcIdx + 1];
            pixels[dstIdx + 0] = (uint8_t)colorDataAddr[srcIdx + 2];
            pixels[dstIdx + 3] = maskDataAddr ? (uint8_t)maskDataAddr[maskIdx + 0] : (uint8_t)colorDataAddr[srcIdx + 3];
        }
    }

cleanup:
    if (pixelsLocked) AndroidBitmap_unlockPixels(env, bitmap);
    if (maskLocked) AHardwareBuffer_unlock(maskHardwareBuffer, NULL);
    if (colorLocked) AHardwareBuffer_unlock(colorHardwareBuffer, NULL);
}

JNIEXPORT jlong JNICALL
Java_com_winlator_cmod_xserver_Drawable_allocate(JNIEnv *env, jobject obj, jint width, jint height, jint format) {
    if (width <= 0 || height <= 0)
        return 0;

    AHardwareBuffer *hardwareBuffer = NULL;
    AHardwareBuffer_Desc desc = {0};
    desc.width = (uint32_t)width;
    desc.height = (uint32_t)height;
    desc.format = (uint32_t)format;
    desc.layers = 1;
    desc.usage = AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN |
                 AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN |
                 AHARDWAREBUFFER_USAGE_GPU_SAMPLED_IMAGE;

    int ret = AHardwareBuffer_allocate(&desc, &hardwareBuffer);
    if (ret != 0 || !hardwareBuffer) {
        printf("Failed to allocate hardwareBuffer\n");
        return 0;
    }

    AHardwareBuffer_Desc outDesc = {0};
    AHardwareBuffer_describe(hardwareBuffer, &outDesc);

    void *addr = NULL;
    ret = AHardwareBuffer_lock(hardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1, NULL, &addr);
    if (ret != 0 || !addr) {
        if (ret == 0) AHardwareBuffer_unlock(hardwareBuffer, NULL);
        AHardwareBuffer_release(hardwareBuffer);
        printf("Failed to lock allocated hardwareBuffer\n");
        return 0;
    }

    memset(addr, 0, (size_t)outDesc.stride * (size_t)outDesc.height * 4);
    AHardwareBuffer_unlock(hardwareBuffer, NULL);

    jclass cls = (*env)->GetObjectClass(env, obj);
    if (!cls) {
        AHardwareBuffer_release(hardwareBuffer);
        printf("Failed to find Drawable class\n");
        return 0;
    }

    jfieldID strideField = (*env)->GetFieldID(env, cls, "stride", "S");
    (*env)->DeleteLocalRef(env, cls);
    if (!strideField) {
        AHardwareBuffer_release(hardwareBuffer);
        printf("Failed to find Drawable.stride field\n");
        return 0;
    }

    (*env)->SetShortField(env, obj, strideField, (jshort)outDesc.stride);
    return (jlong)hardwareBuffer;
}

JNIEXPORT jobject JNICALL
Java_com_winlator_cmod_xserver_Drawable_lockBuffer(JNIEnv *env, jobject obj, jlong ahb) {
    (void)obj;
    AHardwareBuffer *hardwareBuffer = (AHardwareBuffer *)ahb;
    if (!hardwareBuffer)
        return NULL;

    AHardwareBuffer_Desc outDesc = {0};
    AHardwareBuffer_describe(hardwareBuffer, &outDesc);

    void *addr = NULL;
    int ret = AHardwareBuffer_lock(hardwareBuffer,
        AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN | AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN,
        -1, NULL, &addr);
    if (ret != 0 || !addr) {
        if (ret == 0) AHardwareBuffer_unlock(hardwareBuffer, NULL);
        return NULL;
    }

    jlong size = (jlong)((uint64_t)outDesc.stride * (uint64_t)outDesc.height * 4u);
    jobject buffer = (*env)->NewDirectByteBuffer(env, addr, size);
    if (!buffer) {
        AHardwareBuffer_unlock(hardwareBuffer, NULL);
        return NULL;
    }

    return buffer;
}

JNIEXPORT void JNICALL
Java_com_winlator_cmod_xserver_Drawable_unlockBuffer(JNIEnv *env, jobject obj, jlong ahb) {
    (void)env; (void)obj;
    AHardwareBuffer *hardwareBuffer = (AHardwareBuffer *)ahb;
    if (!hardwareBuffer)
        return;

    AHardwareBuffer_unlock(hardwareBuffer, NULL);
}

JNIEXPORT void JNICALL
Java_com_winlator_cmod_xserver_Drawable_releaseHardwareBuffer(JNIEnv *env, jclass clazz, jlong ahb) {
    (void)env; (void)clazz;
    AHardwareBuffer *hardwareBuffer = (AHardwareBuffer *)ahb;
    if (hardwareBuffer) {
        AHardwareBuffer_release(hardwareBuffer);
    }
}
