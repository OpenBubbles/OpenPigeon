#include <jni.h>
#include <cmath>
#include "SkeeballTable.h"

static bool isValidThrow(
        jfloat velocityX,
        jfloat velocityZ
) {
    return std::isfinite(velocityX) && std::isfinite(velocityZ) &&
            std::abs(velocityX) <= 5 && velocityZ > 0 && velocityZ <= 14;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_openbubbles_openpigeon_skeeball_SkeeballNativePhysics_rollBall(
        JNIEnv* env,
        jobject,
        jfloatArray rings,
        jfloat velocityX,
        jfloat velocityZ,
        jint version
) {
    if (version < 1 || version > SkeeballTable::MAX_VERSION) {
        return nullptr;
    }

    if (!rings || !isValidThrow(velocityX, velocityZ)) {
        return nullptr;
    }

    if (env->GetArrayLength(rings) != SkeeballTable::RING_VALUES) {
        return nullptr;
    }

    float data[SkeeballTable::RING_VALUES];
    env->GetFloatArrayRegion(rings, 0, SkeeballTable::RING_VALUES, data);

    const auto frames = SkeeballTable::rollBall(data, velocityX, velocityZ, version);
    auto result = env->NewFloatArray(jsize(frames.size()));

    if (result) {
        env->SetFloatArrayRegion(result, 0, jsize(frames.size()), frames.data());
    }

    return result;
}
