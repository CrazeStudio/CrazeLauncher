package net.kdt.pojavlaunch.modloaders.modpacks.api;

import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.kdt.mcgui.ProgressLayout;

import git.artdeell.mojo.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.downloader.AcquireableTaskMetadata;
import net.kdt.pojavlaunch.downloader.Downloader;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.lifecycle.ContextExecutor;
import net.kdt.pojavlaunch.mirrors.DownloadMirror;
import net.kdt.pojavlaunch.modloaders.FabriclikeUtils;
import net.kdt.pojavlaunch.modloaders.ForgelikeUtils;
import net.kdt.pojavlaunch.modloaders.modpacks.api.modloader.FabriclikeLoaderInstaller;
import net.kdt.pojavlaunch.modloaders.modpacks.api.modloader.ForgelikeLoaderInstaller;
import net.kdt.pojavlaunch.modloaders.modpacks.api.modloader.LoaderInstaller;
import net.kdt.pojavlaunch.modloaders.modpacks.models.Constants;
import net.kdt.pojavlaunch.modloaders.modpacks.models.CurseManifest;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModDetail;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModItem;
import net.kdt.pojavlaunch.modloaders.modpacks.models.SearchFilters;
import net.kdt.pojavlaunch.modloaders.modpacks.models.SearchResult;
import net.kdt.pojavlaunch.progresskeeper.DownloaderProgressWrapper;
import net.kdt.pojavlaunch.utils.DownloadUtils;
import net.kdt.pojavlaunch.utils.FileUtils;
import net.kdt.pojavlaunch.utils.GsonJsonUtils;
import net.kdt.pojavlaunch.utils.ZipUtils;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

public class CurseforgeApi implements ModpackApi{
    private static final Pattern sMcVersionPattern = Pattern.compile("([0-9]+)\\.([0-9]+)\\.?([0-9]+)?");
    private static final int ALGO_SHA_1 = 1;
    // Stolen from
    // https://github.com/AnzhiZhang/CurseForgeModpackDownloader/blob/6cb3f428459f0cc8f444d16e54aea4cd1186fd7b/utils/requester.py#L93
    private static final int CURSEFORGE_MC_GAME_ID = 432;
    private static final int CURSEFORGE_MODPACK_CLASS_ID = 4471;
    // https://api.curseforge.com/v1/categories?gameId=432 and search for "Mods" (case-sensitive)
    private static final int CURSEFORGE_MOD_CLASS_ID = 6;
    private static final int CURSEFORGE_SORT_RELEVANCY = 1;
    private static final int CURSEFORGE_PAGINATION_SIZE = 50;
    private static final int CURSEFORGE_PAGINATION_END_REACHED = -1;
    private static final int CURSEFORGE_PAGINATION_ERROR = -2;

    public static final String DEFAULT_CURSEFORGE_API_KEY = "$2a$10$bL4bIL5pUWqfcO7KQtnMReakwtfHbNKh6v1uTpKlzhwoueEJQnPnm";

    private final ApiHandler mApiHandler;
    public CurseforgeApi(String apiKey) {
        if (apiKey == null || apiKey.isEmpty() || "DUMMY".equalsIgnoreCase(apiKey)) {
            apiKey = DEFAULT_CURSEFORGE_API_KEY;
        }
        mApiHandler = new ApiHandler("https://api.curseforge.com/v1", apiKey);
    }

    private static int getCurseforgeClassId(String projectType, boolean isModpack) {
        if (isModpack || "modpack".equals(projectType)) return CURSEFORGE_MODPACK_CLASS_ID;
        if ("resourcepack".equals(projectType)) return 12;
        if ("shader".equals(projectType)) return 6552;
        if ("world".equals(projectType) || "map".equals(projectType)) return 17;
        return CURSEFORGE_MOD_CLASS_ID;
    }

    @Override
    public SearchResult searchMod(SearchFilters searchFilters, SearchResult previousPageResult) {
        CurseforgeSearchResult curseforgeSearchResult = (CurseforgeSearchResult) previousPageResult;

        HashMap<String, Object> params = new HashMap<>();
        params.put("gameId", CURSEFORGE_MC_GAME_ID);
        params.put("classId", getCurseforgeClassId(searchFilters.projectType, searchFilters.isModpack));
        if (searchFilters.name != null && !searchFilters.name.trim().isEmpty()) {
            params.put("searchFilter", searchFilters.name.trim());
        }
        params.put("sortField", CURSEFORGE_SORT_RELEVANCY);
        params.put("sortOrder", "desc");
        params.put("pageSize", CURSEFORGE_PAGINATION_SIZE);
        if (searchFilters.mcVersion != null && !searchFilters.mcVersion.trim().isEmpty()) {
            params.put("gameVersion", searchFilters.mcVersion.trim());
        }
        params.put("index", curseforgeSearchResult != null ? curseforgeSearchResult.previousOffset : 0);
        if (searchFilters.modLoader != null && !searchFilters.modLoader.trim().isEmpty()) {
            Integer loaderId = null;
            switch (searchFilters.modLoader.trim().toLowerCase()) {
                case "forge":
                    loaderId = 1;
                    break;
                case "fabric":
                    loaderId = 4;
                    break;
                case "quilt":
                    loaderId = 5;
                    break;
                case "neoforge":
                    loaderId = 6;
                    break;
            }
            if (loaderId != null) {
                params.put("modLoaderType", loaderId);
            }
        }

        JsonObject response = mApiHandler.get("mods/search", params, JsonObject.class);
        if(response == null) return null;
        JsonArray dataArray = response.getAsJsonArray("data");
        if(dataArray == null) return null;
        JsonObject paginationInfo = response.getAsJsonObject("pagination");
        ArrayList<ModItem> modItemList = new ArrayList<>(dataArray.size());
        String pType = searchFilters.projectType != null ? searchFilters.projectType : (searchFilters.isModpack ? "modpack" : "mod");
        for(int i = 0; i < dataArray.size(); i++) {
            JsonObject dataElement = dataArray.get(i).getAsJsonObject();
            JsonElement allowModDistribution = dataElement.get("allowModDistribution");
            // Gson automatically casts null to false, which leans to issues
            // So, only check the distribution flag if it is non-null
            if(!allowModDistribution.isJsonNull() && !allowModDistribution.getAsBoolean()) {
                Log.i("CurseforgeApi", "Skipping modpack "+dataElement.get("name").getAsString() + " because curseforge sucks");
                continue;
            }
            ModItem modItem = new ModItem(Constants.SOURCE_CURSEFORGE,
                    "modpack".equals(pType),
                    pType,
                    dataElement.get("id").getAsString(),
                    dataElement.get("name").getAsString(),
                    dataElement.get("summary").getAsString(),
                    dataElement.has("logo") && !dataElement.get("logo").isJsonNull() && dataElement.getAsJsonObject("logo").has("thumbnailUrl") && !dataElement.getAsJsonObject("logo").get("thumbnailUrl").isJsonNull() ? dataElement.getAsJsonObject("logo").get("thumbnailUrl").getAsString() : null);
            modItemList.add(modItem);
        }
        if(curseforgeSearchResult == null) curseforgeSearchResult = new CurseforgeSearchResult();
        curseforgeSearchResult.results = modItemList.toArray(new ModItem[0]);
        curseforgeSearchResult.totalResultCount = paginationInfo.get("totalCount").getAsInt();
        curseforgeSearchResult.previousOffset += dataArray.size();
        return curseforgeSearchResult;

    }

    @Override
    public ModDetail getModDetails(ModItem item) {
        ArrayList<JsonObject> allModDetails = new ArrayList<>();
        int index = 0;
        while(index != CURSEFORGE_PAGINATION_END_REACHED &&
                index != CURSEFORGE_PAGINATION_ERROR) {
            index = getPaginatedDetails(allModDetails, index, item.id);
        }
        if(index == CURSEFORGE_PAGINATION_ERROR) return null;
        int length = allModDetails.size();
        String[] versionNames = new String[length];
        String[] mcVersionNames = new String[length];
        String[] versionUrls = new String[length];
        String[] hashes = new String[length];
        String[] fileNames = new String[length];
        String[][] allMcVersions = new String[length][];
        String[][] allLoaders = new String[length][];
        @SuppressWarnings("unchecked")
        List<ModDetail.ModDependency>[] allDeps = new List[length];
        for(int i = 0; i < allModDetails.size(); i++) {
            JsonObject modDetail = allModDetails.get(i);
            versionNames[i] = modDetail.has("displayName") && !modDetail.get("displayName").isJsonNull()
                    ? modDetail.get("displayName").getAsString()
                    : "Version " + i;

            if (modDetail.has("fileName") && !modDetail.get("fileName").isJsonNull()) {
                fileNames[i] = modDetail.get("fileName").getAsString();
            }

            JsonElement downloadUrl = modDetail.get("downloadUrl");
            if (downloadUrl != null && !downloadUrl.isJsonNull() && !downloadUrl.getAsString().isEmpty()) {
                versionUrls[i] = downloadUrl.getAsString();
            } else {
                try {
                    versionUrls[i] = getDownloadUrl(modDetail);
                } catch (Exception e) {
                    long fileId = modDetail.has("id") ? modDetail.get("id").getAsLong() : 0;
                    String fName = fileNames[i] != null ? fileNames[i] : "mod.jar";
                    versionUrls[i] = String.format("https://edge.forgecdn.net/files/%s/%s/%s", fileId / 1000, fileId % 1000, fName);
                }
            }

            List<String> mcList = new ArrayList<>();
            List<String> loaderList = new ArrayList<>();
            JsonArray gameVersions = GsonJsonUtils.getJsonArraySafe(modDetail, "gameVersions");
            if (gameVersions != null) {
                for (JsonElement jsonElement : gameVersions) {
                    if (jsonElement == null || jsonElement.isJsonNull()) continue;
                    String gameVersion = jsonElement.getAsString();
                    if (sMcVersionPattern.matcher(gameVersion).matches()) {
                        mcList.add(gameVersion);
                        if (mcVersionNames[i] == null) {
                            mcVersionNames[i] = gameVersion;
                        }
                    } else if ("Forge".equalsIgnoreCase(gameVersion)) {
                        if (!loaderList.contains("Forge")) loaderList.add("Forge");
                    } else if ("Fabric".equalsIgnoreCase(gameVersion)) {
                        if (!loaderList.contains("Fabric")) loaderList.add("Fabric");
                    } else if ("NeoForge".equalsIgnoreCase(gameVersion)) {
                        if (!loaderList.contains("NeoForge")) loaderList.add("NeoForge");
                    } else if ("Quilt".equalsIgnoreCase(gameVersion)) {
                        if (!loaderList.contains("Quilt")) loaderList.add("Quilt");
                    }
                }
            }
            allMcVersions[i] = mcList.toArray(new String[0]);
            allLoaders[i] = loaderList.toArray(new String[0]);

            List<ModDetail.ModDependency> depList = new ArrayList<>();
            JsonArray dependencies = GsonJsonUtils.getJsonArraySafe(modDetail, "dependencies");
            if (dependencies != null) {
                for (JsonElement depEl : dependencies) {
                    if (depEl == null || !depEl.isJsonObject()) continue;
                    JsonObject depObj = depEl.getAsJsonObject();
                    if (depObj.has("relationType") && !depObj.get("relationType").isJsonNull()
                            && depObj.get("relationType").getAsInt() == 3
                            && depObj.has("modId") && !depObj.get("modId").isJsonNull()) {
                        long modId = depObj.get("modId").getAsLong();
                        depList.add(new ModDetail.ModDependency(String.valueOf(modId), null, true));
                    }
                }
            }
            allDeps[i] = depList;

            hashes[i] = getSha1FromModData(modDetail);
        }
        ModDetail detail = new ModDetail(item, versionNames, mcVersionNames, versionUrls, hashes, fileNames);
        detail.mcVersionsPerVersion = allMcVersions;
        detail.loadersPerVersion = allLoaders;
        detail.dependenciesPerVersion = allDeps;
        return detail;
    }
    @Override
    public String getModTitle(String projectId) {
        if (projectId == null) return null;
        try {
            JsonObject response = mApiHandler.get(String.format("mods/%s", projectId), JsonObject.class);
            if (response != null && response.has("data") && !response.get("data").isJsonNull()) {
                JsonObject data = response.getAsJsonObject("data");
                if (data.has("name") && !data.get("name").isJsonNull()) {
                    return data.get("name").getAsString();
                }
            }
        } catch (Exception ignored) {}
        return projectId;
    }

    @Override
    public LoaderInstaller installModpack(ModDetail modDetail, int selectedVersion) throws IOException{
        if (modDetail.isModpack || "modpack".equals(modDetail.projectType)) {
            return ModpackInstaller.downloadModpack(modDetail, selectedVersion, this::installCurseforgeZip);
        }

        downloadAndInstallStandaloneContent(modDetail, selectedVersion);
        return null;
    }

    private void downloadAndInstallStandaloneContent(ModDetail modDetail, int selectedVersion) throws IOException {
        Instance instance = Instances.loadSelectedInstance();
        File gameDir = instance != null ? instance.getGameDirectory() : Instances.SHARED_DATA_DIRECTORY;

        File targetFolder;
        String type = modDetail.projectType;
        boolean isWorld = "world".equals(type) || "map".equals(type);
        if ("shader".equals(type)) {
            targetFolder = new File(gameDir, "shaderpacks");
        } else if ("resourcepack".equals(type)) {
            targetFolder = new File(gameDir, "resourcepacks");
        } else if (isWorld) {
            targetFolder = new File(gameDir, "saves");
        } else {
            targetFolder = new File(gameDir, "mods");
        }
        FileUtils.ensureDirectory(targetFolder);

        if (selectedVersion < 0 || modDetail.versionUrls == null || selectedVersion >= modDetail.versionUrls.length) {
            throw new IOException("Invalid version selected");
        }

        String fileName = null;
        if (modDetail.fileNames != null && selectedVersion < modDetail.fileNames.length && modDetail.fileNames[selectedVersion] != null) {
            fileName = modDetail.fileNames[selectedVersion];
        }
        if (fileName == null || fileName.isEmpty()) {
            String url = modDetail.versionUrls[selectedVersion];
            if (url != null && url.contains("/")) {
                fileName = url.substring(url.lastIndexOf('/') + 1);
            } else {
                fileName = FileUtils.escapeFileName(modDetail.title + (isWorld ? ".zip" : ".jar"));
            }
        }

        File destinationFile = new File(targetFolder, fileName);
        String versionUrl = modDetail.versionUrls[selectedVersion];
        String versionHash = modDetail.versionHashes != null && selectedVersion < modDetail.versionHashes.length ? modDetail.versionHashes[selectedVersion] : null;

        byte[] downloadBuffer = new byte[8192];
        try {
            DownloadUtils.ensureSha1(destinationFile, versionHash, () -> {
                DownloadUtils.downloadFileMonitored(versionUrl, destinationFile, downloadBuffer,
                        new DownloaderProgressWrapper(R.string.modpack_download_downloading_metadata,
                                ProgressLayout.INSTALL_MODPACK
                        )
                );
                return null;
            });
            if (isWorld && (fileName.endsWith(".zip") || fileName.endsWith(".mcworld"))) {
                unpackWorldZip(destinationFile, targetFolder, modDetail.title);
            }
            final String finalFileName = fileName;
            ContextExecutor.executeActivity(activity ->
                    Toast.makeText(activity, (isWorld ? "World installed: " : "Installed ") + finalFileName, Toast.LENGTH_SHORT).show()
            );
        } catch (Exception e) {
            destinationFile.delete();
            throw new IOException("Failed to download " + fileName, e);
        } finally {
            ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
        }
    }

    private void unpackWorldZip(File zipFile, File savesFolder, String worldName) {
        try (ZipFile zip = new ZipFile(zipFile)) {
            boolean hasTopLevelLevelDat = false;
            java.util.Enumeration<? extends java.util.zip.ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                java.util.zip.ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if ("level.dat".equals(name) || name.endsWith("/level.dat")) {
                    if ("level.dat".equals(name)) {
                        hasTopLevelLevelDat = true;
                    }
                    break;
                }
            }
            File dest = hasTopLevelLevelDat ? new File(savesFolder, FileUtils.escapeFileName(worldName)) : savesFolder;
            FileUtils.ensureDirectory(dest);
            ZipUtils.zipExtract(zip, "", dest);
            zipFile.delete();
        } catch (Exception e) {
            Log.e("CurseforgeApi", "Failed to unpack world zip", e);
        }
    }

    public LoaderInstaller installLocalModpack(String modpackName, File modpackFile, String icon) throws IOException {
        return ModpackInstaller.installModpack(modpackName, modpackName, modpackFile, icon, this::installCurseforgeZip);
    }

    private int getPaginatedDetails(ArrayList<JsonObject> objectList, int index, String modId) {
        HashMap<String, Object> params = new HashMap<>();
        params.put("index", index);
        params.put("pageSize", CURSEFORGE_PAGINATION_SIZE);

        JsonObject response = mApiHandler.get("mods/"+modId+"/files", params, JsonObject.class);
        JsonArray data = GsonJsonUtils.getJsonArraySafe(response, "data");
        Log.i("CurseforgeApi", "data...");
        if(data == null) return CURSEFORGE_PAGINATION_ERROR;
        Log.i("CurseforgeApi", "filtering...");
        for(int i = 0; i < data.size(); i++) {
            JsonObject fileInfo = data.get(i).getAsJsonObject();
            if(fileInfo.get("isServerPack").getAsBoolean()) continue;
            objectList.add(fileInfo);
        }
        Log.i("CurseforgeApi", "pag_end");
        if(data.size() < CURSEFORGE_PAGINATION_SIZE) {
            return CURSEFORGE_PAGINATION_END_REACHED; // we read the remainder! yay!
        }
        return index + data.size();
    }

    private LoaderInstaller installCurseforgeZip(File zipFile, File instanceDestination) throws IOException {
        try (ZipFile modpackZipFile = new ZipFile(zipFile)){
            CurseManifest curseManifest = Tools.GLOBAL_GSON.fromJson(
                    Tools.read(ZipUtils.getEntryStream(modpackZipFile, "manifest.json")),
                    CurseManifest.class);
            if(!verifyManifest(curseManifest)) {
                Log.i("CurseforgeApi","manifest verification failed");
                return null;
            }
            try {
                new CurseDownloader().start(curseManifest, instanceDestination);
            }catch (InterruptedException e) {
                throw new IOException("NIY: InterruptedException", e);
            }
            String overridesDir = "overrides";
            if(curseManifest.overrides != null) overridesDir = curseManifest.overrides;
            ZipUtils.zipExtract(modpackZipFile, overridesDir, instanceDestination);
            return createInfo(curseManifest.minecraft);
        }
    }

    private LoaderInstaller createInfo(CurseManifest.CurseMinecraft minecraft) {
        CurseManifest.CurseModLoader primaryModLoader = null;
        for(CurseManifest.CurseModLoader modLoader : minecraft.modLoaders) {
            if(modLoader.primary) {
                primaryModLoader = modLoader;
                break;
            }
        }
        if(primaryModLoader == null) primaryModLoader = minecraft.modLoaders[0];
        String modLoaderId = primaryModLoader.id;
        int dashIndex = modLoaderId.indexOf('-');
        String modLoaderName = modLoaderId.substring(0, dashIndex);
        String modLoaderVersion = modLoaderId.substring(dashIndex+1);
        Log.i("CurseforgeApi", modLoaderId + " " + modLoaderName + " "+modLoaderVersion);
        LoaderInstaller loaderInstaller;
        switch (modLoaderName) {
            case "forge":
                return new ForgelikeLoaderInstaller(ForgelikeUtils.FORGE_UTILS, minecraft.version, modLoaderVersion);
            case "fabric":
                return new FabriclikeLoaderInstaller(FabriclikeUtils.FABRIC_UTILS, minecraft.version, modLoaderVersion);
            case "neoforge":
                return new ForgelikeLoaderInstaller(ForgelikeUtils.NEOFORGE_UTILS, minecraft.version, modLoaderVersion);
            default:
                return null;
            //TODO: Quilt is also Forge? How does that work?
        }
    }

    private String getDownloadUrl(JsonObject fileMetadata) throws IOException {
        if(fileMetadata.get("modId").isJsonNull() || fileMetadata.get("id").isJsonNull()) throw new IOException("Bad metadata schema!");
        long projectID = fileMetadata.get("modId").getAsLong();
        long fileID = fileMetadata.get("id").getAsLong();

        // First try the official api endpoint
        JsonObject response = mApiHandler.get("mods/"+projectID+"/files/"+fileID+"/download-url", JsonObject.class);
        if (response != null && !response.get("data").isJsonNull())
            return response.get("data").getAsString();

        // Otherwise, fallback to building an edge link
        return String.format("https://edge.forgecdn.net/files/%s/%s/%s", fileID/1000, fileID % 1000, fileMetadata.get("fileName").getAsString());
    }

    private void checkRequiredFileFields(JsonObject fileMetadata) throws IOException {
        if(fileMetadata == null || fileMetadata.isJsonNull()) throw new IOException("File metadata is null!");
        boolean hasProjectId = fileMetadata.has("modId");
        boolean hasFileId = fileMetadata.has("id");
        boolean hasLength = fileMetadata.has("fileLength");
        if(!hasProjectId || !hasFileId || !hasLength) {
            StringBuilder builder = new StringBuilder().append("File metadata is mising the following fields:");
            if(!hasProjectId) builder.append(" modId");
            if(!hasFileId) builder.append(" id");
            if(!hasLength) builder.append(" fileLength");
            throw new IOException(builder.toString());
        }
    }

    private @Nullable JsonObject getFile(long projectID, long fileID) {
        JsonObject response = mApiHandler.get("mods/"+projectID+"/files/"+fileID, JsonObject.class);
        return GsonJsonUtils.getJsonObjectSafe(response, "data");
    }

    private String getSha1FromModData(@NonNull JsonObject object) {
        JsonArray hashes = GsonJsonUtils.getJsonArraySafe(object, "hashes");
        if(hashes == null) return null;
        for (JsonElement jsonElement : hashes) {
            // The sha1 = 1; md5 = 2;
            JsonObject jsonObject = GsonJsonUtils.getJsonObjectSafe(jsonElement);
            if(GsonJsonUtils.getIntSafe(
                    jsonObject,
                    "algo",
                    -1) == ALGO_SHA_1) {
                return GsonJsonUtils.getStringSafe(jsonObject, "value");
            }
        }
        return null;
    }

    private boolean verifyManifest(CurseManifest manifest) {
        if(!"minecraftModpack".equals(manifest.manifestType)) return false;
        if(manifest.manifestVersion != 1) return false;
        if(manifest.minecraft == null) return false;
        if(manifest.minecraft.version == null) return false;
        if(manifest.minecraft.modLoaders == null) return false;
        return manifest.minecraft.modLoaders.length >= 1;
    }

    static class CurseforgeSearchResult extends SearchResult {
        int previousOffset;
    }

    class CurseDownloader extends Downloader {

        public CurseDownloader() {
            super(ProgressLayout.INSTALL_MODPACK);
        }

        public void start(CurseManifest curseManifest, File instanceDestination) throws IOException, InterruptedException {
            ArrayList<AcquireableTaskMetadata> taskMetadatas = new ArrayList<>(curseManifest.files.length);
            for(final CurseManifest.CurseFile file : curseManifest.files) {
                taskMetadatas.add(new CurseTaskMetadata(file, instanceDestination));
            }
            runDownloads(taskMetadatas);
        }
    }

    class CurseTaskMetadata extends AcquireableTaskMetadata {
        private final CurseManifest.CurseFile mFile;
        private final File mInstanceDestination;

        public CurseTaskMetadata(CurseManifest.CurseFile mFile, File mInstanceDestination) {
            super(DownloadMirror.DOWNLOAD_CLASS_METADATA);
            this.mFile = mFile;
            this.mInstanceDestination = mInstanceDestination;
        }

        @Override
        public void acquireMetadata() throws IOException {
            JsonObject fileMetadata = getFile(mFile.projectID, mFile.fileID);
            checkRequiredFileFields(fileMetadata);
            String url = getDownloadUrl(fileMetadata);
            this.url = new URL(url);
            this.path = new File(mInstanceDestination, "mods/"+ URLDecoder.decode(FileUtils.getFileName(url),"UTF-8"));
            FileUtils.ensureParentDirectorySilently(this.path);
            this.sha1Hash = getSha1FromModData(fileMetadata);
            this.size = fileMetadata.get("fileLength").getAsLong();
        }
    }
}
