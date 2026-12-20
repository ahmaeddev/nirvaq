package com.ahmaeddev.studio.newui;

/**
 * One template card of the mockup's {@code T} array.
 *
 * <p>Fields mirror the HTML exactly: {@code id}, {@code cat} ({@code views} / {@code compose}),
 * {@code name}, {@code desc}. {@code preview} is the index of the procedural phone drawing that
 * belongs to it (the mockup's {@code svg} field) and is consumed by
 * {@link TemplatePreviewView}.</p>
 */
public final class Template {

    /** Which phone drawing to render - one of the TemplatePreviewView constants. */
    public final int preview;
    /** The mockup's template id, e.g. {@code empty}, {@code compose}. */
    public final String id;
    /** {@link TemplateCatalog#CAT_VIEWS} or {@link TemplateCatalog#CAT_COMPOSE}. */
    public final String cat;
    public final String name;
    public final String desc;

    public Template(int preview, String id, String cat, String name, String desc) {
        this.preview = preview;
        this.id = id;
        this.cat = cat;
        this.name = name;
        this.desc = desc;
    }

    /** True for the two Compose templates - they get no Java option on the config screen. */
    public boolean isCompose() {
        return TemplateCatalog.CAT_COMPOSE.equals(cat);
    }

    @Override public String toString() {
        return name;
    }
}
