package com.flipassistant;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Guards the Plugin Hub's forbidden-API list: scans every main source file, with comments removed,
 * for banned patterns. The same rules run in CI as scripts/ci/hub_rules.sh; this copy travels with the plugin.
 */
public class HubRulesTest {

    private static final String WIKI_CLIENT = "prices/WikiPriceClient.java";
    private static final String WIKI_HOST = "https://prices.runescape.wiki/";

    /** Label to regex. Matched against a whole file with comments blanked out, so a rule can span lines. */
    private static final Map<String, Pattern> RULES = new LinkedHashMap<>();

    private static void rule(String label, String regex) {
        RULES.put(label, Pattern.compile(regex, Pattern.MULTILINE));
    }

    static {
        rule("own Gson instance (use the injected Gson or gson.newBuilder())", "new\\s+(com\\.google\\.gson\\.)?Gson(Builder)?\\s*\\(");
        rule("own HTTP client (use the injected OkHttpClient)", "new\\s+(okhttp3\\.)?OkHttpClient|OkHttpClient\\.Builder");
        rule("raw network API", "java\\.net\\.http|HttpURLConnection|java\\.net\\.URL([^a-zA-Z]|$)|new\\s+URL\\s*\\(");
        rule("java.io file API (use net.runelite.client.util.Filepath)",
                "java\\.io\\.(File|FileInputStream|FileOutputStream|FileReader|FileWriter|RandomAccessFile)([^a-zA-Z]|$)"
                        + "|java\\.nio\\.file\\.(Files|Paths)([^a-zA-Z]|$)"
                        + "|new\\s+(File|FileInputStream|FileOutputStream|FileReader|FileWriter|RandomAccessFile)\\s*\\("
                        + "|(^|[^A-Za-z0-9_.])(Files|Paths)\\.[a-z]");
        rule("Guava io (file i/o outside Filepath)", "com\\.google\\.common\\.io([^a-zA-Z]|$)|(^|[^A-Za-z0-9_.])(CharStreams|ByteStreams|CharSource|ByteSource|CharSink|ByteSink|MoreFiles)\\.");
        rule("wildcard file import (import the classes by name)", "import\\s+java\\.(io|nio\\.file)\\.\\*");
        rule("thread sleep or interrupt", "Thread\\.sleep|\\.interrupt\\s*\\(\\s*\\)");
        rule("reflection", "java\\.lang\\.reflect|Class\\.forName|getDeclared[A-Za-z]*\\s*\\(|setAccessible\\s*\\(");
        rule("process, native code or exit", "Runtime\\.getRuntime|ProcessBuilder|System\\.(exit|loadLibrary|load\\s*\\()|com\\.sun\\.jna|net\\.java\\.dev\\.jna");
        rule("desktop, focus or robot API", "(^|[^A-Za-z0-9_.])Desktop\\.|LinkBrowser\\.open|KeyboardFocusManager|java\\.awt\\.Robot");
        rule("restricted client API", "RuneLite\\.getInjector|menuAction\\s*\\(|hopToWorld|Filepath\\.Unchecked|setCanSendPackets");
        rule("net.runelite package", "package\\s+net\\.runelite");
    }

    private static final class Src {
        final String name;
        final String code;

        Src(String name, String code) {
            this.name = name;
            this.code = code;
        }
    }

    /**
     * Blanks out comments and keeps everything else, newlines included, so line numbers stay right.
     * String and char literals are kept as they are: a "//" inside a URL string is not a comment.
     */
    static String stripComments(String src) {
        StringBuilder out = new StringBuilder(src.length());
        final int code = 0, line = 1, block = 2, string = 3, chr = 4;
        int state = code;
        for (int i = 0; i < src.length(); i++) {
            char c = src.charAt(i);
            char next = i + 1 < src.length() ? src.charAt(i + 1) : '\0';
            switch (state) {
                case code:
                    if (c == '/' && next == '/') {
                        state = line;
                        out.append("  ");
                        i++;
                    } else if (c == '/' && next == '*') {
                        state = block;
                        out.append("  ");
                        i++;
                    } else {
                        if (c == '"') {
                            state = string;
                        } else if (c == '\'') {
                            state = chr;
                        }
                        out.append(c);
                    }
                    break;
                case line:
                    if (c == '\n') {
                        state = code;
                        out.append(c);
                    } else {
                        out.append(' ');
                    }
                    break;
                case block:
                    if (c == '*' && next == '/') {
                        state = code;
                        out.append("  ");
                        i++;
                    } else {
                        out.append(c == '\n' ? '\n' : ' ');
                    }
                    break;
                default:
                    out.append(c);
                    if (c == '\\' && next != '\0') {
                        out.append(next);
                        i++;
                    } else if ((state == string && c == '"') || (state == chr && c == '\'') || c == '\n') {
                        state = code;
                    }
                    break;
            }
        }
        return out.toString();
    }

    private static int lineOf(String text, int offset) {
        int line = 1;
        for (int i = 0; i < offset; i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    /** Every rule hit in one file, as "name:line: label". */
    static List<String> scan(String name, String source) {
        String code = stripComments(source);
        List<String> hits = new ArrayList<>();
        for (Map.Entry<String, Pattern> rule : RULES.entrySet()) {
            Matcher m = rule.getValue().matcher(code);
            while (m.find()) {
                hits.add(name + ":" + lineOf(code, m.start()) + ": " + rule.getKey());
            }
        }
        return hits;
    }

    private static List<Src> mainSources() throws IOException {
        Path root = Paths.get("src", "main", "java");
        if (!Files.isDirectory(root)) {
            fail("Main source folder not found: " + root.toAbsolutePath()
                    + " (Gradle must run tests with plugin/ as the working directory)");
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(p -> p.toString().endsWith(".java")).sorted().collect(Collectors.toList());
        }
        assertTrue("No .java files found under " + root.toAbsolutePath(), !files.isEmpty());
        List<Src> out = new ArrayList<>();
        for (Path p : files) {
            String rel = root.relativize(p).toString().replace('\\', '/');
            if (rel.startsWith("com/flipassistant/")) {
                rel = rel.substring("com/flipassistant/".length());
            }
            out.add(new Src(rel, new String(Files.readAllBytes(p), StandardCharsets.UTF_8)));
        }
        return out;
    }

    @Test
    public void noForbiddenApis() throws IOException {
        List<String> hits = new ArrayList<>();
        for (Src s : mainSources()) {
            hits.addAll(scan(s.name, s.code));
        }
        if (!hits.isEmpty()) {
            fail("Forbidden Plugin Hub APIs found:\n" + String.join("\n", hits));
        }
    }

    @Test
    public void onlyWikiClientMakesNetworkCalls() throws IOException {
        Pattern newCall = Pattern.compile("newCall\\s*\\(");
        List<String> hits = new ArrayList<>();
        for (Src s : mainSources()) {
            if (s.name.equals(WIKI_CLIENT)) {
                continue;
            }
            String code = stripComments(s.code);
            Matcher m = newCall.matcher(code);
            while (m.find()) {
                hits.add(s.name + ":" + lineOf(code, m.start()) + ": newCall(");
            }
        }
        if (!hits.isEmpty()) {
            fail("Network calls outside " + WIKI_CLIENT + ":\n" + String.join("\n", hits));
        }
    }

    @Test
    public void wikiClientTalksToOneHost() throws IOException {
        Pattern url = Pattern.compile("https?://");
        List<String> hits = new ArrayList<>();
        boolean found = false;
        for (Src s : mainSources()) {
            if (!s.name.equals(WIKI_CLIENT)) {
                continue;
            }
            found = true;
            String code = stripComments(s.code);
            Matcher m = url.matcher(code);
            while (m.find()) {
                if (!code.startsWith(WIKI_HOST, m.start())) {
                    hits.add(s.name + ":" + lineOf(code, m.start()) + ": URL that is not " + WIKI_HOST);
                }
            }
        }
        assertTrue(WIKI_CLIENT + " not found under src/main/java", found);
        if (!hits.isEmpty()) {
            fail("URL literals not starting with " + WIKI_HOST + ":\n" + String.join("\n", hits));
        }
    }

    @Test
    public void scannerCatchesEachSpelling() {
        String[] banned = {
                "Object g = new Gson();",
                "Object g = new Gson ();",
                "Object g = new com.google.gson.Gson();",
                "Object b = new GsonBuilder().create();",
                "Object c = new\n        OkHttpClient();",
                "/* note */ Thread.sleep(1);",
                "int a = b\n        * rate; Thread.sleep(5);",
                "Object f = new java.io.File(\"a\");",
                "import java.io.*;",
                "Object u = new java.net.URL(\"https://example.com\");",
                "String s = \"https://example.com\"; Thread.sleep(1);",
                "Thread.currentThread().interrupt();",
                "Files.readAllLines(p);",
                "import com.google.common.io.CharStreams;",
                "String t = CharStreams.toString(reader);",
                "byte[] b = com.google.common.io.ByteStreams.toByteArray(in);",
                "Desktop.getDesktop();",
                "client.menuAction(1, 2, null, 3, 4, \"\", \"\");",
        };
        for (String line : banned) {
            assertTrue("Should be flagged: " + line, !scan("Sample.java", line).isEmpty());
        }
    }

    @Test
    public void scannerIgnoresCommentsAndAllowedCode() {
        String[] allowed = {
                "// Thread.sleep(1)",
                "/** never calls menuAction( for the player */",
                "/*\n * new Gson()\n */",
                "foo(); // no Thread.sleep here",
                "import java.net.URLEncoder;",
                "Gson line = gson.newBuilder().serializeNulls().create();",
                "String s = \"https://example.com\"; // new Gson()",
                "LinkBrowser.browse(url);",
                "import java.io.IOException;",
                "import java.nio.file.StandardOpenOption;",
                "liveGraphsDesktop.show();",
                "import com.google.common.collect.ImmutableList;",
                "myCharStreams.toString();",
        };
        for (String line : allowed) {
            assertEquals("Should not be flagged: " + line, new ArrayList<String>(), scan("Sample.java", line));
        }
    }

    @Test
    public void lineNumbersSurviveCommentStripping() {
        String source = "class A {\n    /* two\n       lines */\n    void f() { Thread.sleep(1); }\n}\n";
        assertEquals("Sample.java:4: thread sleep or interrupt", scan("Sample.java", source).get(0));
    }
}
