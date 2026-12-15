/*
 * Copyright (c) 2023-2026 Huawei Device Co., Ltd.
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

#include "stage_asset_provider.h"

#include <algorithm>
#include <android/asset_manager_jni.h>
#include <cerrno>
#include <chrono>
#include <cstdio>
#include <ctime>
#include <dirent.h>
#include <fstream>
#include <functional>
#include <iostream>
#include <pthread.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <unistd.h>
#include <unordered_set>

#include "ability_context_adapter.h"
#include "base/log/log.h"
#include "base/utils/string_utils.h"
#include "include/core/SkFontMgr.h"
#include "native_module_manager.h"
#include "nlohmann/json.hpp"
#include "src/ports/skia_ohos/HmSymbolConfig_ohos.h"

using Json = nlohmann::json;

namespace OHOS {
namespace AbilityRuntime {
namespace Platform {
namespace {
const std::string PKG_CONTEXT_INFO_JSON = "pkgContextInfo.json";
const std::string MODULE_JSON_NAME = "module.json";
const std::string ABC_EXTENSION_NAME = ".abc";
const std::string ABILITY_STAGE_ABC_NAME = "AbilityStage.abc";
const std::string MODULE_STAGE_ABC_NAME = "modules.abc";
const std::string ETS_DIR_NAME = "/ets/";
const std::string TEMP_DIR = "/temp";
const std::string FILES_DIR = "/files";
const std::string ARKUI_X_DIR = "/arkui-x";
const std::string PREFERENCE_DIR = "/preference";
const std::string DATABASE_DIR = "/database";
const std::string ASSETS_DIR = "/assets";
const std::string RESOURCES_INDEX_NAME = "resources.index";
const std::string SYSTEM_RES_INDEX_NAME = "systemres";
const std::string SEPARATOR = "/";
const std::string RESOURCES_DIR_NAME = "resources";
const std::string ARCH_ARM64 = "/arm64-v8a";
const std::string ARCH_ARM = "/armeabi-v7a";
const std::string ARCH_X86 = "/x86_64";
const std::string SO_SUFFIX = ".so";
const std::string EXTERN_LIBS_DIR = "/libs";
const std::string SYSTEM_FONT_DIR = "fonts";
const std::string BASE_DIR = "/base";
const std::string PROFILE_DIR = "/profile";
const std::string RESFILE_DIR = "/resfile";
const std::string SOURCE_MAP_RELATIVE_PATH = "ets/sourceMaps.map";
const std::string BACKSLASH_PATH_SEPARATOR = "\\";
const std::string PARENT_PATH_SEGMENT = "..";
const std::string JSON_WHITESPACE_CHARS = " \t\r\n";
const char JSON_OBJECT_BEGIN = '{';
const char JSON_OBJECT_END = '}';
const char JSON_MEMBER_SEPARATOR = ',';
const size_t JSON_OBJECT_BOUNDARY_LENGTH = 2;
const size_t TEMP_FILE_NAME_MAX_LEN = 200;
// Module abc is compressed in the package by default and every load inflates the whole entry on
// the calling thread. The compressed module abc is inflated ahead on a background thread instead
// and the result is shared by the loads of one process start.
constexpr uint64_t BYTES_PER_MIB = 1024 * 1024;
constexpr int64_t MILLIS_PER_SECOND = 1000;
constexpr int64_t NANOS_PER_MILLISECOND = 1000000;
constexpr uint64_t MODULE_ABC_PRELOAD_LIMIT_BYTES = 128 * BYTES_PER_MIB;
constexpr uint64_t MODULE_ABC_PHYSICAL_MEMORY_DIVISOR = 64;
constexpr int64_t MODULE_ABC_RELEASE_DELAY_MS = 5000;
constexpr int64_t MODULE_ABC_WAIT_LIMIT_MS = 1000;
constexpr unsigned int MODULE_ABC_RELEASE_CHECK_SECONDS = 1;
const char MODULE_ABC_PRELOAD_THREAD_NAME[] = "ArkUIXAbcPreld";

std::string MakeTempFilePath(const std::string& filePath)
{
    size_t lastPos = filePath.find_last_of('/');
    std::string dir = (lastPos == std::string::npos) ? std::string(".") : filePath.substr(0, lastPos);
    std::string fileName = (lastPos == std::string::npos) ? filePath : filePath.substr(lastPos + 1);
    if (fileName.size() > TEMP_FILE_NAME_MAX_LEN) {
        const std::string hashText = std::to_string(static_cast<uint32_t>(std::hash<std::string>()(fileName)));
        const std::string suffix = "-" + hashText;
        fileName = fileName.substr(0, TEMP_FILE_NAME_MAX_LEN - suffix.size()) + suffix;
    }
    return dir + "/." + fileName + "." + std::to_string(getpid()) + ".tmp";
}

bool ReplaceFileAtomically(const std::string& tempFile, const std::string& newFile)
{
    if (rename(tempFile.c_str(), newFile.c_str()) != 0) {
        LOGE("rename temp file failed, file: %{public}s, error: %{public}s", newFile.c_str(), strerror(errno));
        remove(tempFile.c_str());
        return false;
    }
    return true;
}

bool IsModuleAbcPath(const std::string& relativePath)
{
    return relativePath.find(ETS_DIR_NAME) != std::string::npos && relativePath.size() >= ABC_EXTENSION_NAME.size() &&
           relativePath.compare(
               relativePath.size() - ABC_EXTENSION_NAME.size(), ABC_EXTENSION_NAME.size(), ABC_EXTENSION_NAME) == 0;
}

int64_t MonotonicTimeMs()
{
    struct timespec now {};
    clock_gettime(CLOCK_MONOTONIC, &now);
    return static_cast<int64_t>(now.tv_sec) * MILLIS_PER_SECOND + now.tv_nsec / NANOS_PER_MILLISECOND;
}

uint64_t ModuleAbcPreloadBudgetBytes()
{
    long physicalPages = sysconf(_SC_PHYS_PAGES);
    long pageSize = sysconf(_SC_PAGE_SIZE);
    if (physicalPages <= 0 || pageSize <= 0) {
        return 0;
    }
    // These are native buffers, not Java heap objects. Retain at most 1/64 of physical memory and
    // never more than the absolute limit. A failed query disables preload and retains the old path.
    uint64_t budgetPages = static_cast<uint64_t>(physicalPages) / MODULE_ABC_PHYSICAL_MEMORY_DIVISOR;
    return std::min(MODULE_ABC_PRELOAD_LIMIT_BYTES, budgetPages * static_cast<uint64_t>(pageSize));
}

std::vector<std::pair<uint64_t, std::string>> CollectModuleAbcCandidates(
    AAssetManager* packageAssets, const std::vector<std::string>& relativePaths)
{
    std::vector<std::pair<uint64_t, std::string>> candidates;
    for (const auto& relativePath : relativePaths) {
        // Probe only metadata to avoid inflating an entry twice.
        AAsset* asset = AAssetManager_open(packageAssets, relativePath.c_str(), AASSET_MODE_UNKNOWN);
        if (asset == nullptr) {
            continue;
        }
        int64_t length = AAsset_getLength64(asset);
        AAsset_close(asset);
        if (length > 0) {
            candidates.emplace_back(static_cast<uint64_t>(length), relativePath);
        }
    }
    // The largest entry takes the longest, it is inflated first.
    std::sort(candidates.begin(), candidates.end(),
        [](const std::pair<uint64_t, std::string>& left, const std::pair<uint64_t, std::string>& right) {
            return left.first > right.first;
        });
    return candidates;
}

// A large freed vector can stay resident in the native allocator. Discard only pages
// entirely inside this preload, and only after the last shared reader has released it.
struct PreloadedModuleAbc {
    explicit PreloadedModuleAbc(size_t length) : bytes(length) {}

    ~PreloadedModuleAbc()
    {
        // Late readers, failed reads and cache replacements use ordinary vector destruction.
        if (bytes.size() < BYTES_PER_MIB || !releasingExpired) {
            return;
        }
#if defined(__aarch64__)
        // Discarding tagged pages can reset their allocation tags before the allocator frees them.
        constexpr size_t TAG_SHIFT = 56;
        if ((reinterpret_cast<uintptr_t>(bytes.data()) >> TAG_SHIFT) != 0) {
            return;
        }
#endif
        const int savedErrno = errno;
        DiscardPages();
        errno = savedErrno;
    }

    // Only the thread clearing expired entries can opt into discarding pages.
    // A numeric thread ID could be reused after the preload thread exits.
    inline static thread_local bool releasingExpired = false;
    std::vector<uint8_t> bytes;

private:
    void DiscardPages()
    {
        const long pageSize = sysconf(_SC_PAGESIZE);
        if (pageSize <= 0) {
            return;
        }
        const size_t page = static_cast<size_t>(pageSize);
        const size_t offset = (page - reinterpret_cast<uintptr_t>(bytes.data()) % page) % page;
        if (offset >= bytes.size()) {
            return;
        }
        const size_t length = (bytes.size() - offset) / page * page;
        if (length > 0) {
            // Best effort only. The vector still releases its allocation in the usual way.
            (void)madvise(bytes.data() + offset, length, MADV_DONTNEED);
        }
    }
};

// Read directly into the final allocation, without retaining a second full-size inflated asset.
std::shared_ptr<std::vector<uint8_t>> ReadModuleAbc(AAsset* asset, size_t length)
{
    auto storage = std::make_shared<PreloadedModuleAbc>(length);
    size_t offset = 0;
    while (offset < length) {
        int count = AAsset_read(asset, storage->bytes.data() + offset, length - offset);
        if (count <= 0 || static_cast<size_t>(count) > length - offset) {
            return nullptr;
        }
        offset += static_cast<size_t>(count);
    }
    return std::shared_ptr<std::vector<uint8_t>>(storage, &storage->bytes);
}

// The name of the current process, for example "<package>" or "<package>:<service>".
std::string ReadProcessName()
{
    std::string processName;
    std::ifstream cmdline("/proc/self/cmdline");
    std::getline(cmdline, processName, '\0');
    return processName;
}

} // namespace
struct StageAssetProvider::ModuleAbcPreloadContext {
    std::shared_ptr<StageAssetProvider> provider;
    Ace::Platform::JniEnvironment::JavaGlobalRef assetManager;
    AAssetManager* packageAssets = nullptr;
    std::vector<std::string> relativePaths;
};
std::shared_ptr<StageAssetProvider> StageAssetProvider::instance_ = nullptr;
std::mutex StageAssetProvider::mutex_;
StageAssetProvider::StageAssetProvider() : assetManager_(nullptr, nullptr), architecture_(ARCH_ARM64) {}

StageAssetProvider::~StageAssetProvider() {}

std::shared_ptr<StageAssetProvider> StageAssetProvider::GetInstance()
{
    if (instance_ == nullptr) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (instance_ == nullptr) {
            instance_ = std::make_shared<StageAssetProvider>();
        }
    }

    return instance_;
}

void StageAssetProvider::SetAppPath(const std::string& appPath)
{
    LOGI("StageAssetProvider::SetAppPath : %{public}s", appPath.c_str());
    appPath_ = appPath;
}

void StageAssetProvider::SetAssetsFileRelativePaths(const std::string& path)
{
    std::vector<std::string> moduleAbcPaths;
    {
        std::lock_guard<std::mutex> lock(allFilePathMutex_);
        Ace::StringUtils::StringSplitter(path, ';', allFilePath_);
        // Preserve the full lookup list. Only declared modules should consume startup memory.
        std::unordered_set<std::string> moduleRoots;
        const std::string suffix = SEPARATOR + MODULE_JSON_NAME;
        for (const auto& str : allFilePath_) {
            LOGI("SetAssetsFileRelativePaths::str : %{public}s", str.c_str());
            if (str.size() > suffix.size() && str.compare(str.size() - suffix.size(), suffix.size(), suffix) == 0) {
                moduleRoots.emplace(str.substr(0, str.size() - suffix.size()));
            }
        }
        for (const auto& str : allFilePath_) {
            if (IsModuleAbcPath(str) && moduleRoots.count(str.substr(0, str.find(ETS_DIR_NAME))) != 0) {
                moduleAbcPaths.emplace_back(str);
            }
        }
    }
    std::lock_guard<std::mutex> lock(moduleAbcMutex_);
    moduleAbcPaths_ = std::move(moduleAbcPaths);
}

bool StageAssetProvider::CanReuseBundledModule(const std::string& bundleName, const std::string& moduleName)
{
    if (bundleName.empty() || moduleName.empty() || arkuiXSandboxDir_.empty()) {
        return false;
    }
    // Keep the original descriptor for sandbox modules. A cache hit would bypass the module
    // reader's version check. Check both the plain and bundle-qualified update paths.
    const auto root = arkuiXSandboxDir_ + SEPARATOR;
    if (access((root + moduleName + SEPARATOR + MODULE_JSON_NAME).c_str(), F_OK) == 0 || errno != ENOENT) {
        return false;
    }
    if (access((root + bundleName + "." + moduleName).c_str(), F_OK) == 0 || errno != ENOENT) {
        return false;
    }
    const auto path = ARKUI_X_DIR.substr(1) + SEPARATOR + moduleName + ETS_DIR_NAME + MODULE_STAGE_ABC_NAME;
    std::lock_guard<std::mutex> lock(allFilePathMutex_);
    return std::find(allFilePath_.begin(), allFilePath_.end(), path) != allFilePath_.end();
}

void StageAssetProvider::RemoveModuleFilePath(const std::string& moduleName)
{
    std::lock_guard<std::mutex> lock(allFilePathMutex_);
    const std::string moduleNameMark = SEPARATOR + moduleName + SEPARATOR;
    auto shouldRemove = [moduleNameMark](
                            const std::string& path) { return path.find(moduleNameMark) != std::string::npos; };
    auto removeIndex = std::remove_if(allFilePath_.begin(), allFilePath_.end(), shouldRemove);
    allFilePath_.erase(removeIndex, allFilePath_.end());
}

void StageAssetProvider::SetAssetManager(JNIEnv* env, jobject assetManager)
{
    auto newAssetManager = Ace::Platform::JniEnvironment::MakeJavaGlobalRef(
        Ace::Platform::JniEnvironment::GetInstance().GetJniEnv(), assetManager);
    AAssetManager* newPackageAssets = assetManager == nullptr ? nullptr : AAssetManager_fromJava(env, assetManager);
    // Publish both sources together. Directory providers retain their own Java manager,
    // so a cache miss after a switch must not reuse a provider for the previous package.
    decltype(moduleAbcEntries_) retired;
    std::scoped_lock lock(moduleAbcMutex_, assetProvidersMutex_);
    if (packageAssets_ != newPackageAssets) {
        retired.swap(moduleAbcEntries_);
        assetProviders_.clear();
    }
    assetManager_ = std::move(newAssetManager);
    packageAssets_ = newPackageAssets;
}

jobject StageAssetProvider::GetAssetManager()
{
    std::lock_guard<std::mutex> lock(assetProvidersMutex_);
    return assetManager_.get();
}

std::vector<uint8_t> StageAssetProvider::GetPkgJsonBufferFromAppData(const std::string& moduleName)
{
    std::vector<uint8_t> pkgJsonBuffer;
    const std::string moduleDir = GetAppDataModuleDir() + SEPARATOR + moduleName;
    const std::string moduleNameMark = SEPARATOR + moduleName + SEPARATOR;

    std::vector<std::string> fileFullPaths;
    GetAppDataModuleAssetList(moduleDir, fileFullPaths, false);
    for (auto& filePath : fileFullPaths) {
        if (filePath.find(moduleNameMark) != std::string::npos &&
            filePath.find(PKG_CONTEXT_INFO_JSON) != std::string::npos) {
            pkgJsonBuffer = GetBufferByAppDataPath(filePath);
        }
    }
    return pkgJsonBuffer;
}

std::vector<uint8_t> StageAssetProvider::GetPkgJsonBufferFromAssets(const std::string& moduleName)
{
    std::vector<uint8_t> pkgJsonBuffer;

    std::string foundPath;
    std::string foundKey = moduleName + '/' + PKG_CONTEXT_INFO_JSON;
    {
        std::lock_guard<std::mutex> lock(allFilePathMutex_);
        for (auto& path : allFilePath_) {
            if (path.find(foundKey) != std::string::npos) {
                foundPath = path;
                break;
            }
        }
    }

    if (foundPath.empty()) {
        LOGE("Failed to find pkgContextInfo.json, moduleName is %{public}s", moduleName.c_str());
        return pkgJsonBuffer;
    }

    auto lastPos = foundPath.find_last_of('/');
    std::string fileName = foundPath.substr(lastPos + 1, foundPath.size());
    std::string filePath = foundPath.substr(0, lastPos);

    auto assetProvider = CreateAndFindAssetProvider(filePath);
    auto mapping = assetProvider->GetAsMapping(fileName);
    if (mapping == nullptr) {
        LOGE("mapping is nullptr");
        return pkgJsonBuffer;
    }
    auto mappingAsset = mapping->GetAsset();
    if (mappingAsset == nullptr) {
        LOGE("mappingAsset is nullptr");
        return pkgJsonBuffer;
    }
    pkgJsonBuffer.assign(&mappingAsset[0], &mappingAsset[mapping->GetSize()]);
    return pkgJsonBuffer;
}

std::vector<uint8_t> StageAssetProvider::GetPkgJsonBuffer(const std::string& moduleName)
{
    if (moduleName.empty()) {
        LOGE("GetPkgJsonBuffer failed, moduleName is empty");
        return {};
    }

    bool dynamicLoadFlag = true;
    const std::string moduleNameMark = SEPARATOR + moduleName + SEPARATOR;
    {
        std::lock_guard<std::mutex> lock(allFilePathMutex_);
        for (auto& path : allFilePath_) {
            if (path.find(moduleNameMark) != std::string::npos) {
                dynamicLoadFlag = false;
                break;
            }
        }
    }

    return dynamicLoadFlag ? GetPkgJsonBufferFromAppData(moduleName) : GetPkgJsonBufferFromAssets(moduleName);
}

std::pair<std::string, std::vector<uint8_t>> StageAssetProvider::GetPkgPairByAppDataPath(const std::string& moduleName)
{
    std::pair<std::string, std::vector<uint8_t>> result = {"", {}};
    auto appDataRootDir = GetAppDataModuleDir();
    if (appDataRootDir.empty()) {
        return result;
    }

    auto pkgJsonPath = appDataRootDir + SEPARATOR + moduleName + SEPARATOR + PKG_CONTEXT_INFO_JSON;
    auto pkgJsonBuffer = GetBufferByAppDataPath(pkgJsonPath);
    if (pkgJsonBuffer.empty()) {
        LOGE("pkgJsonBuffer is empty");
        return result;
    }

    auto moduleJsonPath = appDataRootDir + SEPARATOR + moduleName + SEPARATOR + MODULE_JSON_NAME;
    auto moduleJsonBuffer = GetBufferByAppDataPath(moduleJsonPath);
    if (moduleJsonBuffer.empty()) {
        LOGE("The moduleJsonPath is not exist");
        return result;
    }
    moduleJsonBuffer.push_back('\0');
    std::string packageName;
    if (!ParseSharedModulePackageName(moduleName, moduleJsonBuffer, packageName)) {
        return result;
    }

    result.first = packageName;
    result.second = std::move(pkgJsonBuffer);
    return result;
}

bool StageAssetProvider::ParseSharedModulePackageName(
    const std::string& moduleName, const std::vector<uint8_t>& moduleJsonBuffer, std::string& packageName)
{
    packageName.clear();
    if (moduleName.empty() || moduleJsonBuffer.empty()) {
        return false;
    }

    nlohmann::json moduleJson = nlohmann::json::parse(moduleJsonBuffer.data(), nullptr, false);
    if (moduleJson.is_discarded()) {
        return false;
    }

    auto it = versionCodes_.find(moduleName);
    if (it != versionCodes_.end()) {
        int32_t versionCode = 0;
        if (moduleJson.contains("app") && moduleJson["app"].contains("versionCode")) {
            versionCode = moduleJson["app"]["versionCode"].get<int>();
        }
        if (versionCode < it->second) {
            return false;
        }
    }

    if (moduleJson.contains("module") && moduleJson["module"].contains("packageName")) {
        packageName = moduleJson["module"]["packageName"].get<std::string>();
    }
    return !packageName.empty();
}

std::list<std::vector<uint8_t>> StageAssetProvider::GetModuleJsonBufferList()
{
    LOGI("Get module json buffer list");
    std::vector<std::string> modulePath;
    {
        std::lock_guard<std::mutex> lock(allFilePathMutex_);
        for (auto& path : allFilePath_) {
            auto lastPos = path.find_last_of("/");
            const std::string fileName = (lastPos == std::string::npos) ? path : path.substr(lastPos + 1);
            if (fileName == MODULE_JSON_NAME) {
                modulePath.emplace_back(path);
            }
        }
    }

    std::list<std::vector<uint8_t>> bufferList;
    for (auto& path : modulePath) {
        auto lastPos = path.find_last_of('/');
        std::string fileName = path.substr(lastPos + 1, path.size());
        std::string filePath = path.substr(0, lastPos);

        auto assetProvider = CreateAndFindAssetProvider(filePath);
        LOGI("filename : %{public}s", fileName.c_str());
        auto mapping = assetProvider->GetAsMapping(fileName);
        if (mapping == nullptr) {
            LOGE("mapping is nullptr");
            continue;
        }
        auto moduleMap = mapping->GetAsset();
        if (moduleMap == nullptr) {
            LOGE("moduleMap is nullptr");
            continue;
        }
        std::vector<uint8_t> moduleBuffer;
        moduleBuffer.assign(&moduleMap[0], &moduleMap[mapping->GetSize()]);
        bufferList.emplace_back(moduleBuffer);
    }

    return bufferList;
}

std::shared_ptr<std::vector<uint8_t>> StageAssetProvider::GetSharedModuleBuffer(
    const std::string& moduleName, std::string& modulePath, bool esmodule)
{
    return ReadModuleBuffer(moduleName, modulePath, esmodule, true);
}

std::shared_ptr<std::vector<uint8_t>> StageAssetProvider::ReadModuleBuffer(
    const std::string& moduleName, std::string& modulePath, bool esmodule, bool sharePreload)
{
    const auto& fileName = esmodule ? MODULE_STAGE_ABC_NAME : ABILITY_STAGE_ABC_NAME;
    const std::string moduleMark = SEPARATOR + moduleName + SEPARATOR;
    std::vector<std::string> candidates;
    if (FindBundledModulePaths(moduleMark, fileName, candidates)) {
        return ReadBundledModule(candidates, modulePath, sharePreload);
    }

    auto path = GetAppDataModuleDir() + SEPARATOR + moduleName;
    auto buffer = ReadDynamicModule(path, moduleMark, fileName, modulePath);
    // Only stage loading installs resources for a dynamic module.
    auto resourceDescDir = resourcesFilePrefixPath_ + SEPARATOR + moduleName;
    if (ExistDir(path) && !ExistDir(resourceDescDir)) {
        MakeDir(resourceDescDir);
        CopyDir(path, resourceDescDir);
    }
    auto downloadPath = GetAppDataModuleDir() + SEPARATOR + SYSTEM_RES_INDEX_NAME;
    auto systemresDescDir = resourcesFilePrefixPath_ + SEPARATOR + SYSTEM_RES_INDEX_NAME;
    if (ExistDir(downloadPath) && !ExistDir(systemresDescDir)) {
        MakeDir(systemresDescDir);
        CopyDir(downloadPath, systemresDescDir);
    }
    return buffer;
}

bool StageAssetProvider::FindBundledModulePaths(
    const std::string& moduleMark, const std::string& fileName, std::vector<std::string>& candidates)
{
    // A bundled module remains authoritative even when the requested file is missing.
    bool bundled = false;
    std::lock_guard<std::mutex> lock(allFilePathMutex_);
    for (const auto& path : allFilePath_) {
        if (path.find(moduleMark) == std::string::npos) {
            continue;
        }
        bundled = true;
        if (path.find(fileName) != std::string::npos) {
            candidates.emplace_back(path);
        }
    }
    return bundled;
}

std::shared_ptr<std::vector<uint8_t>> StageAssetProvider::ReadBundledModule(
    const std::vector<std::string>& candidates, std::string& modulePath, bool sharePreload)
{
    for (const auto& path : candidates) {
        modulePath = path;
        auto lastPos = path.find_last_of('/');
        auto buffer = ReadBundledAssetBuffer(path.substr(0, lastPos), path.substr(lastPos + 1), sharePreload);
        // A mapped zero-length file is a match. Only retry when the mapping failed.
        if (buffer != nullptr) {
            return buffer;
        }
    }
    return std::make_shared<std::vector<uint8_t>>();
}

std::shared_ptr<std::vector<uint8_t>> StageAssetProvider::ReadDynamicModule(const std::string& directory,
    const std::string& moduleMark, const std::string& fileName, std::string& modulePath)
{
    std::vector<std::string> paths;
    GetAppDataModuleAssetList(directory, paths, false);
    for (const auto& path : paths) {
        if (path.find(moduleMark) != std::string::npos && path.find(fileName) != std::string::npos) {
            modulePath = path;
            return std::make_shared<std::vector<uint8_t>>(GetBufferByAppDataPath(path));
        }
    }
    return std::make_shared<std::vector<uint8_t>>();
}

std::vector<uint8_t> StageAssetProvider::GetModuleBuffer(
    const std::string& moduleName, std::string& modulePath, bool esmodule)
{
    auto buffer = ReadModuleBuffer(moduleName, modulePath, esmodule, false);
    return std::move(*buffer);
}

std::shared_ptr<std::vector<uint8_t>> StageAssetProvider::GetSharedModuleAbilityBuffer(
    const std::string& moduleName, const std::string& abilityName, std::string& modulePath, bool esmodule)
{
    return ReadModuleAbilityBuffer(moduleName, abilityName, modulePath, esmodule, true);
}

std::shared_ptr<std::vector<uint8_t>> StageAssetProvider::ReadModuleAbilityBuffer(
    const std::string& moduleName, const std::string& abilityName, std::string& modulePath, bool esmodule,
    bool sharePreload)
{
    LOGI("Get Module Ability Buffer");
    const std::string fileName = esmodule ? MODULE_STAGE_ABC_NAME : abilityName + ABC_EXTENSION_NAME;
    const std::string moduleMark = SEPARATOR + moduleName + SEPARATOR;
    std::vector<std::string> candidates;
    if (FindBundledModulePaths(moduleMark, fileName, candidates)) {
        return ReadBundledModule(candidates, modulePath, sharePreload);
    }
    return ReadDynamicModule(GetAppDataModuleDir() + SEPARATOR + moduleName, moduleMark, fileName, modulePath);
}

std::vector<uint8_t> StageAssetProvider::GetModuleAbilityBuffer(
    const std::string& moduleName, const std::string& abilityName, std::string& modulePath, bool esmodule)
{
    auto buffer = ReadModuleAbilityBuffer(moduleName, abilityName, modulePath, esmodule, false);
    return std::move(*buffer);
}

std::vector<uint8_t> StageAssetProvider::GetAbcPathBuffer(const std::string& abcPath)
{
    LOGI("Get Module Ability Buffer");
    std::string findPath;
    {
        std::lock_guard<std::mutex> lock(allFilePathMutex_);
        for (auto& path : allFilePath_) {
            if (path.find(abcPath) != std::string::npos) {
                findPath = path;
            }
        }
    }
    auto lastPos = findPath.find_last_of('/');
    return GetBundledAssetBuffer(findPath.substr(0, lastPos), findPath.substr(lastPos + 1));
}

Ace::RefPtr<AssetProvider> StageAssetProvider::CreateAndFindAssetProvider(const std::string& path)
{
    LOGI("Create and find asset provider, path: %{public}s", path.c_str());
    std::lock_guard<std::mutex> lock(assetProvidersMutex_);
    auto finder = assetProviders_.find(path);
    if (finder != assetProviders_.end()) {
        return finder->second;
    }

    auto assetProvider = Ace::AceType::MakeRefPtr<AssetProvider>(std::make_unique<Ace::PackAssetProvider>(
        Ace::Platform::JniEnvironment::GetInstance().GetJniEnv().get(), assetManager_.get(), path));
    assetProviders_.emplace(path, assetProvider);
    return assetProvider;
}

void StageAssetProvider::StartModuleAbcPreload(bool onlyDefaultProcess)
{
    std::lock_guard<std::mutex> lock(moduleAbcMutex_);
    if (moduleAbcPaths_.empty() || packageAssets_ == nullptr || moduleAbcPreloadStarted_ || this != instance_.get()) {
        return;
    }
    // The abilities of an application normally run in the process named after the package. Another
    // process would inflate the module abc without loading it, so it starts the preload once a
    // stage activity is attached to it.
    if (onlyDefaultProcess && AbilityContextAdapter::GetInstance()->GetPlatformBundleName() != ReadProcessName()) {
        return;
    }
    // Once per process: a module that is loaded later is already available to the runtime.
    moduleAbcPreloadStarted_ = true;
    auto assetManager = Ace::Platform::JniEnvironment::MakeJavaGlobalRef(
        Ace::Platform::JniEnvironment::GetInstance().GetJniEnv(), assetManager_.get());
    if (assetManager == nullptr) {
        moduleAbcPreloadStarted_ = false;
        LOGW("Preload module abc global reference creation failed");
        return;
    }
    // The context owns a global reference even if the application later replaces its asset manager.
    auto* context = new ModuleAbcPreloadContext {
        instance_, std::move(assetManager), packageAssets_, moduleAbcPaths_
    };
    pthread_t preloadThread;
    // The thread inflates the module abc ahead of the first load and releases the results
    // after the loads of this process start.
    int ret = pthread_create(&preloadThread, nullptr, PreloadModuleAbcThread, context);
    if (ret == 0) {
        pthread_detach(preloadThread);
    } else {
        delete context;
        moduleAbcPreloadStarted_ = false;
        LOGW("Preload module abc thread creation failed, ret=%{public}d", ret);
    }
}

void* StageAssetProvider::PreloadModuleAbcThread(void* arg)
{
    std::unique_ptr<ModuleAbcPreloadContext> context(static_cast<ModuleAbcPreloadContext*>(arg));
    context->provider->PreloadModuleAbc(*context);
    return nullptr;
}

void StageAssetProvider::PreloadModuleAbc(const ModuleAbcPreloadContext& context)
{
    pthread_setname_np(pthread_self(), MODULE_ABC_PRELOAD_THREAD_NAME);
    const auto candidates = CollectModuleAbcCandidates(context.packageAssets, context.relativePaths);
    const uint64_t preloadLimit = ModuleAbcPreloadBudgetBytes();
    if (preloadLimit == 0) {
        return;
    }
    uint64_t totalLength = 0;
    for (const auto& candidate : candidates) {
        if (candidate.first > preloadLimit - totalLength) {
            LOGW("Skip module abc preload over budget: %{public}s, size: %{public}.2f MB, budget: %{public}.2f MB",
                candidate.second.c_str(), static_cast<double>(candidate.first) / BYTES_PER_MIB,
                static_cast<double>(preloadLimit) / BYTES_PER_MIB);
            continue;
        }
        std::unique_ptr<AAsset, decltype(&AAsset_close)> asset(
            AAssetManager_open(context.packageAssets, candidate.second.c_str(), AASSET_MODE_STREAMING), AAsset_close);
        if (asset == nullptr) {
            continue;
        }
        // Only publish bytes from an asset matching the size used for the budget and the copy.
        if (AAsset_getLength64(asset.get()) != static_cast<int64_t>(candidate.first)) {
            LOGW("Module abc size changed, skip preload: %{public}s", candidate.second.c_str());
            continue;
        }
        auto entry = std::make_shared<ModuleAbcEntry>();
        {
            std::lock_guard<std::mutex> lock(moduleAbcMutex_);
            if (context.packageAssets != packageAssets_) {
                break;
            }
            moduleAbcEntries_[candidate.second] = entry;
        }
        auto buffer = ReadModuleAbc(asset.get(), static_cast<size_t>(candidate.first));
        asset.reset();
        {
            std::lock_guard<std::mutex> lock(entry->mutex);
            entry->buffer = buffer;
            entry->releaseTimeMs = MonotonicTimeMs() + MODULE_ABC_RELEASE_DELAY_MS;
            entry->ready = true;
        }
        entry->condition.notify_all();
        if (buffer == nullptr) {
            LOGW("Module abc preload failed, use package reader: %{public}s", candidate.second.c_str());
            continue;
        }
        totalLength += candidate.first;
    }
    ReleaseModuleAbc();
}

void StageAssetProvider::ReleaseModuleAbc()
{
    bool hasEntries;
    do {
        sleep(MODULE_ABC_RELEASE_CHECK_SECONDS);
        decltype(moduleAbcEntries_) expired;
        {
            std::lock_guard<std::mutex> lock(moduleAbcMutex_);
            // ready and releaseTimeMs are written by this thread only.
            int64_t now = MonotonicTimeMs();
            for (auto it = moduleAbcEntries_.begin(); it != moduleAbcEntries_.end();) {
                if (it->second->ready && it->second->releaseTimeMs <= now) {
                    // Transfer the existing node without allocating or destroying a buffer under the lock.
                    expired.insert(moduleAbcEntries_.extract(it++));
                } else {
                    ++it;
                }
            }
            hasEntries = !moduleAbcEntries_.empty();
        }
        PreloadedModuleAbc::releasingExpired = true;
        expired.clear();
        PreloadedModuleAbc::releasingExpired = false;
    } while (hasEntries);
}

std::shared_ptr<std::vector<uint8_t>> StageAssetProvider::ReadBundledAssetBuffer(
    const std::string& dirPath, const std::string& fileName, bool sharePreload)
{
    std::shared_ptr<ModuleAbcEntry> entry;
    {
        std::lock_guard<std::mutex> lock(moduleAbcMutex_);
        auto finder = moduleAbcEntries_.find(dirPath + SEPARATOR + fileName);
        if (finder != moduleAbcEntries_.end()) {
            entry = finder->second;
        }
    }
    if (entry != nullptr) {
        std::shared_ptr<std::vector<uint8_t>> preloaded;
        {
            std::unique_lock<std::mutex> lock(entry->mutex);
            // The wait is bounded, a preload that takes longer is left alone and the package is read
            // on the loading thread as before.
            entry->condition.wait_for(
                lock, std::chrono::milliseconds(MODULE_ABC_WAIT_LIMIT_MS), [&entry]() { return entry->ready; });
            if (entry->ready) {
                preloaded = entry->buffer;
            }
        }
        // The reader owns the storage even after the startup cache expires.
        if (preloaded != nullptr && !preloaded->empty()) {
            // Legacy vector callers need their own copy only on a cache hit. Uncached and
            // dynamic reads already own their bytes and can transfer them without copying.
            return sharePreload ? preloaded : std::make_shared<std::vector<uint8_t>>(*preloaded);
        }
    }
    auto assetProvider = CreateAndFindAssetProvider(dirPath);
    if (!assetProvider) {
        LOGE("Failed to create module asset provider");
        return nullptr;
    }
    auto mapping = assetProvider->GetAsMapping(fileName);
    if (mapping == nullptr) {
        LOGE("mapping is nullptr");
        return nullptr;
    }
    auto moduleMap = mapping->GetAsset();
    if (moduleMap == nullptr) {
        LOGE("moduleMap is nullptr");
        return nullptr;
    }
    return std::make_shared<std::vector<uint8_t>>(moduleMap, moduleMap + mapping->GetSize());
}

std::vector<uint8_t> StageAssetProvider::GetBundledAssetBuffer(const std::string& dirPath, const std::string& fileName)
{
    auto buffer = ReadBundledAssetBuffer(dirPath, fileName, false);
    return buffer == nullptr ? std::vector<uint8_t>() : std::move(*buffer);
}

void StageAssetProvider::SetCacheDir(const std::string& cacheDir)
{
    LOGI("SetCacheDir: %{public}s", cacheDir.c_str());
    cacheDir_ = cacheDir;
}

void StageAssetProvider::SetFileDir(const std::string& filesRootDir)
{
    LOGI("SetFileDir: %{public}s", filesRootDir.c_str());
    tempDir_ = filesRootDir + TEMP_DIR;
    filesDir_ = filesRootDir + FILES_DIR;
    preferenceDir_ = filesRootDir + PREFERENCE_DIR;
    databaseDir_ = filesRootDir + DATABASE_DIR;
    arkuiXSandboxDir_ = filesRootDir + ARKUI_X_DIR;
    size_t lastSlashPos = appLibDir_.find_last_of('/');
    if (lastSlashPos != std::string::npos) {
        if (appLibDir_.substr(lastSlashPos) == "/arm64") {
            appDataLibDir_ = filesRootDir + ARKUI_X_DIR + EXTERN_LIBS_DIR + ARCH_ARM64;
            architecture_ = ARCH_ARM64;
        } else if (appLibDir_.substr(lastSlashPos) == "/arm") {
            appDataLibDir_ = filesRootDir + ARKUI_X_DIR + EXTERN_LIBS_DIR + ARCH_ARM;
            architecture_ = ARCH_ARM;
        } else {
            appDataLibDir_ = filesRootDir + ARKUI_X_DIR + EXTERN_LIBS_DIR + ARCH_X86;
            architecture_ = ARCH_X86;
        }
    }
}

void StageAssetProvider::SetAppLibDir(const std::string& libDir)
{
    appLibDir_ = libDir;
}

std::string StageAssetProvider::GetAppLibDir() const
{
    if (IsDirectoryEmpty(appLibDir_)) {
        return std::string("");
    }
    return appLibDir_;
}

void StageAssetProvider::SetStubFilePath(const std::string& stubPath)
{
    stubFilePath_ = stubPath;
}

std::string StageAssetProvider::GetStubFilePath() const
{
    return stubFilePath_;
}

std::string StageAssetProvider::GetBundleCodeDir() const
{
    return appPath_ + ASSETS_DIR;
}

std::string StageAssetProvider::GetCacheDir() const
{
    return cacheDir_;
}

std::string StageAssetProvider::GetTempDir() const
{
    return tempDir_;
}

std::string StageAssetProvider::GetFilesDir() const
{
    return filesDir_;
}

std::string StageAssetProvider::GetDatabaseDir() const
{
    return databaseDir_;
}

std::string StageAssetProvider::GetPreferencesDir() const
{
    return preferenceDir_;
}

std::string StageAssetProvider::GetResourceDir(const std::string& moduleName) const
{
    if (moduleName.empty()) {
        LOGE("GetResourceDir failed, moduleName is empty");
        return "";
    }
    std::string resourceDir =
        GetAppDataModuleDir() + SEPARATOR + moduleName + SEPARATOR + RESOURCES_DIR_NAME + RESFILE_DIR;
    DIR* dir = opendir(resourceDir.c_str());
    if (dir == nullptr) {
        LOGW("resourceDir does not exist");
        return "";
    }
    closedir(dir);
    return resourceDir;
}

void StageAssetProvider::GetResIndexPath(
    const std::string& moduleName, std::string& appResIndexPath, std::string& sysResIndexPath)
{
    appResIndexPath = resourcesFilePrefixPath_ + SEPARATOR + moduleName + SEPARATOR + RESOURCES_INDEX_NAME;
    sysResIndexPath = resourcesFilePrefixPath_ + SEPARATOR + SYSTEM_RES_INDEX_NAME + SEPARATOR + RESOURCES_INDEX_NAME;
}

void StageAssetProvider::SetResourcesFilePrefixPath(const std::string& resourcesFilePrefixPath)
{
    resourcesFilePrefixPath_ = resourcesFilePrefixPath;
    std::string runtimeOS = "ANDROID";
    std::string fontPath("");
    fontPath = resourcesFilePrefixPath_ + SEPARATOR + SYSTEM_RES_INDEX_NAME + SEPARATOR + SYSTEM_FONT_DIR + SEPARATOR;
    SkFontMgr::SetFontMgrConfig(runtimeOS, fontPath);
    // Warm up the HM symbol config parse on a background thread: it is
    // otherwise parsed lazily by the first text layout that queries the
    // HM Symbol font family, delaying that layout. The parse is idempotent
    // and mutex-protected, so the later lazy call returns immediately;
    // on failure it falls back to the original lazy behavior.
    pthread_t preloadThread;
    auto* preloadPath = new std::string(fontPath);
    int ret = pthread_create(&preloadThread, nullptr, [](void* arg) -> void* {
        std::string* path = static_cast<std::string*>(arg);
        SkString fontDir(path->c_str());
        // File name kept in sync with the skia font config parser.
        constexpr char hmSymbolConfigFile[] = "hm_symbol_config_next.json";
        int parseRet = skia::text::HmSymbolConfig_OHOS::LoadSymbolConfig(hmSymbolConfigFile, fontDir);
        if (parseRet != 0) {
            LOGW("Preload HM symbol config failed, fall back to lazy loading, ret=%{public}d", parseRet);
        }
        delete path;
        return nullptr;
    }, preloadPath);
    if (ret == 0) {
        pthread_detach(preloadThread);
    } else {
        delete preloadPath;
        LOGW("Preload HM symbol config thread creation failed, ret=%{public}d", ret);
    }
}

std::string StageAssetProvider::GetAppDataModuleDir() const
{
    return arkuiXSandboxDir_;
}

std::string StageAssetProvider::GetAppDataLibDir() const
{
    return appDataLibDir_;
}

std::vector<std::string> StageAssetProvider::GetAllFilePath()
{
    return allFilePath_;
}

bool StageAssetProvider::GetAppDataModuleAssetList(
    const std::string& path, std::vector<std::string>& fileFullPaths, bool onlyChild)
{
    DIR* pDir = nullptr;
    struct dirent* ptr = nullptr;
    if (!(pDir = opendir(path.c_str()))) {
        return false;
    }
    while ((ptr = readdir(pDir)) != nullptr) {
        if (strcmp(ptr->d_name, ".") != 0 && strcmp(ptr->d_name, "..") != 0) {
            if (onlyChild) {
                std::string file = path + SEPARATOR + ptr->d_name;
                fileFullPaths.emplace_back(file);
            } else if (ptr->d_type == DT_DIR &&
                       !GetAppDataModuleAssetList(path + "/" + ptr->d_name, fileFullPaths, false)) {
                break;
            } else if (ptr->d_type == DT_REG) {
                std::string file = path + SEPARATOR + ptr->d_name;
                fileFullPaths.emplace_back(file);
            }
        }
    }
    closedir(pDir);
    return true;
}

std::vector<uint8_t> StageAssetProvider::GetBufferByAppDataPath(const std::string& fileFullPath)
{
    std::vector<uint8_t> buffer;
    std::lock_guard<std::mutex> lock(allFilePathMutex_);
    std::FILE* fp = std::fopen(fileFullPath.c_str(), "r");
    if (fp == nullptr) {
        return buffer;
    }

    if (std::fseek(fp, 0, SEEK_END) != 0) {
        LOGE("seek file tail error");
        std::fclose(fp);
        return buffer;
    }

    int64_t size = std::ftell(fp);
    if (size == -1L || size == 0L || size > FOO_MAX_LEN) {
        LOGE("tell file error");
        std::fclose(fp);
        return buffer;
    }
    uint8_t* dataArray = new (std::nothrow) uint8_t[size];
    if (dataArray == nullptr) {
        LOGE("new uint8_t array failed");
        std::fclose(fp);
        return buffer;
    }

    rewind(fp);
    std::unique_ptr<uint8_t[]> data(dataArray);
    size_t result = std::fread(data.get(), 1, size, fp);
    if (result != (size_t)size) {
        LOGE("read file failed");
        std::fclose(fp);
        return buffer;
    }

    std::fclose(fp);
    auto mapping = std::make_unique<FileAssetMapping>(std::move(data), size);
    if (mapping == nullptr) {
        LOGE("mapping is nullptr");
        return buffer;
    }
    auto moduleMap = mapping->GetAsset();
    if (moduleMap == nullptr) {
        LOGE("moduleMap is nullptr");
        return buffer;
    }
    buffer.assign(&moduleMap[0], &moduleMap[mapping->GetSize()]);
    return buffer;
}

bool StageAssetProvider::CopyFile(std::string sourceFile, std::string newFile)
{
    std::ifstream in;
    in.open(sourceFile.c_str(), std::ios::binary);
    if (in.fail()) {
        LOGE("open sourcefile error!");
        in.close();
        return false;
    }
    std::string tempFile = MakeTempFilePath(newFile);
    std::ofstream out;
    out.open(tempFile.c_str(), std::ios::binary);
    if (out.fail()) {
        LOGE("new file error!");
        out.close();
        in.close();
        return false;
    }
    out << in.rdbuf();
    out.close();
    in.close();
    struct stat sourceStat = {};
    struct stat tempStat = {};
    if (stat(sourceFile.c_str(), &sourceStat) != 0 || stat(tempFile.c_str(), &tempStat) != 0 ||
        sourceStat.st_size != tempStat.st_size || (out.fail() && sourceStat.st_size != 0)) {
        LOGE("copy file incomplete, source: %{public}s", sourceFile.c_str());
        remove(tempFile.c_str());
        return false;
    }
    return ReplaceFileAtomically(tempFile, newFile);
}

bool StageAssetProvider::ExistDir(std::string target)
{
    DIR* dir = nullptr;
    if (!(dir = opendir(target.c_str()))) {
        closedir(dir);
        return false;
    } else {
        closedir(dir);
        return true;
    }
}

bool StageAssetProvider::MakeDir(std::string target)
{
    if (access(target.c_str(), 0) != 0) {
        mkdir(target.c_str(), S_IRWXU | S_IRWXG | S_IROTH | S_IXOTH);
        return true;
    } else {
        LOGE("make dir error!");
        return false;
    }
}

bool StageAssetProvider::CopyDir(std::string source, const std::string& target)
{
    DIR* dir = nullptr;
    struct stat st;
    struct dirent* dp = nullptr;

    if (stat(source.c_str(), &st) < 0 || !S_ISDIR(st.st_mode)) {
        LOGE("source is null!");
        return false;
    }

    if (!(dir = opendir(source.c_str()))) {
        LOGE("source dir open error!");
        return false;
    }

    while ((dp = readdir(dir)) != nullptr) {
        if ((!strncmp(dp->d_name, ".", 1)) || (!strncmp(dp->d_name, ".", 2))) {
            continue;
        }
        if (!strncmp(dp->d_name, "ets", 3) || !strncmp(dp->d_name, "module.json", 12)) {
            continue;
        }
        std::string newpath = source + SEPARATOR + dp->d_name;
        stat(newpath.c_str(), &st);
        std::string newtarget = target + SEPARATOR + dp->d_name;

        if (S_ISDIR(st.st_mode)) {
            MakeDir(newtarget);
            CopyDir(newpath, newtarget);
        } else {
            CopyFile(newpath, newtarget);
        }
    }
    closedir(dir);
    return true;
}

void StageAssetProvider::CopyHspResourcePath(const std::string& moduleName)
{
    auto sourcePath = GetAppDataModuleDir() + SEPARATOR + moduleName;
    if (!ExistDir(sourcePath)) {
        LOGW("hsp does not exist, stop copying");
        return;
    }

    auto resourcePath = sourcePath + SEPARATOR + RESOURCES_INDEX_NAME;
    auto targetRootDir = resourcesFilePrefixPath_ + SEPARATOR + moduleName;
    if (ExistDir(targetRootDir)) {
        LOGW("dir exists, dir: %{public}s", targetRootDir.c_str());
        return;
    }

    MakeDir(targetRootDir);
    auto targetPath = targetRootDir + SEPARATOR + RESOURCES_INDEX_NAME;
    CopyFile(resourcePath, targetPath);

    auto targetDir = targetRootDir + SEPARATOR + RESOURCES_DIR_NAME;
    MakeDir(targetDir);
    auto resourceDir = sourcePath + SEPARATOR + RESOURCES_DIR_NAME;
    CopyDir(resourceDir, targetDir);
}

bool StageAssetProvider::MakeMultipleDir(const std::string& path)
{
    if (ExistDir(path)) {
        return true;
    }
    auto lastPos = path.find_last_of(SEPARATOR);
    std::string filePath = path.substr(0, lastPos);
    return MakeMultipleDir(filePath) ? MakeDir(path) : false;
}

bool StageAssetProvider::CopyBufferToFile(std::vector<uint8_t>& buffer, const std::string& newFile)
{
    std::string tempFile = MakeTempFilePath(newFile);
    std::ofstream out;
    out.open(tempFile.c_str(), std::ios::binary);
    if (out.fail()) {
        LOGE("new file error!");
        out.close();
        return false;
    }
    out.write(reinterpret_cast<char*>(buffer.data()), buffer.size());
    out.close();
    if (out.fail()) {
        LOGE("write temp file failed, file: %{public}s", newFile.c_str());
        remove(tempFile.c_str());
        return false;
    }
    return ReplaceFileAtomically(tempFile, newFile);
}

void StageAssetProvider::CopyNativeLibToAppDataModuleDir(const std::string& bundleName)
{
    std::vector<std::string> libPaths;
    for (auto& path : allFilePath_) {
        if (path.find(architecture_) != std::string::npos && path.find(SO_SUFFIX) != std::string::npos) {
            libPaths.emplace_back(path);
        }
    }

    for (auto& path : libPaths) {
        auto lastPos = path.find_last_of(SEPARATOR);
        std::string fileName = path.substr(lastPos + 1, path.size());
        std::string filePath = path.substr(0, lastPos);

        auto assetProvider = CreateAndFindAssetProvider(filePath);
        auto mapping = assetProvider->GetAsMapping(fileName);
        if (mapping == nullptr) {
            LOGE("mapping is nullptr");
            continue;
        }
        auto moduleMap = mapping->GetAsset();
        if (moduleMap == nullptr) {
            LOGE("moduleMap is nullptr");
            continue;
        }
        std::vector<uint8_t> buffer;
        buffer.assign(&moduleMap[0], &moduleMap[mapping->GetSize()]);

        auto beginPos = filePath.find(ARKUI_X_DIR);
        auto endPath = filePath.substr(beginPos + ARKUI_X_DIR.length() + 1, filePath.size() - 1);
        auto endPos = endPath.find_first_of(SEPARATOR);
        auto moduleName = endPath.substr(0, endPos);

        auto newLibDir = GetAppDataModuleDir() + SEPARATOR + moduleName + EXTERN_LIBS_DIR + architecture_;
        if (!MakeMultipleDir(newLibDir)) {
            LOGE("make multilevel dir failed");
            continue;
        }

        auto newFile = newLibDir + SEPARATOR + fileName;
        if (!CopyBufferToFile(buffer, newFile)) {
            LOGE("copy file failed");
            continue;
        }
    }
}

void StageAssetProvider::SetNativeLibPaths(
    const std::string& bundleName, const std::vector<std::string>& moduleNames)
{
    std::map<std::string, std::vector<std::string>> nativeLibPaths;
    for (const auto& moduleName : moduleNames) {
        auto path = GetAppDataModuleDir() + SEPARATOR + moduleName;
        if (!ExistDir(path)) {
            continue;
        }
        std::vector<std::string> fileFullPaths;
        GetAppDataModuleAssetList(path, fileFullPaths, false);
        for (auto& path : fileFullPaths) {
            if (path.find(architecture_) != std::string::npos && path.find(SO_SUFFIX) != std::string::npos) {
                auto lastPos = path.find_last_of(SEPARATOR);
                std::string filePath = path.substr(0, lastPos);
                auto key = bundleName + SEPARATOR + moduleName;
                if (nativeLibPaths.find(key) == nativeLibPaths.end()) {
                    std::vector<std::string> tempPaths { filePath };
                    nativeLibPaths[key] = tempPaths;
                }
            }
        }
    }

    for (auto& nativeLibPath : nativeLibPaths) {
        NativeModuleManager::GetInstance()->SetAppLibPath(nativeLibPath.first, nativeLibPath.second);
    }
}

bool StageAssetProvider::IsDirectoryEmpty(const std::string& path) const
{
    if (path.empty()) {
        LOGI("Path is Empty");
        return true;
    }
    DIR *directory = opendir(path.c_str());
    if (directory == nullptr) {
        LOGE("Cannot open dir, path is %{public}s", path.c_str());
        return true;
    }
    struct dirent *entry;
    bool isEmpty = true;
    while ((entry = readdir(directory)) != nullptr) {
        if (strcmp(entry->d_name, ".") != 0 && strcmp(entry->d_name, "..") != 0) {
            isEmpty = false;
            break;
        }
    }
    closedir(directory);
    return isEmpty;
}

std::vector<uint8_t> StageAssetProvider::GetAotBuffer(const std::string &fileName)
{
    LOGI("Called.");
    std::vector<uint8_t> buffer;
    std::string aotPath;
    {
        std::lock_guard<std::mutex> lock(allFilePathMutex_);
        for (auto& path : allFilePath_) {
            if (path.find(architecture_) != std::string::npos && path.find(fileName) != std::string::npos) {
                aotPath = path;
                break;
            }
        }
    }

    if (aotPath.empty()) {
        auto moduleName = fileName.substr(0, fileName.find("."));
        auto path = GetAppDataModuleDir() + SEPARATOR + moduleName;
        std::vector<std::string> fileFullPaths;
        GetAppDataModuleAssetList(path, fileFullPaths, false);
        for (auto& path : fileFullPaths) {
            if (path.find(fileName) != std::string::npos) {
                buffer = GetBufferByAppDataPath(path);
                break;
            }
        }
    } else {
        std::string filePath = aotPath.substr(0, aotPath.find_last_of('/'));
        auto assetProvider = CreateAndFindAssetProvider(filePath);
        if (assetProvider == nullptr) {
            LOGE("AssetProvider is nullptr.");
            return buffer;
        }
        auto mapping = assetProvider->GetAsMapping(fileName);
        if (mapping == nullptr) {
            LOGE("Mapping is nullptr.");
            return buffer;
        }
        auto moduleMap = mapping->GetAsset();
        if (moduleMap == nullptr) {
            LOGE("ModuleMap is nullptr.");
            return buffer;
        }
        buffer.assign(&moduleMap[0], &moduleMap[mapping->GetSize()]);
    }
    return buffer;
}

void StageAssetProvider::SetIsDynamicLoadLibs(bool isDynamic)
{
    isDynamicLibs_ = isDynamic;
}

bool StageAssetProvider::IsDynamicLoadLibs()
{
    return isDynamicLibs_;
}

void StageAssetProvider::SetBundleName(const std::string& bundleName)
{
    bundleName_ = bundleName;
}

std::string StageAssetProvider::GetSplicingModuleName(const std::string& moduleName)
{
    if (moduleName.empty() || bundleName_.empty()) {
        return moduleName;
    }
    std::string fullModuleName = bundleName_ + "." + moduleName;
    std::string modulePath = GetAppDataModuleDir() + '/' + fullModuleName;
    return ExistDir(modulePath) ? fullModuleName : moduleName;
}

void StageAssetProvider::InitModuleVersionCode()
{
    auto moduleList = GetModuleJsonBufferList();
    std::string moduleName = "";
    std::string bundleName = "";
    int32_t versionCode = 0;
    for (auto& buffer : moduleList) {
        buffer.push_back('\0');
        nlohmann::json moduleJson = nlohmann::json::parse(buffer.data(), nullptr, false);
        if (moduleJson.is_discarded()) {
            continue;
        }
        if (moduleJson.contains("app") && moduleJson["app"].contains("versionCode")) {
            versionCode = moduleJson["app"]["versionCode"].get<int>();
        }
        if (moduleJson.contains("module") && moduleJson["module"].contains("name")) {
            moduleName = moduleJson["module"]["name"].get<std::string>();
        }
        if (moduleJson.contains("app") && moduleJson["app"].contains("bundleName")) {
            bundleName = moduleJson["app"]["bundleName"].get<std::string>();
        }
        if (!moduleName.empty() && !bundleName.empty()) {
            std::string fullModuleName = bundleName + "." + moduleName;
            std::string modulePath = GetAppDataModuleDir() + '/' + fullModuleName;
            moduleName = ExistDir(modulePath) ? fullModuleName : moduleName;
        }
        if (!moduleName.empty() && versionCode > 0) {
            versionCodes_.emplace(moduleName, versionCode);
        }
    }
}

void StageAssetProvider::UpdateVersionCode(const std::string& moduleName, bool isNeedUpdate)
{
    bool isUpdate = false;
    if (isNeedUpdate) {
        auto modulePath = GetAppDataModuleDir() + '/' + moduleName + "/module.json";
        auto dynamicModuleBuffer = GetBufferByAppDataPath(modulePath);
        dynamicModuleBuffer.push_back('\0');
        int32_t versionCode = 0;
        nlohmann::json moduleJson = nlohmann::json::parse(dynamicModuleBuffer.data(), nullptr, false);
        if (!moduleJson.is_discarded() && moduleJson.contains("app") && moduleJson["app"].contains("versionCode")) {
            versionCode = moduleJson["app"]["versionCode"].get<int>();
        }
        if (versionCode > 0) {
            auto it = versionCodes_.find(moduleName);
            if (it == versionCodes_.end() || it->second < versionCode) {
                isUpdate = true;
                versionCodes_[moduleName] = versionCode;
            }
        }
    }
    moduleIsUpdates_[moduleName] = isUpdate;
}

bool StageAssetProvider::IsDynamicUpdateModule(const std::string& moduleName)
{
    bool isDynamicUpdate = false;
    auto it = moduleIsUpdates_.find(moduleName);
    if (it != moduleIsUpdates_.end()) {
        isDynamicUpdate = it->second;
    }
    return isDynamicUpdate;
}

std::vector<uint8_t> StageAssetProvider::GetFontConfigJsonBuffer(const std::string& moduleName)
{
    std::string configJsonValue;
    std::string configJsonEnd;
    auto moduleList = GetModuleJsonBufferList();
    std::vector<uint8_t> buffer;
    if (!moduleList.empty()) {
        buffer = moduleList.front();
    } else {
        auto modulePath = GetAppDataModuleDir() + SEPARATOR + moduleName + SEPARATOR + MODULE_JSON_NAME;
        buffer = GetBufferByAppDataPath(modulePath);
    }
    if (!buffer.empty()) {
        buffer.push_back('\0');
        nlohmann::json moduleJson = nlohmann::json::parse(buffer.data(), nullptr, false);
        if (!moduleJson.is_discarded() && moduleJson.contains("app") && moduleJson["app"].contains("configuration")) {
            configJsonValue = moduleJson["app"]["configuration"].get<std::string>();
        }
    }
    if (!configJsonValue.empty()) {
        auto delimiterPos = configJsonValue.find(':');
        if (delimiterPos != std::string::npos) {
            configJsonEnd = configJsonValue.substr(delimiterPos + 1) + ".json";
        }
    }
    std::string sourcePath = GetAppDataModuleDir() + SEPARATOR + moduleName + SEPARATOR + RESOURCES_DIR_NAME +
                             BASE_DIR + PROFILE_DIR + SEPARATOR + configJsonEnd;
    std::vector<uint8_t> jsonBuffer = GetBufferByAppDataPath(sourcePath);
    jsonBuffer.push_back('\0');
    return jsonBuffer;
}

std::vector<std::string> StageAssetProvider::GetAllModuleDirectories()
{
    std::vector<std::string> moduleDirs;
    auto appDataDir = GetAppDataModuleDir();
    if (appDataDir.empty()) {
        LOGE("GetAllModuleDirectories: AppData module dir is empty");
        return moduleDirs;
    }

    DIR* dir = opendir(appDataDir.c_str());
    if (dir == nullptr) {
        LOGW("GetAllModuleDirectories: Failed to open AppData dir: %{public}s", appDataDir.c_str());
        return moduleDirs;
    }

    struct dirent* entry;
    while ((entry = readdir(dir)) != nullptr) {
        if (strcmp(entry->d_name, ".") == 0 || strcmp(entry->d_name, "..") == 0) {
            continue;
        }
        if (entry->d_type == DT_DIR) {
            std::string modulePath = appDataDir + SEPARATOR + entry->d_name;
            std::string moduleJsonPath = modulePath + SEPARATOR + MODULE_JSON_NAME;
            std::string pkgContextInfoPath = modulePath + SEPARATOR + PKG_CONTEXT_INFO_JSON;
            struct stat moduleJsonStat;
            struct stat pkgContextInfoStat;
            bool hasModuleJson =
                (stat(moduleJsonPath.c_str(), &moduleJsonStat) == 0 && S_ISREG(moduleJsonStat.st_mode));
            bool hasPkgContextInfo =
                (stat(pkgContextInfoPath.c_str(), &pkgContextInfoStat) == 0 && S_ISREG(pkgContextInfoStat.st_mode));
            if (hasModuleJson && hasPkgContextInfo) {
                moduleDirs.emplace_back(entry->d_name);
                LOGI("GetAllModuleDirectories module name: %{public}s", entry->d_name);
            }
        }
    }
    closedir(dir);
    return moduleDirs;
}

bool StageAssetProvider::GetSourceMapBufferByModuleName(const std::string& moduleName, std::string& content)
{
    if (moduleName.empty()) {
        LOGW("GetSourceMapBufferByModuleName: moduleName is empty");
        return false;
    }
    if (!IsValidSourceMapModuleName(moduleName)) {
        LOGW("GetSourceMapBufferByModuleName: moduleName is invalid");
        return false;
    }
    if (GetSourceMapBufferFromSandbox(moduleName, content)) {
        LOGI("GetSourceMapBufferByModuleName: from sandbox moduleName=%{public}s, size=%{public}zu",
            moduleName.c_str(), content.size());
        return true;
    }
    if (GetSourceMapBufferFromBundle(moduleName, content)) {
        LOGI("GetSourceMapBufferByModuleName: from bundle moduleName=%{public}s, size=%{public}zu",
            moduleName.c_str(), content.size());
        return true;
    }
    LOGE("GetSourceMapBufferByModuleName: no sourceMaps.map found, module: %{public}s", moduleName.c_str());
    return false;
}

bool StageAssetProvider::IsValidSourceMapModuleName(const std::string& moduleName)
{
    return moduleName.find(SEPARATOR) == std::string::npos &&
        moduleName.find(BACKSLASH_PATH_SEPARATOR) == std::string::npos &&
        moduleName.find(PARENT_PATH_SEGMENT) == std::string::npos;
}

bool StageAssetProvider::GetSourceMapBufferFromSandbox(const std::string& moduleName, std::string& content)
{
    const std::string sandboxDir = moduleName.empty()
        ? GetAppDataModuleDir()
        : GetAppDataModuleDir() + SEPARATOR + moduleName;

    std::vector<std::string> sandboxFiles;
    GetAppDataModuleAssetList(sandboxDir, sandboxFiles, false);
    std::vector<std::string> sandboxPaths;
    for (const auto& filePath : sandboxFiles) {
        if (filePath.find(SOURCE_MAP_RELATIVE_PATH) != std::string::npos) {
            sandboxPaths.emplace_back(filePath);
        }
    }
    if (sandboxPaths.empty()) {
        return false;
    }
    return MergeSourceMapFilesFromSandbox(sandboxPaths, content);
}

bool StageAssetProvider::GetSourceMapBufferFromBundle(const std::string& moduleName, std::string& content)
{
    const std::string bundleFilter = moduleName.empty()
        ? SOURCE_MAP_RELATIVE_PATH
        : moduleName + "/" + SOURCE_MAP_RELATIVE_PATH;

    std::vector<std::string> bundlePaths;
    {
        std::lock_guard<std::mutex> lock(allFilePathMutex_);
        for (const auto& filePath : allFilePath_) {
            if (filePath.find(bundleFilter) != std::string::npos) {
                bundlePaths.emplace_back(filePath);
            }
        }
    }
    if (bundlePaths.empty()) {
        return false;
    }
    return MergeSourceMapFilesFromBundle(bundlePaths, content);
}

bool StageAssetProvider::MergeSourceMapFilesFromBundle(
    const std::vector<std::string>& sourceMapPaths, std::string& content)
{
    if (sourceMapPaths.size() == 1) {
        return ReadSourceMapFile(sourceMapPaths[0], content);
    }
    std::vector<std::string> parts;
    for (const auto& path : sourceMapPaths) {
        std::string part;
        if (!ReadSourceMapFile(path, part)) {
            continue;
        }
        parts.emplace_back(std::move(part));
    }
    content = MergeSourceMapJsonParts(parts);
    return !content.empty();
}

bool StageAssetProvider::ReadSourceMapFile(const std::string& sourceMapPath, std::string& content)
{
    auto lastPos = sourceMapPath.find_last_of(SEPARATOR);
    std::string fileName;
    std::string filePath;
    if (lastPos == std::string::npos) {
        fileName = sourceMapPath;
        filePath.clear();
    } else {
        fileName = sourceMapPath.substr(lastPos + 1);
        filePath = sourceMapPath.substr(0, lastPos);
    }

    if (fileName.empty()) {
        LOGE("ReadSourceMapFile: invalid sourceMapPath=%{public}s", sourceMapPath.c_str());
        return false;
    }
    if (filePath.empty()) {
        LOGE("ReadSourceMapFile: filePath empty for sourceMapPath=%{public}s", sourceMapPath.c_str());
        return false;
    }

    auto assetProvider = CreateAndFindAssetProvider(filePath);
    if (assetProvider == nullptr) {
        LOGE("ReadSourceMapFile: assetProvider is nullptr");
        return false;
    }
    auto mapping = assetProvider->GetAsMapping(fileName);
    if (mapping == nullptr) {
        LOGE("ReadSourceMapFile: mapping is nullptr");
        return false;
    }
    auto moduleMap = mapping->GetAsset();
    if (moduleMap == nullptr) {
        LOGE("ReadSourceMapFile: moduleMap is nullptr");
        return false;
    }
    std::vector<uint8_t> buffer;
    buffer.assign(&moduleMap[0], &moduleMap[mapping->GetSize()]);
    content.assign(reinterpret_cast<const char*>(buffer.data()), buffer.size());
    return true;
}

bool StageAssetProvider::MergeSourceMapFilesFromSandbox(
    const std::vector<std::string>& sourceMapPaths, std::string& content)
{
    if (sourceMapPaths.size() == 1) {
        auto buffer = GetBufferByAppDataPath(sourceMapPaths[0]);
        if (buffer.empty()) {
            return false;
        }
        content.assign(reinterpret_cast<const char*>(buffer.data()), buffer.size());
        return true;
    }
    std::vector<std::string> parts;
    for (const auto& path : sourceMapPaths) {
        auto buffer = GetBufferByAppDataPath(path);
        if (buffer.empty()) {
            continue;
        }
        parts.emplace_back(reinterpret_cast<const char*>(buffer.data()), buffer.size());
    }
    content = MergeSourceMapJsonParts(parts);
    return !content.empty();
}

std::string StageAssetProvider::MergeSourceMapJsonParts(const std::vector<std::string>& parts)
{
    std::string mergedSourceMap;
    size_t mergedSourceMapSize = JSON_OBJECT_BOUNDARY_LENGTH + parts.size();
    for (const auto& part : parts) {
        mergedSourceMapSize += part.size();
    }
    mergedSourceMap.reserve(mergedSourceMapSize);
    mergedSourceMap.push_back(JSON_OBJECT_BEGIN);
    for (const auto& part : parts) {
        size_t bodyBegin = 0;
        size_t bodyEnd = 0;
        if (!GetJsonObjectBodyRange(part, bodyBegin, bodyEnd)) {
            continue;
        }
        auto memberBegin = part.find_first_not_of(JSON_WHITESPACE_CHARS, bodyBegin);
        if (memberBegin == std::string::npos || memberBegin >= bodyEnd) {
            continue;
        }
        auto memberEnd = part.find_last_not_of(JSON_WHITESPACE_CHARS, bodyEnd - 1);
        if (memberEnd == std::string::npos || memberEnd < memberBegin) {
            continue;
        }
        if (mergedSourceMap.back() != JSON_OBJECT_BEGIN) {
            mergedSourceMap.push_back(JSON_MEMBER_SEPARATOR);
        }
        mergedSourceMap.append(part, memberBegin, memberEnd - memberBegin + 1);
    }
    mergedSourceMap.push_back(JSON_OBJECT_END);
    return mergedSourceMap.size() > JSON_OBJECT_BOUNDARY_LENGTH ? mergedSourceMap : "";
}

bool StageAssetProvider::GetJsonObjectBodyRange(const std::string& jsonContent, size_t& bodyBegin, size_t& bodyEnd)
{
    auto objectBegin = jsonContent.find_first_not_of(JSON_WHITESPACE_CHARS);
    auto objectEnd = jsonContent.find_last_not_of(JSON_WHITESPACE_CHARS);
    if (objectBegin == std::string::npos || objectEnd == std::string::npos || objectEnd <= objectBegin) {
        return false;
    }
    if (jsonContent[objectBegin] != JSON_OBJECT_BEGIN || jsonContent[objectEnd] != JSON_OBJECT_END) {
        return false;
    }
    bodyBegin = objectBegin + 1;
    bodyEnd = objectEnd;
    return true;
}
} // namespace Platform
} // namespace AbilityRuntime
} // namespace OHOS
