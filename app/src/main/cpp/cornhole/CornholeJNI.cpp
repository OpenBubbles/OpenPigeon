#include <jni.h>
#include <cmath>
#include "CornholeTable.h"

static constexpr int MAX_BAG_VALUES = 21;

static bool isValidThrow(
        jfloat velocityX,
        jfloat velocityZ
) {
    return std::isfinite(velocityX) && std::isfinite(velocityZ) &&
            std::abs(velocityX) <= 5 && velocityZ > 0 && velocityZ <= 14;
}

static bool isValidBag(
        const float* bag
) {
    return std::isfinite(bag[0]) && std::isfinite(bag[1]) &&
            std::abs(bag[0]) <= 12 && std::abs(bag[1]) <= 20 &&
            (bag[2] == 1 || bag[2] == 3 || bag[2] == -1);
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_openbubbles_openpigeon_cornhole_CornholeNativePhysics_throwBag(
        JNIEnv* env,
        jobject,
        jfloatArray bags,
        jfloat velocityX,
        jfloat velocityZ,
        jint version
) {
    if (version < 1 || version > CornholeTable::MAX_VERSION) {
        return nullptr;
    }

    if (!bags || !isValidThrow(velocityX, velocityZ)) {
        return nullptr;
    }

    const int size = env->GetArrayLength(bags);

    if (size > MAX_BAG_VALUES || size % 3) {
        return nullptr;
    }

    float data[MAX_BAG_VALUES];

    if (size) {
        env->GetFloatArrayRegion(bags, 0, size, data);
    }

    for (int i = 0; i < size; i += 3) {
        if (!isValidBag(data + i)) {
            return nullptr;
        }
    }

    const auto frames = CornholeTable::throwBag(data, size, velocityX, velocityZ, version);
    auto result = env->NewFloatArray(jsize(frames.size()));

    if (result) {
        env->SetFloatArrayRegion(result, 0, jsize(frames.size()), frames.data());
    }

    return result;
}
