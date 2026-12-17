package com.ahmaeddev.studio.build;

import android.content.Context;

import com.ahmaeddev.studio.JvmManager;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.jvm.JvmProcess;
import com.ahmaeddev.studio.jvm.JvmRuntime;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Kotlin sources are compiled by the real Kotlin compiler, running on the optional JVM runtime
 * (Settings > JVM runtime). It is the same route annotation processors take: a separate OpenJDK
 * process, not a re-implementation.
 *
 * <p>The compiler jar is resolved from Maven Central the first time and cached, so later builds
 * work offline. When the runtime or the compiler is missing the build stops with a message that
 * says exactly what to install instead of failing somewhere deeper.</p>
 */
public final class KotlinSupport {
    private KotlinSupport() {}

    public static final String COMPILER = "kotlin-compiler";
    public static final String STDLIB = "kotlin-stdlib";
    public static final String GROUP = "org.jetbrains.kotlin";

    public interface Log { void log(String s); }

    public static final class Output {
        public File classesJar;   // compiled Kotlin classes, ready for dexing
        public File stdlibJar;    // kotlin-stdlib the classes need at runtime
        public String version;
    }

    /** Every .java file under the given source folders (given to kotlinc only for symbol resolution). */
    public static List<File> javaSources(List<File> dirs) {
        List<File> out = new ArrayList<>();
        for (File d : dirs) collectExt(d, out, ".java");
        return out;
    }

    private static void collectExt(File d, List<File> out, String ext) {
        if (d == null || !d.isDirectory()) return;
        File[] kids = d.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) collectExt(f, out, ext);
            else if (f.getName().endsWith(ext)) out.add(f);
        }
    }

    /** Every .kt file under the given source folders. */
    public static List<File> sources(List<File> dirs) {
        List<File> out = new ArrayList<>();
        for (File d : dirs) collect(d, out);
        return out;
    }

    private static void collect(File d, List<File> out) {
        if (d == null || !d.isDirectory()) return;
        File[] kids = d.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) collect(f, out);
            else if (f.getName().endsWith(".kt")) out.add(f);
        }
    }

    public static Output compile(BuildEnv env, File work, List<File> sources, List<File> javaSources,
                                  File androidJar, List<File> classpath, File gen, Log log) throws IOException {
        Context ctx = env.ctx();
        JvmRuntime runtime = ctx == null ? null : JvmManager.installed(ctx);
        if (runtime == null) {
            throw new IOException("Kotlin needs the JVM runtime.\n"
                    + "Open Settings > JVM runtime, install it, then build again.\n"
                    + "(Kotlin is compiled by the real Kotlin compiler on OpenJDK 17.)");
        }

        MavenResolver resolver = new MavenResolver(env.m2Dir(), new MavenResolver.Log() {
            @Override public void log(String s) { log.log(s); }
        });
        resolver.setOffline(env.offline());

        String version = resolver.latestVersion(GROUP, COMPILER);
        if (version == null) throw new IOException("Could not find the Kotlin compiler on Maven Central.");
        log.log("Kotlin " + version);

        // The compiler is a plain JVM program: it needs its own dependencies on the class path.
        // trove4j and the JetBrains annotations are pinned to the versions this pipeline was
        // verified with (both are on Maven Central and do not change).
        List<MavenResolver.Artifact> arts = resolver.resolve(Arrays.asList(
                GROUP + ":" + COMPILER + ":" + version,
                GROUP + ":" + STDLIB + ":" + version,
                "org.jetbrains.intellij.deps:trove4j:1.0.20200330",
                "org.jetbrains:annotations:24.0.1"));
        File compilerJar = null, stdlibJar = null;
        StringBuilder compilerCp = new StringBuilder();
        for (MavenResolver.Artifact a : arts) {
            if (a.file == null || !a.file.isFile()) continue;
            if (compilerCp.length() > 0) compilerCp.append(File.pathSeparator);
            compilerCp.append(a.file.getPath());
            if (COMPILER.equals(a.artifact)) compilerJar = a.file;
            else if (STDLIB.equals(a.artifact)) stdlibJar = a.file;
        }
        if (compilerJar == null || !compilerJar.isFile())
            throw new IOException("The Kotlin compiler jar could not be downloaded.");

        File out = new File(work, "classes");
        FileUtil.deleteRecursive(out);
        out.mkdirs();

        StringBuilder cp = new StringBuilder(androidJar.getPath());
        if (stdlibJar != null) cp.append(File.pathSeparator).append(stdlibJar.getPath());
        for (File j : classpath) if (j != null && j.isFile()) cp.append(File.pathSeparator).append(j.getPath());
        if (gen != null && gen.isDirectory()) cp.append(File.pathSeparator).append(gen.getPath());

        List<String> args = new ArrayList<>();
        args.add("-cp");
        args.add(compilerCp.toString());
        args.add("org.jetbrains.kotlin.cli.jvm.K2JVMCompiler");
        args.add("-no-stdlib");
        args.add("-no-reflect");
        args.add("-classpath");
        args.add(cp.toString());
        args.add("-d");
        args.add(out.getPath());
        args.add("-jvm-target");
        args.add("1.8");
        for (File f : sources) args.add(f.getPath());
        // Java sources are parsed for symbols only; kotlinc does not compile them
        for (File f : javaSources) args.add(f.getPath());
        // the generated R class, so Kotlin can use R.layout / R.id
        if (gen != null && gen.isDirectory()) {
            List<File> genJava = new ArrayList<>();
            collectJava(gen, genJava);
            for (File f : genJava) args.add(f.getPath());
        }

        List<String> cmd = runtime.command(JvmManager.options(ctx), Runtime.getRuntime().freeMemory(), args);
        log.log("$ java K2JVMCompiler " + sources.size() + " source(s)");
        JvmProcess.Result r = JvmProcess.run(cmd, runtime.environment(), work, 8 * 60 * 1000L, null, 200000);
        String text = r.output == null ? "" : r.output;
        if (!text.trim().isEmpty()) log.log(shorten(text, 6000));
        if (r.startError != null) throw new IOException("The JVM runtime could not start: " + r.startError);
        if (r.timedOut) throw new IOException("Kotlin compilation timed out.");
        if (r.exit != 0) throw new IOException("Kotlin compilation failed (exit " + r.exit + ").\n" + shorten(text, 4000));

        File jar = new File(work, "kotlin-classes.jar");
        if (jar.isFile()) jar.delete();
        FileUtil.zipDir(out, jar, true);

        Output o = new Output();
        o.classesJar = jar;
        o.stdlibJar = stdlibJar;
        o.version = version;
        return o;
    }

    private static String shorten(String s, int max) {
        if (s == null) return "";
        s = s.trim();
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private static void collectJava(File d, List<File> out) {
        File[] kids = d.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) collectJava(f, out);
            else if (f.getName().endsWith(".java")) out.add(f);
        }
    }
}
