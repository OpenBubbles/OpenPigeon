#pragma once

#include <vector>

class CornholeTable {
public:
    static constexpr int MAX_VERSION = 3;

    // bags holds x, z and state for every bag already thrown. Each frame of the result
    // holds x, z, height and state for those bags and the new one.
    static std::vector<float> throwBag(
            const float* bags,
            int size,
            float velocityX,
            float velocityZ,
            int version
    );
};
