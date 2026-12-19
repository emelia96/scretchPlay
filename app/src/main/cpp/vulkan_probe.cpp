#include <jni.h>
#include <vulkan/vulkan.h>

#include <cstdint>
#include <sstream>
#include <string>
#include <vector>

namespace {

std::string apiVersionString(uint32_t version) {
    std::ostringstream out;
    out << VK_VERSION_MAJOR(version) << "."
        << VK_VERSION_MINOR(version) << "."
        << VK_VERSION_PATCH(version);
    return out.str();
}

std::string cleanField(const char* value) {
    std::string result = value ? value : "Unknown device";
    for (char& c : result) {
        if (c == '|' || c == '\n' || c == '\r') c = ' ';
    }
    return result;
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_stretchplay_VulkanNative_nativeProbe(JNIEnv* env, jobject /* thiz */) {
    uint32_t instanceVersion = VK_API_VERSION_1_0;
    auto enumerateVersion = reinterpret_cast<PFN_vkEnumerateInstanceVersion>(
        vkGetInstanceProcAddr(VK_NULL_HANDLE, "vkEnumerateInstanceVersion"));
    if (enumerateVersion) {
        if (enumerateVersion(&instanceVersion) != VK_SUCCESS) {
            instanceVersion = VK_API_VERSION_1_0;
        }
    }

    VkApplicationInfo appInfo{};
    appInfo.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    appInfo.pApplicationName = "StretchPlay";
    appInfo.applicationVersion = 1;
    appInfo.pEngineName = "StretchPlay";
    appInfo.engineVersion = 1;
    appInfo.apiVersion = instanceVersion;

    VkInstanceCreateInfo createInfo{};
    createInfo.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    createInfo.pApplicationInfo = &appInfo;

    VkInstance instance = VK_NULL_HANDLE;
    VkResult createResult = vkCreateInstance(&createInfo, nullptr, &instance);
    if (createResult != VK_SUCCESS) {
        std::ostringstream out;
        out << "ERROR|vkCreateInstance|" << static_cast<int>(createResult);
        return env->NewStringUTF(out.str().c_str());
    }

    uint32_t count = 0;
    VkResult countResult = vkEnumeratePhysicalDevices(instance, &count, nullptr);
    if (countResult != VK_SUCCESS || count == 0) {
        vkDestroyInstance(instance, nullptr);
        return env->NewStringUTF("UNAVAILABLE|No Vulkan physical device reported");
    }

    std::vector<VkPhysicalDevice> devices(count);
    VkResult devicesResult = vkEnumeratePhysicalDevices(instance, &count, devices.data());
    if (devicesResult != VK_SUCCESS) {
        vkDestroyInstance(instance, nullptr);
        return env->NewStringUTF("ERROR|vkEnumeratePhysicalDevices");
    }

    std::ostringstream out;
    out << "OK|" << count;
    for (uint32_t i = 0; i < count; ++i) {
        VkPhysicalDeviceProperties properties{};
        vkGetPhysicalDeviceProperties(devices[i], &properties);

        uint32_t extensionCount = 0;
        bool hasAhbImport = false;
        if (vkEnumerateDeviceExtensionProperties(devices[i], nullptr, &extensionCount, nullptr) == VK_SUCCESS) {
            std::vector<VkExtensionProperties> extensions(extensionCount);
            if (vkEnumerateDeviceExtensionProperties(devices[i], nullptr, &extensionCount, extensions.data()) == VK_SUCCESS) {
                for (const auto& extension : extensions) {
                    if (std::string(extension.extensionName) ==
                        VK_ANDROID_EXTERNAL_MEMORY_ANDROID_HARDWARE_BUFFER_EXTENSION_NAME) {
                        hasAhbImport = true;
                        break;
                    }
                }
            }
        }

        out << "|" << cleanField(properties.deviceName)
            << "|" << apiVersionString(properties.apiVersion)
            << "|" << (hasAhbImport ? "AHB_IMPORT" : "NO_AHB_IMPORT");
    }

    vkDestroyInstance(instance, nullptr);
    return env->NewStringUTF(out.str().c_str());
}
