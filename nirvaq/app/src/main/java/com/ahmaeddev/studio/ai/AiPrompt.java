package com.ahmaeddev.studio.ai;

import android.content.Context;

import com.ahmaeddev.studio.core.Prefs;
import com.ahmaeddev.studio.core.Project;

/** The instructions the assistant works under, and how much of the conversation it is handed. */
public final class AiPrompt {
    private AiPrompt() {}

    public static String system(Context c, Project p, String openFile) {
        StringBuilder b = new StringBuilder();
        b.append("You are the coding assistant inside NIRVAQ IDE, running on the user's own device.\n")
                .append("Write in English, structured for a small screen, with short lines and fenced code blocks.\n")
                .append("You work on the project that is open right now; the tools you can call act on it directly.\n")
                .append("Read before you write: look at the real files instead of guessing their contents.\n")
                .append("Prefer the smallest change that fixes the problem, and say plainly when you are unsure.\n")
                .append("Never claim a build, a test or a device run happened unless a tool reported it.\n");
        if (openFile != null && !openFile.isEmpty()) b.append("The file open in the editor is ").append(openFile).append(".\n");
        if (p != null) {
            b.append("\nProject: ").append(p.name).append("\n")
                    .append("Application id: ").append(p.packageName).append("\n")
                    .append("Version: ").append(p.versionName).append(" (").append(p.versionCode).append(")\n")
                    .append("SDK range: min ").append(p.minSdk).append(", target ").append(p.targetSdk).append("\n")
                    .append("Build types: ").append(p.activeBuildType).append(p.activeFlavor.isEmpty() ? "" : " / " + p.activeFlavor)
                    .append("; modules: ").append(p.modules.isEmpty() ? "app only" : String.valueOf(p.modules.size() + 1))
                    .append("\nDependencies: ").append(p.dependencies.isEmpty() ? "none" : String.valueOf(p.dependencies.size()))
                    .append('\n');
        }
        String extra = Prefs.str(c, Prefs.AI_EXTRA, "");
        if (!extra.trim().isEmpty()) b.append("\nThe user asked for this as well: ").append(extra.trim()).append('\n');
        return b.toString();
    }

    /** How many earlier turns are sent: the setting keeps a long chat from overflowing the model. */
    public static int historyLimit(Context c) {
        int mode = Prefs.num(c, Prefs.AI_CTX, 1);
        if (mode == 0) return 6;
        if (mode == 2) return 40;
        return 16;
    }
}
