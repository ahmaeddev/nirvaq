package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Objects;

/** Home list: header, TODAY / EARLIER sections and project cards. Diffed so search filtering animates. */
public class HomeAdapter extends ListAdapter<HomeAdapter.Row, RecyclerView.ViewHolder> {

    public static final int HEADER = 0, SECTION = 1, PROJECT = 2, EMPTY = 3;

    public interface Listener {
        void onNew();
        void onOpenFolder();
        void onClone();
        void onOpen(Row r);
        void onMore(Row r);
    }

    /** Immutable snapshot of what a row shows (so DiffUtil can compare old and new). */
    public static class Row {
        int type;
        String id;
        String title;
        String sub;
        int count;
        String name, pkg, time, lang, branch, status, glyph;
        int tile;
        boolean hasIcon, compact, showPkg;
        long iconStamp;

        static Row header(String sub) {
            Row r = new Row();
            r.type = HEADER;
            r.id = "header";
            r.sub = sub;
            return r;
        }

        static Row section(String title, int count) {
            Row r = new Row();
            r.type = SECTION;
            r.id = "section:" + title;
            r.title = title;
            r.count = count;
            return r;
        }

        static Row empty(String title, String sub) {
            Row r = new Row();
            r.type = EMPTY;
            r.id = "empty";
            r.title = title;
            r.sub = sub;
            return r;
        }

        static Row project(Project p) {
            Row r = new Row();
            r.type = PROJECT;
            r.id = p.id;
            r.name = p.name;
            r.pkg = p.pkg;
            r.time = ProjectRepo.relative(p.opened);
            r.lang = p.language;
            r.branch = p.branch;
            r.status = p.status;
            r.tile = p.tile;
            r.glyph = p.glyph;
            r.hasIcon = p.hasIcon;
            r.iconStamp = p.iconStamp;
            r.compact = Prefs.compact();
            r.showPkg = Prefs.showPackage();
            return r;
        }

        boolean same(Row o) {
            return type == o.type && count == o.count && tile == o.tile && hasIcon == o.hasIcon
                    && iconStamp == o.iconStamp && compact == o.compact && showPkg == o.showPkg
                    && Objects.equals(title, o.title) && Objects.equals(sub, o.sub)
                    && Objects.equals(name, o.name) && Objects.equals(pkg, o.pkg)
                    && Objects.equals(time, o.time) && Objects.equals(lang, o.lang)
                    && Objects.equals(branch, o.branch) && Objects.equals(status, o.status)
                    && Objects.equals(glyph, o.glyph);
        }
    }

    private static final DiffUtil.ItemCallback<Row> DIFF = new DiffUtil.ItemCallback<Row>() {
        @Override
        public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) {
            return a.id.equals(b.id);
        }

        @Override
        public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) {
            return a.same(b);
        }
    };

    private final Listener listener;

    public HomeAdapter(Listener l) {
        super(DIFF);
        listener = l;
    }

    @Override
    public int getItemViewType(int position) {
        return getItem(position).type;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater in = LayoutInflater.from(parent.getContext());
        switch (type) {
            case HEADER:
                return new HeaderVH(in.inflate(R.layout.item_header, parent, false));
            case SECTION:
                return new SectionVH(in.inflate(R.layout.item_section, parent, false));
            case EMPTY:
                return new EmptyVH(in.inflate(R.layout.item_empty, parent, false));
            default:
                return new ProjectVH(in.inflate(R.layout.item_project, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
        Row r = getItem(position);
        if (h instanceof HeaderVH) ((HeaderVH) h).bind(r);
        else if (h instanceof SectionVH) ((SectionVH) h).bind(r);
        else if (h instanceof EmptyVH) ((EmptyVH) h).bind(r);
        else ((ProjectVH) h).bind(r);
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder h) {
        if (h instanceof ProjectVH) ((ProjectVH) h).stopPulse();
    }

    // ---- view holders --------------------------------------------------------------------

    private class HeaderVH extends RecyclerView.ViewHolder {
        final TextView sub;

        HeaderVH(View v) {
            super(v);
            sub = v.findViewById(R.id.sub);
            View n = v.findViewById(R.id.qaNew), o = v.findViewById(R.id.qaOpen), c = v.findViewById(R.id.qaClone);
            n.setOnClickListener(x -> listener.onNew());
            o.setOnClickListener(x -> listener.onOpenFolder());
            c.setOnClickListener(x -> listener.onClone());
            Ui.press(n, n, 0.95f);
            Ui.press(o, o, 0.95f);
            Ui.press(c, c, 0.95f);
        }

        void bind(Row r) {
            sub.setText(r.sub);
        }
    }

    private static class SectionVH extends RecyclerView.ViewHolder {
        final TextView label, count;

        SectionVH(View v) {
            super(v);
            label = v.findViewById(R.id.label);
            count = v.findViewById(R.id.count);
        }

        void bind(Row r) {
            label.setText(r.title);
            count.setText(String.valueOf(r.count));
        }
    }

    private static class EmptyVH extends RecyclerView.ViewHolder {
        final TextView title, sub;

        EmptyVH(View v) {
            super(v);
            title = v.findViewById(R.id.emptyTitle);
            sub = v.findViewById(R.id.emptySub);
        }

        void bind(Row r) {
            title.setText(r.title);
            sub.setText(r.sub);
        }
    }

    private class ProjectVH extends RecyclerView.ViewHolder {
        final View card, open, statusChip, dot, tags;
        final ImageView tile;
        final TextView name, pkg, time, lang, branch, statusText;
        final ImageButton more;
        final IndeterminateBar progress;
        ObjectAnimator pulse;
        String rowId;

        ProjectVH(View v) {
            super(v);
            card = v.findViewById(R.id.card);
            open = v.findViewById(R.id.open);
            tile = v.findViewById(R.id.tile);
            name = v.findViewById(R.id.name);
            pkg = v.findViewById(R.id.pkg);
            time = v.findViewById(R.id.time);
            lang = v.findViewById(R.id.lang);
            branch = v.findViewById(R.id.branch);
            statusChip = v.findViewById(R.id.statusChip);
            tags = v.findViewById(R.id.tags);
            statusText = v.findViewById(R.id.statusText);
            dot = v.findViewById(R.id.dot);
            progress = v.findViewById(R.id.progress);
            more = v.findViewById(R.id.more);

            final int radius = Ui.dp(v.getContext(), 14);
            tile.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline o) {
                    o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
            tile.setClipToOutline(true);

            open.setOnClickListener(x -> listener.onOpen(current()));
            more.setOnClickListener(x -> listener.onMore(current()));
            Ui.press(open, card, 0.985f);
            Ui.press(more, more, 0.88f);
        }

        private Row current() {
            int pos = getBindingAdapterPosition();
            return pos == RecyclerView.NO_POSITION ? null : getItem(pos);
        }

        void bind(Row r) {
            Context c = itemView.getContext();
            rowId = r.id;
            name.setText(r.name);
            pkg.setText(r.pkg);
            time.setText(r.showPkg ? "\u00B7 " + r.time : r.time);
            pkg.setVisibility(r.showPkg ? View.VISIBLE : View.GONE);
            tags.setVisibility(r.compact ? View.GONE : View.VISIBLE);

            // tile: user icon or tinted glyph
            Project entry = new Project();
            entry.id = r.id;
            entry.hasIcon = r.hasIcon;
            Bitmap bmp = Icons.get(c, entry);
            if (bmp != null) {
                tile.setBackground(null);
                tile.setPadding(0, 0, 0, 0);
                tile.clearColorFilter();
                tile.setScaleType(ImageView.ScaleType.CENTER_CROP);
                tile.setImageBitmap(bmp);
            } else {
                int col = Ui.TILE[r.tile % Ui.TILE.length];
                int res = c.getResources().getIdentifier("ic_" + r.glyph, "drawable", c.getPackageName());
                tile.setBackground(Ui.round(Ui.alpha(col, 0.16f), 14, c));
                int pad = Ui.dp(c, 12);
                tile.setPadding(pad, pad, pad, pad);
                tile.setScaleType(ImageView.ScaleType.FIT_CENTER);
                tile.setImageResource(res != 0 ? res : R.drawable.ic_phone);
                tile.setColorFilter(col);
            }

            // language chip
            boolean kotlin = "Kotlin".equals(r.lang);
            lang.setText(r.lang);
            Ui.startIcon(lang, kotlin ? R.drawable.ic_kotlin : R.drawable.ic_coffee, 14,
                    kotlin ? Ui.BADGE[2] : Ui.BADGE[3]);

            // branch chip
            if (r.branch == null || r.branch.isEmpty()) {
                branch.setVisibility(View.GONE);
            } else {
                branch.setVisibility(View.VISIBLE);
                branch.setText(r.branch);
                Ui.startIcon(branch, R.drawable.ic_git, 14, ContextCompat.getColor(c, R.color.text2));
            }

            // status chip
            int color;
            String label;
            boolean building = Project.BUILDING.equals(r.status);
            if (building) {
                color = ContextCompat.getColor(c, R.color.accent);
                label = "Building";
            } else if (Project.FAILED.equals(r.status)) {
                color = ContextCompat.getColor(c, R.color.err);
                label = "Failed";
            } else {
                color = ContextCompat.getColor(c, R.color.ok);
                label = "Ready";
            }
            statusText.setText(label);
            statusText.setTextColor(color);
            dot.setBackgroundTintList(ColorStateList.valueOf(color));
            progress.setVisibility(building ? View.VISIBLE : View.GONE);
            stopPulse();
            if (building) {
                pulse = ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.25f);
                pulse.setDuration(700);
                pulse.setRepeatCount(ObjectAnimator.INFINITE);
                pulse.setRepeatMode(ObjectAnimator.REVERSE);
                pulse.start();
            }
        }

        void stopPulse() {
            if (pulse != null) {
                pulse.cancel();
                pulse = null;
            }
            dot.setAlpha(1f);
        }
    }
}
