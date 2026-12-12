#include <jni.h>
#include <android/log.h>
#include <cstdint>
#include <cstring>
#include <vector>

#ifdef HAS_LIBRAW
#include <libraw/libraw.h>
#endif

#define LOG_TAG "LumixRawJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

/**
 * 将松下 S5 14-bit .RW2 解码为 16-bit 线性 RGB/RGBA (Scene-Referred Linear Space)
 * halfSize = true  -> 交互精修代理图（~3000x2000，速度快 4x）
 * halfSize = false -> 导出全尺寸 14-bit 原片（6000x4000）
 */
extern "C" JNIEXPORT jintArray JNICALL
Java_com_lumixpad_core_raw_RawDecoderBridge_nativeDecodeLinearRgba16(
        JNIEnv* env,
        jobject /* thiz */,
        jstring jFilePath,
        jboolean halfSize,
        jobject outDirectBuffer) {

    const char* path = env->GetStringUTFChars(jFilePath, nullptr);
    int outWidth = 0;
    int outHeight = 0;

#ifdef HAS_LIBRAW
    LibRaw processor;
    // 严格保持 Scene-Referred 线性空间：Gamma = 1.0，16-bit 输出，关闭自动提亮，保留相机白平衡
    processor.imgdata.params.output_bps = 16;
    processor.imgdata.params.gamm[0] = 1.0;
    processor.imgdata.params.gamm[1] = 1.0;
    processor.imgdata.params.no_auto_bright = 1;
    processor.imgdata.params.use_camera_wb = 1;
    processor.imgdata.params.output_color = 4; // ProPhoto / Wide Gamut 线性工作空间
    processor.imgdata.params.half_size = halfSize ? 1 : 0;
    processor.imgdata.params.user_qual = halfSize ? 0 : 3; // AHD 高质量去马赛克

    if (processor.open_file(path) == LIBRAW_SUCCESS &&
        processor.unpack() == LIBRAW_SUCCESS &&
        processor.dcraw_process() == LIBRAW_SUCCESS) {
        int err = 0;
        libraw_processed_image_t* img = processor.dcraw_make_mem_image(&err);
        if (img && img->type == LIBRAW_IMAGE_BITMAP && img->colors == 3 && img->bits == 16) {
            outWidth = img->width;
            outHeight = img->height;
            auto* dst = static_cast<uint16_t*>(env->GetDirectBufferAddress(outDirectBuffer));
            const jlong capBytes = env->GetDirectBufferCapacity(outDirectBuffer);
            const size_t pixels = static_cast<size_t>(outWidth) * outHeight;
            if (dst && capBytes >= static_cast<jlong>(pixels * 4 * sizeof(uint16_t))) {
                const auto* src = reinterpret_cast<const uint16_t*>(img->data);
                for (size_t i = 0; i < pixels; ++i) {
                    dst[i * 4 + 0] = src[i * 3 + 0];
                    dst[i * 4 + 1] = src[i * 3 + 1];
                    dst[i * 4 + 2] = src[i * 3 + 2];
                    dst[i * 4 + 3] = 65535;
                }
            }
            LibRaw::dcraw_clear_mem(img);
        }
    } else {
        LOGE("LibRaw failed to decode %s", path);
    }
    processor.recycle();
#else
    LOGI("HAS_LIBRAW not linked yet; returning fallback metadata for %s", path);
#endif

    env->ReleaseStringUTFChars(jFilePath, path);
    jintArray dims = env->NewIntArray(2);
    jint vals[2] = { outWidth, outHeight };
    env->SetIntArrayRegion(dims, 0, 2, vals);
    return dims;
}
