package com.ahmaeddev.studio.ide;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.security.Key;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.Locale;

/** Per-project release signing configuration (keystore copy, alias, passwords, signature schemes). */
public final class Signing {
    private Signing() {}

    public static final class Info {
        public String subject, expires, type;
        public boolean expired;
    }

    private static String k(Project p, String f) {
        return "sg_" + p.id + "_" + f;
    }

    public static File storeFile(Context c, Project p) {
        String n = Prefs.getS(k(p, "store"), "");
        return n.isEmpty() ? null : new File(new File(c.getFilesDir(), "keystores"), n);
    }

    public static String storeName(Project p) { return Prefs.getS(k(p, "name"), ""); }
    public static String alias(Project p) { return Prefs.getS(k(p, "alias"), ""); }
    public static String storePass(Project p) { return Prefs.getS(k(p, "spass"), ""); }
    public static String keyPass(Project p) { return Prefs.getS(k(p, "kpass"), ""); }
    public static boolean scheme(Project p, int v) { return Prefs.getB(k(p, "v" + v), v != 4); }

    public static void setAlias(Project p, String v) { Prefs.s(k(p, "alias"), v); }
    public static void setStorePass(Project p, String v) { Prefs.s(k(p, "spass"), v); }
    public static void setKeyPass(Project p, String v) { Prefs.s(k(p, "kpass"), v); }
    public static void setScheme(Project p, int v, boolean on) { Prefs.b(k(p, "v" + v), on); }

    public static void setStore(Project p, String fileName, String displayName) {
        Prefs.s(k(p, "store"), fileName);
        Prefs.s(k(p, "name"), displayName);
    }

    public static void clear(Context c, Project p) {
        File f = storeFile(c, p);
        if (f != null) f.delete();
        for (String s : new String[]{"store", "name", "alias", "spass", "kpass"}) Prefs.s(k(p, s), "");
    }

    /** Loads the keystore and the key. Returns details, or throws with a readable message. */
    public static Info verify(Context c, Project p) throws Exception {
        File f = storeFile(c, p);
        if (f == null || !f.exists()) throw new Exception("No keystore selected");
        if (alias(p).isEmpty()) throw new Exception("Enter the key alias");
        char[] sp = storePass(p).toCharArray();
        KeyStore ks = null;
        String used = null;
        Exception last = null;
        for (String type : new String[]{"PKCS12", "BKS", "JKS"}) {
            try (FileInputStream in = new FileInputStream(f)) {
                KeyStore t = KeyStore.getInstance(type);
                t.load(in, sp);
                ks = t;
                used = type;
                break;
            } catch (Exception e) {
                last = e;
            }
        }
        if (ks == null) {
            String m = last != null && last.getMessage() != null ? last.getMessage() : "";
            if (m.toLowerCase(Locale.ROOT).contains("password")) throw new Exception("Wrong store password");
            throw new Exception("This file is not a PKCS12 or BKS keystore. Convert a JKS file with: keytool -importkeystore -deststoretype pkcs12");
        }
        if (!ks.containsAlias(alias(p))) throw new Exception("Alias \u201C" + alias(p) + "\u201D was not found in the keystore");
        String kp = keyPass(p).isEmpty() ? storePass(p) : keyPass(p);
        Key key;
        try {
            key = ks.getKey(alias(p), kp.toCharArray());
        } catch (Exception e) {
            throw new Exception("Wrong key password");
        }
        if (key == null) throw new Exception("The alias does not hold a private key");
        Info info = new Info();
        info.type = used;
        java.security.cert.Certificate cert = ks.getCertificate(alias(p));
        if (cert instanceof X509Certificate) {
            X509Certificate x = (X509Certificate) cert;
            info.subject = x.getSubjectX500Principal().getName();
            info.expires = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(x.getNotAfter());
            info.expired = x.getNotAfter().getTime() < System.currentTimeMillis();
        } else {
            info.subject = "Unknown";
            info.expires = "Unknown";
        }
        return info;
    }

    /** A one-line problem for a release build, or null when the signing config is usable. */
    public static String releaseProblem(Context c, Project p) {
        try {
            Info i = verify(c, p);
            return i.expired ? "The signing certificate expired on " + i.expires : null;
        } catch (Exception e) {
            return e.getMessage();
        }
    }

    public static String schemes(Project p) {
        StringBuilder sb = new StringBuilder();
        for (int v = 1; v <= 4; v++) if (scheme(p, v)) sb.append(sb.length() > 0 ? " + " : "").append('v').append(v);
        return sb.length() == 0 ? "none" : sb.toString();
    }
}
