package net.kdt.pojavlaunch.modloaders.modpacks.models;

import androidx.annotation.NonNull;
import java.util.Arrays;

public class ModDetail extends ModItem {
    /* A cheap way to map from the front facing name to the underlying id */
    public String[] versionNames;
    public String [] mcVersionNames;
    public String[] versionUrls;
    /* SHA 1 hashes, null if a hash is unavailable */
    public String[] versionHashes;
    public String[] fileNames;
    public static class ModDependency {
        public final String projectId; public final String versionId; public final boolean required; public ModDependency(String projectId, String versionId, boolean required) { this.projectId = projectId; this.versionId = versionId; this.required = required; } }
        public String[][] mcVersionsPerVersion; public String[][] loadersPerVersion; public java.util.List<ModDependency>[] dependenciesPerVersion;
    
    public ModDetail(ModItem item, String[] versionNames, String[] mcVersionNames, String[] versionUrls, String[] hashes) {
        this(item, versionNames, mcVersionNames, versionUrls, hashes, null);
    }

    public ModDetail(ModItem item, String[] versionNames, String[] mcVersionNames, String[] versionUrls, String[] hashes, String[] fileNames) {
        super(item.apiSource, item.isModpack, item.projectType, item.id, item.title, item.description, item.imageUrl);
        this.versionNames = versionNames;
        this.mcVersionNames = mcVersionNames;
        this.versionUrls = versionUrls;
        this.versionHashes = hashes;
        this.fileNames = fileNames;

        // Add the mc version to the version model
        if (versionNames != null && mcVersionNames != null) {
            for (int i = 0; i < versionNames.length && i < mcVersionNames.length; i++) {
                if (versionNames[i] == null) versionNames[i] = "";
                if (mcVersionNames[i] != null && !versionNames[i].toLowerCase().contains(mcVersionNames[i].toLowerCase())) {
                    versionNames[i] = versionNames[i] + " (" + mcVersionNames[i] + ")";
                }
            }
        }
    }

    @NonNull
    @Override
    public String toString() {
        return "ModDetail{" +
                "versionNames=" + Arrays.toString(versionNames) +
                ", mcVersionNames=" + Arrays.toString(mcVersionNames) +
                ", versionIds=" + Arrays.toString(versionUrls) +
                ", id='" + id + '\'' +
                ", title='" + title + '\'' +
                ", description='" + description + '\'' +
                ", imageUrl='" + imageUrl + '\'' +
                ", apiSource=" + apiSource +
                ", isModpack=" + isModpack +
                ", projectType='" + projectType + '\'' +
                '}';
    }
}
