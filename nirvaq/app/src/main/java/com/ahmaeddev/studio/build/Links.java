package com.ahmaeddev.studio.build;

import android.content.Context;

import com.ahmaeddev.studio.core.Net;
import com.ahmaeddev.studio.ide.Maven;
import com.ahmaeddev.studio.ide.Shell;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Every address this app downloads from, in one place, so a screen can ask each of them
 * "do you still answer" and show the answer.
 *
 * <p>The links are the real ones the engine uses: the SDK packages the SDK screen installs, the NDK
 * archives the C/C++ screen installs, the repositories the library resolver reads, and the rootfs and
 * proot the terminal installs. Nothing is listed here that no part of the app downloads.</p>
 */
public final class Links {
    private Links() {}

    /** One address, with what it is for. */
    public static final class Item {
        public final String group, label, url, note;

        public Item(String group, String label, String url, String note) {
            this.group = group;
            this.label = label;
            this.url = url;
            this.note = note;
        }
    }

    /** What a check found. */
    public static final class Result {
        public final Item item;
        public final boolean ok;
        public final String text;

        Result(Item item, boolean ok, String text) {
            this.item = item;
            this.ok = ok;
            this.text = text;
        }
    }

    public static List<Item> items(Context c) {
        List<Item> out = new ArrayList<>();
        for (SdkRepo.Entry e : SdkRepo.ALL) {
            out.add(new Item(e.kind.group, e.label, e.url(), e.path() + " \u00B7 " + com.ahmaeddev.studio.core.FileUtil.human(e.size)));
        }
        for (NdkToolchain.Entry e : NdkToolchain.ALL) {
            out.add(new Item("NDK", e.label, e.url, e.hostAbi + " host \u00B7 " + com.ahmaeddev.studio.core.FileUtil.human(e.size)));
        }
        for (Maven.Repo r : Maven.repos()) {
            out.add(new Item("MAVEN", r.name + (r.on ? "" : " (off)"), r.url, "artifact repository"));
        }
        out.add(new Item("TERMINAL", "Debian rootfs", Shell.rootfsUrl(), "arm64 rootfs archive"));
        out.add(new Item("TERMINAL", "proot package", Shell.prootUrl(), "the jail the terminal enters"));
        out.add(new Item("TOOLS", "Android SDK repository index", SdkRepo.INDEX_URL,
                "the catalogue the SDK screen reads versions from"));
        return out;
    }

    /**
     * Asks one address for its headers and says what came back.
     *
     * <p>Only the first byte is requested, so a check costs a few hundred bytes even when the file
     * behind the address is a 60 MB SDK package: the status, the real size and the time it took
     * are what the screen shows.</p>
     */
    public static Result probe(Item item) {
        // a repository is asked about the artifacts it should serve, not only about its root: a
        // Maven host that answers the root with a 404 is still perfectly usable
        if ("MAVEN".equals(item.group)) {
            for (Maven.Repo r : Maven.repos()) {
                if (item.url.equals(r.url)) {
                    String text = Maven.probe(r);
                    return new Result(item, !text.startsWith("no answer"), text);
                }
            }
        }
        try {
            Net.Head h = Net.head(item.url);
            if (h.ok()) return new Result(item, true, h.text());
            return new Result(item, false, h.text());
        } catch (IOException e) {
            return new Result(item, false, e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }
}
