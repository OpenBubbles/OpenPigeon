# For more information about using CMake with Android Studio, read the
# documentation: https://d.android.com/studio/projects/add-native-code.html.
# For more examples on how to use CMake, see https://github.com/android/ndk-samples.

# Sets the minimum CMake version required for this project.
cmake_minimum_required(VERSION 3.22.1)

# Declares the project name. The project name can be accessed via ${ PROJECT_NAME},
# Since this is the top level CMakeLists.txt, the project name is also accessible
# with ${CMAKE_PROJECT_NAME} (both CMake variables are in-sync within the top level
# build script scope).
project("openbubblesextension")

set(BOX2D_BUILD_EXAMPLES OFF CACHE BOOL "Build Box2D examples")
set(BOX2D_INSTALL ON CACHE BOOL "Install Box2D libs, includes, and CMake scripts")
add_compile_options("-fno-fast-math" "-ffp-contract=on")
add_subdirectory(box2d/Box2D)

# Creates and names a library, sets it as either STATIC
# or SHARED, and provides the relative paths to its source code.
# You can define multiple libraries, and CMake builds them for you.
# Gradle automatically packages shared libraries with your APK.
#
# In this top level CMakeLists.txt, ${CMAKE_PROJECT_NAME} is used to define
# the target library name; in the sub-module's CMakeLists.txt, ${PROJECT_NAME}
# is preferred for the same purpose.
#
# In order to load a library into your app from Java/Kotlin, you must call
# System.loadLibrary() and pass the name of the library defined here;
# for GameActivity/NativeActivity derived applications, the same library name must be
# used in the AndroidManifest.xml file.

add_library(${CMAKE_PROJECT_NAME} SHARED
        # Pool
        pool/PoolJNI.cpp
        pool/PoolTable.cpp
        pool/PoolBall.cpp
        pool/PoolContactListener.cpp

        # Knockout
        knockout/KnockoutJNI.cpp
        knockout/KnockoutTable.cpp
        knockout/KnockoutPiece.cpp
        knockout/KnockoutContactListener.cpp

        # Golf
        golf/GolfJNI.cpp
        golf/GolfTable.cpp
        golf/GolfBall.cpp
        golf/GolfContactListener.cpp

        # Bocce
        bocce/BocceJNI.cpp

        # Cornhole
        cornhole/CornholeJNI.cpp
        cornhole/CornholeTable.cpp

        # Skee-Ball
        skeeball/SkeeballJNI.cpp
        skeeball/SkeeballTable.cpp

        # Shuffle
        shuffle/ShuffleJNI.cpp
        shuffle/ShuffleTable.cpp
        shuffle/ShufflePuck.cpp
        shuffle/ShuffleContactListener.cpp
)

set_source_files_properties(
        pool/PoolJNI.cpp
        pool/PoolTable.cpp
        pool/PoolBall.cpp
        pool/PoolContactListener.cpp

        PROPERTIES COMPILE_OPTIONS "-fno-fast-math;-ffp-contract=on"
)

set_source_files_properties(
        knockout/KnockoutJNI.cpp
        knockout/KnockoutTable.cpp
        knockout/KnockoutPiece.cpp
        knockout/KnockoutContactListener.cpp

        golf/GolfJNI.cpp
        golf/GolfTable.cpp
        golf/GolfBall.cpp
        golf/GolfContactListener.cpp

        shuffle/ShuffleJNI.cpp
        shuffle/ShuffleTable.cpp
        shuffle/ShufflePuck.cpp
        shuffle/ShuffleContactListener.cpp

        PROPERTIES COMPILE_OPTIONS "-fno-fast-math;-ffp-contract=fast"
)

message(BOX2D_INCLUDE_DIRS="${BOX2D_INCLUDE_DIRS}")
target_include_directories(${CMAKE_PROJECT_NAME}
        PRIVATE "box2d/Include"
)

# Specifies libraries CMake should link to your target library. You
# can link libraries from various origins, such as libraries defined in this
# build script, prebuilt third-party libraries, or Android system libraries.
target_compile_options(${CMAKE_PROJECT_NAME} PRIVATE
        "SHELL:-include \"${CMAKE_CURRENT_SOURCE_DIR}/quiet_release_logs.h\"")

target_link_libraries(${CMAKE_PROJECT_NAME}
        # List libraries link to the target library
        android
        log
        Box2D
        c++_shared)