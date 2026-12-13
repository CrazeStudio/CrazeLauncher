//
// Created by maks on 06.01.2025.
//

#include "jvm_hooks.h"

#include <android/api-level.h>

#include <dlfcn.h>
#include <string.h>
#include <stdlib.h>

#define TAG __FILE_NAME__
#include <log.h>

#include <mojoexec.h>

/**
 * Basically a verbatim implementation of ndlopen(), found at
 * https://github.com/PojavLauncherTeam/lwjgl3/blob/3.3.1/modules/lwjgl/core/src/generated/c/linux/org_lwjgl_system_linux_DynamicLinkLoader.c#L11
 * but with our own additions for stuff like vulkanmod.
 */
static jlong ndlopen_bugfix(__attribute__((unused)) JNIEnv *env,
                     __attribute__((unused)) jclass class,
                     jlong filename_ptr,
                     jint jmode) {
    const char* filename = (const char*) filename_ptr;
    if(filename == NULL) return 0;

    // Override vulkan loading to let us load vulkan ourselves
    if(strstr(filename, "libvulkan.so") != NULL) {
        printf("LWJGL linkerhook: replacing load for libvulkan.so with custom driver\n");
        void* vk_handle = mojoexec_acq_vulkan_handle();
        if(vk_handle != NULL) return (jlong) vk_handle;
    }

    // Load renderer using egl_acquire for all variations of OpenGL library loading
    if(strstr(filename, "libGLMojo.so") != NULL ||
       strstr(filename, "libGL.so") != NULL ||
       strstr(filename, "libOpenGL.so") != NULL ||
       strstr(filename, "libgl4es") != NULL ||
       strstr(filename, "libmobileglues") != NULL) {
        printf("LWJGL linkerhook: replacing OpenGL (%s) with renderspec driver\n", filename);
        void* egl_handle = mojoexec_acq_egl_handle();
        if(egl_handle != NULL) return (jlong) egl_handle;
    }

    // This hook also serves the task of mitigating a bug: the idea is that since, on Android 10 and
    // earlier, the linker doesn't really do namespace nesting.
    // It is not a problem as most of the libraries are in the launcher path, but when you try to run
    // VulkanMod which loads shaderc outside of the default jni libs directory through this method,
    // it can't load it because the path is not in the allowed paths for the anonymous namesapce.
    // This method fixes the issue by being in libpojavexec, and thus being in the classloader namespace

    int mode = (int)jmode;
    return (jlong) dlopen(filename, mode);
}
static void* g_spv_handle = NULL;
static jlong ndlsym_bugfix(__attribute__((unused)) JNIEnv *env, __attribute__((unused)) jclass clazz, jlong handle, jlong name_ptr) {
    const char* name = (const char*) name_ptr;
    if (name == NULL) return 0;
    void* sym = dlsym((void*) handle, name);
    if (sym == NULL && strncmp(name, "spv", 3) == 0) {
        if (g_spv_handle == NULL) {
            g_spv_handle = dlopen("libshaderc_spv.so", RTLD_NOW | RTLD_LOCAL);
        }
        if (g_spv_handle != NULL) {
            sym = dlsym(g_spv_handle, name);
        }
    }
    return (jlong) sym;
}

/**
 * Install the LWJGL dlopen hook. This allows us to mitigate linker bugs and add custom library overrides.
 */
void installLwjglDlopenHook(JNIEnv *env) {
    LOGI("Installing LWJGL dlopen() hook");
    jclass dynamicLinkLoader = (*env)->FindClass(env, "org/lwjgl/system/linux/DynamicLinkLoader");
    if(dynamicLinkLoader == NULL) {
        LOGE("Failed to find the target class");
        (*env)->ExceptionClear(env);
        return;
    }
    JNINativeMethod ndlopenMethod[] = {
            {"ndlopen", "(JI)J", &ndlopen_bugfix}
    };
    if((*env)->RegisterNatives(env, dynamicLinkLoader, ndlopenMethod, 1) != 0) {
        LOGE("Failed to register the hooked method");
        (*env)->ExceptionClear(env);
    }
    JNINativeMethod ndlsymMethod[] = {
        {"ndlsym", "(JJ)J", &ndlsym_bugfix}
    };
    if((*env)->RegisterNatives(env, dynamicLinkLoader, ndlsymMethod, 1) != 0) {
        LOGE("Failed to register the hooked ndlsym method");
        (*env)->ExceptionClear(env);
    }
}
