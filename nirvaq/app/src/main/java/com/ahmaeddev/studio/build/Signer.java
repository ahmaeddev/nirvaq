package com.ahmaeddev.studio.build;

import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;

import java.io.File;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Signs an APK or a bundle with a keystore, and verifies what was written. */
public final class Signer {
    private Signer() {}

    /** Key material for signing. */
    public static final class Key {
        public File file;
        public String alias, storePass, keyPass, name;
    }

    /** Which signature schemes an APK carries; the signing settings decide. */
    public static final class Schemes {
        public boolean v1, v2, v3, v4;

        /** What a build used before the schemes became a setting: v1 below API 24, then v2 and v3. */
        public static Schemes standard(int minSdk) {
            Schemes s = new Schemes();
            s.v1 = minSdk < 24;
            s.v2 = true;
            s.v3 = true;
            return s;
        }

        /**
         * The schemes as apksig accepts them: v4 needs v2 or v3 and is dropped without either
         * (apksig refuses the combination outright), and an APK with no scheme at all would be
         * rejected by every installer, so v1 stands in for that.
         */
        public Schemes usable() {
            Schemes s = new Schemes();
            s.v1 = v1;
            s.v2 = v2;
            s.v3 = v3;
            s.v4 = v4 && (v2 || v3);
            if (!s.v1 && !s.v2 && !s.v3 && !s.v4) s.v1 = true;
            return s;
        }

        public boolean isEmpty() { return !v1 && !v2 && !v3 && !v4; }

        /** "v2 v3 v4", in the order the schemes are numbered. */
        public String text() {
            StringBuilder sb = new StringBuilder();
            if (v1) sb.append(" v1");
            if (v2) sb.append(" v2");
            if (v3) sb.append(" v3");
            if (v4) sb.append(" v4");
            return sb.length() == 0 ? "none" : sb.toString().trim();
        }
    }

    /** The detached signature file (v4) of an APK: same path, ".idsig" appended. */
    public static File idsigOf(File apk) {
        return new File(apk.getPath() + ".idsig");
    }

    private static ApkSigner.SignerConfig config(Key k) throws Exception {
        KeyStore ks = KeyTool.load(k.file, k.storePass.toCharArray(), null);
        PrivateKey pk = KeyTool.privateKey(ks, k.alias, k.keyPass.toCharArray());
        if (pk == null) throw new Exception("Key alias '" + k.alias + "' not found in " + k.name);
        Certificate[] chain = ks.getCertificateChain(k.alias);
        List<X509Certificate> certs = new ArrayList<>();
        for (Certificate cert : chain) certs.add((X509Certificate) cert);
        return new ApkSigner.SignerConfig.Builder("CERT", pk, certs).build();
    }

    /** Signs with the schemes a build of this minSdk used before they were a setting. */
    public static String sign(Key k, File unsigned, File out, int minSdk) throws Exception {
        return sign(k, unsigned, out, minSdk, Schemes.standard(minSdk));
    }

    /**
     * Signs an APK with the chosen schemes and returns the key's name.
     *
     * <p>v4 does not live inside the APK: it is the detached {@code .idsig} file written next to it,
     * which is how an incremental install verifies the parts it did not download. A previous
     * signature is deleted first, so a build that stops using v4 cannot leave a stale file that
     * claims to belong to this APK.</p>
     */
    public static String sign(Key k, File unsigned, File out, int minSdk, Schemes schemes) throws Exception {
        Schemes s = (schemes == null ? Schemes.standard(minSdk) : schemes).usable();
        if (out.exists()) out.delete();
        File idsig = idsigOf(out);
        if (idsig.exists() && !idsig.delete()) throw new Exception("The previous " + idsig.getName() + " cannot be replaced");
        ApkSigner.Builder b = new ApkSigner.Builder(Collections.singletonList(config(k)))
                .setInputApk(unsigned)
                .setOutputApk(out)
                .setMinSdkVersion(Math.max(1, minSdk))
                .setV1SigningEnabled(s.v1)
                .setV2SigningEnabled(s.v2)
                .setV3SigningEnabled(s.v3)
                .setV4SigningEnabled(s.v4);
        if (s.v4) b.setV4SignatureOutputFile(idsig);
        b.build().sign();
        if (s.v4 && !idsig.isFile()) throw new Exception("v4 signing left no " + idsig.getName());
        return k.name;
    }

    /** Signs an Android App Bundle: JAR (v1) signature only, as jarsigner would. */
    public static void signBundle(Key k, File unsigned, File out) throws Exception {
        if (out.exists()) out.delete();
        File idsig = idsigOf(out);
        if (idsig.exists()) idsig.delete();
        new ApkSigner.Builder(Collections.singletonList(config(k)))
                .setInputApk(unsigned)
                .setOutputApk(out)
                .setMinSdkVersion(21)
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(false)
                .setV3SigningEnabled(false)
                .build()
                .sign();
    }

    /** Verifies the signature of a signed APK; returns e.g. "v2 v3" or throws with the problems. */
    public static String verify(File apk, int minSdk) throws Exception {
        return verify(apk, minSdk, null);
    }

    /** Verifies a signed APK together with the detached v4 signature, when there is one. */
    public static String verify(File apk, int minSdk, File idsig) throws Exception {
        ApkVerifier.Builder b = new ApkVerifier.Builder(apk).setMinCheckedPlatformVersion(Math.max(1, minSdk));
        if (idsig != null && idsig.isFile()) b.setV4SignatureFile(idsig);
        ApkVerifier.Result r = b.build().verify();
        if (!r.isVerified()) {
            StringBuilder sb = new StringBuilder("Signature verification failed:");
            for (Object e : r.getErrors()) sb.append("\n  ").append(e);
            throw new Exception(sb.toString());
        }
        StringBuilder s = new StringBuilder();
        if (r.isVerifiedUsingV1Scheme()) s.append("v1 ");
        if (r.isVerifiedUsingV2Scheme()) s.append("v2 ");
        if (r.isVerifiedUsingV3Scheme()) s.append("v3 ");
        if (r.isVerifiedUsingV4Scheme()) s.append("v4 ");
        return s.toString().trim();
    }
}
