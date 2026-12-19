#include <jni.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#define VK_USE_PLATFORM_ANDROID_KHR
#include <vulkan/vulkan.h>

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

namespace {

struct VulkanBlitter {
    VkInstance instance = VK_NULL_HANDLE;
    VkPhysicalDevice physical = VK_NULL_HANDLE;
    VkDevice device = VK_NULL_HANDLE;
    uint32_t queueFamily = 0;
    VkQueue queue = VK_NULL_HANDLE;
    VkSurfaceKHR surface = VK_NULL_HANDLE;
    VkSwapchainKHR swapchain = VK_NULL_HANDLE;
    VkFormat swapFormat = VK_FORMAT_UNDEFINED;
    VkExtent2D extent{};
    std::vector<VkImage> swapImages;
    std::vector<bool> swapInitialized;

    VkCommandPool commandPool = VK_NULL_HANDLE;
    VkCommandBuffer command = VK_NULL_HANDLE;
    VkSemaphore imageAvailable = VK_NULL_HANDLE;
    VkSemaphore renderFinished = VK_NULL_HANDLE;
    VkFence frameFence = VK_NULL_HANDLE;

    VkBuffer staging = VK_NULL_HANDLE;
    VkDeviceMemory stagingMemory = VK_NULL_HANDLE;
    void* mapped = nullptr;
    VkDeviceSize stagingSize = 0;

    VkImage sourceImage = VK_NULL_HANDLE;
    VkDeviceMemory sourceMemory = VK_NULL_HANDLE;
    VkImageLayout sourceLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    uint32_t sourceWidth = 0;
    uint32_t sourceHeight = 0;

    ANativeWindow* window = nullptr;
    bool fit = false;
    bool ready = false;
    std::string error;

    ~VulkanBlitter() { destroy(); }

    void setError(const char* message, VkResult result = VK_SUCCESS) {
        error = message;
        if (result != VK_SUCCESS) error += " (VkResult " + std::to_string(result) + ")";
    }

    bool check(VkResult result, const char* message) {
        if (result == VK_SUCCESS) return true;
        setError(message, result);
        return false;
    }

    void destroyBuffer() {
        if (mapped && device && stagingMemory) vkUnmapMemory(device, stagingMemory);
        mapped = nullptr;
        if (device && staging) vkDestroyBuffer(device, staging, nullptr);
        if (device && stagingMemory) vkFreeMemory(device, stagingMemory, nullptr);
        staging = VK_NULL_HANDLE;
        stagingMemory = VK_NULL_HANDLE;
        stagingSize = 0;
    }

    void destroySource() {
        if (device && sourceImage) vkDestroyImage(device, sourceImage, nullptr);
        if (device && sourceMemory) vkFreeMemory(device, sourceMemory, nullptr);
        sourceImage = VK_NULL_HANDLE;
        sourceMemory = VK_NULL_HANDLE;
        sourceLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        sourceWidth = sourceHeight = 0;
    }

    void destroySwapchain() {
        if (device && swapchain) vkDestroySwapchainKHR(device, swapchain, nullptr);
        swapchain = VK_NULL_HANDLE;
        swapImages.clear();
        swapInitialized.clear();
    }

    void destroy() {
        if (device) vkDeviceWaitIdle(device);
        destroySource();
        destroyBuffer();
        destroySwapchain();
        if (device && frameFence) vkDestroyFence(device, frameFence, nullptr);
        if (device && imageAvailable) vkDestroySemaphore(device, imageAvailable, nullptr);
        if (device && renderFinished) vkDestroySemaphore(device, renderFinished, nullptr);
        if (device && commandPool) vkDestroyCommandPool(device, commandPool, nullptr);
        frameFence = VK_NULL_HANDLE;
        imageAvailable = renderFinished = VK_NULL_HANDLE;
        commandPool = VK_NULL_HANDLE;
        command = VK_NULL_HANDLE;
        if (device) vkDestroyDevice(device, nullptr);
        device = VK_NULL_HANDLE;
        if (instance && surface) vkDestroySurfaceKHR(instance, surface, nullptr);
        surface = VK_NULL_HANDLE;
        if (instance) vkDestroyInstance(instance, nullptr);
        instance = VK_NULL_HANDLE;
        physical = VK_NULL_HANDLE;
        queue = VK_NULL_HANDLE;
        if (window) ANativeWindow_release(window);
        window = nullptr;
        ready = false;
    }

    uint32_t memoryType(uint32_t bits, VkMemoryPropertyFlags wanted) {
        VkPhysicalDeviceMemoryProperties props{};
        vkGetPhysicalDeviceMemoryProperties(physical, &props);
        for (uint32_t i = 0; i < props.memoryTypeCount; ++i) {
            if ((bits & (1u << i)) &&
                (props.memoryTypes[i].propertyFlags & wanted) == wanted) return i;
        }
        return UINT32_MAX;
    }

    bool initialize(ANativeWindow* nativeWindow, bool fitMode) {
        destroy();
        error.clear();
        window = nativeWindow;
        if (!window) { setError("Android window is null"); return false; }
        fit = fitMode;

        const char* instanceExts[] = {
            VK_KHR_SURFACE_EXTENSION_NAME,
            VK_KHR_ANDROID_SURFACE_EXTENSION_NAME
        };
        VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
        app.pApplicationName = "StretchPlay";
        app.applicationVersion = 1;
        app.pEngineName = "StretchPlay Vulkan blitter";
        app.engineVersion = 1;
        app.apiVersion = VK_API_VERSION_1_0;

        VkInstanceCreateInfo ici{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
        ici.pApplicationInfo = &app;
        ici.enabledExtensionCount = 2;
        ici.ppEnabledExtensionNames = instanceExts;
        if (!check(vkCreateInstance(&ici, nullptr, &instance), "vkCreateInstance")) return false;

        VkAndroidSurfaceCreateInfoKHR sci{VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR};
        sci.window = window;
        if (!check(vkCreateAndroidSurfaceKHR(instance, &sci, nullptr, &surface),
                   "vkCreateAndroidSurfaceKHR")) return false;

        uint32_t count = 0;
        if (!check(vkEnumeratePhysicalDevices(instance, &count, nullptr),
                   "vkEnumeratePhysicalDevices") || count == 0) {
            setError("No Vulkan physical device");
            return false;
        }
        std::vector<VkPhysicalDevice> devices(count);
        if (!check(vkEnumeratePhysicalDevices(instance, &count, devices.data()),
                   "vkEnumeratePhysicalDevices")) return false;

        bool selected = false;
        for (VkPhysicalDevice candidate : devices) {
            uint32_t familyCount = 0;
            vkGetPhysicalDeviceQueueFamilyProperties(candidate, &familyCount, nullptr);
            std::vector<VkQueueFamilyProperties> families(familyCount);
            vkGetPhysicalDeviceQueueFamilyProperties(candidate, &familyCount, families.data());
            for (uint32_t i = 0; i < familyCount; ++i) {
                VkBool32 present = VK_FALSE;
                if ((families[i].queueFlags & VK_QUEUE_GRAPHICS_BIT) &&
                    vkGetPhysicalDeviceSurfaceSupportKHR(candidate, i, surface, &present) == VK_SUCCESS &&
                    present) {
                    physical = candidate;
                    queueFamily = i;
                    selected = true;
                    break;
                }
            }
            if (selected) break;
        }
        if (!selected) { setError("No graphics queue can present to Android surface"); return false; }

        VkPhysicalDeviceProperties properties{};
        vkGetPhysicalDeviceProperties(physical, &properties);
        VkFormatProperties srcProps{};
        vkGetPhysicalDeviceFormatProperties(physical, VK_FORMAT_R8G8B8A8_UNORM, &srcProps);
        if (!(srcProps.optimalTilingFeatures & VK_FORMAT_FEATURE_BLIT_SRC_BIT) ||
            !(srcProps.optimalTilingFeatures & VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT)) {
            setError("GPU cannot linearly blit from RGBA8 input images");
            return false;
        }

        const float priority = 1.0f;
        VkDeviceQueueCreateInfo qci{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
        qci.queueFamilyIndex = queueFamily;
        qci.queueCount = 1;
        qci.pQueuePriorities = &priority;
        const char* deviceExts[] = {VK_KHR_SWAPCHAIN_EXTENSION_NAME};
        VkDeviceCreateInfo dci{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
        dci.queueCreateInfoCount = 1;
        dci.pQueueCreateInfos = &qci;
        dci.enabledExtensionCount = 1;
        dci.ppEnabledExtensionNames = deviceExts;
        if (!check(vkCreateDevice(physical, &dci, nullptr, &device), "vkCreateDevice")) return false;
        vkGetDeviceQueue(device, queueFamily, 0, &queue);

        VkCommandPoolCreateInfo pci{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        pci.queueFamilyIndex = queueFamily;
        pci.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
        if (!check(vkCreateCommandPool(device, &pci, nullptr, &commandPool), "vkCreateCommandPool")) return false;
        VkCommandBufferAllocateInfo cai{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        cai.commandPool = commandPool;
        cai.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        cai.commandBufferCount = 1;
        if (!check(vkAllocateCommandBuffers(device, &cai, &command), "vkAllocateCommandBuffers")) return false;

        VkSemaphoreCreateInfo sem{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
        if (!check(vkCreateSemaphore(device, &sem, nullptr, &imageAvailable), "vkCreateSemaphore") ||
            !check(vkCreateSemaphore(device, &sem, nullptr, &renderFinished), "vkCreateSemaphore")) return false;
        VkFenceCreateInfo fci{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        fci.flags = VK_FENCE_CREATE_SIGNALED_BIT;
        if (!check(vkCreateFence(device, &fci, nullptr, &frameFence), "vkCreateFence")) return false;

        if (!createSwapchain()) return false;
        ready = true;
        return true;
    }

    bool recreateSwapchain() {
        if (device) vkDeviceWaitIdle(device);
        destroySwapchain();
        return createSwapchain();
    }

    bool createSwapchain() {
        VkSurfaceCapabilitiesKHR caps{};
        if (!check(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(physical, surface, &caps),
                   "vkGetPhysicalDeviceSurfaceCapabilitiesKHR")) return false;
        if (!(caps.supportedUsageFlags & VK_IMAGE_USAGE_TRANSFER_DST_BIT)) {
            setError("Android surface does not support Vulkan transfer destination images");
            return false;
        }
        uint32_t formatCount = 0;
        if (!check(vkGetPhysicalDeviceSurfaceFormatsKHR(physical, surface, &formatCount, nullptr),
                   "vkGetPhysicalDeviceSurfaceFormatsKHR") || formatCount == 0) {
            setError("No Vulkan surface formats");
            return false;
        }
        std::vector<VkSurfaceFormatKHR> formats(formatCount);
        if (!check(vkGetPhysicalDeviceSurfaceFormatsKHR(physical, surface, &formatCount, formats.data()),
                   "vkGetPhysicalDeviceSurfaceFormatsKHR")) return false;
        VkSurfaceFormatKHR chosen = formats[0];
        for (const auto& f : formats) {
            if (f.format == VK_FORMAT_R8G8B8A8_UNORM || f.format == VK_FORMAT_B8G8R8A8_UNORM) {
                chosen = f;
                break;
            }
        }
        VkFormatProperties dstProps{};
        vkGetPhysicalDeviceFormatProperties(physical, chosen.format, &dstProps);
        if (!(dstProps.optimalTilingFeatures & VK_FORMAT_FEATURE_BLIT_DST_BIT)) {
            setError("Swapchain format does not support Vulkan blit destination");
            return false;
        }
        swapFormat = chosen.format;
        extent = caps.currentExtent;
        if (extent.width == UINT32_MAX) {
            extent.width = static_cast<uint32_t>(std::max(1, ANativeWindow_getWidth(window)));
            extent.height = static_cast<uint32_t>(std::max(1, ANativeWindow_getHeight(window)));
            extent.width = std::clamp(extent.width, caps.minImageExtent.width, caps.maxImageExtent.width);
            extent.height = std::clamp(extent.height, caps.minImageExtent.height, caps.maxImageExtent.height);
        }
        uint32_t imageCount = caps.minImageCount + 1;
        if (caps.maxImageCount && imageCount > caps.maxImageCount) imageCount = caps.maxImageCount;
        VkSwapchainCreateInfoKHR ci{VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR};
        ci.surface = surface;
        ci.minImageCount = imageCount;
        ci.imageFormat = chosen.format;
        ci.imageColorSpace = chosen.colorSpace;
        ci.imageExtent = extent;
        ci.imageArrayLayers = 1;
        ci.imageUsage = VK_IMAGE_USAGE_TRANSFER_DST_BIT;
        ci.imageSharingMode = VK_SHARING_MODE_EXCLUSIVE;
        ci.preTransform = caps.currentTransform;
        ci.compositeAlpha = (caps.supportedCompositeAlpha & VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR)
            ? VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR : VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR;
        ci.presentMode = VK_PRESENT_MODE_FIFO_KHR;
        ci.clipped = VK_TRUE;
        if (!check(vkCreateSwapchainKHR(device, &ci, nullptr, &swapchain), "vkCreateSwapchainKHR")) return false;
        uint32_t actual = 0;
        if (!check(vkGetSwapchainImagesKHR(device, swapchain, &actual, nullptr), "vkGetSwapchainImagesKHR")) return false;
        swapImages.resize(actual);
        if (!check(vkGetSwapchainImagesKHR(device, swapchain, &actual, swapImages.data()), "vkGetSwapchainImagesKHR")) return false;
        swapInitialized.assign(actual, false);
        return true;
    }

    bool createSource(uint32_t width, uint32_t height) {
        destroySource();
        sourceWidth = width;
        sourceHeight = height;
        VkImageCreateInfo ici{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
        ici.imageType = VK_IMAGE_TYPE_2D;
        ici.format = VK_FORMAT_R8G8B8A8_UNORM;
        ici.extent = {width, height, 1};
        ici.mipLevels = 1;
        ici.arrayLayers = 1;
        ici.samples = VK_SAMPLE_COUNT_1_BIT;
        ici.tiling = VK_IMAGE_TILING_OPTIMAL;
        ici.usage = VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT;
        ici.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
        ici.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        if (!check(vkCreateImage(device, &ici, nullptr, &sourceImage), "vkCreateImage input")) return false;
        VkMemoryRequirements req{};
        vkGetImageMemoryRequirements(device, sourceImage, &req);
        uint32_t type = memoryType(req.memoryTypeBits, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
        if (type == UINT32_MAX) type = memoryType(req.memoryTypeBits, 0);
        if (type == UINT32_MAX) { setError("No compatible Vulkan image memory type"); return false; }
        VkMemoryAllocateInfo mai{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
        mai.allocationSize = req.size;
        mai.memoryTypeIndex = type;
        if (!check(vkAllocateMemory(device, &mai, nullptr, &sourceMemory), "vkAllocateMemory input")) return false;
        if (!check(vkBindImageMemory(device, sourceImage, sourceMemory, 0), "vkBindImageMemory input")) return false;
        return createBuffer(static_cast<VkDeviceSize>(width) * height * 4);
    }

    bool createBuffer(VkDeviceSize size) {
        destroyBuffer();
        VkBufferCreateInfo bci{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO};
        bci.size = size;
        bci.usage = VK_BUFFER_USAGE_TRANSFER_SRC_BIT;
        bci.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
        if (!check(vkCreateBuffer(device, &bci, nullptr, &staging), "vkCreateBuffer")) return false;
        VkMemoryRequirements req{};
        vkGetBufferMemoryRequirements(device, staging, &req);
        uint32_t type = memoryType(req.memoryTypeBits,
            VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
        if (type == UINT32_MAX) {
            setError("No host-visible coherent Vulkan staging memory");
            return false;
        }
        VkMemoryAllocateInfo mai{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
        mai.allocationSize = req.size;
        mai.memoryTypeIndex = type;
        if (!check(vkAllocateMemory(device, &mai, nullptr, &stagingMemory), "vkAllocateMemory staging")) return false;
        if (!check(vkBindBufferMemory(device, staging, stagingMemory, 0), "vkBindBufferMemory")) return false;
        if (!check(vkMapMemory(device, stagingMemory, 0, size, 0, &mapped), "vkMapMemory")) return false;
        stagingSize = size;
        return true;
    }

    bool render(uint32_t width, uint32_t height, const uint8_t* pixels, size_t length) {
        if (!ready || !pixels || width == 0 || height == 0) return false;
        const VkDeviceSize bytes = static_cast<VkDeviceSize>(width) * height * 4;
        if (length < bytes) { setError("RGBA frame buffer is shorter than expected"); return false; }
        if (!sourceImage || sourceWidth != width || sourceHeight != height) {
            if (!createSource(width, height)) return false;
        }
        if (bytes > stagingSize || !mapped) { setError("Vulkan staging buffer is too small"); return false; }
        std::memcpy(mapped, pixels, static_cast<size_t>(bytes));

        if (!check(vkWaitForFences(device, 1, &frameFence, VK_TRUE, UINT64_MAX), "vkWaitForFences")) return false;
        uint32_t imageIndex = 0;
        VkResult acquired = vkAcquireNextImageKHR(device, swapchain, UINT64_MAX, imageAvailable, VK_NULL_HANDLE, &imageIndex);
        if (acquired == VK_ERROR_OUT_OF_DATE_KHR) {
            if (!recreateSwapchain()) return false;
            setError("Vulkan swapchain recreated; waiting for next frame");
            return false;
        }
        if (acquired != VK_SUCCESS && acquired != VK_SUBOPTIMAL_KHR) return check(acquired, "vkAcquireNextImageKHR");
        if (!check(vkResetFences(device, 1, &frameFence), "vkResetFences")) return false;
        if (!check(vkResetCommandBuffer(command, 0), "vkResetCommandBuffer")) return false;
        VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        if (!check(vkBeginCommandBuffer(command, &begin), "vkBeginCommandBuffer")) return false;

        VkImageMemoryBarrier inputToDst{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        inputToDst.oldLayout = sourceLayout;
        inputToDst.newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        inputToDst.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        inputToDst.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        inputToDst.image = sourceImage;
        inputToDst.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        inputToDst.srcAccessMask = sourceLayout == VK_IMAGE_LAYOUT_UNDEFINED ? 0 : VK_ACCESS_TRANSFER_READ_BIT;
        inputToDst.dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        vkCmdPipelineBarrier(command,
            sourceLayout == VK_IMAGE_LAYOUT_UNDEFINED ? VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT : VK_PIPELINE_STAGE_TRANSFER_BIT,
            VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0, nullptr, 0, nullptr, 1, &inputToDst);

        VkBufferImageCopy copy{};
        copy.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        copy.imageExtent = {width, height, 1};
        vkCmdCopyBufferToImage(command, staging, sourceImage, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &copy);

        VkImageMemoryBarrier inputToSrc{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        inputToSrc.oldLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        inputToSrc.newLayout = VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
        inputToSrc.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        inputToSrc.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        inputToSrc.image = sourceImage;
        inputToSrc.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        inputToSrc.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        inputToSrc.dstAccessMask = VK_ACCESS_TRANSFER_READ_BIT;
        vkCmdPipelineBarrier(command, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT,
            0, 0, nullptr, 0, nullptr, 1, &inputToSrc);

        VkImage swap = swapImages[imageIndex];
        VkImageMemoryBarrier swapToDst{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        swapToDst.oldLayout = swapInitialized[imageIndex] ? VK_IMAGE_LAYOUT_PRESENT_SRC_KHR : VK_IMAGE_LAYOUT_UNDEFINED;
        swapToDst.newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        swapToDst.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        swapToDst.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        swapToDst.image = swap;
        swapToDst.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        swapToDst.srcAccessMask = 0;
        swapToDst.dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        vkCmdPipelineBarrier(command,
            swapInitialized[imageIndex] ? VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT : VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,
            VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0, nullptr, 0, nullptr, 1, &swapToDst);

        VkClearColorValue black{{0.f, 0.f, 0.f, 1.f}};
        VkImageSubresourceRange range{VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        vkCmdClearColorImage(command, swap, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, &black, 1, &range);

        int32_t left = 0, top = 0;
        uint32_t drawWidth = extent.width, drawHeight = extent.height;
        if (fit) {
            const double scale = std::min(
                static_cast<double>(extent.width) / width,
                static_cast<double>(extent.height) / height);
            drawWidth = std::max(1u, static_cast<uint32_t>(width * scale));
            drawHeight = std::max(1u, static_cast<uint32_t>(height * scale));
            left = static_cast<int32_t>((extent.width - drawWidth) / 2);
            top = static_cast<int32_t>((extent.height - drawHeight) / 2);
        }
        VkImageBlit blit{};
        blit.srcSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        blit.srcOffsets[0] = {0, 0, 0};
        blit.srcOffsets[1] = {static_cast<int32_t>(width), static_cast<int32_t>(height), 1};
        blit.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        blit.dstOffsets[0] = {left, top, 0};
        blit.dstOffsets[1] = {left + static_cast<int32_t>(drawWidth), top + static_cast<int32_t>(drawHeight), 1};
        vkCmdBlitImage(command, sourceImage, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
            swap, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &blit, VK_FILTER_LINEAR);

        VkImageMemoryBarrier swapToPresent{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        swapToPresent.oldLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        swapToPresent.newLayout = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
        swapToPresent.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        swapToPresent.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        swapToPresent.image = swap;
        swapToPresent.subresourceRange = range;
        swapToPresent.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        swapToPresent.dstAccessMask = 0;
        vkCmdPipelineBarrier(command, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT,
            0, 0, nullptr, 0, nullptr, 1, &swapToPresent);
        if (!check(vkEndCommandBuffer(command), "vkEndCommandBuffer")) return false;

        VkPipelineStageFlags waitStage = VK_PIPELINE_STAGE_TRANSFER_BIT;
        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.waitSemaphoreCount = 1;
        submit.pWaitSemaphores = &imageAvailable;
        submit.pWaitDstStageMask = &waitStage;
        submit.commandBufferCount = 1;
        submit.pCommandBuffers = &command;
        submit.signalSemaphoreCount = 1;
        submit.pSignalSemaphores = &renderFinished;
        if (!check(vkQueueSubmit(queue, 1, &submit, frameFence), "vkQueueSubmit")) return false;

        VkPresentInfoKHR present{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR};
        present.waitSemaphoreCount = 1;
        present.pWaitSemaphores = &renderFinished;
        present.swapchainCount = 1;
        present.pSwapchains = &swapchain;
        present.pImageIndices = &imageIndex;
        VkResult presented = vkQueuePresentKHR(queue, &present);
        // Serialize presentation before reusing the single render-finished semaphore.
        // This is conservative and can cost throughput; per-image semaphores can replace it
        // after device testing confirms the frame pacing path.
        vkQueueWaitIdle(queue);
        sourceLayout = VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
        swapInitialized[imageIndex] = true;
        if (presented == VK_ERROR_OUT_OF_DATE_KHR || presented == VK_SUBOPTIMAL_KHR) {
            if (!recreateSwapchain()) return false;
            setError("Vulkan swapchain recreated; waiting for next frame");
            return false;
        }
        return check(presented, "vkQueuePresentKHR");
    }
};

std::mutex gMutex;
VulkanBlitter gRenderer;

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_stretchplay_VulkanNative_nativeProbe(JNIEnv* env, jobject) {
    VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    app.pApplicationName = "StretchPlay";
    app.apiVersion = VK_API_VERSION_1_0;
    VkInstanceCreateInfo ci{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    ci.pApplicationInfo = &app;
    VkInstance instance = VK_NULL_HANDLE;
    VkResult result = vkCreateInstance(&ci, nullptr, &instance);
    if (result != VK_SUCCESS) {
        return env->NewStringUTF(("ERROR|vkCreateInstance|" + std::to_string(result)).c_str());
    }

    uint32_t count = 0;
    result = vkEnumeratePhysicalDevices(instance, &count, nullptr);
    if (result != VK_SUCCESS || count == 0) {
        vkDestroyInstance(instance, nullptr);
        return env->NewStringUTF("UNAVAILABLE|No Vulkan physical device reported");
    }
    std::vector<VkPhysicalDevice> devices(count);
    result = vkEnumeratePhysicalDevices(instance, &count, devices.data());
    if (result != VK_SUCCESS) {
        vkDestroyInstance(instance, nullptr);
        return env->NewStringUTF("ERROR|vkEnumeratePhysicalDevices");
    }

    VkPhysicalDevice selected = VK_NULL_HANDLE;
    VkPhysicalDeviceProperties selectedProperties{};
    for (VkPhysicalDevice candidate : devices) {
        uint32_t extensionCount = 0;
        if (vkEnumerateDeviceExtensionProperties(candidate, nullptr, &extensionCount, nullptr) != VK_SUCCESS) continue;
        std::vector<VkExtensionProperties> extensions(extensionCount);
        if (vkEnumerateDeviceExtensionProperties(candidate, nullptr, &extensionCount, extensions.data()) != VK_SUCCESS) continue;
        bool hasSwapchain = false;
        for (const auto& extension : extensions) {
            if (std::strcmp(extension.extensionName, VK_KHR_SWAPCHAIN_EXTENSION_NAME) == 0) {
                hasSwapchain = true;
                break;
            }
        }
        if (!hasSwapchain) continue;

        VkFormatProperties sourceFormat{};
        vkGetPhysicalDeviceFormatProperties(candidate, VK_FORMAT_R8G8B8A8_UNORM, &sourceFormat);
        const VkFormatFeatureFlags required =
            VK_FORMAT_FEATURE_BLIT_SRC_BIT | VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT;
        if ((sourceFormat.optimalTilingFeatures & required) != required) continue;

        uint32_t familyCount = 0;
        vkGetPhysicalDeviceQueueFamilyProperties(candidate, &familyCount, nullptr);
        std::vector<VkQueueFamilyProperties> families(familyCount);
        vkGetPhysicalDeviceQueueFamilyProperties(candidate, &familyCount, families.data());
        bool hasGraphics = false;
        for (const auto& family : families) {
            if (family.queueCount > 0 && (family.queueFlags & VK_QUEUE_GRAPHICS_BIT)) {
                hasGraphics = true;
                break;
            }
        }
        if (!hasGraphics) continue;

        selected = candidate;
        vkGetPhysicalDeviceProperties(candidate, &selectedProperties);
        break;
    }

    if (selected == VK_NULL_HANDLE) {
        vkDestroyInstance(instance, nullptr);
        return env->NewStringUTF("UNAVAILABLE|No Vulkan device supports swapchain, graphics queue and RGBA blit");
    }

    std::string name = selectedProperties.deviceName;
    for (char& c : name) if (c == '|' || c == '\n' || c == '\r') c = ' ';
    std::string report = "OK|" + std::to_string(count) + "|" + name + "|" +
        std::to_string(VK_VERSION_MAJOR(selectedProperties.apiVersion)) + "." +
        std::to_string(VK_VERSION_MINOR(selectedProperties.apiVersion));
    vkDestroyInstance(instance, nullptr);
    return env->NewStringUTF(report.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_stretchplay_VulkanNative_nativeCreate(JNIEnv* env, jobject, jobject surface,
                                                jint width, jint height, jboolean fit) {
    std::lock_guard<std::mutex> guard(gMutex);
    ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
    if (!window) return env->NewStringUTF("ERROR|ANativeWindow_fromSurface failed");
    const bool ok = gRenderer.initialize(window, fit == JNI_TRUE);
    if (!ok) {
        const std::string error = "ERROR|" + gRenderer.error;
        return env->NewStringUTF(error.c_str());
    }
    return env->NewStringUTF("OK|Vulkan swapchain ready");
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_stretchplay_VulkanNative_nativeRender(JNIEnv* env, jobject, jint width, jint height,
                                               jbyteArray frame) {
    if (!frame) return JNI_FALSE;
    std::lock_guard<std::mutex> guard(gMutex);
    const jsize length = env->GetArrayLength(frame);
    jbyte* bytes = env->GetByteArrayElements(frame, nullptr);
    if (!bytes) return JNI_FALSE;
    const bool ok = gRenderer.render(static_cast<uint32_t>(width), static_cast<uint32_t>(height),
        reinterpret_cast<const uint8_t*>(bytes), static_cast<size_t>(length));
    env->ReleaseByteArrayElements(frame, bytes, JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_stretchplay_VulkanNative_nativeDestroy(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> guard(gMutex);
    gRenderer.destroy();
}
