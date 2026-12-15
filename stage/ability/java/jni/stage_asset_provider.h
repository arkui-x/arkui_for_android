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

#ifndef FOUNDATION_ACE_ADAPTER_ANDROID_STAGE_ABILITY_JAVA_JNI_STAGE_ASSET_PROVIDER_H
#define FOUNDATION_ACE_ADAPTER_ANDROID_STAGE_ABILITY_JAVA_JNI_STAGE_ASSET_PROVIDER_H

#include <android/asset_manager.h>
#include <condition_variable>
#include <list>
#include <map>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <utility>
#include <vector>
#include "jni.h"
#include "jni_environment.h"

#include "base/utils/macros.h"
#include "core/common/asset_manager_impl.h"
#include "pack_asset_provider.h"

namespace OHOS {
namespace AbilityRuntime {
namespace Platform {
class ACE_EXPORT AssetProvider : public Ace::AssetProviderImpl {
    DECLARE_ACE_TYPE(AssetProvider, Ace::AssetProviderImpl);

public:
    explicit AssetProvider(std::unique_ptr<Ace::PackAssetProvider> provider) : assetProvider_(std::move(provider)) {}
    ~AssetProvider() override = default;

    std::unique_ptr<Ace::AssetMapping> GetAsMapping(const std::string& assetName) const override
    {
        if (!assetProvider_) {
            return nullptr;
        }
        return assetProvider_->GetAsMapping(assetName);
    }

    std::vector<std::unique_ptr<Ace::AssetMapping>> GetAsMappingFromI18n(const std::string& assetName) const override
    {
        return {};
    }

    bool IsValid() const override
    {
        if (!assetProvider_) {
            return false;
        }
        return assetProvider_->IsValid();
    }

    std::string GetAssetPath(const std::string& assetName, bool isAddHapPath) override
    {
        return "";
    }

    void GetAssetList(const std::string& path, std::vector<std::string>& assetList) override {}

private:
    std::unique_ptr<Ace::PackAssetProvider> assetProvider_;
};

constexpr int64_t FOO_MAX_LEN = 20 * 1024 * 1024;
class FileAssetMapping : public Ace::AssetMapping {
public:
    FileAssetMapping(std::unique_ptr<uint8_t[]> data, size_t size) : data_(std::move(data)), size_(size) {}
    ~FileAssetMapping() override {}

    size_t GetSize() const override
    {
        return size_;
    }

    const uint8_t* GetAsset() const override
    {
        return data_.get();
    }

private:
    std::unique_ptr<uint8_t[]> data_;
    size_t size_ = 0;
};
class StageAssetProvider {
public:
    StageAssetProvider();
    ~StageAssetProvider();

    static std::shared_ptr<StageAssetProvider> GetInstance();
    void SetAppPath(const std::string& appPath);
    void SetAssetsFileRelativePaths(const std::string& appPath);
    void RemoveModuleFilePath(const std::string& moduleName);
    bool CanReuseBundledModule(const std::string& bundleName, const std::string& moduleName);
    void SetAssetManager(JNIEnv* env, jobject assetManager);
    jobject GetAssetManager();
    std::vector<uint8_t> GetPkgJsonBuffer(const std::string& moduleName);
    std::list<std::vector<uint8_t>> GetModuleJsonBufferList();
    std::vector<uint8_t> GetModuleBuffer(const std::string& moduleName, std::string& modulePath, bool esmodule);
    std::vector<uint8_t> GetModuleAbilityBuffer(
        const std::string& moduleName, const std::string& abilityName, std::string& modulePath, bool esmodule);
    std::vector<uint8_t> GetAbcPathBuffer(const std::string& abcPath);
    std::shared_ptr<std::vector<uint8_t>> GetSharedModuleBuffer(
        const std::string& moduleName, std::string& modulePath, bool esmodule);
    std::shared_ptr<std::vector<uint8_t>> GetSharedModuleAbilityBuffer(
        const std::string& moduleName, const std::string& abilityName, std::string& modulePath, bool esmodule);
    // Inflates the compressed module abc of the package on a background thread, once per process.
    // onlyDefaultProcess: start only in the process named after the package (the application init);
    // otherwise a stage activity is about to be created in this process.
    void StartModuleAbcPreload(bool onlyDefaultProcess);
    Ace::RefPtr<AssetProvider> CreateAndFindAssetProvider(const std::string& path);
    void SetCacheDir(const std::string& filesRootDir);
    void SetFileDir(const std::string& filesRootDir);
    void SetAppLibDir(const std::string& libDir);
    std::string GetAppLibDir() const;
    void SetStubFilePath(const std::string& stubPath);
    std::string GetStubFilePath() const;
    std::string GetBundleCodeDir() const;
    std::string GetCacheDir() const;
    std::string GetTempDir() const;
    std::string GetFilesDir() const;
    std::string GetDatabaseDir() const;
    std::string GetPreferencesDir() const;
    std::string GetResourceDir(const std::string& moduleName) const;
    void GetResIndexPath(const std::string& moduleName, std::string& appResIndexPath, std::string& sysResIndexPath);
    void SetResourcesFilePrefixPath(const std::string& resourcesFilePrefixPath);

    std::string GetAppDataModuleDir() const;
    std::string GetAppDataLibDir() const;
    bool GetAppDataModuleAssetList(const std::string& path, std::vector<std::string>& fileFullPaths, bool onlyChild);
    std::vector<std::string> GetAllFilePath();
    std::vector<uint8_t> GetBufferByAppDataPath(const std::string& fileFullPath);
    std::pair<std::string, std::vector<uint8_t>> GetPkgPairByAppDataPath(const std::string& moduleName);
    bool CopyFile(std::string sourceFile, std::string newFile);
    bool ExistDir(std::string target);
    bool MakeDir(std::string target);
    bool CopyDir(std::string source, const std::string& target);
    void CopyHspResourcePath(const std::string& moduleName);
    void CopyNativeLibToAppDataModuleDir(const std::string& bundleName);
    void SetNativeLibPaths(const std::string& bundleName, const std::vector<std::string>& moduleNames);
    std::vector<uint8_t> GetAotBuffer(const std::string &fileName);
    void SetIsDynamicLoadLibs(bool isDynamic);
    bool IsDynamicLoadLibs();
    void SetBundleName(const std::string& bundleName);
    std::string GetSplicingModuleName(const std::string& moduleName);
    void InitModuleVersionCode();
    void UpdateVersionCode(const std::string& moduleName, bool isNeedUpdate);
    bool IsDynamicUpdateModule(const std::string& moduleName);
    std::vector<uint8_t> GetFontConfigJsonBuffer(const std::string& moduleName);
    std::vector<std::string> GetAllModuleDirectories();
    bool GetSourceMapBufferByModuleName(const std::string& moduleName, std::string& content);

private:
    // Only the completed vector is shared. AAsset stays on the preload thread.
    struct ModuleAbcEntry {
        std::mutex mutex;
        std::condition_variable condition;
        std::shared_ptr<std::vector<uint8_t>> buffer;
        bool ready = false;
        int64_t releaseTimeMs = 0;
    };
    struct ModuleAbcPreloadContext;
    static void* PreloadModuleAbcThread(void* context);
    void PreloadModuleAbc(const ModuleAbcPreloadContext& context);
    std::shared_ptr<std::vector<uint8_t>> ReadModuleBuffer(
        const std::string& moduleName, std::string& modulePath, bool esmodule, bool sharePreload);
    std::shared_ptr<std::vector<uint8_t>> ReadModuleAbilityBuffer(
        const std::string& moduleName, const std::string& abilityName, std::string& modulePath, bool esmodule,
        bool sharePreload);
    bool FindBundledModulePaths(
        const std::string& moduleMark, const std::string& fileName, std::vector<std::string>& candidates);
    std::shared_ptr<std::vector<uint8_t>> ReadBundledModule(
        const std::vector<std::string>& candidates, std::string& modulePath, bool sharePreload);
    std::shared_ptr<std::vector<uint8_t>> ReadDynamicModule(const std::string& directory,
        const std::string& moduleMark, const std::string& fileName, std::string& modulePath);
    void ReleaseModuleAbc();
    std::vector<uint8_t> GetBundledAssetBuffer(const std::string& dirPath, const std::string& fileName);
    std::shared_ptr<std::vector<uint8_t>> ReadBundledAssetBuffer(
        const std::string& dirPath, const std::string& fileName, bool sharePreload);
    std::vector<uint8_t> GetPkgJsonBufferFromAppData(const std::string& moduleName);
    std::vector<uint8_t> GetPkgJsonBufferFromAssets(const std::string& moduleName);
    bool ParseSharedModulePackageName(
        const std::string& moduleName, const std::vector<uint8_t>& moduleJsonBuffer, std::string& packageName);
    bool MakeMultipleDir(const std::string& path);
    bool CopyBufferToFile(std::vector<uint8_t>& buffer, const std::string& newFile);
    bool IsDirectoryEmpty(const std::string& path) const;
    bool IsValidSourceMapModuleName(const std::string& moduleName);
    bool GetSourceMapBufferFromSandbox(const std::string& moduleName, std::string& content);
    bool GetSourceMapBufferFromBundle(const std::string& moduleName, std::string& content);
    bool ReadSourceMapFile(const std::string& sourceMapPath, std::string& content);
    bool MergeSourceMapFilesFromBundle(const std::vector<std::string>& sourceMapPaths, std::string& content);
    bool MergeSourceMapFilesFromSandbox(const std::vector<std::string>& sourceMapPaths, std::string& content);
    bool GetJsonObjectBodyRange(const std::string& jsonContent, size_t& bodyBegin, size_t& bodyEnd);
    std::string MergeSourceMapJsonParts(const std::vector<std::string>& parts);
    std::string appPath_;
    std::vector<std::string> allFilePath_;
    std::mutex allFilePathMutex_;
    std::map<std::string, Ace::RefPtr<AssetProvider>> assetProviders_;
    std::unordered_map<std::string, int32_t> versionCodes_;
    std::unordered_map<std::string, bool> moduleIsUpdates_;
    std::mutex assetProvidersMutex_;
    Ace::Platform::JniEnvironment::JavaGlobalRef assetManager_;
    std::string cacheDir_;
    std::string tempDir_;
    std::string filesDir_;
    std::string databaseDir_;
    std::string appLibDir_;
    std::string appDataLibDir_;
    std::string stubFilePath_;
    std::string arkuiXSandboxDir_;
    std::string preferenceDir_;
    std::string resourcesFilePrefixPath_;
    std::string architecture_;
    std::string bundleName_;
    bool isDynamicLibs_ = false;
    std::mutex moduleAbcMutex_;
    std::vector<std::string> moduleAbcPaths_;
    std::map<std::string, std::shared_ptr<ModuleAbcEntry>> moduleAbcEntries_;
    bool moduleAbcPreloadStarted_ = false;
    AAssetManager* packageAssets_ = nullptr;
    static std::shared_ptr<StageAssetProvider> instance_;
    static std::mutex mutex_;
};
} // namespace Platform
} // namespace AbilityRuntime
} // namespace OHOS
#endif // FOUNDATION_ACE_ADAPTER_ANDROID_STAGE_ABILITY_JAVA_JNI_STAGE_ASSET_PROVIDER_H