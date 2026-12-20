package com.ahmaeddev.studio;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.ProjectStore;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The home screen list, ported from the mockup's render() + filter().
 *
 * <p>Two view types: a group header ("Today" / "Earlier") and a project row. The grouping is the
 * mockup's: projects sorted newest first, today's under a "Today" header, everything else under
 * "Earlier", and a group with no visible rows is dropped entirely. Filtering runs over
 * name + package + language + branch, exactly like the mockup's filter().
 *
 * <p>Only fields the current BaseAdapter already read are taken from {@link Project} directly
 * ({@code name}, {@code root}, {@code packageName}, {@code resDir}, {@code apkFile()} and
 * {@link ProjectStore#lastTouched(Project)}). The mockup's language, branch and build status have
 * no equivalent on the model, so they are derived here — see {@link #languageOf}, {@link #branchOf}
 * and {@link #statusOf}. If you add real fields later, swap those three methods out and nothing
 * else changes.
 */
public class ProjectListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public static final int TYPE_HEADER = 0;
    public static final int TYPE_PROJECT = 1;

    public static final String GROUP_TODAY = "Today";
    public static final String GROUP_EARLIER = "Earlier";

    public static final String STATUS_SUCCESS = "success";
    public static final String STATUS_BUILDING = "building";
    public static final String STATUS_FAILED = "failed";
    public static final String STATUS_READY = "ready";

    /** .t0 .. .t3 from the mockup. */
    private static final int[] TILE_COLORS = {
            Color.parseColor("#2f6f9f"),
            Color.parseColor("#7b5ab6"),
            Color.parseColor("#3d8055"),
            Color.parseColor("#a9623c")
    };

    private static final int COL_OK = Color.parseColor("#5fad65");
    private static final int COL_WARN = Color.parseColor("#d9a343");
    private static final int COL_ERR = Color.parseColor("#e0676a");

    /** The mockup's label map. */
    private static String statusLabel(String status) {
        if (STATUS_SUCCESS.equals(status)) return "Build passed";
        if (STATUS_BUILDING.equals(status)) return "Building";
        if (STATUS_FAILED.equals(status)) return "Build failed";
        return "Not built yet";
    }

    private static int statusIcon(String status) {
        if (STATUS_SUCCESS.equals(status)) return R.drawable.ic_status_ok;
        if (STATUS_BUILDING.equals(status)) return R.drawable.ic_status_build;
        if (STATUS_FAILED.equals(status)) return R.drawable.ic_status_err;
        return R.drawable.ic_status_ready;
    }

    /** Rows the adapter emits: either a {@link Header} or a {@link Row}. */
    private static final class Header {
        final String group;

        Header(String group) {
            this.group = group;
        }
    }

    private static final class Row {
        Project project;
        String name;
        String pkg;
        String lang;
        String branch;
        String time;
        String status;
        int color;
    }

    /** Row taps. Wire these to openProject() and projectMenu(). */
    public interface Listener {
        void onProjectOpen(Project project);

        void onProjectMore(Project project, View anchor);
    }

    private final Context ctx;
    private final List<Object> rows = new ArrayList<>();
    private final List<Project> all = new ArrayList<>();
    private final Map<String, String> statusOverride = new HashMap<>();
    private String query = "";
    private Listener listener;

    /** Decoded project icons, keyed by file path — the row binder runs on every scroll. */
    private final LruCache<String, Bitmap> icons = new LruCache<String, Bitmap>(24) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return 1;
        }
    };

    public ProjectListAdapter(Context ctx) {
        this.ctx = ctx;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Replace the data set (newest-first ordering is applied here, not by the caller). */
    public void submit(List<Project> projects) {
        all.clear();
        if (projects != null) all.addAll(projects);
        rebuild();
    }

    /** The search field. Empty or null shows everything, exactly like the mockup. */
    public void setQuery(String q) {
        String next = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        if (next.equals(query)) return;
        query = next;
        rebuild();
    }

    public String getQuery() {
        return query;
    }

    /** True when nothing is on screen — the home screen shows "No projects found" then. */
    public boolean isEmpty() {
        for (Object o : rows) if (o instanceof Row) return false;
        return true;
    }

    public int getVisibleProjectCount() {
        int n = 0;
        for (Object o : rows) if (o instanceof Row) n++;
        return n;
    }

    /** Feed a real build result in (building / success / failed / ready) and the row repaints. */
    public void setStatus(Project p, String status) {
        if (p == null || p.root == null) return;
        statusOverride.put(p.root.getAbsolutePath(), status);
        rebuild();
    }

    // ------------------------------------------------------------------ building the list

    private void rebuild() {
        rows.clear();

        final List<Project> sorted = new ArrayList<>(all);
        Collections.sort(sorted, new Comparator<Project>() {
            @Override public int compare(Project a, Project b) {
                long ta = ProjectStore.lastTouched(a);
                long tb = ProjectStore.lastTouched(b);
                if (ta == tb) return 0;
                return ta > tb ? -1 : 1;      // newest first
            }
        });

        // tile colours follow the unfiltered order, so typing in search never recolours a row
        final int[] colors = new int[sorted.size()];
        for (int i = 0; i < sorted.size(); i++) colors[i] = TILE_COLORS[i % TILE_COLORS.length];

        for (String group : new String[]{GROUP_TODAY, GROUP_EARLIER}) {
            List<Row> bucket = new ArrayList<>();
            for (int i = 0; i < sorted.size(); i++) {
                Project p = sorted.get(i);
                if (!groupOf(p).equals(group)) continue;
                Row r = bindable(p, colors[i]);
                if (!matches(r)) continue;
                bucket.add(r);
            }
            if (bucket.isEmpty()) continue;   // the mockup drops an empty group entirely
            rows.add(new Header(group));
            rows.addAll(bucket);
        }
        notifyDataSetChanged();
    }

    private Row bindable(Project p, int color) {
        Row r = new Row();
        r.project = p;
        r.name = p.name == null ? "" : p.name;
        r.pkg = packageOf(p);
        r.lang = languageOf(p);
        r.branch = branchOf(p);
        r.time = relative(ProjectStore.lastTouched(p));
        r.status = statusOf(p);
        r.color = color;
        return r;
    }

    /** The mockup's filter(): name + package + language + branch, case-insensitive. */
    private boolean matches(Row r) {
        if (query.isEmpty()) return true;
        String hay = (r.name + " " + r.pkg + " " + r.lang + " " + r.branch).toLowerCase(Locale.ROOT);
        return hay.contains(query);
    }

    /** "Today" for anything touched on the current calendar day, "Earlier" for the rest. */
    private static String groupOf(Project p) {
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(ProjectStore.lastTouched(p));
        boolean today = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR);
        return today ? GROUP_TODAY : GROUP_EARLIER;
    }

    /**
     * The mockup's time strings: "now", "12 min", "3 h", "1 d".
     * Kept identical on purpose — no dates, no "ago" suffix.
     */
    static String relative(long when) {
        long delta = System.currentTimeMillis() - when;
        if (delta < 0) delta = 0;
        long min = delta / 60000L;
        if (min < 1) return "now";
        if (min < 60) return min + " min";
        long h = min / 60L;
        if (h < 24) return h + " h";
        return (h / 24L) + " d";
    }

    // ------------------------------------------------------------------ derived fields

    private static String packageOf(Project p) {
        if (p.packageName != null && !p.packageName.trim().isEmpty()) return p.packageName.trim();
        File dir = p.root == null ? null : p.root.getParentFile();
        if (dir == null) return p.root == null ? "" : p.root.getName();
        return dir.getName() + "/" + p.root.getName();
    }

    private static final Map<String, String> LANG_CACHE = new HashMap<>();

    /** Kotlin when the source tree holds a .kt file, Java otherwise. Cached per project. */
    private static String languageOf(Project p) {
        if (p.root == null) return "Kotlin";
        String key = p.root.getAbsolutePath();
        synchronized (LANG_CACHE) {
            String cached = LANG_CACHE.get(key);
            if (cached != null) return cached;
        }
        String lang = scanLanguage(p.root, new int[]{400});
        if (lang == null) lang = "Kotlin";
        synchronized (LANG_CACHE) {
            LANG_CACHE.put(key, lang);
        }
        return lang;
    }

    private static String scanLanguage(File dir, int[] budget) {
        File[] kids = dir.listFiles();
        if (kids == null) return null;
        for (File k : kids) {
            if (!k.isFile()) continue;
            String n = k.getName();
            if (n.endsWith(".kt")) return "Kotlin";
            if (n.endsWith(".java")) return "Java";
        }
        for (File k : kids) {
            if (budget[0] <= 0) return null;
            if (!k.isDirectory()) continue;
            String n = k.getName();
            if (n.startsWith(".") || n.startsWith("build")) continue;   // .git, build/, buildSrc/
            budget[0]--;
            String found = scanLanguage(k, budget);
            if (found != null) return found;
        }
        return null;
    }

    private static final Map<String, String> BRANCH_CACHE = new HashMap<>();

    /** The checked-out branch from .git/HEAD; "main" when the project is not a repository. */
    private static String branchOf(Project p) {
        if (p.root == null) return "main";
        String key = p.root.getAbsolutePath();
        synchronized (BRANCH_CACHE) {
            String cached = BRANCH_CACHE.get(key);
            if (cached != null) return cached;
        }
        String branch = readHead(new File(p.root, ".git/HEAD"));
        synchronized (BRANCH_CACHE) {
            BRANCH_CACHE.put(key, branch);
        }
        return branch;
    }

    private static String readHead(File head) {
        if (!head.isFile()) return "main";
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(head));
            String line = r.readLine();
            if (line == null) return "main";
            line = line.trim();
            if (line.startsWith("ref:")) {
                String ref = line.substring(4).trim();
                int slash = ref.lastIndexOf('/');
                String name = slash >= 0 ? ref.substring(slash + 1) : ref;
                return name.isEmpty() ? "main" : name;
            }
            return line.isEmpty() ? "main" : line.substring(0, Math.min(7, line.length()));
        } catch (Exception e) {
            return "main";
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) { }
        }
    }

    /** A built APK means the last build passed; otherwise the project has not been built yet. */
    private String statusOf(Project p) {
        if (p.root != null) {
            String forced = statusOverride.get(p.root.getAbsolutePath());
            if (forced != null) return forced;
        }
        try {
            if (p.apkFile().isFile()) return STATUS_SUCCESS;
        } catch (Exception ignored) { }
        return STATUS_READY;
    }

    // ------------------------------------------------------------------ RecyclerView plumbing

    @Override public int getItemCount() {
        return rows.size();
    }

    @Override public int getItemViewType(int position) {
        return rows.get(position) instanceof Header ? TYPE_HEADER : TYPE_PROJECT;
    }

    @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(ctx);
        if (viewType == TYPE_HEADER) {
            return new HeaderVH(inf.inflate(R.layout.item_header, parent, false));
        }
        return new RowVH(inf.inflate(R.layout.item_project, parent, false));
    }

    @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
        Object item = rows.get(position);
        if (holder instanceof HeaderVH) {
            bindHeader((HeaderVH) holder, (Header) item);
        } else {
            bindRow((RowVH) holder, (Row) item);
        }
    }

    private void bindHeader(HeaderVH h, Header header) {
        boolean today = GROUP_TODAY.equals(header.group);
        h.icon.setImageResource(today ? R.drawable.ic_group_today : R.drawable.ic_group_earlier);
        h.icon.setColorFilter(text2());
        h.label.setText(header.group);
        h.label.setTextColor(text2());
    }

    private void bindRow(RowVH h, final Row r) {
        // tile: colour + 12dp radius, drawn here so no per-project drawable is needed
        GradientDrawable tile = new GradientDrawable();
        tile.setShape(GradientDrawable.RECTANGLE);
        tile.setCornerRadius(dp(12));
        tile.setColor(r.color);
        h.icon.setBackground(tile);

        Bitmap bm = iconFor(r.project);
        if (bm != null) {
            h.icon.setPadding(0, 0, 0, 0);
            h.icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
            h.icon.setImageBitmap(bm);
        } else {
            int pad = dp(11);
            h.icon.setPadding(pad, pad, pad, pad);
            h.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            h.icon.setImageResource(R.mipmap.ic_launcher);
        }

        h.name.setText(r.name);
        h.sub.setText(r.pkg);

        h.lang.setText(r.lang);
        h.langIcon.setImageResource("Java".equalsIgnoreCase(r.lang)
                ? R.drawable.ic_lang_java : R.drawable.ic_lang_kotlin);
        h.langIcon.setColorFilter(text2());

        h.branch.setText(r.branch);
        h.branchIcon.setColorFilter(text2());

        h.time.setText(r.time);
        h.timeIcon.setColorFilter(text2());

        int col = statusColor(r.status);
        h.status.setText(statusLabel(r.status));
        h.status.setTextColor(col);
        h.statusIcon.setImageResource(statusIcon(r.status));
        h.statusIcon.setColorFilter(col);

        final Project p = r.project;
        h.itemView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (listener != null) listener.onProjectOpen(p);
            }
        });
        h.itemView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (listener != null) listener.onProjectMore(p, v);
                return true;
            }
        });
        h.more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (listener != null) listener.onProjectMore(p, v);
            }
        });
    }

    /** The project's own launcher icon when it has one, like the mockup's <img> in the tile. */
    private Bitmap iconFor(Project p) {
        if (p.resDir == null) return null;
        File f = new File(p.resDir, "mipmap-xhdpi/ic_launcher.png");
        if (!f.isFile()) return null;
        String key = f.getAbsolutePath();
        Bitmap cached = icons.get(key);
        if (cached != null) return cached;
        Bitmap bm;
        try {
            bm = BitmapFactory.decodeFile(key);
        } catch (Throwable t) {
            return null;
        }
        if (bm != null) icons.put(key, bm);
        return bm;
    }

    private int text2() {
        try {
            return ContextCompat.getColor(ctx, R.color.ide_text2);
        } catch (Throwable t) {
            return Color.parseColor("#9da0a8");
        }
    }

    private int statusColor(String status) {
        if (STATUS_SUCCESS.equals(status)) return COL_OK;
        if (STATUS_BUILDING.equals(status)) return COL_WARN;
        if (STATUS_FAILED.equals(status)) return COL_ERR;
        return text2();
    }

    private int dp(int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    static final class HeaderVH extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView label;

        HeaderVH(View v) {
            super(v);
            icon = v.findViewById(R.id.ivGroupIcon);
            label = v.findViewById(R.id.tvGroupLabel);
        }
    }

    static final class RowVH extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name;
        final TextView sub;
        final TextView lang;
        final ImageView langIcon;
        final TextView branch;
        final ImageView branchIcon;
        final TextView time;
        final ImageView timeIcon;
        final TextView status;
        final ImageView statusIcon;
        final ImageButton more;

        RowVH(View v) {
            super(v);
            icon = v.findViewById(R.id.ivIcon);
            name = v.findViewById(R.id.tvName);
            sub = v.findViewById(R.id.tvSub);
            lang = v.findViewById(R.id.tvLang);
            langIcon = v.findViewById(R.id.ivLang);
            branch = v.findViewById(R.id.tvBranch);
            branchIcon = v.findViewById(R.id.ivBranch);
            time = v.findViewById(R.id.tvDate);
            timeIcon = v.findViewById(R.id.ivTime);
            status = v.findViewById(R.id.tvStatus);
            statusIcon = v.findViewById(R.id.ivStatus);
            more = v.findViewById(R.id.ivChevron);
        }
    }
}
