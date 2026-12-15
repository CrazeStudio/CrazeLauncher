package net.kdt.pojavlaunch.modloaders.modpacks.api;

import android.widget.Toast;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.kdt.mcgui.ProgressLayout;

import git.artdeell.mojo.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.downloader.Downloader;
import net.kdt.pojavlaunch.downloader.TaskMetadata;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.lifecycle.ContextExecutor;
import net.kdt.pojavlaunch.mirrors.DownloadMirror;
import net.kdt.pojavlaunch.modloaders.FabriclikeUtils;
import net.kdt.pojavlaunch.modloaders.ForgelikeUtils;
import net.kdt.pojavlaunch.modloaders.Lwjgl3ifyUtils;
import net.kdt.pojavlaunch.modloaders.modpacks.api.modloader.FabriclikeLoaderInstaller;
import net.kdt.pojavlaunch.modloaders.modpacks.api.modloader.ForgelikeLoaderInstaller;
import net.kdt.pojavlaunch.modloaders.modpacks.api.modloader.LoaderInstaller;
import net.kdt.pojavlaunch.modloaders.modpacks.api.modloader.Lwjgl3ifyLoaderInstaller;
import net.kdt.pojavlaunch.modloaders.modpacks.models.Constants;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModDetail;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModItem;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModrinthIndex;
import net.kdt.pojavlaunch.modloaders.modpacks.models.SearchFilters;
import net.kdt.pojavlaunch.modloaders.modpacks.models.SearchResult;
import net.kdt.pojavlaunch.progresskeeper.DownloaderProgressWrapper;
import net.kdt.pojavlaunch.utils.DownloadUtils;
import net.kdt.pojavlaunch.utils.FileUtils;
import net.kdt.pojavlaunch.utils.ZipUtils;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipFile;

public class ModrinthApi implements ModpackApi{
    private final ApiHandler mApiHandler;
    public ModrinthApi(){
        mApiHandler = new ApiHandler("https://api.modrinth.com/v2");
    }

    @Override
    public SearchResult searchMod(SearchFilters searchFilters, SearchResult previousPageResult) {
        ModrinthSearchResult modrinthSearchResult = (ModrinthSearchResult) previousPageResult;

        // Fixes an issue where the offset being equal or greater than total_hits is ignored
        if (modrinthSearchResult != null && modrinthSearchResult.previousOffset >= modrinthSearchResult.totalResultCount) {
            ModrinthSearchResult emptyResult = new ModrinthSearchResult();
            emptyResult.results = new ModItem[0];
            emptyResult.totalResultCount = modrinthSearchResult.totalResultCount;
            emptyResult.previousOffset = modrinthSearchResult.previousOffset;
            return emptyResult;
        }

        // Build the facets filters
        HashMap<String, Object> params = new HashMap<>();
        StringBuilder facetString = new StringBuilder();
        facetString.append("[");
        String pType = searchFilters.projectType != null ? searchFilters.projectType : (searchFilters.isModpack ? "modpack" : "mod");
        if ("world".equals(pType) || "map".equals(pType)) {
            facetString.append("[\"project_type:modpack\",\"project_type:datapack\"]");
        } else {
            facetString.append(String.format("[\"project_type:%s\"]", pType));
        }
        if(searchFilters.mcVersion != null && !searchFilters.mcVersion.isEmpty())
            facetString.append(String.format(",[\"versions:%s\"]", searchFilters.mcVersion));
        if (searchFilters.modLoader != null && !searchFilters.modLoader.isEmpty() && ("mod".equals(pType) || "modpack".equals(pType)))
                facetString.append(String.format(",[\"categories:%s\"]", searchFilters.modLoader.toLowerCase(Locale.ROOT)));
        facetString.append("]");
        params.put("facets", facetString.toString());
        params.put("query", searchFilters.name);
        params.put("limit", 50);
        params.put("index", "relevance");
        if(modrinthSearchResult != null)
            params.put("offset", modrinthSearchResult.previousOffset);

        JsonObject response = mApiHandler.get("search", params, JsonObject.class);
        if(response == null) return null;
        JsonArray responseHits = response.getAsJsonArray("hits");
        if(responseHits == null) return null;

        ModItem[] items = new ModItem[responseHits.size()];
        for(int i=0; i<responseHits.size(); ++i){
            JsonObject hit = responseHits.get(i).getAsJsonObject();
            String hitType = hit.has("project_type") && !hit.get("project_type").isJsonNull() ? hit.get("project_type").getAsString() : pType;
            items[i] = new ModItem(
                    Constants.SOURCE_MODRINTH,
                    "modpack".equals(hitType),
                    hitType,
                    hit.get("project_id").getAsString(),
                    hit.get("title").getAsString(),
                    hit.get("description").getAsString(),
                    hit.has("icon_url") && !hit.get("icon_url").isJsonNull() ? hit.get("icon_url").getAsString() : null
            );
        }
        if(modrinthSearchResult == null) modrinthSearchResult = new ModrinthSearchResult();
        modrinthSearchResult.previousOffset += responseHits.size();
        modrinthSearchResult.results = items;
        modrinthSearchResult.totalResultCount = response.get("total_hits").getAsInt();
        return modrinthSearchResult;
    }

    @Override
    public ModDetail getModDetails(ModItem item) {
        // Changelogs make the version list several times larger and are never shown, so skip them.
        HashMap<String, Object> versionQuery = new HashMap<>();
        versionQuery.put("include_changelog", "false");
        JsonArray response = mApiHandler.get(String.format("project/%s/version", item.id), versionQuery, JsonArray.class);
        if(response == null) return null;
        int responseSize = response.size();
        String[] names = new String[response.size()];
        String[] mcNames = new String[response.size()];
        String[] urls = new String[response.size()];
        String[] hashes = new String[response.size()];
        String[] fileNames = new String[response.size()];
        String[][] allMcVersions = new String[responseSize][];
        String[][] allLoaders = new String[responseSize][];
        @SuppressWarnings("unchecked")
            List<ModDetail.ModDependency>[] allDeps = new List[responseSize];

        for (int i=0; i<response.size(); ++i) {
            JsonObject version = response.get(i).getAsJsonObject();
            names[i] = version.get("name").getAsString();
            JsonArray gv = version.getAsJsonArray("game_versions");
            if (gv != null && gv.size() > 0) {
                allMcVersions[i] = new String[gv.size()];
                for (int j = 0; j < gv.size(); j++) allMcVersions[i][j] = gv.get(j).getAsString();
                mcNames[i] = gv.size() == 1 ? allMcVersions[i][0] : (allMcVersions[i][0] + "\u2013" + allMcVersions[i][gv.size() - 1]);
                } else { allMcVersions[i] = new String[0]; mcNames[i] = ""; }
            JsonArray loaders = version.getAsJsonArray("loaders");
            if (loaders != null && loaders.size() > 0) {
                allLoaders[i] = new String[loaders.size()];
                for (int j = 0; j < loaders.size(); j++) allLoaders[i][j] = loaders.get(j).getAsString();
                } else { allLoaders[i] = new String[0]; }
            JsonArray files = version.getAsJsonArray("files");
            if (files != null && files.size() > 0) {
                JsonObject fileObj = files.get(0).getAsJsonObject();
                for (int j = 0; j < files.size(); j++) {
                    JsonObject f = files.get(j).getAsJsonObject();
                    if (f.has("primary") && f.get("primary").getAsBoolean()) { fileObj = f; break; }
                }
                urls[i] = fileObj.get("url").getAsString();
                if (fileObj.has("filename") && !fileObj.get("filename").isJsonNull()) {
                    fileNames[i] = fileObj.get("filename").getAsString();
                }
                JsonObject hashesMap = fileObj.has("hashes") && !fileObj.get("hashes").isJsonNull() ? fileObj.get("hashes").getAsJsonObject() : null;
                if (hashesMap != null && hashesMap.has("sha1") && !hashesMap.get("sha1").isJsonNull()) {
                    hashes[i] = hashesMap.get("sha1").getAsString();
                } else {
                    hashes[i] = null;
                }
            } else {
                urls[i] = null;
                hashes[i] = null;
            }
            allDeps[i] = new ArrayList<>(); JsonArray deps = version.has("dependencies") && !version.get("dependencies").isJsonNull() ? version.getAsJsonArray("dependencies") : null;
            if (deps != null) for (int j = 0; j < deps.size(); j++) { JsonObject dep = deps.get(j).getAsJsonObject(); boolean isRequired = dep.has("dependency_type") && !dep.get("dependency_type").isJsonNull() && "required".equals(dep.get("dependency_type").getAsString()); String projectId = dep.has("project_id") && !dep.get("project_id").isJsonNull() ? dep.get("project_id").getAsString() : null; String versionId = dep.has("version_id") && !dep.get("version_id").isJsonNull() ? dep.get("version_id").getAsString() : null; allDeps[i].add(new ModDetail.ModDependency(projectId, versionId, isRequired)); }
        }

        ModDetail detail = new ModDetail(item, names, mcNames, urls, hashes, fileNames); detail.mcVersionsPerVersion = allMcVersions; detail.loadersPerVersion = allLoaders; detail.dependenciesPerVersion = allDeps; return detail;
    }
    @Override public String getModTitle(String projectId) { if (projectId == null) return null; try { JsonObject project = mApiHandler.get(String.format("project/%s", projectId), JsonObject.class); if (project != null && project.has("title") && !project.get("title").isJsonNull()) return project.get("title").getAsString(); } catch (Exception ignored) {} return projectId; }
    @Override
    public LoaderInstaller installModpack(ModDetail modDetail, int selectedVersion) throws IOException{
        if ("modpack".equals(modDetail.projectType)) {
            return ModpackInstaller.downloadModpack(modDetail, selectedVersion, this::installMrpack);
        }

        // Handle standalone content (mods, shaderpacks, resourcepacks)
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
            android.util.Log.e("ModrinthApi", "Failed to unpack world zip", e);
        }
    }

    public LoaderInstaller installLocalModpack(String modpackName, File modpackFile, String icon) throws IOException {
        return ModpackInstaller.installModpack(modpackName, modpackName, modpackFile, icon, this::installMrpack);
    }

    private static LoaderInstaller createInfo(ModrinthIndex modrinthIndex, File installDestination) throws IOException {
        if(modrinthIndex == null) return null;
        Map<String, String> dependencies = modrinthIndex.dependencies;
        String mcVersion = dependencies.get("minecraft");
        if(mcVersion == null) return null;
        String modLoaderVersion;
        if((modLoaderVersion = dependencies.get("forge")) != null) {
            return new ForgelikeLoaderInstaller(ForgelikeUtils.FORGE_UTILS, mcVersion, modLoaderVersion);
        } else if((modLoaderVersion = dependencies.get("fabric-loader")) != null) {
            return new FabriclikeLoaderInstaller(FabriclikeUtils.FABRIC_UTILS, mcVersion, modLoaderVersion);
        } else if((modLoaderVersion = dependencies.get("quilt-loader")) != null) {
            return new FabriclikeLoaderInstaller(FabriclikeUtils.QUILT_UTILS, mcVersion, modLoaderVersion);
        } else if((modLoaderVersion = dependencies.get("neoforge")) != null) {
            return new ForgelikeLoaderInstaller(ForgelikeUtils.NEOFORGE_UTILS, mcVersion, modLoaderVersion);
        } else if(dependencies.size() == 1) {
            // "Vanilla" pack. Possibly GT:NH, let's try to detect lwjgl3ify
            File lwjgl3ifyJar = Lwjgl3ifyUtils.detectLwjgl3ifyJar(installDestination);
            if(lwjgl3ifyJar != null) return new Lwjgl3ifyLoaderInstaller(lwjgl3ifyJar);
        }

        return null;
    }

    private LoaderInstaller installMrpack(File mrpackFile, File instanceDestination) throws IOException {
        try (ZipFile modpackZipFile = new ZipFile(mrpackFile)){
            ModrinthIndex modrinthIndex = Tools.GLOBAL_GSON.fromJson(
                    Tools.read(ZipUtils.getEntryStream(modpackZipFile, "modrinth.index.json")),
                    ModrinthIndex.class);
            try {
                new ModrinthDownloader().startDownloads(modrinthIndex.files, instanceDestination);
            }catch (InterruptedException e) {
                throw new IOException("NIY: InterruptedException", e);
            }
            ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.modpack_download_applying_overrides, 1, 2);
            ZipUtils.zipExtract(modpackZipFile, "overrides/", instanceDestination);
            ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 50, R.string.modpack_download_applying_overrides, 2, 2);
            ZipUtils.zipExtract(modpackZipFile, "client-overrides/", instanceDestination);
            return createInfo(modrinthIndex, instanceDestination);
        }
    }

    class ModrinthSearchResult extends SearchResult {
        int previousOffset;
    }

    static class ModrinthDownloader extends Downloader {
        public ModrinthDownloader() {
            super(ProgressLayout.INSTALL_MODPACK);
        }

        protected void startDownloads(ModrinthIndex.ModrinthIndexFile[] indexFiles, File instanceDestination) throws IOException, InterruptedException {
            String absoluteInstancePath = instanceDestination.getAbsolutePath();
            ArrayList<TaskMetadata> taskMetadatas = new ArrayList<>(indexFiles.length);
            for(ModrinthIndex.ModrinthIndexFile file : indexFiles) {
                File targetPath = new File(instanceDestination, file.path);
                if(!targetPath.getAbsolutePath().startsWith(absoluteInstancePath)) throw new IOException("Bad path!");
                FileUtils.ensureParentDirectory(targetPath);
                taskMetadatas.add(new TaskMetadata(
                        targetPath, new URL(file.downloads[0]), // TODO source selection
                        file.fileSize, file.hashes.sha1,
                        DownloadMirror.DOWNLOAD_CLASS_NONE
                ));
            }
            runDownloads(taskMetadatas);
        }
    }
}
