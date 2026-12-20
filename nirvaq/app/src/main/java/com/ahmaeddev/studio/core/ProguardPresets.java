package com.ahmaeddev.studio.core;

import com.ahmaeddev.studio.R;

/** Ready-made R8 / ProGuard rule snippets that can be toggled in the ProGuard rules editor. */
public final class ProguardPresets {
    private ProguardPresets() {}

    public static final class Preset {
        public final String id, title, desc, rules;
        Preset(String id, String title, String desc, String rules) { this.id = id; this.title = title; this.desc = desc; this.rules = rules; }
    }

    public static final String FILE_HEADER =
            "# ProGuard / R8 rules for release builds (build type with 'Shrink code' enabled).\n" +
            "# AhmaedDev Studio already applies sensible Android defaults and the rules that come with your libraries.\n" +
            "# Add your own rules below, or switch presets on from the preset list.\n\n";

    public static final Preset[] ALL = {
            new Preset("keep_package", Res.s(R.string.keep_all_my_app_s_classes), Res.s(R.string.disables_shrinking_renaming_for_your_own_package_safe_bigger),
                    "-keep class %PKG%.** { *; }\n"),
            new Preset("gson", Res.s(R.string.gson), Res.s(R.string.keeps_generic_type_info_and_serializedname_fields),
                    "-keepattributes Signature\n-keepattributes *Annotation*\n-keep class com.google.gson.reflect.TypeToken { *; }\n" +
                    "-keep class * extends com.google.gson.reflect.TypeToken\n" +
                    "-keepclassmembers,allowobfuscation class * { @com.google.gson.annotations.SerializedName <fields>; }\n" +
                    "# Keep your model classes (change the package):\n#-keep class %PKG%.model.** { *; }\n"),
            new Preset("retrofit_okhttp", Res.s(R.string.retrofit_okhttp), Res.s(R.string.keeps_retrofit_service_interfaces_and_silences_okhttp_warnin),
                    "-dontwarn okhttp3.**\n-dontwarn okio.**\n-dontwarn retrofit2.**\n-dontwarn javax.annotation.**\n" +
                    "-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault\n" +
                    "-keepclassmembers,allowshrinking,allowobfuscation interface * { @retrofit2.http.* <methods>; }\n"),
            new Preset("moshi", Res.s(R.string.moshi), Res.s(R.string.keeps_tojson_fromjson_adapters_and_jsonclass_models),
                    "-keepclassmembers class * { @com.squareup.moshi.FromJson *; @com.squareup.moshi.ToJson *; }\n" +
                    "-keep @com.squareup.moshi.JsonQualifier @interface *\n-keep @com.squareup.moshi.JsonClass class * { *; }\n"),
            new Preset("glide", Res.s(R.string.glide), Res.s(R.string.keeps_glide_modules_and_image_header_parsers),
                    "-keep public class * implements com.bumptech.glide.module.GlideModule\n" +
                    "-keep class * extends com.bumptech.glide.module.AppGlideModule { <init>(...); }\n" +
                    "-keep public enum com.bumptech.glide.load.ImageHeaderParser$** { **[] $VALUES; public *; }\n"),
            new Preset("firebase", Res.s(R.string.firebase_play_services), Res.s(R.string.keeps_firebase_and_google_play_services_classes),
                    "-keep class com.google.firebase.** { *; }\n-keep class com.google.android.gms.** { *; }\n" +
                    "-dontwarn com.google.firebase.**\n-dontwarn com.google.android.gms.**\n" +
                    "# Keep model classes used with Realtime Database / Firestore:\n#-keepclassmembers class %PKG%.model.** { *; }\n"),
            new Preset("room", Res.s(R.string.room), Res.s(R.string.keeps_room_databases_and_entities),
                    "-keep class * extends androidx.room.RoomDatabase\n-keep @androidx.room.Entity class *\n-dontwarn androidx.room.paging.**\n"),
            new Preset("webview_js", Res.s(R.string.webview_javascript_interface), Res.s(R.string.keeps_methods_exposed_with_javascriptinterface),
                    "-keepattributes JavascriptInterface\n-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }\n"),
            new Preset("keep_annotation", Res.s(R.string.honour_keep), Res.s(R.string.keeps_anything_annotated_with_androidx_annotation_keep),
                    "-keep @androidx.annotation.Keep class * { *; }\n-keepclassmembers class * { @androidx.annotation.Keep *; }\n"),
            new Preset("kotlin", Res.s(R.string.kotlin), Res.s(R.string.silences_kotlin_warnings_and_keeps_kotlin_metadata),
                    "-dontwarn kotlin.**\n-keep class kotlin.Metadata { *; }\n-keepclassmembers class **$WhenMappings { <fields>; }\n"),
            new Preset("rxjava", Res.s(R.string.rxjava), Res.s(R.string.silences_rxjava_warnings),
                    "-dontwarn io.reactivex.**\n-dontwarn java.util.concurrent.Flow*\n"),
            new Preset("eventbus", Res.s(R.string.eventbus), Res.s(R.string.keeps_subscribe_methods),
                    "-keepattributes *Annotation*\n-keepclassmembers class * { @org.greenrobot.eventbus.Subscribe <methods>; }\n" +
                    "-keep enum org.greenrobot.eventbus.ThreadMode { *; }\n"),
            new Preset("remove_logs", Res.s(R.string.remove_log_d_v_i_calls), Res.s(R.string.strips_debug_logging_from_release_builds),
                    "-assumenosideeffects class android.util.Log {\n    public static *** d(...);\n    public static *** v(...);\n    public static *** i(...);\n}\n"),
            new Preset("no_obfuscate", Res.s(R.string.don_t_rename_shrink_only), Res.s(R.string.removes_unused_code_but_keeps_readable_names), "-dontobfuscate\n"),
            new Preset("no_optimize", Res.s(R.string.don_t_optimize), Res.s(R.string.skips_r8_s_code_optimizations_use_if_something_breaks), "-dontoptimize\n"),
    };

    private static String open(String id) { return "# >>> preset: " + id + "\n"; }
    private static String close(String id) { return "# <<< preset: " + id + "\n"; }

    public static Preset find(String id) {
        for (Preset p : ALL) if (p.id.equals(id)) return p;
        return null;
    }

    public static boolean isApplied(String text, String id) { return text.contains(open(id)); }

    public static String apply(String text, String id, String pkg) {
        Preset p = find(id);
        if (p == null || isApplied(text, id)) return text;
        String body = p.rules.replace("%PKG%", pkg == null || pkg.isEmpty() ? "com.example.app" : pkg);
        String sep = text.isEmpty() || text.endsWith("\n\n") ? "" : (text.endsWith("\n") ? "\n" : "\n\n");
        return text + sep + open(id) + body + close(id);
    }

    public static String remove(String text, String id) {
        int a = text.indexOf(open(id));
        if (a < 0) return text;
        int b = text.indexOf(close(id), a);
        if (b < 0) return text;
        int end = b + close(id).length();
        while (end < text.length() && text.charAt(end) == '\n' && end + 1 < text.length() && text.charAt(end + 1) == '\n') end++;
        return text.substring(0, a) + text.substring(end);
    }
}
