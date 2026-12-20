package com.ahmaeddev.studio.newui;

import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.ahmaeddev.studio.R;

import java.util.ArrayList;
import java.util.List;

/**
 * The 2-column template grid (mockup {@code #grid}).
 *
 * <p>Filtering follows {@code gfilter()}: the visible set is recomputed from the full catalog and
 * the adapter snaps to it with {@code notifyDataSetChanged()} - the mockup uses the {@code hidden}
 * attribute, so cards disappear without an animation.</p>
 */
public final class TemplateAdapter extends RecyclerView.Adapter<TemplateAdapter.Holder> {

    public interface OnTemplateClick {
        void onTemplate(Template template);
    }

    private final List<Template> source;
    private final List<Template> shown = new ArrayList<>();
    private final OnTemplateClick click;
    private String category = TemplateCatalog.CAT_ALL;
    private String query = "";

    public TemplateAdapter(List<Template> templates, OnTemplateClick click) {
        this.source = new ArrayList<>(templates);
        this.click = click;
        rebuild();
    }

    /** Category AND text filter, exactly as {@code gfilter()} does it. */
    public void setFilter(String category, String query) {
        this.category = category == null ? TemplateCatalog.CAT_ALL : category;
        this.query = query == null ? "" : query;
        rebuild();
        notifyDataSetChanged();
    }

    /** How many cards are currently visible - drives the "No templates found" line. */
    public int visibleCount() {
        return shown.size();
    }

    private void rebuild() {
        shown.clear();
        for (Template t : source) {
            if (TemplateCatalog.matches(t, category, query)) shown.add(t);
        }
    }

    @Override
    public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.ide_item_template, parent, false);
        final Holder holder = new Holder(v);
        v.setOnClickListener(new View.OnClickListener() {
            @SuppressWarnings("deprecation")
            @Override public void onClick(View view) {
                int pos = holder.getAdapterPosition();
                if (pos == RecyclerView.NO_POSITION || pos >= shown.size()) return;
                click.onTemplate(shown.get(pos));
            }
        });
        // .tc:active{transform:scale(.98)} - instant, no transition declared in the mockup.
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    view.animate().scaleX(0.98f).scaleY(0.98f).setDuration(0L).start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(0L).start();
                }
                return false;
            }
        });
        return holder;
    }

    @Override public void onBindViewHolder(Holder holder, int position) {
        holder.bind(shown.get(position));
    }

    @Override public int getItemCount() {
        return shown.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        private final TemplatePreviewView preview;
        private final TextView name;
        private final TextView desc;

        Holder(View itemView) {
            super(itemView);
            preview = itemView.findViewById(R.id.ivPreview);
            name = itemView.findViewById(R.id.tvTemplateName);
            desc = itemView.findViewById(R.id.tvTemplateDesc);
        }

        void bind(Template template) {
            if (preview != null) preview.setPreview(template.preview);
            if (name != null) name.setText(template.name);
            if (desc != null) desc.setText(template.desc);
        }
    }
}
