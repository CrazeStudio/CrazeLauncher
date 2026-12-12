package net.kdt.pojavlaunch.modloaders.modpacks;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModDetail;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Works out which published versions of a mod / resource pack / shader fit the instance the user
 * currently has selected (Minecraft version + mod loader). Works on the data both Modrinth and
 * CurseForge already give us (game versions and loaders per version), so it is source agnostic.
 */
public final class ModCompat {
    private ModCompat() {}

    /** Nothing to judge (modpacks, worlds, no instance). */
    public static final int LEVEL_UNKNOWN = -1;
    public static final int LEVEL_NONE = 0;
    public static final int LEVEL_PARTIAL = 1;
    public static final int LEVEL_GOOD = 2;
    public static final int LEVEL_BEST = 3;

    public static final int TYPE_ALPHA = 0;
    public static final int TYPE_BETA = 1;
    public static final int TYPE_RELEASE = 2;

    private static final Pattern MC_LINE = Pattern.compile("^(\\d+)\\.(\\d+)");
    private static final Pattern ALPHA = Pattern.compile("(?<![a-z])alpha(?![a-z])", Pattern.CASE_INSENSITIVE);
    private static final Pattern BETA = Pattern.compile("(?<![a-z])(beta|rc|pre|snapshot)(?![a-z])", Pattern.CASE_INSENSITIVE);

    /** What the selected instance runs. */
    public static final class Target {
        public final boolean hasInstance;
        @Nullable public final String instanceName;
        /** Minecraft version of the instance, e.g. 1.20.1, or null if it could not be detected. */
        @Nullable public final String mcVersion;
        /** fabric / forge / neoforge / quilt, or null for vanilla (and OptiFine-only) instances. */
        @Nullable public final String loader;
        @Nullable public final String rawLoader;

        Target(boolean hasInstance, @Nullable String instanceName, @Nullable String mcVersion, @Nullable String rawLoader) {
            this.hasInstance = hasInstance;
            this.instanceName = instanceName;
            this.mcVersion = mcVersion;
            String l = rawLoader == null ? null : rawLoader.toLowerCase(Locale.ROOT);
            this.rawLoader = l;
            this.loader = ("fabric".equals(l) || "forge".equals(l) || "neoforge".equals(l) || "quilt".equals(l)) ? l : null;
        }

        public boolean hasMc() {
            return mcVersion != null && !mcVersion.isEmpty();
        }

        /** Human readable, e.g. "Minecraft 1.20.1 • Fabric". */
        public String describe() {
            String loaderText;
            if (loader != null) loaderText = loaderLabel(loader);
            else if ("optifine".equals(rawLoader)) loaderText = "OptiFine";
            else loaderText = "Vanilla";
            return "Minecraft " + (hasMc() ? mcVersion : "?") + " \u2022 " + loaderText;
        }
    }

    /** Result of checking one version against the target. */
    public static final class Verdict {
        public final int level;
        @NonNull public final String label;

        Verdict(int level, @NonNull String label) {
            this.level = level;
            this.label = label;
        }
    }

    private static final Verdict UNKNOWN = new Verdict(LEVEL_UNKNOWN, "");

    /**
     * Reads the selected instance. This touches the disk (version json), so call it off the UI thread.
     */
    @NonNull
    public static Target detectTarget() {
        Instance instance = null;
        try {
            instance = Instances.loadSelectedInstance();
        } catch (Throwable ignored) {}
        if (instance == null) return new Target(false, null, null, null);
        String mc = null;
        String loader = null;
        try {
            mc = instance.getMinecraftVersion();
        } catch (Throwable ignored) {}
        try {
            loader = instance.getModLoaderType();
        } catch (Throwable ignored) {}
        return new Target(true, instance.name, mc, loader);
    }

    @NonNull
    public static Verdict evaluate(@NonNull ModDetail d, int i, @Nullable Target t) {
        String type = d.projectType != null ? d.projectType : "mod";
        boolean isMod = "mod".equals(type);
        boolean applies = isMod || "resourcepack".equals(type) || "shader".equals(type);
        if (!applies || t == null || !t.hasMc()) return UNKNOWN;

        String target = t.mcVersion.toLowerCase(Locale.ROOT).trim();
        String[] mcs = mcVersions(d, i);
        boolean mcExact = false;
        boolean mcLine = false;
        for (String mc : mcs) {
            if (mc == null) continue;
            String m = mc.toLowerCase(Locale.ROOT).trim();
            if (m.equals(target)) {
                mcExact = true;
                break;
            }
            if (sameLine(m, target)) mcLine = true;
        }
        boolean noMcInfo = mcs.length == 0;
        if (noMcInfo && haystack(d, i).contains(target)) {
            mcExact = true;
            noMcInfo = false;
        }

        if (!isMod) {
            // Resource packs and shaders do not care about the mod loader.
            if (mcExact) return new Verdict(LEVEL_BEST, "Matches " + t.mcVersion);
            if (mcLine) return new Verdict(LEVEL_PARTIAL, "May work");
            if (noMcInfo) return new Verdict(LEVEL_PARTIAL, "Unverified");
            return new Verdict(LEVEL_NONE, "Other MC version");
        }

        if (t.loader == null) {
            // Vanilla instance: we can only judge the Minecraft version.
            if (mcExact) return new Verdict(LEVEL_GOOD, "MC match");
            if (mcLine) return new Verdict(LEVEL_PARTIAL, "May work");
            if (noMcInfo) return new Verdict(LEVEL_PARTIAL, "Unverified");
            return new Verdict(LEVEL_NONE, "Other MC version");
        }

        String[] loaders = loaders(d, i);
        boolean loaderKnown = loaders.length > 0;
        boolean loaderOk = false;
        for (String l : loaders) {
            if (loaderAccepts(t.loader, l)) {
                loaderOk = true;
                break;
            }
        }
        if (loaderKnown && !loaderOk) return new Verdict(LEVEL_NONE, "Wrong loader");
        if (mcExact) {
            return loaderKnown ? new Verdict(LEVEL_BEST, "Perfect match") : new Verdict(LEVEL_GOOD, "Compatible");
        }
        if (mcLine) return new Verdict(LEVEL_PARTIAL, "May work");
        if (noMcInfo) return new Verdict(LEVEL_PARTIAL, "Unverified");
        return new Verdict(LEVEL_NONE, "Other MC version");
    }

    /**
     * Picks the version to install automatically: best compatibility first, then release over
     * beta over alpha, then whatever the source lists first (usually the newest).
     */
    public static int bestIndex(@NonNull ModDetail d, @Nullable Target t) {
        int n = d.versionNames == null ? 0 : d.versionNames.length;
        int best = 0;
        int bestLevel = Integer.MIN_VALUE;
        int bestRank = -1;
        for (int i = 0; i < n; i++) {
            if (d.versionUrls != null && (i >= d.versionUrls.length || d.versionUrls[i] == null)) continue;
            int level = evaluate(d, i, t).level;
            int rank = releaseType(d, i);
            if (level > bestLevel || (level == bestLevel && rank > bestRank)) {
                best = i;
                bestLevel = level;
                bestRank = rank;
            }
        }
        return best;
    }

    public static int releaseType(@NonNull ModDetail d, int i) {
        String hay = haystack(d, i);
        if (ALPHA.matcher(hay).find()) return TYPE_ALPHA;
        if (BETA.matcher(hay).find()) return TYPE_BETA;
        return TYPE_RELEASE;
    }

    @NonNull
    public static String releaseLabel(int type) {
        switch (type) {
            case TYPE_ALPHA: return "Alpha";
            case TYPE_BETA: return "Beta";
            default: return "Release";
        }
    }

    @NonNull
    public static String[] mcVersions(@NonNull ModDetail d, int i) {
        if (d.mcVersionsPerVersion != null && i < d.mcVersionsPerVersion.length
                && d.mcVersionsPerVersion[i] != null && d.mcVersionsPerVersion[i].length > 0) {
            return d.mcVersionsPerVersion[i];
        }
        if (d.mcVersionNames != null && i < d.mcVersionNames.length
                && d.mcVersionNames[i] != null && !d.mcVersionNames[i].isEmpty()) {
            return new String[]{d.mcVersionNames[i]};
        }
        return new String[0];
    }

    @NonNull
    public static String[] loaders(@NonNull ModDetail d, int i) {
        if (d.loadersPerVersion != null && i < d.loadersPerVersion.length && d.loadersPerVersion[i] != null) {
            return d.loadersPerVersion[i];
        }
        return new String[0];
    }

    /** The version name without the " (1.20.1)" suffix that ModDetail appends. */
    @NonNull
    public static String cleanTitle(@NonNull ModDetail d, int i) {
        String name = d.versionNames != null && i < d.versionNames.length && d.versionNames[i] != null
                ? d.versionNames[i] : "";
        String mc = d.mcVersionNames != null && i < d.mcVersionNames.length ? d.mcVersionNames[i] : null;
        if (mc != null && !mc.isEmpty()) {
            String suffix = " (" + mc + ")";
            if (name.endsWith(suffix)) name = name.substring(0, name.length() - suffix.length());
        }
        name = name.trim();
        if (name.isEmpty() && d.fileNames != null && i < d.fileNames.length && d.fileNames[i] != null) {
            name = d.fileNames[i];
        }
        return name.isEmpty() ? "Version " + (i + 1) : name;
    }

    /** Short chip text for the supported Minecraft versions of one build. */
    @NonNull
    public static String summarizeMc(@Nullable String[] mcs, @Nullable String target) {
        if (mcs == null || mcs.length == 0) return "";
        if (target != null) {
            for (String m : mcs) {
                if (m != null && m.equalsIgnoreCase(target)) {
                    return mcs.length == 1 ? m : m + " +" + (mcs.length - 1);
                }
            }
        }
        if (mcs.length == 1) return String.valueOf(mcs[0]);
        if (mcs.length == 2) return mcs[0] + ", " + mcs[1];
        return mcs[0] + " \u2026 " + mcs[mcs.length - 1];
    }

    @NonNull
    public static String loaderLabel(@Nullable String loader) {
        if (loader == null || loader.isEmpty()) return "";
        String l = loader.toLowerCase(Locale.ROOT);
        switch (l) {
            case "neoforge": return "NeoForge";
            case "optifine": return "OptiFine";
            default: return Character.toUpperCase(l.charAt(0)) + l.substring(1);
        }
    }

    public static boolean loaderAccepts(@NonNull String targetLoader, @Nullable String versionLoader) {
        if (versionLoader == null) return false;
        String v = versionLoader.toLowerCase(Locale.ROOT).trim();
        if (v.equals(targetLoader)) return true;
        // Quilt can run Fabric mods.
        return "quilt".equals(targetLoader) && "fabric".equals(v);
    }

    private static boolean sameLine(String a, String b) {
        Matcher ma = MC_LINE.matcher(a);
        Matcher mb = MC_LINE.matcher(b);
        return ma.find() && mb.find() && ma.group(1).equals(mb.group(1)) && ma.group(2).equals(mb.group(2));
    }

    private static String haystack(ModDetail d, int i) {
        String name = d.versionNames != null && i < d.versionNames.length && d.versionNames[i] != null ? d.versionNames[i] : "";
        String file = d.fileNames != null && i < d.fileNames.length && d.fileNames[i] != null ? d.fileNames[i] : "";
        return (name + " " + file).toLowerCase(Locale.ROOT);
    }
}
