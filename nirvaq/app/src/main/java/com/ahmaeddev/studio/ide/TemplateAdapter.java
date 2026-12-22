package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

public class TemplateAdapter extends ListAdapter<Template, TemplateAdapter.VH> {

    public interface OnPick {
        void pick(Template t);
    }

    private final OnPick cb;

    public TemplateAdapter(OnPick cb) {
        super(new DiffUtil.ItemCallback<Template>() {
            @Override
            public boolean areItemsTheSame(@NonNull Template a, @NonNull Template b) {
                return a.id.equals(b.id);
            }

            @Override
            public boolean areContentsTheSame(@NonNull Template a, @NonNull Template b) {
                return a.id.equals(b.id);
            }
        });
        this.cb = cb;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_template, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Template t = getItem(position);
        h.name.setText(t.name);
        h.desc.setText(t.desc);
        h.tag.setText(t.tag);
        h.pv.setSource("previews/" + t.id + ".xml");
        h.card.setOnClickListener(v -> cb.pick(t));
    }

    static class VH extends RecyclerView.ViewHolder {
        final View card;
        final PreviewView pv;
        final TextView name, desc, tag;

        VH(View v) {
            super(v);
            card = v.findViewById(R.id.tcard);
            pv = v.findViewById(R.id.pv);
            name = v.findViewById(R.id.tName);
            desc = v.findViewById(R.id.tDesc);
            tag = v.findViewById(R.id.tTag);
            Ui.press(card, card, 0.97f);
        }
    }
}
