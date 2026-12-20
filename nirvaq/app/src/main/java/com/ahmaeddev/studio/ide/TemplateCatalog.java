package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class TemplateCatalog {
    private TemplateCatalog() {}

    private static final List<Template> ALL = Collections.unmodifiableList(Arrays.asList(
            new Template("empty", "views", "XML Views", "Empty Activity", "One screen with an XML layout", "phone"),
            new Template("basic", "views", "XML Views", "Basic Activity", "Toolbar, content and a FAB", "layers"),
            new Template("bottom", "views", "XML Views", "Bottom Navigation", "Three destinations in a bottom bar", "bottomnav"),
            new Template("drawer", "views", "XML Views", "Navigation Drawer", "Side menu with destinations", "drawer"),
            new Template("tabs", "views", "XML Views", "Tabbed Activity", "Swipeable pages with tabs", "layers"),
            new Template("compose", "compose", "Jetpack Compose", "Empty Compose", "Compose with Material 3", "widgets"),
            new Template("list", "compose", "Jetpack Compose", "Compose List", "LazyColumn with Material 3 rows", "dash"),
            new Template("none", "views", "Gradle only", "No Activity", "Gradle project without any UI", "box")));

    public static List<Template> all() {
        return ALL;
    }

    public static Template byId(String id) {
        for (Template t : ALL) if (t.id.equals(id)) return t;
        return ALL.get(0);
    }

    /** @param category "all", "views" or "compose" */
    public static List<Template> filter(String category, String query) {
        List<Template> out = new ArrayList<>();
        for (Template t : ALL) {
            if (!"all".equals(category) && !t.category.equals(category)) continue;
            if (t.matches(query.trim())) out.add(t);
        }
        return out;
    }
}
