package com.ahmaeddev.studio.editor;

import android.text.Editable;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Regex based syntax highlighter for Java, XML, JSON, Gradle, properties and Smali. */
public final class Highlighter {
    private Highlighter() {}

    /** Marker subclass so we can strip only our own spans. */
    public static final class Hl extends ForegroundColorSpan {
        public Hl(int color) { super(color); }
    }

    private static final String JAVA_KW =
            "abstract|assert|boolean|break|byte|case|catch|char|class|const|continue|default|do|double|else|enum|" +
            "extends|final|finally|float|for|goto|if|implements|import|instanceof|int|interface|long|native|new|" +
            "package|private|protected|public|return|short|static|strictfp|super|switch|synchronized|this|throw|" +
            "throws|transient|try|void|volatile|while|true|false|null|var|record|def|task|apply|plugins";

    private static final Pattern JAVA = Pattern.compile(
            "(?<c>//[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|$))" +
            "|(?<s>\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*')" +
            "|(?<a>@[A-Za-z_][A-Za-z0-9_.]*)" +
            "|(?<n>\\b(?:0[xX][0-9a-fA-F_]+|\\d[\\d_]*\\.?\\d*(?:[eE][+-]?\\d+)?[fFdDlL]?)\\b)" +
            "|(?<k>\\b(?:" + JAVA_KW + ")\\b)" +
            "|(?<t>\\b[A-Z][A-Za-z0-9_]*\\b)" +
            "|(?<f>\\b[a-z_][A-Za-z0-9_]*(?=\\s*\\())");

    private static final Pattern XML = Pattern.compile(
            "(?<c><!--[\\s\\S]*?(?:-->|$))" +
            "|(?<d><!\\[CDATA\\[[\\s\\S]*?(?:\\]\\]>|$))" +
            "|(?<g></?[A-Za-z_][\\w:.\\-]*|<\\?[\\w:\\-]+|\\?>|/?>)" +
            "|(?<r>[A-Za-z_][\\w:.\\-]*(?=\\s*=))" +
            "|(?<s>\"[^\"]*\"|'[^']*')" +
            "|(?<e>&[#\\w]+;)");

    private static final Pattern JSON = Pattern.compile(
            "(?<r>\"(?:\\\\.|[^\"\\\\\\n])*\"(?=\\s*:))" +
            "|(?<s>\"(?:\\\\.|[^\"\\\\\\n])*\")" +
            "|(?<n>-?\\b\\d+\\.?\\d*(?:[eE][+-]?\\d+)?\\b)" +
            "|(?<k>\\b(?:true|false|null)\\b)");

    private static final Pattern PROPS = Pattern.compile(
            "(?<c>^[ \\t]*[#!][^\\n]*)|(?<r>^[ \\t]*[A-Za-z0-9_.\\-]+(?=[ \\t]*[=:]))", Pattern.MULTILINE);

    private static final Pattern MD = Pattern.compile(
            "(?<c>^#{1,6}[ \\t][^\\n]*)|(?<k>\\*\\*[^*\\n]+\\*\\*|`[^`\\n]+`)|(?<s>\\[[^\\]]*\\]\\([^)]*\\))",
            Pattern.MULTILINE);

    private static final Pattern SMALI = Pattern.compile(
            "(?<c>#[^\\n]*)" +
            "|(?<s>\"(?:\\\\.|[^\"\\\\\\n])*\")" +
            "|(?<k>^[ \\t]*\\.[a-z\\-]+)" +
            "|(?<t>L[\\w/$]+;)" +
            "|(?<a>\\b[vp]\\d+\\b)" +
            "|(?<f>:[\\w]+)" +
            "|(?<n>\\b0x[0-9a-fA-F]+\\b|\\b-?\\d+\\b)", Pattern.MULTILINE);

    // ------------------------------------------------------------------ more languages

    /** A C-family pattern: keywords, strings, numbers, annotations, types and calls. */
    private static Pattern clike(String kw, String commentPrefix) {
        String c = "//".equals(commentPrefix)
                ? "(?<c>//[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|$))"
                : "(?<c>#[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|$))";
        return Pattern.compile(c +
                "|(?<s>\"\"\"(?:[\\s\\S]*?)\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'|`(?:\\\\.|[^`\\\\])*`)" +
                "|(?<a>@[A-Za-z_][A-Za-z0-9_.]*)" +
                "|(?<n>\\b(?:0[xX][0-9a-fA-F_]+|\\d[\\d_]*\\.?\\d*(?:[eE][+-]?\\d+)?[fFdDlLuU]?)\\b)" +
                "|(?<k>\\b(?:" + kw + ")\\b)" +
                "|(?<t>\\b[A-Z][A-Za-z0-9_]*\\b)" +
                "|(?<f>\\b[a-z_][A-Za-z0-9_]*(?=\\s*\\())");
    }

    private static final java.util.Map<String, Pattern> EXTRA = new java.util.HashMap<>();
    private static final java.util.Map<String, String> LABELS = new java.util.HashMap<>();

    static {
        EXTRA.put("kotlin", clike("as|break|class|continue|do|else|false|for|fun|if|in|interface|is|null|object|package|return|super|this|throw|true|try|typealias|typeof|val|var|when|while|by|catch|constructor|delegate|dynamic|field|file|finally|get|import|init|param|property|receiver|set|setparam|where|actual|abstract|annotation|companion|const|crossinline|data|enum|expect|external|final|infix|inline|inner|internal|lateinit|noinline|open|operator|out|override|private|protected|public|reified|sealed|suspend|tailrec|vararg", "//"));
        EXTRA.put("python", clike("and|as|assert|async|await|break|class|continue|def|del|elif|else|except|False|finally|for|from|global|if|import|in|is|lambda|None|nonlocal|not|or|pass|raise|return|True|try|while|with|yield|match|case|self", "#"));
        EXTRA.put("js", clike("async|await|break|case|catch|class|const|continue|debugger|default|delete|do|else|export|extends|false|finally|for|from|function|get|if|import|in|instanceof|let|new|null|of|return|set|static|super|switch|this|throw|true|try|typeof|undefined|var|void|while|with|yield", "//"));
        EXTRA.put("ts", clike("abstract|any|as|async|await|boolean|break|case|catch|class|const|continue|declare|default|delete|do|else|enum|export|extends|false|finally|for|from|function|get|if|implements|import|in|instanceof|interface|let|namespace|never|new|null|number|of|private|protected|public|readonly|return|set|static|string|super|switch|this|throw|true|try|type|typeof|undefined|unknown|var|void|while|yield", "//"));
        EXTRA.put("c", clike("auto|break|case|char|const|continue|default|do|double|else|enum|extern|float|for|goto|if|inline|int|long|register|restrict|return|short|signed|sizeof|static|struct|switch|typedef|union|unsigned|void|volatile|while|include|define|ifdef|ifndef|endif|pragma|NULL|true|false", "//"));
        EXTRA.put("cpp", clike("alignas|alignof|and|asm|auto|bool|break|case|catch|char|class|const|constexpr|continue|decltype|default|delete|do|double|else|enum|explicit|export|extern|false|float|for|friend|goto|if|inline|int|long|mutable|namespace|new|nullptr|operator|private|protected|public|register|return|short|signed|sizeof|static|struct|switch|template|this|throw|true|try|typedef|typename|union|unsigned|using|virtual|void|volatile|while|include|define|ifdef|ifndef|endif|pragma", "//"));
        EXTRA.put("csharp", clike("abstract|as|async|await|base|bool|break|byte|case|catch|char|checked|class|const|continue|decimal|default|delegate|do|double|else|enum|event|explicit|extern|false|finally|fixed|float|for|foreach|get|goto|if|implicit|in|int|interface|internal|is|lock|long|namespace|new|null|object|operator|out|override|params|private|protected|public|readonly|ref|return|sbyte|sealed|set|short|sizeof|stackalloc|static|string|struct|switch|this|throw|true|try|typeof|uint|ulong|unchecked|unsafe|ushort|using|var|virtual|void|volatile|while|yield", "//"));
        EXTRA.put("go", clike("break|case|chan|const|continue|default|defer|else|fallthrough|for|func|go|goto|if|import|interface|map|package|range|return|select|struct|switch|type|var|nil|true|false|iota|make|new|len|cap|append|copy|delete|panic|recover", "//"));
        EXTRA.put("rust", clike("as|async|await|break|const|continue|crate|dyn|else|enum|extern|false|fn|for|if|impl|in|let|loop|match|mod|move|mut|pub|ref|return|self|Self|static|struct|super|trait|true|type|unsafe|use|where|while|Some|None|Ok|Err", "//"));
        EXTRA.put("ruby", clike("alias|and|begin|break|case|class|def|defined|do|else|elsif|end|ensure|false|for|if|in|module|next|nil|not|or|redo|rescue|retry|return|self|super|then|true|undef|unless|until|when|while|yield|attr_accessor|attr_reader|attr_writer|require|require_relative", "#"));
        EXTRA.put("php", clike("abstract|and|array|as|break|callable|case|catch|class|clone|const|continue|declare|default|do|echo|else|elseif|empty|enddeclare|endfor|endforeach|endif|endswitch|endwhile|extends|final|finally|fn|for|foreach|function|global|goto|if|implements|include|include_once|instanceof|insteadof|interface|isset|list|match|namespace|new|or|print|private|protected|public|readonly|require|require_once|return|static|switch|throw|trait|try|unset|use|var|while|xor|yield|true|false|null", "//"));
        EXTRA.put("swift", clike("associatedtype|class|deinit|enum|extension|fileprivate|func|import|init|inout|internal|let|open|operator|private|protocol|public|rethrows|static|struct|subscript|typealias|var|break|case|continue|default|defer|do|else|fallthrough|for|guard|if|in|repeat|return|switch|where|while|as|Any|catch|false|is|nil|super|self|Self|throw|throws|true|try", "//"));
        EXTRA.put("dart", clike("abstract|as|assert|async|await|break|case|catch|class|const|continue|default|deferred|do|dynamic|else|enum|export|extends|extension|external|factory|false|final|finally|for|Function|get|if|implements|import|in|interface|is|late|library|mixin|new|null|on|operator|part|required|rethrow|return|set|show|static|super|switch|sync|this|throw|true|try|typedef|var|void|while|with|yield", "//"));
        EXTRA.put("lua", clike("and|break|do|else|elseif|end|false|for|function|goto|if|in|local|nil|not|or|repeat|return|then|true|until|while|self|require|print|pairs|ipairs", "--"));
        EXTRA.put("shell", clike("if|then|else|elif|fi|for|while|until|do|done|case|esac|function|in|select|time|return|exit|export|local|readonly|declare|unset|set|shift|source|echo|printf|cd|ls|cp|mv|rm|mkdir|grep|sed|awk|cat|chmod|sudo|apt|pip|npm|git", "#"));
        EXTRA.put("sql", clike("select|from|where|insert|into|values|update|set|delete|create|table|drop|alter|add|join|left|right|inner|outer|on|group|by|order|having|limit|offset|distinct|as|and|or|not|null|is|in|between|like|exists|union|all|case|when|then|else|end|primary|key|foreign|references|index|view|database|begin|commit|rollback|true|false", "--"));
        EXTRA.put("css", clike("important|media|supports|keyframes|font-face|import|charset|namespace|from|to|and|not|only", "//"));

        LABELS.put("kotlin", "Kotlin"); LABELS.put("python", "Python"); LABELS.put("js", "JavaScript");
        LABELS.put("ts", "TypeScript"); LABELS.put("c", "C"); LABELS.put("cpp", "C++");
        LABELS.put("csharp", "C#"); LABELS.put("go", "Go"); LABELS.put("rust", "Rust");
        LABELS.put("ruby", "Ruby"); LABELS.put("php", "PHP"); LABELS.put("swift", "Swift");
        LABELS.put("dart", "Dart"); LABELS.put("lua", "Lua"); LABELS.put("shell", "Shell");
        LABELS.put("sql", "SQL"); LABELS.put("css", "CSS"); LABELS.put("yaml", "YAML");
        LABELS.put("markdown", "Markdown");
    }

    public static String langFor(String fileName) {
        String n = fileName.toLowerCase();
        if (n.endsWith(".java")) return "java";
        if (n.endsWith(".kt") || n.endsWith(".kts")) return "kotlin";
        if (n.endsWith(".py") || n.endsWith(".pyw")) return "python";
        if (n.endsWith(".ts") || n.endsWith(".tsx")) return "ts";
        if (n.endsWith(".js") || n.endsWith(".jsx") || n.endsWith(".mjs")) return "js";
        if (n.endsWith(".cpp") || n.endsWith(".cc") || n.endsWith(".cxx") || n.endsWith(".hpp") || n.endsWith(".hh")) return "cpp";
        if (n.endsWith(".c") || n.endsWith(".h")) return "c";
        if (n.endsWith(".cs")) return "csharp";
        if (n.endsWith(".go")) return "go";
        if (n.endsWith(".rs")) return "rust";
        if (n.endsWith(".rb")) return "ruby";
        if (n.endsWith(".php")) return "php";
        if (n.endsWith(".swift")) return "swift";
        if (n.endsWith(".dart")) return "dart";
        if (n.endsWith(".lua")) return "lua";
        if (n.endsWith(".sh") || n.endsWith(".bash") || n.endsWith(".zsh")) return "shell";
        if (n.endsWith(".sql")) return "sql";
        if (n.endsWith(".css") || n.endsWith(".scss") || n.endsWith(".less")) return "css";
        if (n.endsWith(".yaml") || n.endsWith(".yml")) return "yaml";
        if (n.endsWith(".md") || n.endsWith(".markdown")) return "markdown";
        if (n.endsWith(".xml") || n.endsWith(".html") || n.endsWith(".htm") || n.endsWith(".svg")) return "xml";
        if (n.endsWith(".json")) return "json";
        if (n.endsWith(".gradle")) return "java";
        if (n.endsWith(".properties") || n.endsWith(".pro") || n.endsWith(".gitignore") || n.endsWith(".cfg")
                || n.endsWith(".ini") || n.endsWith(".toml")) return "props";
        if (n.endsWith(".smali")) return "smali";
        return "text";
    }

    public static String langLabel(String lang) {
        switch (lang) {
            case "java": return "Java";
            case "xml": return "XML";
            case "json": return "JSON";
            case "props": return "Properties";
            case "smali": return "Smali";
            default: break;
        }
        String l = LABELS.get(lang);
        return l == null ? "Text" : l;
    }

    public static void clear(Editable e, int from, int to) {
        Hl[] old = e.getSpans(from, to, Hl.class);
        for (Hl h : old) e.removeSpan(h);
    }

    /** Re-highlight text between from and to (offsets are clamped). */
    public static void apply(Editable e, String lang, EditorScheme s, int from, int to) {
        apply(e, lang, s, from, to, true);
    }

    /** clearFirst=false lets the caller clear a wider range itself (one getSpans call instead of two). */
    public static void apply(Editable e, String lang, EditorScheme s, int from, int to, boolean clearFirst) {
        int len = e.length();
        from = Math.max(0, Math.min(from, len));
        to = Math.max(from, Math.min(to, len));
        if (clearFirst) clear(e, from, to);
        Pattern p;
        switch (lang) {
            case "java": p = JAVA; break;
            case "xml": p = XML; break;
            case "json": p = JSON; break;
            case "props": p = PROPS; break;
            case "smali": p = SMALI; break;
            case "yaml": p = PROPS; break;
            case "markdown": p = MD; break;
            default:
                p = EXTRA.get(lang);
                if (p == null) return;
        }
        CharSequence region = e.subSequence(from, to);
        Matcher m = p.matcher(region);
        while (m.find()) {
            int col = colorFor(m, lang, s);
            if (col != 0 && m.end() > m.start()) {
                e.setSpan(new Hl(col), from + m.start(), from + m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }

    private static int colorFor(Matcher m, String lang, EditorScheme s) {
        try {
            if (m.group("c") != null) return s.comment;
        } catch (IllegalArgumentException ignored) { }
        if (lang.equals("xml")) {
            if (grp(m, "d")) return s.comment;
            if (grp(m, "g")) return s.tag;
            if (grp(m, "r")) return s.attr;
            if (grp(m, "s")) return s.string;
            if (grp(m, "e")) return s.number;
            return 0;
        }
        if (grp(m, "r")) return lang.equals("json") ? s.attr : s.keyword;
        if (grp(m, "s")) return s.string;
        if (grp(m, "a")) return lang.equals("smali") ? s.number : s.annot;
        if (grp(m, "n")) return s.number;
        if (grp(m, "k")) return s.keyword;
        if (grp(m, "t")) return s.type;
        if (grp(m, "f")) return s.func;
        return 0;
    }

    private static boolean grp(Matcher m, String name) {
        try {
            return m.group(name) != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
