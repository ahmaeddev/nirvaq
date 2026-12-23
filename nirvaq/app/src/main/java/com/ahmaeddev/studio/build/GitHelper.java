package com.ahmaeddev.studio.build;

import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.ide.LogStore;
import com.ahmaeddev.studio.R;

import org.eclipse.jgit.api.CloneCommand;
import org.eclipse.jgit.api.CreateBranchCommand;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.lib.ProgressMonitor;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.treewalk.filter.PathFilterGroup;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.PullResult;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.PushResult;
import org.eclipse.jgit.transport.RemoteRefUpdate;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;

import java.io.ByteArrayOutputStream;
import java.io.File;

/** Thin wrapper over JGit: clone, status, commit, pull, push, branches and diffs. */
public final class GitHelper {
    private GitHelper() {}

    public static boolean isRepo(File root) {
        return new File(root, ".git").exists();
    }

    /**
     * A message a screen can show when a git call fails. JGit's own messages are often a stack
     * trace's worth of nothing, and a null message would leave a blank dialog.
     */
    public static String describe(Throwable t) {
        if (t == null) return "Git failed";
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) m = t.getClass().getName();
        if (t instanceof android.os.NetworkOnMainThreadException
                || m.contains("NetworkOnMainThread")) {
            return "Git ran on the main thread and Android refused the network call it made.\n\n" + m;
        }
        return m;
    }

    /**
     * Writes {@code user.name}/{@code user.email} into the repository itself. Best effort: a
     * repository that refuses this is still usable with the author passed to the commit.
     */
    public static void ensureIdentity(File root, String name, String email) {
        try (Git g = Git.open(root)) {
            StoredConfig c = g.getRepository().getConfig();
            c.setString("user", null, "name", name == null || name.trim().isEmpty() ? GitEnv.name() : name.trim());
            c.setString("user", null, "email", email == null || email.trim().isEmpty() ? GitEnv.email() : email.trim());
            // the app's own folder has no file modes to speak of, and Android mtimes are not git's
            c.setBoolean("core", null, "filemode", false);
            c.setBoolean("core", null, "trustctime", false);
            c.save();
        } catch (Throwable t) {
            LogStore.w("Git", "cannot write the repository identity: " + t);
        }
    }

    /** The branch a checkout is on, from {@code .git/HEAD} alone: no JGit, no disk-heavy work. */
    public static String currentBranch(File root) {
        try {
            File f = new File(root, ".git" + File.separator + "HEAD");
            if (!f.isFile()) return "";
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                byte[] b = new byte[512];
                int n;
                while ((n = in.read(b)) > 0 && buf.size() < 4096) buf.write(b, 0, n);
            }
            String head = buf.toString("UTF-8").trim();
            if (head.startsWith("ref:")) {
                String ref = head.substring(4).trim();
                int i = ref.lastIndexOf('/');
                return i >= 0 ? ref.substring(i + 1) : ref;
            }
            return head.length() > 8 ? head.substring(0, 8) : head;
        } catch (Throwable t) {
            return "";
        }
    }

    public static String repoName(String url) {
        String u = url.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (u.endsWith(".git")) u = u.substring(0, u.length() - 4);
        int i = Math.max(u.lastIndexOf('/'), u.lastIndexOf(':'));
        String n = i >= 0 ? u.substring(i + 1) : u;
        return n.isEmpty() ? "repo" : n;
    }

    private static CredentialsProvider creds(String user, String token) {
        if (token == null || token.isEmpty()) return null;
        if (user == null || user.isEmpty()) return new UsernamePasswordCredentialsProvider(token, "");
        return new UsernamePasswordCredentialsProvider(user, token);
    }

    public static void clone(String url, File dir, String branch, String user, String token) throws Exception {
        clone(url, dir, branch, user, token, false, null);
    }

    /**
     * The same clone with the knobs this engine can really turn on: a progress monitor the caller
     * watches, one branch only, and tag objects skipped.
     *
     * <p>JGit 5.13 has no shallow-clone support, so "fast" means exactly this and nothing more:
     * the other branches and the tags are not fetched.</p>
     */
    public static void clone(String url, File dir, String branch, String user, String token,
                             boolean fast, ProgressMonitor monitor) throws Exception {
        GitEnv.install();
        CloneCommand c = Git.cloneRepository().setURI(url.trim()).setDirectory(dir);
        if (branch != null && !branch.trim().isEmpty()) c.setBranch(branch.trim());
        if (fast) c.setCloneAllBranches(false).setNoTags();
        if (monitor != null) c.setProgressMonitor(monitor);
        CredentialsProvider cp = creds(user, token);
        if (cp != null) c.setCredentialsProvider(cp);
        Git g = c.call();
        g.close();
    }

    /** A real {@code git init}: writes .git inside {@code dir} on the branch asked for. */
    public static String init(File dir, String branch) throws Exception {
        GitEnv.install();
        String b = branch == null || branch.trim().isEmpty() ? "main" : branch.trim();
        try (Git g = Git.init().setDirectory(dir).setInitialBranch(b).call()) {
            return g.getRepository().getBranch();
        }
    }

    public static String status(File root) throws Exception {
        GitEnv.install();
        try (Git g = Git.open(root)) {
            Status s = g.status().call();
            StringBuilder sb = new StringBuilder();
            sb.append("Branch: ").append(g.getRepository().getBranch()).append("\n\n");
            section(sb, Res.s(R.string.added), s.getAdded());
            section(sb, Res.s(R.string.changed), s.getChanged());
            section(sb, Res.s(R.string.modified), s.getModified());
            section(sb, Res.s(R.string.removed), s.getRemoved());
            section(sb, Res.s(R.string.missing), s.getMissing());
            section(sb, Res.s(R.string.untracked), s.getUntracked());
            section(sb, Res.s(R.string.conflicting), s.getConflicting());
            if (s.isClean()) sb.append("Working tree clean.");
            return sb.toString().trim();
        }
    }

    private static void section(StringBuilder sb, String title, java.util.Set<String> files) {
        if (files == null || files.isEmpty()) return;
        sb.append(title).append(" (").append(files.size()).append("):\n");
        int n = 0;
        for (String f : files) {
            if (n++ >= 40) { sb.append("  …\n"); break; }
            sb.append("  ").append(f).append('\n');
        }
        sb.append('\n');
    }

    public static String commit(File root, String message, String name, String email) throws Exception {
        GitEnv.install();
        ensureIdentity(root, name, email);
        String n = name == null || name.trim().isEmpty() ? GitEnv.name() : name.trim();
        String e = email == null || email.trim().isEmpty() ? GitEnv.email() : email.trim();
        try (Git g = Git.open(root)) {
            g.add().addFilepattern(".").call();
            g.add().setUpdate(true).addFilepattern(".").call();
            org.eclipse.jgit.revwalk.RevCommit rc = g.commit().setMessage(message).setAuthor(n, e).setCommitter(n, e).call();
            if (rc == null) return "Nothing to commit: the working tree is unchanged";
            return "Committed " + rc.getId().abbreviate(8).name() + ": " + message;
        }
    }

    /** Local branch names. */
    public static java.util.List<String> branches(File root) throws Exception {
        GitEnv.install();
        java.util.List<String> out = new java.util.ArrayList<>();
        try (Git g = Git.open(root)) {
            for (Ref r : g.branchList().call()) out.add(Repository.shortenRefName(r.getName()));
        }
        return out;
    }

    public static String createBranch(File root, String name, boolean checkout) throws Exception {
        GitEnv.install();
        try (Git g = Git.open(root)) {
            if (checkout) {
                g.checkout().setCreateBranch(true).setName(name)
                        .setUpstreamMode(CreateBranchCommand.SetupUpstreamMode.TRACK).call();
                return "Switched to new branch " + name;
            }
            g.branchCreate().setName(name).call();
            return "Branch " + name + " created";
        }
    }

    public static String checkout(File root, String name) throws Exception {
        GitEnv.install();
        try (Git g = Git.open(root)) {
            g.checkout().setName(name).call();
            return "On branch " + name;
        }
    }

    public static String merge(File root, String name) throws Exception {
        GitEnv.install();
        try (Git g = Git.open(root)) {
            org.eclipse.jgit.api.MergeResult r = g.merge().include(g.getRepository().findRef(name)).call();
            return r.getMergeStatus().toString();
        }
    }

    /** Working-tree changes as unified diff text (empty when the tree is clean). */
    public static String diff(File root) throws Exception {
        GitEnv.install();
        try (Git g = Git.open(root)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (DiffFormatter fmt = new DiffFormatter(out)) {
                fmt.setRepository(g.getRepository());
                java.util.List<DiffEntry> entries = g.diff().call();
                for (DiffEntry e : entries) {
                    out.write(("== " + e.getChangeType() + "  " + e.getNewPath() + "\n").getBytes("UTF-8"));
                    fmt.format(e);
                }
                fmt.flush();
            }
            String text = out.toString("UTF-8");
            return text.trim().isEmpty() ? "" : text;
        }
    }

    public static String pull(File root, String user, String token) throws Exception {
        GitEnv.install();
        try (Git g = Git.open(root)) {
            PullResult r = g.pull().setCredentialsProvider(creds(user, token)).call();
            return r.isSuccessful() ? "Pull successful." : "Pull finished with conflicts or problems:\n" + r;
        }
    }

    public static String push(File root, String user, String token) throws Exception {
        GitEnv.install();
        try (Git g = Git.open(root)) {
            StringBuilder sb = new StringBuilder();
            Iterable<PushResult> rs = g.push().setCredentialsProvider(creds(user, token)).call();
            for (PushResult pr : rs) {
                for (RemoteRefUpdate u : pr.getRemoteUpdates()) {
                    sb.append(u.getRemoteName()).append(": ").append(u.getStatus()).append('\n');
                }
            }
            return sb.length() == 0 ? "Pushed." : sb.toString().trim();
        }
    }
}
