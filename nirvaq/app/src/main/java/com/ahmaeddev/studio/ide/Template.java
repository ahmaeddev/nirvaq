package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

public class Template {
    public final String id, category, tag, name, desc, glyph;

    Template(String id, String category, String tag, String name, String desc, String glyph) {
        this.id = id;
        this.category = category;
        this.tag = tag;
        this.name = name;
        this.desc = desc;
        this.glyph = glyph;
    }

    public boolean isCompose() {
        return "compose".equals(category);
    }

    public boolean matches(String q) {
        if (q.isEmpty()) return true;
        String s = (name + " " + desc + " " + tag).toLowerCase();
        return s.contains(q.toLowerCase());
    }
}
