package com.hex.notepad;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.*;

final class Store {
    static final String EXT = ".txt";
    /** One thread for all file work, so operations never overlap. Lives as long as the process. */
    static final ExecutorService IO = Executors.newSingleThreadExecutor();

    static File root(Context c) throws IOException {
        File f = new File(c.getFilesDir(), "notes");
        if (!f.isDirectory() && !f.mkdirs()) throw new IOException("no storage");
        return f;
    }

    static boolean valid(String n) {
        return n != null && !n.isEmpty() && !n.startsWith(".") && n.indexOf('/') < 0
                && n.indexOf('\\') < 0 && n.indexOf('\n') < 0 && n.indexOf(0) < 0;
    }

    static String clean(String s) {
        s = s.replaceAll("[/\\\\\\n\\u0000]", " ").trim();
        while (s.startsWith(".")) s = s.substring(1).trim();
        if (s.length() > 60) {
            int end = Character.isHighSurrogate(s.charAt(59)) ? 59 : 60;
            s = s.substring(0, end).trim();
        }
        return s;
    }

    private static File child(File parent, String n) throws IOException {
        if (!valid(n)) throw new IOException("bad name");
        File f = new File(parent, n);
        if (!parent.getCanonicalFile().equals(f.getCanonicalFile().getParentFile())) throw new IOException("bad path");
        return f;
    }

    static File folder(File root, String n) throws IOException {
        File f = child(root, n);
        if (!f.isDirectory()) throw new IOException("no folder");
        return f;
    }

    static File note(File dir, String n) throws IOException {
        if (!valid(n)) throw new IOException("bad name");
        return child(dir, n + EXT);
    }

    static String title(File f) {
        String n = f.getName();
        return f.isFile() && n.endsWith(EXT) ? n.substring(0, n.length() - EXT.length()) : n;
    }

    /** A free path; "self" counts as free so an item can keep its own name. */
    static File unique(File dir, String base, String ext, File self) {
        File f = new File(dir, base + ext);
        for (int i = 2; f.exists() && !f.equals(self); i++) f = new File(dir, base + " " + i + ext);
        return f;
    }

    /** Version 1.0 saved notes without ".txt". Renames them; never overwrites. */
    static void migrate(File dir) throws IOException {
        File[] a = dir.listFiles(f -> f.isFile() && !f.getName().startsWith(".") && !f.getName().endsWith(EXT));
        if (a != null) for (File f : a) {
            long time = f.lastModified();
            File to = unique(dir, f.getName(), EXT, null);
            rename(f, to);
            to.setLastModified(time);
        }
    }

    static File[] list(File dir, boolean folders) throws IOException {
        if (!folders) migrate(dir);
        File[] a = dir.listFiles(f -> !f.getName().startsWith(".")
                && (folders ? f.isDirectory() : f.isFile() && f.getName().endsWith(EXT)));
        if (a == null) throw new IOException("can't list");
        long[][] order = new long[a.length][];
        for (int i = 0; i < a.length; i++) order[i] = new long[]{a[i].lastModified(), i};
        Arrays.sort(order, (x, y) -> Long.compare(y[0], x[0]));
        File[] out = new File[a.length];
        for (int i = 0; i < a.length; i++) out[i] = a[(int) order[i][1]];
        return out;
    }

    static int count(File dir) {
        String[] a = dir.list((d, n) -> !n.startsWith("."));
        return a == null ? 0 : a.length;
    }

    static String preview(File f) throws IOException {
        try (Reader in = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
            char[] b = new char[200];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            return new String(b, 0, n).replace('\n', ' ').trim();
        }
    }

    static String read(File f) throws IOException {
        try (InputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** Write a private temp file, sync it, then atomically rename over the note. */
    static void write(File f, String text) throws IOException {
        File tmp = File.createTempFile(".save", null, f.getParentFile());
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            rename(tmp, f);
        } finally {
            tmp.delete();
        }
    }

    static void rename(File from, File to) throws IOException {
        try { Os.rename(from.getPath(), to.getPath()); }
        catch (ErrnoException e) { throw new IOException("rename failed", e); }
    }

    static void delete(File f) throws IOException {
        File[] a = f.listFiles();
        if (a != null) for (File x : a) delete(x);
        if (!f.delete() && f.exists()) throw new IOException("delete failed");
    }
}
