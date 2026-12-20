package com.ahmaeddev.studio.newui;

import android.content.Context;


import com.ahmaeddev.studio.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The mockup's eight templates plus its filter predicate.
 *
 * <p>Order, ids, categories, names and descriptions are copied verbatim from the HTML; six
 * templates are {@code views}, two are {@code compose}. The strings come from
 * {@code strings_nirvaq_ide.xml}.</p>
 */
public final class TemplateCatalog {

    public static final String CAT_ALL = "all";
    public static final String CAT_VIEWS = "views";
    public static final String CAT_COMPOSE = "compose";

    private TemplateCatalog() { }

    /** The eight cards, in mockup order (index 0..7). */
    public static List<Template> all(Context c) {
        List<Template> list = new ArrayList<>(8);
        list.add(new Template(TemplatePreviewView.EMPTY, "empty", CAT_VIEWS,
                c.getString(R.string.ide_tpl_empty_name), c.getString(R.string.ide_tpl_empty_desc)));
        list.add(new Template(TemplatePreviewView.BASIC, "basic", CAT_VIEWS,
                c.getString(R.string.ide_tpl_basic_name), c.getString(R.string.ide_tpl_basic_desc)));
        list.add(new Template(TemplatePreviewView.BOTTOM_NAV, "bottom", CAT_VIEWS,
                c.getString(R.string.ide_tpl_bottom_name), c.getString(R.string.ide_tpl_bottom_desc)));
        list.add(new Template(TemplatePreviewView.DRAWER, "drawer", CAT_VIEWS,
                c.getString(R.string.ide_tpl_drawer_name), c.getString(R.string.ide_tpl_drawer_desc)));
        list.add(new Template(TemplatePreviewView.TABS, "tabs", CAT_VIEWS,
                c.getString(R.string.ide_tpl_tabs_name), c.getString(R.string.ide_tpl_tabs_desc)));
        list.add(new Template(TemplatePreviewView.COMPOSE, "compose", CAT_COMPOSE,
                c.getString(R.string.ide_tpl_compose_name), c.getString(R.string.ide_tpl_compose_desc)));
        list.add(new Template(TemplatePreviewView.LIST, "list", CAT_COMPOSE,
                c.getString(R.string.ide_tpl_list_name), c.getString(R.string.ide_tpl_list_desc)));
        list.add(new Template(TemplatePreviewView.NO_ACTIVITY, "none", CAT_VIEWS,
                c.getString(R.string.ide_tpl_none_name), c.getString(R.string.ide_tpl_none_desc)));
        return list;
    }

    /** Look a template up by its mockup id; falls back to the first template. */
    public static Template byId(Context c, String id) {
        List<Template> list = all(c);
        if (id != null) {
            for (Template t : list) {
                if (id.equals(t.id)) return t;
            }
        }
        return list.get(0);
    }

    /** Look a template up by its preview index; falls back to the first template. */
    public static Template byPreview(Context c, int preview) {
        List<Template> list = all(c);
        for (Template t : list) {
            if (t.preview == preview) return t;
        }
        return list.get(0);
    }

    /**
     * The mockup's {@code gfilter()} predicate: category AND text match.
     *
     * <p>The search corpus is {@code name + ' ' + desc} only - the template id is not
     * searched, and the query is lower-cased and trimmed first.</p>
     */
    public static boolean matches(Template t, String category,
                                  String query) {
        boolean catOk = category == null || CAT_ALL.equals(category) || category.equals(t.cat);
        String q = query == null ? "" : query.trim().toLowerCase(Locale.US);
        if (q.isEmpty()) return catOk;
        String corpus = (t.name + " " + t.desc).toLowerCase(Locale.US);
        return catOk && corpus.contains(q);
    }

    /** The filtered list, in catalog order. */
    public static List<Template> filter(Context c, String category,
                                                 String query) {
        List<Template> out = new ArrayList<>();
        for (Template t : all(c)) {
            if (matches(t, category, query)) out.add(t);
        }
        return out;
    }
}
