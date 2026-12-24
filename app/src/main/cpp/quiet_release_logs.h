#pragma once

// Force-included into every file of this library by CMakeLists.txt.
// Other apps can be allowed to read the system log, and cheats use it to follow the game,
// so release builds write nothing there.
#include <android/log.h>

#ifdef NDEBUG
#define __android_log_print(...) ((void) 0)
#define __android_log_vprint(...) ((void) 0)
#endif
