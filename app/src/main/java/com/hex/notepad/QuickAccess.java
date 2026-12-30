package com.hex.notepad;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;

/**
 * Link & key quick access for a note. Detection never changes the note text.
 * A manually added/edited key lives in a hidden sidecar file next to the note
 * (".<note>.key"), so Store's listing/count/migration ignore it and the
 * original note content and formatting stay exactly as written.
 */
final class QuickAccess {
    private static final Pattern LINK = Pattern.compile(
            "(?i)(?:\\b(?:https?|rtmp|rtsp|ftp)://|\\bmagnet:\\?|\\bwww\\.)[^\\s<>\"`]+");
    // "Key: abc123" / "key = 16373938383837:727282828"
    private static final Pattern LABELLED_KEY = Pattern.compile(
            "(?i)\\bkey\\s*[:=]\\s*([A-Za-z0-9][A-Za-z0-9:_\\-]{3,})");
    // Bare "number:number", 4+ digits each side so times like 12:30 don't match.
    private static final Pattern NUMBER_KEY = Pattern.compile("\\b\\d{4,}:\\d{4,}\\b");

    /** First link in the text, exact as written, or null. */
    static String findLink(String text) {
        if (text == null) return null;
        Matcher m = LINK.matcher(text);
        return m.find() ? trim(m.group()) : null;
    }

    /** First key in the text (labelled first, then number:number), exact, or null. */
    static String findKey(String text) {
        if (text == null) return null;
        Matcher m = LABELLED_KEY.matcher(text);
        if (m.find()) return m.group(1);
        m = NUMBER_KEY.matcher(text);
        return m.find() ? m.group() : null;
    }

    private static String trim(String s) {
        while (!s.isEmpty()) {
            char c = s.charAt(s.length() - 1);
            if (".,;:!?'।]}".indexOf(c) < 0 && !(c == ')' && s.indexOf('(') < 0)) break;
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    static File keyFile(File note) {
        return new File(note.getParentFile(), "." + note.getName() + ".key");
    }

    /** Manually saved key for this note, or null. Call off the UI thread. */
    static String manualKey(File note) {
        File f = keyFile(note);
        if (!f.isFile()) return null;
        try {
            String s = Store.read(f).trim();
            return s.isEmpty() ? null : s;
        } catch (IOException | OutOfMemoryError e) { return null; }
    }

    /** Saves a manual key; empty/null removes it. Call off the UI thread. */
    static void saveManualKey(File note, String key) throws IOException {
        File f = keyFile(note);
        String clean = key == null ? "" : key.trim();
        if (clean.isEmpty()) {
            if (f.exists() && !f.delete()) throw new IOException("delete key");
            return;
        }
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(clean.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
    }

    /** Keeps the sidecar with its note across rename/move. Best effort. */
    static void followNote(File from, File to) {
        File a = keyFile(from), b = keyFile(to);
        if (a.isFile()) {
            try { Store.rename(a, b); } catch (IOException ignored) {}
        }
    }

    static void deleteFor(File note) {
        keyFile(note).delete();
    }
}
