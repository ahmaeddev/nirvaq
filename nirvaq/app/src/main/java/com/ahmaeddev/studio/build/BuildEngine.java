package com.ahmaeddev.studio.build;

import android.os.Handler;
import android.os.Looper;

import com.android.tools.r8.CompilationFailedException;
import com.android.tools.r8.CompilationMode;
import com.android.tools.r8.D8;
import com.android.tools.r8.D8Command;
import com.android.tools.r8.Diagnostic;
import com.android.tools.r8.DiagnosticsHandler;
import com.android.tools.r8.OutputMode;
import com.ahmaeddev.studio.apt.AptConfig;
import com.ahmaeddev.studio.apt.AptSupport;
import com.ahmaeddev.studio.apt.ProcessorClasspath;
import com.ahmaeddev.studio.apt.ProcessorScanner;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.ModuleCfg;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.Variant;
import com.ahmaeddev.studio.jvm.JvmPolicy;


import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The on-device build pipeline (v2):
 * deps -> manifest merge -> aapt2 (cached) -> ECJ (incremental) -> D8 / R8 -> APK or AAB -> sign -> verify.
 * Call {@link #build()} on a background thread.
 */
public final class BuildEngine {

    public interface Listener {
        /** The phase a build is in and the step it runs inside it, with the overall percentage. */
        void onStage(String phase, String step, int percent);
        void onLog(String line);
        /** A library file is being downloaded. */
        default void onDownload(String name, long done, long total, int filesDone) { }
    }

    public static final class Diag {
        public String file;
        public int line;
        /** Column the compiler named, 0 when it did not; the editor can jump to it. */
        public int col;
        public String message;
        public boolean error = true;
        @Override public String toString() {
            if (file == null || file.isEmpty()) return message;
            String at = line > 0 ? (col > 0 ? ": (" + line + ", " + col + ")" : ":" + line) : "";
            return file + at + ": " + message;
        }
    }

    public static final class Options {
        public Variant variant;
        public boolean aab;
        /** Build the project as a library: "jar" or "aar" (empty = normal app). */
        public String library = "";
        /** Only compile + link resources (for the layout preview) and stop. */
        public boolean previewOnly;
        /** Sign with this keystore id instead of the variant's key ("" / null = variant default). */
        public String signKeyId;
        /** Overrides the variant's R8 setting when not null. */
        public Boolean forceMinify;
    }

    public static final class Result {
        public boolean success, cancelled;
        public File apk, aab, mapping;
        /** "jar" or "aar" when the build produced a library instead of an app. */
        public String library = "";
        public String variant = "";
        public String errorText = "";
        public String log = "";
        public String keyName = "", keySha256 = "", schemes = "";
        public boolean keyDebug;
        public long millis;
        public final List<Diag> diags = new ArrayList<>();
        public File output() { return aab != null ? aab : apk; }
    }

    private static final class BuildException extends Exception {
        final boolean cancel;
        final boolean retryable;   // may be caused by a stale cache: worth one clean retry
        BuildException(String m) { this(m, false, false); }
        BuildException(String m, boolean cancel) { this(m, cancel, false); }
        BuildException(String m, boolean cancel, boolean retryable) { super(m); this.cancel = cancel; this.retryable = retryable; }
    }

    private static final class Libs {
        final List<File> jars = new ArrayList<>();
        final List<File> resDirs = new ArrayList<>();       // lowest priority first after reversal by caller
        final List<File> manifests = new ArrayList<>();
        final List<File> assetDirs = new ArrayList<>();
        final List<File> jniDirs = new ArrayList<>();
        final List<File> proguardFiles = new ArrayList<>();
        final Set<String> packages = new LinkedHashSet<>();
    }

    private final BuildEnv env;
    private final Project p;
    private final Options opt;
    private final Listener listener;
    private final StringBuilder fullLog = new StringBuilder();
    private final StringBuilder stageOut = new StringBuilder();
    private final List<Diag> diags = new ArrayList<>();
    private volatile boolean cancelled;
    private volatile Process current;
    private String stageName = "";
    private boolean usedCache;
    private String retryReason = "";

    public BuildEngine(BuildEnv env, Project p, Options opt, Listener l) {
        this.env = env;
        this.p = p;
        this.opt = opt;
        this.listener = onMain(l);
        if (opt.forceMinify != null && opt.variant != null) opt.variant.minify = opt.forceMinify;
    }

    /**
     * The one place a callback leaves the build thread. Every Listener given to this engine is
     * wrapped here, so onStage / onLog / onDownload always run on the main looper and nothing
     * downstream (BuildService -> BuildManager -> BuildRunner -> TextView) is touched from the
     * build thread. Posts go through a single Handler, so stage/log ordering is preserved.
     */
    private static Listener onMain(final Listener l) {
        if (l == null) return null;
        final Handler main = new Handler(Looper.getMainLooper());
        return new Listener() {
            @Override public void onStage(final String phase, final String step, final int percent) {
                main.post(new Runnable() { @Override public void run() { l.onStage(phase, step, percent); } });
            }
            @Override public void onLog(final String line) {
                main.post(new Runnable() { @Override public void run() { l.onLog(line); } });
            }
            @Override public void onDownload(final String name, final long done, final long total, final int files) {
                main.post(new Runnable() { @Override public void run() { l.onDownload(name, done, total, files); } });
            }
        };
    }

    /** Key id used for signing: the explicit override of this build, else the variant's key. */
    private String signId(Variant v) {
        return opt.signKeyId != null && !opt.signKeyId.isEmpty() ? opt.signKeyId : v.signingKey;
    }

    public void cancel() {
        cancelled = true;
        Process pr = current;
        if (pr != null) {
            pr.destroy();
            pr.destroyForcibly();   // a child that ignores SIGTERM kept the build blocked
        }
    }

    // ------------------------------------------------------------------ main flow

    public Result build() {
        long t0 = System.currentTimeMillis();
        Result r = new Result();
        r.variant = opt.variant.name;
        try {
            try {
                doBuild(r, false);
            } catch (BuildException e) {
                if (e.retryable && usedCache && !e.cancel && !cancelled) {
                    retryReason = e.getMessage().split("\n")[0];
                    diags.clear();
                    usedCache = false;
                    doBuild(r, true);
                } else throw e;
            }
        } catch (BuildException e) {
            r.cancelled = e.cancel;
            r.errorText = failureText(e.getMessage());
        } catch (Throwable t) {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            r.errorText = failureText("Unexpected error: " + t + "\n" + trim(sw.toString(), 3000));
        }
        r.millis = System.currentTimeMillis() - t0;
        r.diags.addAll(diags);
        log((r.success ? "BUILD SUCCESSFUL" : r.cancelled ? "BUILD CANCELLED" : "BUILD FAILED") + " in " + (r.millis / 1000.0) + " s");
        r.log = fullLog.toString();
        try {
            File lf = p.buildLog();
            File dir = lf.getParentFile();
            if (dir != null) dir.mkdirs();
            FileUtil.writeText(lf, r.log);
        } catch (IOException ignored) { }
        return r;
    }

    private void doBuild(Result r, boolean freshCache) throws BuildException {
        final Variant v = opt.variant;
        fullLog.setLength(0);
        if (freshCache) {
            log("!! The first attempt failed (" + retryReason + ")");
            log("!! Retrying once with a clean build cache...");
        }
        stage("Preparing " + v.name + (opt.aab ? " (AAB)" : ""), 2);
        try { env.prepare(); } catch (IOException e) { throw new BuildException("Toolchain setup failed: " + e.getMessage()); }
        File aapt2 = env.aapt2();
        File androidJar = env.androidJar();
        if (!aapt2.isFile())
            throw new BuildException("aapt2 is not installed.\nOpen Settings > Toolchain and import an Android (ARM) aapt2 binary,\nor rebuild AhmaedDev Studio with the aapt2 asset (see README).");
        if (!androidJar.isFile())
            throw new BuildException("android.jar is missing. Open Settings > Toolchain and import it.");
        String ver = env.aapt2Version();
        log("aapt2: " + ver);
        if (ver.startsWith("cannot execute") || ver.startsWith("no output"))
            throw new BuildException("aapt2 cannot run on this device:\n" + ver);

        p.detectLayout();
        for (ModuleCfg m : p.modules) m.detect(p.root);
        if (!p.manifestFile.isFile()) throw new BuildException("AndroidManifest.xml not found in " + p.srcRoot);
        if (p.javaDirs.isEmpty())
            throw new BuildException("No Java source folder found (expected 'java' or 'src' next to AndroidManifest.xml).");
        // The package attribute is optional in a modern manifest: AGP took it out of the file and
        // reads it from the module instead. Infer it the same way instead of refusing to build.
        String origPkg = ManifestMerger.packageOf(p.manifestFile);
        if (origPkg.isEmpty()) {
            origPkg = guessPackage(p);
            if (!origPkg.isEmpty()) {
                log("Manifest has no package attribute: using " + origPkg);
                ManifestMerger.setPackage(p.manifestFile, origPkg);
            }
        }
        if (origPkg.isEmpty())
            throw new BuildException("The manifest has no package attribute and none could be inferred.\n"
                    + "Add package=\"com.example.app\" to <manifest>, or set the application id in Project settings.");
        p.packageName = origPkg;
        final int minSdk = v.minSdk, targetSdk = v.targetSdk;
        log("Variant " + v.name + "  •  applicationId " + v.applicationId + "  •  v" + v.versionName + " (" + v.versionCode + ")"
                + (v.minify ? "  •  R8 shrink" : ""));

        // ---------------- gather every source set (modules, app, flavor, build type)
        List<ModuleCfg> mods = p.orderedModules();
        List<File> javaDirs = new ArrayList<>(), resDirs = new ArrayList<>(), assetDirs = new ArrayList<>(),
                libDirs = new ArrayList<>(), overlayManifests = new ArrayList<>();
        Set<String> deps = new LinkedHashSet<>(p.dependencies);
        Set<String> modulePackages = new LinkedHashSet<>();
        for (ModuleCfg m : mods) {
            javaDirs.addAll(m.javaDirs);
            if (hasFiles(m.resDir)) resDirs.add(m.resDir);
            if (hasFiles(m.assetsDir)) assetDirs.add(m.assetsDir);
            libDirs.addAll(m.libDirs);
            deps.addAll(m.dependencies);
            if (m.isAndroidLibrary() && m.manifestFile.isFile()) {
                overlayManifests.add(m.manifestFile);
                if (!m.packageName.isEmpty()) modulePackages.add(m.packageName);
            }
            log("  module :" + m.name + " (" + m.type + ")");
        }
        javaDirs.addAll(p.javaDirs);
        if (hasFiles(p.resDir)) resDirs.add(p.resDir);
        if (hasFiles(p.assetsDir)) assetDirs.add(p.assetsDir);
        libDirs.addAll(p.libDirs);
        for (File sd : new File[]{v.flavorDir, v.typeDir}) {
            if (sd == null || !sd.isDirectory()) continue;
            File j = new File(sd, "java"), rs = new File(sd, "res"), as = new File(sd, "assets"), mf = new File(sd, "AndroidManifest.xml");
            if (j.isDirectory()) javaDirs.add(j);
            if (hasFiles(rs)) resDirs.add(rs);
            if (hasFiles(as)) assetDirs.add(as);
            if (mf.isFile()) overlayManifests.add(mf);
            log("  source set " + sd.getName());
        }
        deps.addAll(v.extraDependencies);
        if (env.autoLibraries()) autoAddLibraries(javaDirs, resDirs, deps);
        File gsJson = GoogleServices.find(p.moduleDir(), p.root);
        File proguardFile = p.proguardFile();

        File work = p.workDir();
        File cacheRoot = new File(work, "cache");
        if (freshCache) FileUtil.deleteRecursive(cacheRoot);
        File cacheV = new File(cacheRoot, v.name);
        File resCache = new File(cacheRoot, "res");
        cacheV.mkdirs();
        resCache.mkdirs();
        File out = opt.aab ? v.aabFile(p) : v.apkFile(p);

        // ---------------- nothing changed since the last successful build?
        String overall = overallFingerprint(v, javaDirs, resDirs, assetDirs, overlayManifests, deps, gsJson, proguardFile);
        File overallFile = new File(cacheV, opt.aab ? "overall-aab.fp" : "overall-apk.fp");
        if (!opt.previewOnly && env.incremental() && !freshCache && out.isFile() && overallFile.isFile()) {
            try {
                String stored = FileUtil.readText(overallFile).trim();
                String outNow = FileUtil.sha1(out) + ":" + out.length();
                String[] lines = stored.split("\n");
                boolean outputsMatch = lines.length > 1 && lines[1].trim().equals(outNow);
                if (lines[0].trim().equals(overall) && outputsMatch) {
                    log("Nothing changed since the last build - up to date.");
                    stage("Done", 100);
                    r.success = true;
                    if (opt.aab) r.aab = out; else r.apk = out;
                    File mp = new File(v.outputsDir(p), "mapping.txt");
                    if (mp.isFile()) r.mapping = mp;
                    return;
                }
            } catch (IOException ignored) { }
        }

        File b = new File(work, "build/" + v.name);
        FileUtil.deleteRecursive(b);
        File gen = new File(b, "gen"), resOut = new File(b, "res"), dexOut = new File(b, "dex");
        gen.mkdirs();
        resOut.mkdirs();
        dexOut.mkdirs();
        check();

        // ---------------- 1 libraries
        stage("Resolving libraries", 8);
        Libs libs = resolveLibs(work, libDirs, new ArrayList<>(deps));
        check();

        // ---------------- google-services.json
        File gsRes = null;
        if (gsJson != null) {
            try {
                gsRes = GoogleServices.generate(gsJson, v.applicationId, origPkg, new File(b, "gen_res"));
                log("google-services.json processed (" + gsJson.getName() + ")");
            } catch (IOException e) {
                throw new BuildException(e.getMessage());
            }
        }

        // ---------------- 2 manifest
        stage("Merging manifest", 16);
        File manifest = new File(b, "AndroidManifest.xml");
        List<File> allManifests = new ArrayList<>(libs.manifests);
        allManifests.addAll(overlayManifests);
        final boolean crashHook = v.debuggable && env.crashReports() && !opt.aab && !opt.previewOnly;
        if (crashHook) {
            try {
                File cm = new File(b, "crash-manifest.xml");
                CrashHookGen.writeManifest(cm);
                allManifests.add(cm);
            } catch (IOException e) { throw new BuildException("Crash reporter: " + e.getMessage()); }
        }
        try {
            ManifestMerger.merge(p.manifestFile, allManifests, v.applicationId, manifest);
        } catch (Exception e) {
            throw new BuildException("Manifest merge failed: " + e);
        }
        check();

        // ---------------- 3 resources (compiled zips are cached)
        stage("Compiling resources", 26);
        List<File> ordered = new ArrayList<>();            // lowest priority first
        List<File> libRes = new ArrayList<>(libs.resDirs);
        Collections.reverse(libRes);
        ordered.addAll(libRes);
        if (gsRes != null) ordered.add(gsRes);
        ordered.addAll(resDirs);
        List<File> flats = new ArrayList<>();
        java.util.Set<String> seenDirs = new java.util.HashSet<>();
        java.util.Set<String> seenZips = new java.util.HashSet<>();
        int idx = 0, cached = 0;
        for (File rd : ordered) {
            if (!hasFiles(rd)) continue;
            // the same directory can be reported twice (app module + project res); compiling it
            // twice makes aapt2 merge the same resource twice and fail with a conflicting value
            try { if (!seenDirs.add(rd.getCanonicalPath())) continue; } catch (IOException e) { }
            File zip;
            boolean volatileDir = FileUtil.isInside(b, rd);
            if (volatileDir) zip = new File(resOut, "gen" + (idx++) + ".zip");
            else if (FileUtil.isInside(env.m2Dir(), rd) || FileUtil.isInside(new File(work, "aar"), rd)) zip = new File(rd.getParentFile(), "compiled-res.zip");
            else zip = new File(resCache, FileUtil.sha1(rd.getAbsolutePath()) + ".zip");
            try { if (!seenZips.add(zip.getCanonicalPath())) continue; } catch (IOException e) { }
            if (compileResCached(aapt2, rd, zip, ver, volatileDir)) cached++;
            flats.add(zip);
            check();
        }
        if (cached > 0) { usedCache = true; log("Resources: " + cached + " of " + flats.size() + " compiled sets reused from cache"); }

        stage("Linking resources", 38);
        File assetsStage = new File(b, "assets");
        boolean anyAssets = false;
        for (File ad : libs.assetDirs) { if (hasFiles(ad)) { FileUtil.copyQuiet(ad, assetsStage); anyAssets = true; } }
        for (File ad : assetDirs) { FileUtil.copyQuiet(ad, assetsStage); anyAssets = true; }
        File apRes = new File(b, "resources.ap_");
        File aaptRules = new File(b, "aapt-rules.pro");
        List<String> link = new ArrayList<>(Arrays.asList(aapt2.getPath(), "link",
                "-o", apRes.getPath(), "-I", androidJar.getPath(), "--manifest", manifest.getPath(),
                "--java", gen.getPath(), "--min-sdk-version", String.valueOf(minSdk),
                "--target-sdk-version", String.valueOf(targetSdk),
                "--version-code", String.valueOf(v.versionCode), "--version-name", v.versionName,
                "--auto-add-overlay"));
        if (v.debuggable) link.add("--debug-mode");
        if (!v.applicationId.equals(origPkg)) { link.add("--custom-package"); link.add(origPkg); }
        if (v.minify) { link.add("--proguard"); link.add(aaptRules.getPath()); }
        if (opt.aab) link.add("--proto-format");
        if (anyAssets) { link.add("-A"); link.add(assetsStage.getPath()); }
        Set<String> extra = new LinkedHashSet<>(libs.packages);
        extra.addAll(modulePackages);
        extra.remove(origPkg);
        if (!extra.isEmpty()) { link.add("--extra-packages"); link.add(join(extra, ":")); }
        for (int i = 0; i < flats.size(); i++) {
            if (i > 0) link.add("-R");
            link.add(flats.get(i).getPath());
        }
        aapt(link, true);
        check();
        if (opt.previewOnly) {
            File prev = new File(work, "preview/" + v.name + ".apk");
            try { FileUtil.copyFile(apRes, prev); } catch (IOException e) { throw new BuildException("Preview: " + e.getMessage()); }
            log("Layout preview resources ready: " + prev.getName());
            stage("Done", 100);
            r.success = true;
            r.apk = prev;
            return;
        }

        // ---------------- BuildConfig
        boolean userBuildConfig = false;
        for (File jd : javaDirs) for (File f : FileUtil.listFiles(jd, "BuildConfig.java")) userBuildConfig = true;
        if (!userBuildConfig) {
            try { BuildConfigGen.generate(gen, origPkg, v); } catch (IOException e) { throw new BuildException("BuildConfig: " + e.getMessage()); }
        }
        if (crashHook) {
            try { CrashHookGen.writeSource(gen); } catch (IOException e) { throw new BuildException("Crash reporter: " + e.getMessage()); }
            log("Crash reporter added (debug build): crashes appear in AhmaedDev Studio > Logcat");
        }

        // ---------------- 3a C / C++ (only when the project has native sources)
        File cppDir = new File(p.srcRoot, "cpp");
        List<File> nativeSources = NdkToolchain.sources(cppDir);
        if (!nativeSources.isEmpty()) {
            stage("Compiling C/C++", 44);
            log("C/C++: " + nativeSources.size() + " source file(s)");
            if (!NdkToolchain.installed(env.ctx())) {
                throw new BuildException(NdkToolchain.forDevice() == null
                        ? "This device is 32-bit only, and no Android NDK runs on 32-bit.\n"
                          + "Build the .so on a computer or with GitHub Actions, then put it in app/src/main/jniLibs/<abi>/ and build here."
                        : "Native code needs the NDK.\nOpen Settings > NDK (C/C++) and download it once (about 178 MB).");
            }
            File ndk = NdkToolchain.home(env.ctx(), NdkToolchain.forDevice());
            File libsOut = new File(p.srcRoot, "jniLibs");
            String base = p.name.replaceAll("[^A-Za-z0-9]", "_").toLowerCase();
            if (base.isEmpty()) base = "native";
            for (String abi : NdkToolchain.TARGET_ABIS) {
                File clang = NdkToolchain.clangFor(ndk, abi, minSdk);
                if (clang == null) continue;
                File outDir = new File(libsOut, abi);
                outDir.mkdirs();
                File so = new File(outDir, "lib" + base + ".so");
                List<String> cmd = new ArrayList<>();
                cmd.add(clang.getPath());
                cmd.add("-shared");
                cmd.add("-fPIC");
                cmd.add("-Os");
                cmd.add("--target=" + NdkToolchain.triple(abi) + minSdk);
                cmd.add("-o");
                cmd.add(so.getPath());
                for (File f : nativeSources) cmd.add(f.getPath());
                cmd.add("-llog");
                log("$ clang++ --target=" + NdkToolchain.triple(abi) + minSdk + "  (" + abi + ")");
                com.ahmaeddev.studio.jvm.JvmProcess.Result pr = com.ahmaeddev.studio.jvm.JvmProcess.run(
                        cmd, null, p.root, 10 * 60 * 1000L, null, 200000);
                if (pr.startError != null) throw new BuildException("clang could not start: " + pr.startError);
                if (pr.output != null && !pr.output.trim().isEmpty()) log(pr.output.trim());
                if (pr.exit != 0) throw new BuildException("C/C++ failed for " + abi + " (exit " + pr.exit + ").\n" + pr.output);
                log("  " + so.getName() + "  " + FileUtil.human(so.length()));
            }
            check();
        }

        // native libraries that ship with the project: app/src/main/jniLibs/<abi>/*.so
        for (File jl : p.jniLibsDirs) {
            if (jl == null || !jl.isDirectory()) continue;
            boolean any = false;
            File[] abis = jl.listFiles();
            if (abis != null) for (File a : abis) if (a.isDirectory()) any = true;
            if (any && !libs.jniDirs.contains(jl)) {
                libs.jniDirs.add(jl);
                log("Native libraries: " + jl.getPath());
            }
        }

        // ---------------- 3b Kotlin (only when the project has .kt sources)
        List<File> ktFiles = KotlinSupport.sources(javaDirs);
        if (!ktFiles.isEmpty()) {
            stage("Compiling Kotlin", 46);
            log("Kotlin: " + ktFiles.size() + " source file(s)");
            try {
                KotlinSupport.Output ko = KotlinSupport.compile(env, new File(cacheV, "kotlin"), ktFiles,
                        KotlinSupport.javaSources(javaDirs), androidJar, libs.jars, gen, new KotlinSupport.Log() {
                            // BuildEngine.this.log — without the qualifier this calls itself for ever
                            @Override public void log(String s) {
                                BuildEngine.this.log(s);
                                // kotlinc reports "e: file.kt: (12, 5): message": turned into a diagnostic
                                // so the editor and the build screen can point at the line it names
                                kotlinDiags(s);
                            }
                        });
                if (ko.classesJar != null && ko.classesJar.isFile()) libs.jars.add(ko.classesJar);
                if (ko.stdlibJar != null && ko.stdlibJar.isFile() && !libs.jars.contains(ko.stdlibJar)) libs.jars.add(ko.stdlibJar);
            } catch (IOException e) {
                throw new BuildException(String.valueOf(e.getMessage()));
            }
            check();
        }

        // ---------------- 3c AIDL (only when the project declares interfaces)
        File aidlDir = new File(p.srcRoot, "aidl");
        List<File> aidlFiles = new ArrayList<>();
        if (aidlDir.isDirectory()) collectFiles(aidlDir, ".aidl", aidlFiles);
        if (!aidlFiles.isEmpty()) {
            stage("Compiling AIDL", 50);
            File aidlOut = new File(gen, "aidl");
            aidlOut.mkdirs();
            File aidlBin = Toolchain.aidl(env.ctx());
            if (!aidlBin.isFile()) throw new BuildException("aidl is missing from this build.");
            log("AIDL: " + aidlFiles.size() + " interface(s)");
            for (File a : aidlFiles) {
                List<String> cmd = new ArrayList<>();
                cmd.add(aidlBin.getPath());
                cmd.add("-I" + aidlDir.getAbsolutePath());
                cmd.add("-I" + p.srcRoot.getAbsolutePath());
                cmd.add("-o" + aidlOut.getAbsolutePath());
                cmd.add(a.getAbsolutePath());
                com.ahmaeddev.studio.jvm.JvmProcess.Result r2 = com.ahmaeddev.studio.jvm.JvmProcess.run(
                        cmd, null, p.root, 120000L, null, 100000);
                if (r2.output != null && !r2.output.trim().isEmpty()) log(r2.output.trim());
                if (r2.exit != 0) throw new BuildException("aidl failed on " + a.getName() + ":\n" + r2.output);
            }
            check();
        }

        // ---------------- 4 Java (incremental)
        stage("Compiling Java", 52);
        File classesDir = new File(cacheV, "classes");
        // a renamed or deleted source leaves its .class behind, and that old class then ships in the
        // APK and shadows the new one: remove every class whose source is gone before compiling.
        pruneOrphanClasses(classesDir, javaDirs, gen, new File(cacheV, "kotlin"));
        boolean compiled = compileJava(javaDirs, gen, classesDir, new File(cacheV, "java-state.txt"), androidJar, libs, v, cacheV);
        check();

        // record both fingerprints after a successful build so the next run can verify the outputs
        // recorded only after signing succeeds, further down

        // ---------------- library output: no dex, no manifest link, no signing
        if (opt.library != null && !opt.library.isEmpty()) {
            stage("Packaging " + opt.library.toUpperCase(), 80);
            File outLib = packageLibrary(opt.library, classesDir, p, v, p.resDir);
            r.success = true;
            r.library = opt.library;
            r.apk = outLib;
            stage("Done", 100);
            log("Built " + outLib.getName());
            return;
        }

        // ---------------- 5 dex / R8
        stage(v.minify ? "Shrinking with R8" : "Dexing (D8)", 72);
        File classesJar = new File(cacheV, "classes.jar");
        if (compiled || !classesJar.isFile()) zipDir(classesDir, classesJar);
        List<File> dexFiles = new ArrayList<>();
        File mapping = null;
        if (v.minify) {
            List<File> program = new ArrayList<>();
            program.add(classesJar);
            program.addAll(libs.jars);
            List<File> rules = new ArrayList<>();
            rules.add(aaptRules);
            rules.add(proguardFile);
            rules.addAll(libs.proguardFiles);
            File mapFile = new File(v.outputsDir(p), "mapping.txt");
            mapFile.getParentFile().mkdirs();
            List<String> msgs = new ArrayList<>();
            try {
                Shrinker.Output so = Shrinker.run(androidJar, program, rules, null, v.obfuscate, v.optimize, minSdk,
                        new File(b, "r8/out"), mapFile, msgs);
                dexFiles.addAll(sortedDex(new File(b, "r8/out")));
                mapping = so.mapping;
            } catch (Exception e) {
                throw new BuildException(String.valueOf(e.getMessage()));
            }
            log("R8 done" + (mapping != null ? "  •  mapping: " + mapping.getPath() : ""));
        } else {
            boolean releaseMode = env.dexRelease() || !v.debuggable;
            List<File> libDex = new ArrayList<>();
            if (!libs.jars.isEmpty()) {
                String key = FileUtil.sha1(minSdk + "|" + releaseMode + "|" + describe(libs.jars));
                File cacheDir = new File(env.dexCacheDir(), key);
                if (!new File(cacheDir, "classes.dex").isFile()) {
                    log("Dexing " + libs.jars.size() + " librar" + (libs.jars.size() == 1 ? "y" : "ies") + " (cached for next time)...");
                    FileUtil.deleteRecursive(cacheDir);
                    cacheDir.mkdirs();
                    dex(libs.jars, androidJar, null, cacheDir, minSdk, releaseMode);
                } else { usedCache = true; log("Libraries dex: cache hit"); }
                libDex.addAll(sortedDex(cacheDir));
            }
            File projDex = new File(cacheV, "dex");
            File projFp = new File(cacheV, "dex.fp");
            String fp = minSdk + "|" + releaseMode;
            boolean redo = compiled || !new File(projDex, "classes.dex").isFile();
            try { if (!redo && !FileUtil.readText(projFp).equals(fp)) redo = true; } catch (IOException e) { redo = true; }
            if (redo) {
                // One dex per class: a one-file edit then re-dexes that class instead of the project.
                // Any trouble falls back to the whole-jar path, so the build is never left broken.
                boolean perClass = false;
                try {
                    perClass = dexPerClass(classesDir, new File(cacheV, "dex-per-class"), androidJar,
                            libs.jars, minSdk, releaseMode);
                } catch (Exception e) {
                    log("Per-class dex failed (" + e.getMessage() + "), using the whole jar");
                }
                if (perClass) {
                    log("Project dex: per-class cache");
                } else {
                    FileUtil.deleteRecursive(projDex);
                    projDex.mkdirs();
                    dex(Collections.singletonList(classesJar), androidJar, libs.jars, projDex, minSdk, releaseMode);
                }
                try { FileUtil.writeText(projFp, fp); } catch (IOException ignored) { }
            } else { usedCache = true; log("Project dex: reused"); }
            dexFiles.addAll(sortedDex(projDex));
            dexFiles.addAll(libDex);
        }
        check();

        // ---------------- 6 package + sign
        stage(opt.aab ? "Packaging bundle" : "Packaging APK", 86);
        File unsigned = new File(b, opt.aab ? "unsigned.aab" : "unsigned.apk");
        try {
            if (opt.aab) {
                List<File> resJars = new ArrayList<>(libs.jars);
                if (p.apt.enabled && !p.apt.processors.isEmpty() && classesJar.isFile()) resJars.add(classesJar);
                AabBuilder.build(apRes, dexFiles, resJars, libs.jniDirs, unsigned);
            } else {
                try (ApkBuilder ab = new ApkBuilder(unsigned)) {
                    ab.addAllFromZip(apRes);
                    int n = 1;
                    for (File d : dexFiles) {
                        byte[] data;
                        try (InputStream in = new java.io.FileInputStream(d)) { data = FileUtil.readAll(in); }
                        ab.addDeflated(n == 1 ? "classes.dex" : "classes" + n + ".dex", data);
                        n++;
                    }
                    for (File jar : libs.jars) ab.addJavaResources(jar);
                    // resources written by annotation processors (e.g. META-INF/services) live next to the classes
                    if (p.apt.enabled && !p.apt.processors.isEmpty() && classesJar.isFile()) ab.addJavaResources(classesJar);
                    for (File jni : libs.jniDirs) ab.addNativeLibs(jni, env.nativeAlign());
                }
            }
        } catch (IOException e) {
            throw new BuildException("Packaging failed: " + e.getMessage(), false, true);
        }
        check();

        stage("Signing", 94);
        try {
            Signer.Key key = env.signingKey(signId(v));
            try {
                r.keyName = key.name;
                r.keyDebug = "AhmaedDev Studio debug key".equals(key.name);
                r.keySha256 = KeyTool.describe(key.file, key.storePass.toCharArray(), key.alias).sha256;
            } catch (Exception ignored) { }
            Signer.Schemes schemes = env.signSchemes();
            File signedTmp = new File(out.getPath() + ".tmp");
            if (opt.aab) {
                Signer.signBundle(key, unsigned, signedTmp);
                log("Bundle signed with: " + key.name);
            } else {
                Signer.sign(key, unsigned, signedTmp, minSdk, schemes);
                r.schemes = schemes.text();
                log("Signed with: " + key.name + " (" + schemes.text() + ")");
                if (env.verifySignature()) {
                    // v4 lives in the detached .idsig beside the APK: it is checked with it
                    String verdict = Signer.verify(signedTmp, minSdk, Signer.idsigOf(signedTmp));
                    if (verdict != null && verdict.startsWith("FAILED"))
                        throw new BuildException("Signature verification failed: " + verdict, false, true);
                    log("Signature verified: " + verdict);
                }
                ZipAlignCheck.Report za = ZipAlignCheck.check(signedTmp, env.nativeAlign());
                if (za.ok()) log("zipalign check: OK (" + za.stored + " stored entries aligned)");
                else {
                    log("zipalign check: " + za.misaligned + " misaligned entr" + (za.misaligned == 1 ? "y" : "ies"));
                    for (String s : za.bad) log("   " + s);
                }
            }
            // every check passed: one rename publishes the finished file
            java.nio.file.Files.move(signedTmp.toPath(), out.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            // the detached v4 signature travels with the APK it belongs to
            File idsigTmp = Signer.idsigOf(signedTmp);
            File idsigOut = Signer.idsigOf(out);
            if (idsigTmp.isFile()) {
                java.nio.file.Files.move(idsigTmp.toPath(), idsigOut.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                log("Detached v4 signature: " + idsigOut.getAbsolutePath());
            } else if (idsigOut.exists() && !idsigOut.delete()) {
                log("The old " + idsigOut.getName() + " could not be removed");
            }
        } catch (Exception e) {
            throw new BuildException("Signing failed: " + e.getMessage(), false, true);
        } finally {
            File t = new File(out.getPath() + ".tmp");
            if (t.exists()) t.delete();
        }
        log("Output: " + out.getAbsolutePath() + " (" + FileUtil.human(out.length()) + ")");

        // inputs + the hash of the artefact we actually produced, so a later build can trust it
        try { writeOverall(overallFile, overall, out); } catch (Throwable ignored) { }
        if (env.autoVersion()) {
            p.versionCode++;
            try { p.save(); } catch (Throwable ignored) { }
        }
        if (env.cleanIntermediates()) FileUtil.deleteRecursive(b);
        stage("Done", 100);
        r.success = true;
        if (opt.aab) r.aab = out; else r.apk = out;
        r.mapping = mapping;
    }

    // ------------------------------------------------------------------ libraries

    /** Adds libraries the code needs (detected from imports / layout tags) to the project. */
    private void autoAddLibraries(List<File> javaDirs, List<File> resDirs, Set<String> deps) {
        List<LibraryDetector.Suggestion> sug = LibraryDetector.detect(javaDirs, resDirs, new ArrayList<>(deps));
        boolean changed = false;
        for (LibraryDetector.Suggestion s : sug) {
            if (!s.auto()) {
                log("Note: " + s.lib.name + " is used (" + s.reason + ") but " + s.lib.note);
                continue;
            }
            for (String c : s.lib.coords) {
                if (deps.add(c) && !p.dependencies.contains(c)) { p.dependencies.add(c); changed = true; }
            }
            log("Auto-added library: " + s.lib.name + "  (" + s.reason + ")");
        }
        if (changed) { try { p.save(); } catch (Throwable ignored) { } }
    }

    private Libs resolveLibs(File work, List<File> libDirs, List<String> deps) throws BuildException {
        Libs libs = new Libs();
        try {
            for (File dir : libDirs) {
                File[] fs = dir.listFiles();
                if (fs == null) continue;
                Arrays.sort(fs);
                for (File f : fs) {
                    String n = f.getName().toLowerCase();
                    if (n.endsWith(".jar")) { libs.jars.add(f); log("  + local " + f.getName()); }
                    else if (n.endsWith(".aar")) {
                        File ex = new File(work, "aar/" + f.getName() + "-" + f.lastModified());
                        if (!new File(ex, ".ok").isFile()) {
                            FileUtil.deleteRecursive(ex);
                            ex.mkdirs();
                            FileUtil.unzip(f, ex);
                            new File(ex, ".ok").createNewFile();
                        }
                        addAar(libs, ex);
                        log("  + local " + f.getName());
                    }
                }
            }
            if (!deps.isEmpty()) {
                log("Resolving " + deps.size() + " dependenc" + (deps.size() == 1 ? "y" : "ies") + "...");
                MavenResolver mr = new MavenResolver(env.m2Dir(), new MavenResolver.Log() {
                    @Override public void log(String s) { BuildEngine.this.log(s); }
                });
                mr.setOffline(env.offline());
                mr.setProgress(new MavenResolver.Progress() {
                    @Override public void onProgress(String name, long done, long total, int filesDone) {
                        if (listener != null) listener.onDownload(name, done, total, filesDone);
                    }
                });
                for (MavenResolver.Artifact a : mr.resolve(deps)) {
                    if (a.aar) addAar(libs, a.extracted());
                    else if (!libs.jars.contains(a.file)) libs.jars.add(a.file);
                }
            }
        } catch (IOException e) {
            throw new BuildException("Dependency resolution failed: " + e.getMessage() +
                    "\nCheck your internet connection or remove the dependency in Libraries.");
        }
        return libs;
    }

    private void addAar(Libs libs, File dir) {
        File cj = new File(dir, "classes.jar");
        if (cj.isFile() && !libs.jars.contains(cj)) libs.jars.add(cj);
        File[] inner = new File(dir, "libs").listFiles();
        if (inner != null) for (File f : inner) if (f.getName().endsWith(".jar") && !libs.jars.contains(f)) libs.jars.add(f);
        File res = new File(dir, "res");
        if (res.isDirectory()) libs.resDirs.add(res);
        File mf = new File(dir, "AndroidManifest.xml");
        if (mf.isFile()) {
            libs.manifests.add(mf);
            String pk = ManifestMerger.packageOf(mf);
            if (!pk.isEmpty()) libs.packages.add(pk);
        }
        File as = new File(dir, "assets");
        if (as.isDirectory()) libs.assetDirs.add(as);
        File jni = new File(dir, "jni");
        if (jni.isDirectory()) libs.jniDirs.add(jni);
        // prebuilt native libraries shipped next to the sources (jniLibs/<abi>/x.so)
        File jniLibs = new File(dir, "jniLibs");
        if (jniLibs.isDirectory() && !libs.jniDirs.contains(jniLibs)) libs.jniDirs.add(jniLibs);
        File pg = new File(dir, "proguard.txt");
        if (pg.isFile()) libs.proguardFiles.add(pg);
    }

    // ------------------------------------------------------------------ aapt2

    /** @return true when the compiled zip came from the cache */
    private boolean compileResCached(File aapt2, File resDir, File zip, String aaptVer, boolean volatileDir) throws BuildException {
        String fp = dirFingerprint(resDir) + "|" + aaptVer;
        File fpFile = new File(zip.getPath() + ".fp");
        if (!volatileDir && env.incremental() && zip.isFile() && fpFile.isFile()) {
            try { if (FileUtil.readText(fpFile).equals(fp)) return true; } catch (IOException ignored) { }
        }
        zip.getParentFile().mkdirs();
        aapt(Arrays.asList(aapt2.getPath(), "compile", "--dir", resDir.getPath(), "-o", zip.getPath()), false);
        try { if (!volatileDir) FileUtil.writeText(fpFile, fp); } catch (IOException ignored) { }
        return false;
    }

    private void aapt(List<String> cmd, boolean retryable) throws BuildException {
        File aapt2 = new File(cmd.get(0));
        aapt2.setExecutable(true, false);
        log("$ aapt2 " + cmd.get(1) + " ...");
        int code;
        try {
            code = exec(cmd, p.workDir());
        } catch (IOException | InterruptedException e) {
            throw new BuildException("Could not run aapt2: " + e.getMessage(), cancelled);
        }
        if (cancelled) throw new BuildException("Build cancelled", true);
        if (code != 0) throw new BuildException("aapt2 " + cmd.get(1) + " failed (exit code " + code + ")", false, retryable);
    }

    private static final Pattern AAPT_LINE = Pattern.compile("^(.+?):(\\d+): (error|warning): (.*)$");
    private static final Pattern AAPT_FILE_ERR = Pattern.compile("^(/.+?): error: (.*)$");

    private int exec(List<String> cmd, File dir) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        dir.mkdirs();
        pb.directory(dir);
        pb.redirectErrorStream(true);
        Process pr = pb.start();
        current = pr;
        try {
        try (BufferedReader rd = new BufferedReader(new InputStreamReader(pr.getInputStream()))) {
            String line;
            while ((line = rd.readLine()) != null) {
                log(line);
                Matcher m = AAPT_LINE.matcher(line);
                if (m.matches()) {
                    addDiag(m.group(1), Integer.parseInt(m.group(2)), m.group(4), m.group(3).equals("error"));
                } else {
                    Matcher m2 = AAPT_FILE_ERR.matcher(line);
                    if (m2.matches()) addDiag(m2.group(1), 0, m2.group(2), true);
                }
            }
        }
        int code = pr.waitFor();
        return code;
        } finally {
            // a read error used to leave the child running and `current` pointing at it,
            // so the next cancel() killed a dead process while the live one kept going
            if (cancelled) pr.destroyForcibly();
            try { pr.waitFor(); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            current = null;
        }
    }

    private void addDiag(String file, int line, String msg, boolean error) {
        addDiag(file, line, 0, msg, error);
    }

    /** Adds one diagnostic; an error the compiler already reported is not repeated. */
    private void addDiag(String file, int line, int col, String msg, boolean error) {
        for (Diag x : diags) {
            if (x.error == error && x.line == line && x.col == col
                    && eq(x.file, file) && eq(x.message, msg)) return;
        }
        Diag d = new Diag();
        d.file = file;
        d.line = line;
        d.message = msg;
        d.col = col;
        d.error = error;
        diags.add(d);
    }

    /**
     * Deletes compiled classes whose source file no longer exists.
     *
     * <p>The classes folder is kept between builds, so a deleted or renamed .java leaves an orphan
     * .class that D8 happily packages — the app then runs the old code. This walks the output and
     * keeps only classes that still have a source (or came from Kotlin / annotation processing).</p>
     */
    private void pruneOrphanClasses(File classesDir, List<File> javaDirs, File gen, File ktDir) {
        if (!classesDir.isDirectory()) return;
        java.util.Set<String> known = new java.util.HashSet<>();
        List<File> srcs = new ArrayList<>();
        for (File d : javaDirs) collectFiles(d, ".java", srcs);
        for (File f : srcs) known.add(f.getAbsolutePath());
        int removed = 0;
        for (File c : listClasses(classesDir)) {
            String rel = c.getAbsolutePath().substring(classesDir.getAbsolutePath().length() + 1);
            String base = rel.substring(0, rel.length() - 6);          // strip .class
            int dollar = base.indexOf('$');
            String outer = dollar < 0 ? base : base.substring(0, dollar);
            File asJava = new File(gen, outer + ".java");              // R.java and generated sources
            boolean fromGen = asJava.isFile();
            boolean fromKotlin = new File(ktDir, outer + ".class").isFile();
            boolean hasSource = fromGen || fromKotlin || hasSourceFor(javaDirs, outer + ".java");
            if (!hasSource) { if (c.delete()) removed++; }
        }
        if (removed > 0) log("Removed " + removed + " stale class file(s)");
    }

    private static boolean hasSourceFor(List<File> dirs, String rel) {
        for (File d : dirs) if (new File(d, rel).isFile()) return true;
        return false;
    }

    private static List<File> listClasses(File dir) {
        List<File> out = new ArrayList<>();
        collectFiles(dir, ".class", out);
        return out;
    }

    /** Stores the input fingerprint and the output fingerprint side by side. */
    private static void writeOverall(File f, String inputs, File out) {
        try {
            f.getParentFile().mkdirs();
            FileUtil.writeText(f, inputs + "\n" + FileUtil.sha1(out) + ":" + out.length() + "\n");
        } catch (IOException ignored) {
        }
    }

    /**
     * Dexes each class once and keeps the result, so an edit re-dexes one class, not the project.
     *
     * <p>The manifest maps a class file to the hash of its bytecode. Changed classes are re-dexed
     * per class (intermediate mode); classes whose source vanished have their dex deleted; the
     * final dex files are merged from the cache. Returns false on any problem so the caller can
     * fall back to the simple whole-jar path.</p>
     */
    private boolean dexPerClass(File classesDir, File store, File androidJar, List<File> libs,
                                int minSdk, boolean releaseMode) {
        store.mkdirs();
        File manifest = new File(store, "manifest.txt");
        java.util.Map<String, String> prev = new java.util.LinkedHashMap<>();
        if (manifest.isFile()) {
            try {
                for (String line : FileUtil.readText(manifest).split("\n")) {
                    int tab = line.indexOf('\t');
                    if (tab > 0) prev.put(line.substring(0, tab), line.substring(tab + 1));
                }
            } catch (IOException ignored) { }
        }
        List<File> classes = new ArrayList<>();
        collectFiles(classesDir, ".class", classes);
        java.util.Map<String, String> now = new java.util.LinkedHashMap<>();
        List<File> changed = new ArrayList<>();
        for (File c : classes) {
            String rel = c.getAbsolutePath().substring(classesDir.getAbsolutePath().length() + 1);
            String h = FileUtil.sha1(c);
            now.put(rel, h);
            String old = prev.get(rel);
            if (old == null || !old.equals(h) || !dexFor(store, rel).isFile()) changed.add(c);
        }
        int removed = 0;
        for (String rel : prev.keySet()) {
            if (!now.containsKey(rel) && dexFor(store, rel).delete()) removed++;
        }
        if (!changed.isEmpty()) {
            log("Dexing " + changed.size() + " of " + classes.size() + " class(es)");
            File stage = new File(store, "stage");
            FileUtil.deleteRecursive(stage);
            stage.mkdirs();
            try {
                D8Command.Builder bld = D8Command.builder();
                List<Path> prog = new ArrayList<>();
                for (File f : changed) prog.add(f.toPath());
                bld.addProgramFiles(prog);
                bld.addLibraryFiles(androidJar.toPath());
                if (libs != null && !libs.isEmpty()) {
                    List<Path> cp = new ArrayList<>();
                    for (File f : libs) cp.add(f.toPath());
                    bld.addClasspathFiles(cp);
                }
                bld.setMinApiLevel(minSdk);
                bld.setMode(releaseMode ? CompilationMode.RELEASE : CompilationMode.DEBUG);
                bld.setIntermediate(true);
                bld.setOutput(stage.toPath(), OutputMode.DexFilePerClass);
                D8.run(bld.build());
            } catch (Throwable t) {
                FileUtil.deleteRecursive(stage);
                log("Per-class dex step failed: " + t);
                return false;
            }
            File[] made = stage.listFiles();
            if (made != null) for (File d : made) {
                if (!d.getName().endsWith(".dex")) continue;
                String base = d.getName().substring(0, d.getName().length() - 4);
                File target = dexFor(store, base.replace('.', '/') + ".class");
                target.getParentFile().mkdirs();
                try {
                    java.nio.file.Files.copy(d.toPath(), target.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) { }
            }
            FileUtil.deleteRecursive(stage);
        }
        if (removed > 0) log("Removed " + removed + " stale dex file(s)");

        List<File> all = new ArrayList<>();
        collectFiles(store, ".dex", all);
        File projDex = new File(store.getParentFile(), "dex");
        FileUtil.deleteRecursive(projDex);
        projDex.mkdirs();
        if (all.isEmpty()) return false;
        try {
            D8Command.Builder bld = D8Command.builder();
            List<Path> prog = new ArrayList<>();
            for (File f : all) prog.add(f.toPath());
            bld.addProgramFiles(prog);
            bld.addLibraryFiles(androidJar.toPath());
            if (libs != null && !libs.isEmpty()) {
                List<Path> cp = new ArrayList<>();
                for (File f : libs) cp.add(f.toPath());
                bld.addClasspathFiles(cp);
            }
            bld.setMinApiLevel(minSdk);
            bld.setMode(releaseMode ? CompilationMode.RELEASE : CompilationMode.DEBUG);
            bld.setOutput(projDex.toPath(), OutputMode.DexIndexed);
            D8.run(bld.build());
        } catch (Throwable t) {
            log("Merging the class dexes failed: " + t);
            return false;
        }
        try { FileUtil.writeText(manifest, joinManifest(now)); } catch (IOException ignored) { }
        return new File(projDex, "classes.dex").isFile();
    }

    private static File dexFor(File store, String rel) {
        return new File(store, rel.substring(0, rel.length() - 6) + ".dex");
    }

    private static String joinManifest(java.util.Map<String, String> m) {
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : m.entrySet())
            sb.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        return sb.toString();
    }

    /**
     * Writes the project as a library.
     *
     * <p>A jar holds only the compiled classes. An aar is a zip with classes.jar, the merged
     * res/ folder, the manifest and R.txt — the exact shape Gradle produces, so another project
     * can consume it.</p>
     */
    private File packageLibrary(String kind, File classesDir, Project p, Variant v, File resOut) throws BuildException {
        try {
            File out = new File(v.outputsDir(p), p.name + "-" + v.name + (kind.equals("aar") ? ".aar" : ".jar"));
            out.getParentFile().mkdirs();
            if (out.exists()) out.delete();
            if (kind.equals("jar")) {
                zipDir(classesDir, out);
                log("JAR: " + countFiles(classesDir, ".class") + " class file(s)");
                return out;
            }
            File tmp = new File(out.getParentFile(), "aar-stage");
            FileUtil.deleteRecursive(tmp);
            tmp.mkdirs();
            File classesJar = new File(tmp, "classes.jar");
            zipDir(classesDir, classesJar);
            File aar = new File(tmp, "aar.zip");
            java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(aar));
            try {
                addToZip(z, classesJar, "classes.jar");
                if (p.manifestFile.isFile()) addToZip(z, p.manifestFile, "AndroidManifest.xml");
                if (resOut != null && resOut.isDirectory()) addDirToZip(z, resOut, "res");
                File rTxt = new File(classesDir.getParentFile(), "R.txt");
                if (rTxt.isFile()) addToZip(z, rTxt, "R.txt");
                for (File pro : libsProguardRules()) addToZip(z, pro, "proguard.txt");
            } finally {
                z.close();
            }
            java.nio.file.Files.copy(aar.toPath(), out.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            FileUtil.deleteRecursive(tmp);
            log("AAR: classes.jar + res + manifest");
            return out;
        } catch (Exception e) {
            throw new BuildException("Cannot write the " + kind + ": " + e);
        }
    }

    private List<File> libsProguardRules() { return new ArrayList<>(); }

    private static int countFiles(File dir, String suffix) {
        List<File> out = new ArrayList<>();
        collectFiles(dir, suffix, out);
        return out.size();
    }

    private static void addToZip(java.util.zip.ZipOutputStream z, File f, String name) throws IOException {
        if (f == null || !f.isFile()) return;
        z.putNextEntry(new java.util.zip.ZipEntry(name));
        try (java.io.InputStream in = new java.io.FileInputStream(f)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) z.write(buf, 0, n);
        }
        z.closeEntry();
    }

    private static void addDirToZip(java.util.zip.ZipOutputStream z, File dir, String prefix) throws IOException {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.isDirectory()) addDirToZip(z, k, prefix + "/" + k.getName());
            else addToZip(z, k, prefix + "/" + k.getName());
        }
    }

    /** Every file with the given suffix under a folder. */
    private static void collectFiles(File dir, String suffix, List<File> out) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.isDirectory()) collectFiles(k, suffix, out);
            else if (k.getName().endsWith(suffix)) out.add(k);
        }
    }

    /**
     * The package when the manifest does not declare one: the project's own setting first, then
     * the namespace in build.gradle, then the folder structure of the sources, then a stable
     * default. A wrong guess is visible in the build log, and the manifest is written back with it.
     */
    private static String guessPackage(Project p) {
        if (p.packageName != null && !p.packageName.trim().isEmpty()) return p.packageName.trim();
        for (File g : new File[] { new File(p.srcRoot.getParentFile().getParentFile(), "build.gradle"),
                new File(p.root, "app/build.gradle"), new File(p.root, "build.gradle") }) {
            if (!g.isFile()) continue;
            try {
                String t = FileUtil.readText(g);
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("namespace\\s*=?\\s*[\"']([\\w.]+)[\"']").matcher(t);
                if (m.find()) return m.group(1);
                m = java.util.regex.Pattern.compile("applicationId\\s*=?\\s*[\"']([\\w.]+)[\"']").matcher(t);
                if (m.find()) return m.group(1);
            } catch (IOException ignored) {
            }
        }
        for (File dir : p.javaDirs) {
            String rel = deepestPackage(dir);
            if (!rel.isEmpty()) return rel;
        }
        return "com.example." + p.name.replaceAll("[^A-Za-z0-9]", "").toLowerCase();
    }

    /** com/example/app → com.example.app, from the deepest folder that holds a .java file. */
    private static String deepestPackage(File javaRoot) {
        String best = "";
        File[] kids = javaRoot.listFiles();
        if (kids == null) return best;
        for (File k : kids) {
            if (!k.isDirectory()) continue;
            String deeper = deepestPackage(k);
            String here = k.getName() + (deeper.isEmpty() ? "" : "." + deeper);
            if (deeper.isEmpty()) {
                File[] fs = k.listFiles();
                if (fs != null) for (File f : fs) if (f.getName().endsWith(".java")) return k.getName();
            } else if (deeper.split("\\.").length >= here.split("\\.").length) {
                best = here;   // here is always deeper than the previous best
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ ECJ (incremental)

    /** @return true when at least one file was compiled */
    /** Runtime chosen for the annotation processors of the current compile; set by prepareApt. */
    private JvmPolicy.Decision aptRuntime;
    /** The JVM could not be started in this build: everything from now on runs on ART. */
    private boolean forceArt;

    private String artLine(String where) {
        return "Annotation processing runs on ART (" + where + ")"
                + (aptRuntime != null && aptRuntime.reason != null ? "; JVM not used: " + aptRuntime.reason : "");
    }

    private boolean compileJava(List<File> javaDirs, File gen, File classesDir, File stateFile, File androidJar, Libs libs,
                                Variant v, File cacheV) throws BuildException {
        List<File> sourceDirs = new ArrayList<>(javaDirs);
        sourceDirs.add(gen);
        AptSupport apt = prepareApt(v, cacheV, androidJar);
        String aptFp = apt == null ? "" : aptFingerprint(apt, v);
        String fp = FileUtil.sha1("ecj1.8|" + androidJar.length() + ":" + androidJar.lastModified() + "|" + describe(libs.jars)
                + (apt == null ? "" : "|" + aptFp));
        IncrementalJava inc = new IncrementalJava(stateFile, classesDir);
        IncrementalJava.Plan plan;
        try {
            if (!env.incremental()) { inc.invalidate(); FileUtil.deleteRecursive(classesDir); }
            plan = inc.plan(sourceDirs, Collections.singletonList(gen), fp);
            if (apt != null && !plan.upToDate) {
                apt.loadState(aptFp);
                if (!plan.full) {
                    String why = plan.compile.isEmpty() ? "sources were removed" : apt.incrementalBlocker();
                    if (why != null) {
                        log("Annotation processing: running over all sources (" + why + ")");
                        inc.invalidate();
                        plan = inc.plan(sourceDirs, Collections.singletonList(gen), fp);      // full: also wipes classesDir
                    } else {
                        Set<String> dirty = new HashSet<>();
                        for (File f : plan.compile) {
                            SourceIndex.Info info = plan.infos.get(f);
                            if (info == null) continue;
                            for (String t : info.types) dirty.add(info.pkg.isEmpty() ? t : info.pkg + "." + t);
                        }
                        int n = apt.cleanStale(dirty, classesDir);
                        log("Annotation processing: incremental, " + n + " generated file" + (n == 1 ? "" : "s")
                                + " of changed sources will be regenerated");
                    }
                }
                if (plan.full) apt.resetOutputs();
            }
        } catch (IOException e) {
            throw new BuildException("Cannot scan sources: " + e.getMessage());
        }
        if (plan.upToDate) {
            usedCache = true;
            log("Java: up to date (" + plan.all.size() + " files, nothing to compile)");
            return false;
        }
        if (plan.compile.isEmpty()) {
            try { inc.commit(plan); } catch (IOException ignored) { }
            return true;   // only deletions
        }
        if (!plan.full) usedCache = true;
        log("Java: compiling " + plan.compile.size() + " of " + plan.all.size() + " files (" + (plan.full ? "full" : "incremental") + ")");

        // the Java level comes from the project's own settings (8 by default, 11 and 17 supported)
        String level = p.javaVersion >= 17 ? "-17" : p.javaVersion >= 11 ? "-11" : "-1.8";
        List<String> args = new ArrayList<>(Arrays.asList(level, "-encoding", "UTF-8", "-nowarn", "-g",
                "-bootclasspath", androidJar.getPath()));
        if (apt == null) args.add("-proc:none");
        else {
            try { args.addAll(apt.compilerArgs(!plan.full)); }
            catch (IOException e) { throw new BuildException("Annotation processing setup failed: " + e.getMessage()); }
        }
        List<String> cp = new ArrayList<>();
        cp.add(env.lambdaStubs().getPath());    // LambdaMetafactory stub: needed for lambdas / method references
        cp.add(classesDir.getPath());
        for (File f : libs.jars) cp.add(f.getPath());
        // the JVM has its own java.compiler module: the JSR 269 shim jar is only for ART
        if (apt != null && !aptRuntime.useJvm && env.jsr269Api() != null && env.jsr269Api().isFile()) cp.add(env.jsr269Api().getPath());
        args.add("-classpath");
        args.add(join(cp, File.pathSeparator));
        args.add("-d");
        args.add(classesDir.getPath());
        if (plan.full) { for (File d : sourceDirs) args.add(d.getPath()); }
        else { for (File f : plan.compile) args.add(f.getPath()); }

        final String[] argv = args.toArray(new String[0]);
        JavaCompilerRunner.Cancel cancelFlag = new JavaCompilerRunner.Cancel() {
            @Override public boolean isCancelled() { return cancelled; }
        };
        long timeout = apt == null ? 0 : Math.max(30, p.apt.timeoutSec) * 1000L;
        JavaCompilerRunner.Result cr = null;
        if (apt != null && aptRuntime.useJvm) {
            JavaCompilerRunner jc = env.jvmCompiler(apt.dir);
            if (jc == null) {
                cr = new JavaCompilerRunner.Result();
                cr.unavailable = true;
                cr.hint = "no JVM compiler is available in this environment";
            } else {
                log(aptRuntime.log);
                cr = jc.run(argv, timeout, cancelFlag);
            }
            if (cr.unavailable) {
                String why = cr.hint;
                env.jvmFailed(why);
                JvmPolicy.Decision d = JvmPolicy.afterStartFailure(env.jvmMode(), why, aptRuntime.label);
                if (d.fail) {
                    addDiag("", 0, d.error.split("\n")[0], true);
                    throw new BuildException(d.error);
                }
                // fall back to ART: prepare the processors again (dexed) and compile from scratch
                log(d.log);
                forceArt = true;
                inc.invalidate();
                apt.discardAfterFailure();
                return compileJava(javaDirs, gen, classesDir, stateFile, androidJar, libs, v, cacheV);
            }
        } else if (apt != null && p.apt.isolate) {
            JavaCompilerRunner iso = env.isolatedCompiler(apt.dir);
            if (iso != null) {
                log(artLine("isolated process"));
                cr = iso.run(argv, timeout, cancelFlag);
                if (cr.unavailable) { log("Isolated process unavailable: running in this process"); cr = null; }
            }
        }
        if (cr == null) {
            if (apt != null && !aptRuntime.useJvm) log(artLine("in this process"));
            cr = new CompilerWorker().run(argv, timeout, cancelFlag);
        }

        String output = cr.output == null ? "" : cr.output;
        for (String line : output.split("\n")) if (!line.trim().isEmpty()) log(line);
        AptSupport.Summary sum = null;
        if (apt != null) {
            sum = apt.finish(plan.full);
            log("Annotation processing: " + apt.classpath().found.size() + " processor" + (apt.classpath().found.size() == 1 ? "" : "s")
                    + " (" + (plan.full ? "full" : "incremental") + ")");
            for (String l : sum.lines) log(l);
        }
        if (cr.crash != null) {
            inc.invalidate();
            if (apt != null) apt.discardAfterFailure();
            throw new BuildException("The Java compiler crashed" + (apt != null && aptRuntime.useJvm ? " (on the JVM)" : "") + ": " + trim(cr.crash, 2500)
                    + (cr.outOfMemory && cr.hint != null ? "\n" + cr.hint : ""));
        }
        if (cancelled || cr.cancelled) { inc.invalidate(); if (apt != null) apt.discardAfterFailure(); throw new BuildException("Build cancelled", true); }
        if (cr.timedOut || cr.died) {
            inc.invalidate();
            String who = sum != null && sum.running != null ? sum.running : null;
            if (apt != null) apt.discardAfterFailure();
            String msg = cr.timedOut
                    ? "Annotation processing timed out after " + (timeout / 1000) + " s"
                    : cr.outOfMemory && cr.hint != null ? "Annotation processing ran out of memory on the JVM.\n" + cr.hint
                    : cr.hint != null ? "Annotation processing on the JVM stopped unexpectedly: " + cr.hint
                    : "The annotation processing process stopped unexpectedly (most likely out of memory or a native crash)";
            if (who != null) {
                msg += "\nProcessor running at that moment: " + who + " (round " + sum.runningRound + ")";
                addDiag("", 0, "[" + who.substring(who.lastIndexOf('.') + 1) + "] " + msg.split("\n")[0], true);
            } else addDiag("", 0, msg.split("\n")[0], true);
            throw new BuildException(msg + "\nTry a smaller project, disable the processor in Annotation processors, or raise the timeout.");
        }
        if (!cr.ok) {
            inc.invalidate();     // partial output may exist: the next build starts clean
            if (apt != null) apt.discardAfterFailure();
            parseEcj(output);
            if (diags.isEmpty()) {            // the compiler stopped without a located error: show what it printed
                String first = "";
                for (String l : output.split("\\n")) if (!l.trim().isEmpty() && !l.startsWith("-----")) { first = l.trim(); break; }
                addDiag("", 0, first.isEmpty() ? "The Java compiler stopped without a message (see Full log)" : first, true);
            }
            if (apt != null) for (Diag d : diags) {
                String by = apt.generatedBy(d.file);
                if (by != null && d.message != null) d.message = "[" + by + "] " + d.message;
            }
            if (sum != null) for (AptSupport.Crash c : sum.crashes) {
                String key = "[" + c.processor.substring(c.processor.lastIndexOf('.') + 1) + "] ";
                String frames = "";
                if (c.trace != null && !c.trace.isEmpty()) {          // where it was thrown: the first lines of the trace
                    String[] tl = c.trace.split("\\n");
                    StringBuilder fb = new StringBuilder();
                    for (int i = 0; i < tl.length && i < 7; i++) fb.append('\n').append(tl[i]);
                    frames = fb.toString();
                }
                Diag found = null;
                for (Diag d : diags) if (d.message != null && d.message.startsWith(key)) { found = d; break; }
                if (found != null) found.message = found.message + frames;
                else addDiag("", 0, key + c.message + frames, true);
                if (apt != null && aptRuntime.useJvm && cr.memoryHint != null
                        && (JvmPolicy.isOutOfMemory(c.message) || JvmPolicy.isOutOfMemory(c.trace))) {
                    addDiag("", 0, key + cr.memoryHint, true);
                    log(cr.memoryHint);
                }
            }
            throw new BuildException("Java compilation failed");
        }
        try {
            inc.commit(plan);
            if (apt != null) apt.saveState(aptFp);
        } catch (IOException e) { throw new BuildException("Cannot save build state: " + e.getMessage()); }
        return true;
    }

    // ------------------------------------------------------------------ annotation processing

    private String aptFingerprint(AptSupport apt, Variant v) {
        StringBuilder sb = new StringBuilder(apt.fingerprint(v.name, v.buildType));
        sb.append("|aptfmt1|rt=").append(aptRuntime != null && aptRuntime.useJvm ? "jvm" : "art");
        return FileUtil.sha1(sb.toString());
    }

    /** Resolves + discovers the processors of this variant; null when there is nothing to run. */
    private AptSupport prepareApt(Variant v, File cacheV, File androidJar) throws BuildException {
        if (!env.annotationProcessing()) return null;
        List<AptConfig.Entry> entries = p.apt.active(v.name, v.buildType);
        if (entries.isEmpty()) return null;
        AptSupport apt = new AptSupport(p.apt, new File(cacheV, "apt"));
        stage("Annotation processors", 53);
        // which runtime runs the processors decides how they are prepared: original jars (JVM) or dexed jars (ART)
        JvmPolicy.Decision rt = forceArt
                ? JvmPolicy.art("the JVM could not be started")
                : JvmPolicy.decide(env.jvmMode(), env.jvmStatus());
        if (rt.fail) {
            addDiag("", 0, rt.error.split("\n")[0], true);
            throw new BuildException(rt.error);
        }
        aptRuntime = rt;
        try {
            ProcessorClasspath.Result r = ProcessorClasspath.prepare(entries, p.root, env.m2Dir(), androidJar,
                    new File(env.dexCacheDir(), "apt"), env.dexProcessors() && !rt.useJvm, env.offline(), 26,
                    new ProcessorClasspath.Log() { @Override public void log(String s) { BuildEngine.this.log(s); } },
                    new MavenResolver.Progress() {
                        @Override public void onProgress(String name, long done, long total, int filesDone) {
                            if (listener != null) listener.onDownload(name, done, total, filesDone);
                        }
                    });
            for (String w : r.warnings) log("  ! " + w);
            if (r.found.isEmpty()) {
                log("Annotation processing: no processors found in the " + r.jars.size() + " processor jar"
                        + (r.jars.size() == 1 ? "" : "s") + " (META-INF/services/javax.annotation.processing.Processor is missing) - skipped");
                return null;
            }
            log("Annotation processors: " + r.found.size() + " found in " + r.jars.size() + " jar" + (r.jars.size() == 1 ? "" : "s"));
            for (ProcessorScanner.Found f : r.found) log("  \u2022 " + f.className + "  [" + f.kind.label() + "]  " + f.jar.getName());
            apt.bind(r);
            return apt;
        } catch (IOException e) {
            addDiag("", 0, e.getMessage().split("\n")[0], true);
            throw new BuildException(e.getMessage());
        }
    }

    private static final Pattern ECJ_NOFILE = Pattern.compile("^\\d+\\. (ERROR|WARNING): (.+)$");
    private static final Pattern ECJ_HEAD = Pattern.compile("^\\d+\\. (ERROR|WARNING) in (.+?) \\(at line (\\d+)\\)\\s*$");

    private void parseEcj(String output) {
        String[] blocks = output.split("----------\\n?");
        for (String blk : blocks) {
            String[] lines = blk.split("\\n");
            int i = 0;
            while (i < lines.length && lines[i].trim().isEmpty()) i++;
            if (i >= lines.length) continue;
            Matcher nf = ECJ_NOFILE.matcher(lines[i].trim());
            if (nf.matches()) {                       // diagnostic without a source location (e.g. a processor's global message)
                StringBuilder one = new StringBuilder(nf.group(2));
                for (int k = i + 1; k < lines.length; k++) if (!lines[k].trim().isEmpty() && !lines[k].matches("^\\d+ problems?.*")) one.append(' ').append(lines[k].trim());
                addDiag("", 0, one.toString(), nf.group(1).equals("ERROR"));
                continue;
            }
            Matcher m = ECJ_HEAD.matcher(lines[i].trim());
            if (!m.matches()) continue;
            int caret = -1;
            for (int k = i + 1; k < lines.length; k++) {
                if (lines[k].trim().matches("\\^+")) { caret = k; break; }
            }
            StringBuilder msg = new StringBuilder();
            for (int k = caret < 0 ? i + 1 : caret + 1; k < lines.length; k++) {
                String s = lines[k].trim();
                if (s.isEmpty()) continue;
                if (msg.length() > 0) msg.append(' ');
                msg.append(s);
            }
            addDiag(m.group(2), Integer.parseInt(m.group(3)), msg.toString(), m.group(1).equals("ERROR"));
        }
    }

    // ------------------------------------------------------------------ D8

    private void dex(List<File> program, File androidJar, List<File> classpath, File out, int minSdk, boolean release) throws BuildException {
        final List<String> msgs = new ArrayList<>();
        DiagnosticsHandler handler = new DiagnosticsHandler() {
            @Override public void error(Diagnostic d) { msgs.add("error: " + d.getDiagnosticMessage()); log("D8 error: " + d.getDiagnosticMessage()); }
            @Override public void warning(Diagnostic d) { }
            @Override public void info(Diagnostic d) { }
        };
        try {
            D8Command.Builder bld = D8Command.builder(handler);
            List<Path> prog = new ArrayList<>();
            for (File f : program) prog.add(f.toPath());
            bld.addProgramFiles(prog);
            bld.addLibraryFiles(androidJar.toPath());
            if (classpath != null && !classpath.isEmpty()) {
                List<Path> cp = new ArrayList<>();
                for (File f : classpath) cp.add(f.toPath());
                bld.addClasspathFiles(cp);
            }
            bld.setMinApiLevel(minSdk);
            bld.setMode(release ? CompilationMode.RELEASE : CompilationMode.DEBUG);
            bld.setOutput(out.toPath(), OutputMode.DexIndexed);
            D8.run(bld.build());
        } catch (CompilationFailedException e) {
            throw new BuildException("D8 dexing failed:\n" + join(msgs, "\n") + (msgs.isEmpty() ? String.valueOf(e.getMessage()) : ""), false, true);
        } catch (Throwable t) {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            throw new BuildException("D8 crashed: " + t + "\n" + trim(sw.toString(), 2500));
        }
    }

    private static List<File> sortedDex(File dir) {
        File[] fs = dir.listFiles();
        List<File> out = new ArrayList<>();
        if (fs == null) return out;
        for (File f : fs) if (f.getName().endsWith(".dex")) out.add(f);
        Collections.sort(out, new Comparator<File>() {
            @Override public int compare(File a, File b) { return Integer.compare(num(a), num(b)); }
            int num(File f) {
                String n = f.getName().replace("classes", "").replace(".dex", "");
                try { return n.isEmpty() ? 1 : Integer.parseInt(n); }
                catch (NumberFormatException e) { return 1; }
            }
        });
        return out;
    }

    // ------------------------------------------------------------------ fingerprints & helpers

    private String overallFingerprint(Variant v, List<File> java, List<File> res, List<File> assets, List<File> manifests,
                                      Set<String> deps, File gs, File proguard) {
        StringBuilder sb = new StringBuilder();
        sb.append(v.name).append('|').append(v.applicationId).append('|').append(v.versionName).append('|').append(v.versionCode)
                .append('|').append(v.minSdk).append('|').append(v.targetSdk).append('|').append(v.debuggable).append('|')
                .append(v.minify).append(v.obfuscate).append(v.optimize).append('|').append(opt.aab).append('|')
                .append(v.buildConfigFields).append('|').append(deps).append('|').append(env.dexRelease()).append('|')
                .append(aptOverall(v)).append('|');
        try {
            Signer.Key k = env.signingKey(signId(v));
            sb.append(k.file.getPath()).append(k.file.length()).append(k.file.lastModified()).append(k.alias)
                    .append('|').append(env.signSchemes().text());
        } catch (Exception e) { sb.append("nokey"); }
        for (File f : java) sb.append(dirFingerprint(f));
        for (File f : res) sb.append(dirFingerprint(f));
        for (File f : assets) sb.append(dirFingerprint(f));
        for (File f : manifests) sb.append(fileSig(f));
        sb.append(fileSig(p.manifestFile)).append(fileSig(gs)).append(fileSig(proguard));
        for (File d : p.libDirs) sb.append(dirFingerprint(d));
        // these change the APK but were absent from the key: editing a .so or a .cpp rebuilt nothing
        sb.append('|').append(p.javaVersion);
        for (File d : p.jniLibsDirs) sb.append(dirFingerprint(d));
        File cppDir = new File(p.srcRoot, "cpp");
        if (cppDir.isDirectory()) sb.append(dirFingerprint(cppDir));
        for (ModuleCfg m : p.orderedModules()) { sb.append(fileSig(m.manifestFile)); for (File d : m.libDirs) sb.append(dirFingerprint(d)); }
        return FileUtil.sha1(sb.toString());
    }

    /** Annotation-processing part of the "nothing changed" fingerprint (config, switches, local processor jars). */
    private String aptOverall(Variant v) {
        if (!env.annotationProcessing()) return "apt-off";
        StringBuilder sb = new StringBuilder(p.apt.fingerprint(v.name, v.buildType));
        for (AptConfig.Entry e : p.apt.active(v.name, v.buildType)) if (e.isLocal()) {
            File f = new File(e.coord);
            if (!f.isAbsolute()) f = new File(p.root, e.coord);
            sb.append(fileSig(f));
        }
        return sb.toString();
    }

    private static String fileSig(File f) {
        return f != null && f.isFile() ? f.getPath() + ":" + f.length() + ":" + f.lastModified() + ";" : "-;";
    }

    private static String dirFingerprint(File dir) {
        List<File> files = FileUtil.listFiles(dir, null);
        Collections.sort(files);
        StringBuilder sb = new StringBuilder();
        for (File f : files) sb.append(FileUtil.relPath(dir, f)).append(':').append(f.length()).append(':').append(f.lastModified()).append(';');
        return FileUtil.sha1(sb.toString());
    }

    /**
     * The six phases a build reports, each holding the steps that belong to it. The build screen
     * shows the phase and the step it is inside; the detailed log keeps every line.
     */
    public static final String CONFIGURE = "Configure", RESOURCES = "Process resources",
            COMPILE = "Compile sources", DEX = "Dex & merge", PACKAGE = "Package", SIGN = "Sign";

    /** Which phase a step belongs to: a stable, coarse name over the engine's fine-grained steps. */
    public static String phaseOf(String step) {
        if (step == null) return CONFIGURE;
        if (step.startsWith("Preparing") || step.startsWith("Resolving") || step.startsWith("Merging manifest")) return CONFIGURE;
        if (step.startsWith("Compiling resources") || step.startsWith("Linking resources")) return RESOURCES;
        if (step.startsWith("Compiling") || step.startsWith("Annotation") || step.startsWith("Running")) return COMPILE;
        if (step.startsWith("Dex")) return DEX;
        if (step.startsWith("Packaging")) return PACKAGE;
        if (step.startsWith("Signing")) return SIGN;
        return step;
    }

    private void stage(String name, int percent) throws BuildException {
        check();
        stageName = name;
        stageOut.setLength(0);
        log("\n== " + name + " ==");
        if (listener != null) listener.onStage(phaseOf(name), name, percent);
    }

    private void check() throws BuildException {
        if (cancelled) throw new BuildException("Build cancelled", true);
    }

    private String lastLine;

    /** Writes one line; a line identical to the one before it is dropped, so a loop cannot flood the log. */
    private void log(String s) {
        if (s != null && s.equals(lastLine)) return;
        lastLine = s;
        fullLog.append(s).append('\n');
        stageOut.append(s).append('\n');
        if (listener != null) listener.onLog(s);
    }

    private String failureText(String headline) {
        StringBuilder sb = new StringBuilder();
        sb.append("Build failed at: ").append(stageName).append("\n").append(headline).append("\n");
        int errs = 0;
        for (Diag d : diags) if (d.error) errs++;
        if (errs > 0) {
            sb.append("\n").append(errs).append(" error").append(errs == 1 ? "" : "s").append(":\n");
            for (Diag d : diags) if (d.error) sb.append("\n• ").append(shortPath(d)).append("\n").append(d.message).append("\n");
        }
        String raw = stageOut.toString().trim();
        if (errs == 0 && !raw.isEmpty()) sb.append("\n--- output ---\n").append(trim(raw, 12000)).append("\n");
        return sb.toString().trim();
    }

    /** "e: File.kt: (12, 5): message" and "w: File.kt:12:5: message", both of which kotlinc prints. */
    private static final java.util.regex.Pattern KT_DIAG = java.util.regex.Pattern.compile(
            "^([ew]):\\s*(.+?):\\s*(?:\\(([0-9]+),\\s*([0-9]+)\\)|([0-9]+):([0-9]+)|([0-9]+))\\s*:?\\s*(.*)$");

    /**
     * Turns kotlinc's own error lines into diagnostics.
     *
     * <p>kotlinc writes "e: file.kt: (line, col): message" to stdout; the build used to pass that
     * text through as a log line, so nothing could point at the place it named. Parsing it here
     * gives the editor and the build screen a file, a line and a column to jump to.</p>
     */
    private void kotlinDiags(String text) {
        if (text == null || text.isEmpty()) return;
        for (String raw : text.split("\\n")) {
            java.util.regex.Matcher m = KT_DIAG.matcher(raw.trim());
            if (!m.matches()) continue;
            String msg = m.group(8) == null ? "" : m.group(8).trim();
            if (msg.isEmpty()) continue;
            int line, col;
            if (m.group(3) != null) { line = atoi(m.group(3)); col = atoi(m.group(4)); }
            else if (m.group(5) != null) { line = atoi(m.group(5)); col = atoi(m.group(6)); }
            else { line = atoi(m.group(7)); col = 0; }
            addDiag(shortPath(m.group(2).trim()), line, col, msg, "e".equals(m.group(1)));
        }
    }

    private static int atoi(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    private static boolean eq(String a, String b) { return a == null ? b == null : a.equals(b); }

    /** A path as the log shows it: relative to the project root when the compiler pointed inside it. */
    private String shortPath(String full) {
        String root = p.root == null ? null : p.root.getAbsolutePath();
        if (root != null && full.startsWith(root)) {
            String rel = full.substring(root.length());
            while (rel.startsWith(File.separator)) rel = rel.substring(File.separator.length());
            return rel;
        }
        return full;
    }

    private String shortPath(Diag d) {
        String f = d.file == null ? "" : d.file;
        String root = p.root.getAbsolutePath() + "/";
        if (f.startsWith(root)) f = f.substring(root.length());
        return f + (d.line > 0 ? ":" + d.line : "");
    }

    private static String trim(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "\n…";
    }

    private static String join(Iterable<String> items, String sep) {
        StringBuilder sb = new StringBuilder();
        for (String s : items) { if (sb.length() > 0) sb.append(sep); sb.append(s); }
        return sb.toString();
    }

    private static String describe(List<File> jars) {
        StringBuilder sb = new StringBuilder();
        for (File f : jars) sb.append(f.getPath()).append(':').append(f.length()).append(':').append(f.lastModified()).append(';');
        return sb.toString();
    }

    private static boolean hasFiles(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        File[] kids = dir.listFiles();
        if (kids == null) return false;
        for (File k : kids) {
            if (k.isFile()) return true;
            if (hasFiles(k)) return true;
        }
        return false;
    }

    private static void zipDir(File dir, File out) throws BuildException {
        File zipTmp = new File(out.getPath() + ".tmp");
        try {
            out.getParentFile().mkdirs();
            try (ZipOutputStream z = new ZipOutputStream(new java.io.BufferedOutputStream(new FileOutputStream(zipTmp)))) {
                addDir(z, dir, "");
            }
            java.nio.file.Files.move(zipTmp.toPath(), out.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new BuildException("Could not create classes.jar: " + e.getMessage());
        } finally {
            if (zipTmp.exists()) zipTmp.delete();
        }
    }

    private static void addDir(ZipOutputStream z, File d, String prefix) throws IOException {
        File[] kids = d.listFiles();
        if (kids == null) return;
        Arrays.sort(kids);
        for (File k : kids) {
            if (k.isDirectory()) addDir(z, k, prefix + k.getName() + "/");
            else {
                z.putNextEntry(new ZipEntry(prefix + k.getName()));
                try (InputStream in = new java.io.FileInputStream(k)) { FileUtil.copyStream(in, z); }
                z.closeEntry();
            }
        }
    }
}
