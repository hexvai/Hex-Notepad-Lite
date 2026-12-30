package com.hex.notepad;

import java.util.*;
import java.util.regex.*;

/** Finds the copyable parts of a note: ``` code blocks, then links. */
final class Snippets {
    static final class Item {
        final String text; final boolean link;
        Item(String text, boolean link) { this.text = text; this.link = link; }
    }

    private static final Pattern CODE = Pattern.compile(
            "^```[^\\n]*\\n(.*?)(?:\\n?^```[ \\t\\r]*$|\\z)", Pattern.MULTILINE | Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile(
            "(?i)(?:\\b(?:https?|rtmp|rtsp|ftp)://|\\bmagnet:\\?|\\bwww\\.)[^\\s<>\"`]+");

    static List<Item> find(String note) {
        List<Item> out = new ArrayList<>();
        Matcher m = CODE.matcher(note);
        while (m.find()) if (!m.group(1).trim().isEmpty()) out.add(new Item(m.group(1), false));
        Set<String> seen = new LinkedHashSet<>();
        m = LINK.matcher(note);
        while (m.find()) seen.add(trim(m.group()));
        for (String s : seen) out.add(new Item(s, true));
        return out;
    }

    /** Drops sentence punctuation that follows a link. */
    private static String trim(String s) {
        while (!s.isEmpty()) {
            char c = s.charAt(s.length() - 1);
            if (".,;:!?'।]}".indexOf(c) < 0 && !(c == ')' && s.indexOf('(') < 0)) break;
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
}
