#pragma once

#include <vector>

class SkeeballTable {
public:
    static constexpr int MAX_VERSION = 4;
    static constexpr int RING_VALUES = 28;

    // rings holds x, z, radius and points for each of the seven rings. Each frame of the
    // result holds x, z, height and the points scored, which stay 0 until the last frame.
    static std::vector<float> rollBall(
            const float* rings,
            float velocityX,
            float velocityZ,
            int version
    );
};
