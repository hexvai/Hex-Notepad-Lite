package com.hex.notepad;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;

/** Home: folders grid + recent notes. Opened with "folder": that folder's notes. */
public class MainActivity extends Activity {
    private static final int FOLDER_LIMIT = 4;
    private static final int RECENT_LIMIT = 5;

    private String folder;
    private File dir;
    private List<Item> folders = new ArrayList<>();
    private List<Item> notes = new ArrayList<>();
    private final List<Object> rows = new ArrayList<>();
    private int generation;
    private boolean expandFolders, expandRecent;

    private TextView title, subtitle, emptyTitle, emptyText;
    private View empty, searchClear;
    private EditText searchInput;
    private BaseAdapter adapter;

    private static final class Item {
        File file, parentDir;
        String title, sub, preview, folderName, link, key;
        boolean isFolder;
        long modified;
    }

    private static final class Header {
        final String text;
        final int icon, action; // action: 0 none, 1 folders, 2 recent
        final boolean expanded;
        Header(String text, int icon, int action, boolean expanded) {
            this.text = text; this.icon = icon; this.action = action; this.expanded = expanded;
        }
    }

    private static final class FolderPair {
        final Item a, b;
        FolderPair(Item a, Item b) { this.a = a; this.b = b; }
    }

    private static final Object NEW_FOLDER = new Object();

    private interface Job { void run() throws IOException; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        folder = getIntent().getStringExtra("folder");
        try {
            dir = folder == null ? Store.root(this) : Store.folder(Store.root(this), folder);
        } catch (IOException e) {
            Ui.toast(this, "Can't open this folder");
            finish();
            return;
        }
        setContentView(R.layout.activity_main);

        title = findViewById(R.id.title);
        subtitle = findViewById(R.id.subtitle);
        empty = findViewById(R.id.empty);
        emptyTitle = findViewById(R.id.emptyTitle);
        emptyText = findViewById(R.id.emptyText);
        searchInput = findViewById(R.id.searchInput);
        searchClear = findViewById(R.id.searchClear);

        boolean home = folder == null;
        title.setText(home ? "Hex Notepad Lite" : folder);
        subtitle.setText(home ? "Your notes, beautifully simple" : "");
        findViewById(R.id.brand).setVisibility(home ? View.VISIBLE : View.GONE);
        View back = findViewById(R.id.back);
        back.setVisibility(home ? View.GONE : View.VISIBLE);
        back.setOnClickListener(v -> finish());
        findViewById(R.id.newNoteFab).setOnClickListener(v -> newNote());

        findViewById(R.id.searchToggle).setOnClickListener(v -> focusSearch());
        searchClear.setOnClickListener(v -> searchInput.setText(""));
        searchInput.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                searchClear.setVisibility(s.length() == 0 ? View.INVISIBLE : View.VISIBLE);
                rebuild();
            }
        });

        ListView list = findViewById(R.id.list);
        adapter = new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Object getItem(int i) { return rows.get(i); }
            public long getItemId(int i) { return i; }
            public int getViewTypeCount() { return 5; }
            public int getItemViewType(int i) {
                Object r = rows.get(i);
                if (r instanceof Header) return 0;
                if (r instanceof FolderPair) return 1;
                if (r instanceof Item) return 2;
                if (r == NEW_FOLDER) return 4;
                return 3; // hint
            }
            public boolean isEnabled(int i) { return rows.get(i) instanceof Item; }
            public View getView(int i, View v, ViewGroup p) { return row(i, v, p); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            if (rows.get(i) instanceof Item) {
                Item it = (Item) rows.get(i);
                edit(it.folderName, it.title);
            }
        });
        list.setOnItemLongClickListener((p, v, i, id) -> {
            if (!(rows.get(i) instanceof Item)) return false;
            menu((Item) rows.get(i));
            return true;
        });
    }

    @Override protected void onResume() { super.onResume(); reload(); }

    @Override public void onBackPressed() {
        if (searchInput.length() > 0) {
            searchInput.setText("");
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
            return;
        }
        super.onBackPressed();
    }

    private void focusSearch() {
        searchInput.requestFocus();
        searchInput.setSelection(searchInput.length());
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT);
    }

    private void reload() {
        if (dir == null) return;
        int mine = ++generation;
        boolean home = folder == null;
        Store.IO.execute(() -> {
            try {
                List<Item> nextFolders = new ArrayList<>();
                List<Item> nextNotes = new ArrayList<>();
                if (home) {
                    for (File f : Store.list(dir, true)) {
                        Item it = new Item();
                        it.file = f;
                        it.parentDir = dir;
                        it.isFolder = true;
                        it.title = Store.title(f);
                        int n = Store.count(f);
                        it.sub = n == 1 ? "1 note" : n + " notes";
                        it.modified = f.lastModified();
                        nextFolders.add(it);
                        for (File note : Store.list(f, false)) nextNotes.add(noteItem(f, it.title, note));
                    }
                    Collections.sort(nextNotes, (a, b) -> Long.compare(b.modified, a.modified));
                } else {
                    for (File note : Store.list(dir, false)) nextNotes.add(noteItem(dir, folder, note));
                }
                runOnUiThread(() -> {
                    if (isDestroyed() || mine != generation) return;
                    folders = nextFolders;
                    notes = nextNotes;
                    subtitle.setText(home
                            ? folders.size() + (folders.size() == 1 ? " folder · " : " folders · ")
                                    + notes.size() + (notes.size() == 1 ? " note" : " notes")
                            : notes.size() + (notes.size() == 1 ? " note" : " notes"));
                    rebuild();
                });
            } catch (IOException | RuntimeException e) { error("Can't load the list"); }
        });
    }

    private Item noteItem(File parent, String folderName, File f) {
        Item it = new Item();
        it.file = f;
        it.parentDir = parent;
        it.folderName = folderName;
        it.title = Store.title(f);
        it.modified = f.lastModified();
        try { it.preview = Store.preview(f); }
        catch (IOException e) { it.preview = "Can't read this note"; }
        it.link = QuickAccess.findLink(it.preview);
        String manual = QuickAccess.manualKey(f);
        it.key = manual != null ? manual : QuickAccess.findKey(it.preview);
        return it;
    }

    private void addFolderRows(List<Item> list, int limit) {
        int n = Math.min(limit, list.size());
        for (int i = 0; i < n; i += 2)
            rows.add(new FolderPair(list.get(i), i + 1 < n ? list.get(i + 1) : null));
    }

    /** Builds the visible rows: sections on home, plain list in a folder, results while searching. */
    private void rebuild() {
        rows.clear();
        String q = searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
        if (!q.isEmpty()) {
            List<Item> hitFolders = new ArrayList<>(), hitNotes = new ArrayList<>();
            for (Item it : folders) if (it.title.toLowerCase(Locale.ROOT).contains(q)) hitFolders.add(it);
            for (Item it : notes)
                if (it.title.toLowerCase(Locale.ROOT).contains(q)
                        || it.preview.toLowerCase(Locale.ROOT).contains(q)) hitNotes.add(it);
            if (!hitFolders.isEmpty() || !hitNotes.isEmpty()) {
                rows.add(new Header("Results", R.drawable.ic_search, 0, false));
                addFolderRows(hitFolders, hitFolders.size());
                rows.addAll(hitNotes);
            }
            emptyTitle.setText("No results");
            emptyText.setText("Nothing matches \u201C" + searchInput.getText().toString().trim() + "\u201D.");
        } else if (folder == null) {
            if (!folders.isEmpty() || !notes.isEmpty()) {
                rows.add(new Header("Folders", R.drawable.ic_folder,
                        folders.size() > FOLDER_LIMIT ? 1 : 0, expandFolders));
                addFolderRows(folders, expandFolders ? folders.size() : FOLDER_LIMIT);
                rows.add(NEW_FOLDER);
                rows.add(new Header("Recent Notes", R.drawable.ic_clock,
                        notes.size() > RECENT_LIMIT ? 2 : 0, expandRecent));
                if (notes.isEmpty()) rows.add("\u0001No notes yet. Tap the pencil button to start writing.");
                else rows.addAll(notes.subList(0,
                        Math.min(expandRecent ? notes.size() : RECENT_LIMIT, notes.size())));
            }
            emptyTitle.setText("Your notes, beautifully simple");
            emptyText.setText("Create a folder to organise your notes,\nthen tap the pencil button to start writing.");
        } else {
            if (!notes.isEmpty()) {
                rows.add(new Header("Notes", R.drawable.ic_note, 0, false));
                rows.addAll(notes);
            }
            emptyTitle.setText("No notes in " + folder);
            emptyText.setText("Tap the pencil button to write your first note here.");
        }
        // Empty state only when there are no notes (Home also needs no folders,
        // so the New Folder card and folder grid stay reachable).
        boolean showEmpty = q.isEmpty() && notes.isEmpty() && (folder != null || folders.isEmpty());
        if (!q.isEmpty()) showEmpty = rows.isEmpty();
        empty.setVisibility(showEmpty ? View.VISIBLE : View.GONE);
        TextView emptyAction = findViewById(R.id.emptyAction);
        emptyAction.setVisibility(q.isEmpty() ? View.VISIBLE : View.GONE);
        emptyAction.setText(folder == null ? "New Folder" : "New Note");
        emptyAction.setOnClickListener(x -> {
            if (folder == null) ask(null, name -> edit(name, null));
            else edit(folder, null);
        });
        adapter.notifyDataSetChanged();
    }

    private View row(int i, View v, ViewGroup parent) {
        Object r = rows.get(i);
        LayoutInflater inflater = LayoutInflater.from(this);
        if (r instanceof Header) {
            Header h = (Header) r;
            if (v == null) v = inflater.inflate(R.layout.item_header, parent, false);
            ((ImageView) v.findViewById(R.id.headerIcon)).setImageResource(h.icon);
            ((TextView) v.findViewById(R.id.header)).setText(h.text);
            TextView seeAll = v.findViewById(R.id.seeAll);
            seeAll.setVisibility(h.action == 0 ? View.GONE : View.VISIBLE);
            seeAll.setText(h.expanded ? "Show less" : "See all");
            seeAll.setOnClickListener(x -> {
                if (h.action == 1) expandFolders = !expandFolders;
                else if (h.action == 2) expandRecent = !expandRecent;
                rebuild();
            });
            return v;
        }
        if (r == NEW_FOLDER) {
            if (v == null) v = inflater.inflate(R.layout.item_new_folder, parent, false);
            v.setOnClickListener(x -> ask(null, null));
            return v;
        }
        if (r instanceof FolderPair) {
            FolderPair pair = (FolderPair) r;
            if (v == null) v = inflater.inflate(R.layout.item_folder_grid, parent, false);
            bindFolderCard(v.findViewById(R.id.cardA), pair.a);
            bindFolderCard(v.findViewById(R.id.cardB), pair.b);
            return v;
        }
        if (r instanceof String) {
            if (v == null) v = inflater.inflate(R.layout.item_hint, parent, false);
            ((TextView) v.findViewById(R.id.hint)).setText(((String) r).substring(1));
            return v;
        }
        Item it = (Item) r;
        if (v == null) v = inflater.inflate(R.layout.item_note, parent, false);
        ((TextView) v.findViewById(R.id.name)).setText(it.title);
        ((TextView) v.findViewById(R.id.preview))
                .setText(it.preview.isEmpty() ? "No preview" : it.preview);
        String meta = Ui.modified(this, it.modified);
        if (folder == null) meta += (meta.isEmpty() ? "" : "  ·  ") + it.folderName;
        ((TextView) v.findViewById(R.id.meta)).setText(meta);
        v.findViewById(R.id.copy).setOnClickListener(x -> Store.IO.execute(() -> {
            try {
                String text = Store.read(it.file);
                runOnUiThread(() -> { if (!isDestroyed()) Ui.copy(this, text); });
            } catch (IOException | OutOfMemoryError e) { error("Can't read this note"); }
        }));
        v.findViewById(R.id.more).setOnClickListener(x -> menu(it));
        bindQuick(v, R.id.quickLink, R.id.quickLinkText, R.id.quickLinkCopy, it.link);
        bindQuick(v, R.id.quickKey, R.id.quickKeyText, R.id.quickKeyCopy, it.key);
        return v;
    }

    private void bindQuick(View card, int rowId, int textId, int copyId, String value) {
        View rowView = card.findViewById(rowId);
        rowView.setVisibility(value == null ? View.GONE : View.VISIBLE);
        if (value == null) return;
        ((TextView) card.findViewById(textId)).setText(value);
        card.findViewById(copyId).setOnClickListener(x -> Ui.copyExact(this, value));
    }

    private void bindFolderCard(View card, Item it) {
        if (it == null) {
            card.setVisibility(View.INVISIBLE);
            card.setOnClickListener(null);
            return;
        }
        card.setVisibility(View.VISIBLE);
        ((TextView) card.findViewById(R.id.name)).setText(it.title);
        ((TextView) card.findViewById(R.id.sub)).setText(it.sub);
        card.setOnClickListener(x -> startActivity(
                new Intent(this, MainActivity.class).putExtra("folder", it.title)));
        card.setOnLongClickListener(x -> { menu(it); return true; });
        card.findViewById(R.id.more).setOnClickListener(x -> menu(it));
    }

    private void error(String message) {
        runOnUiThread(() -> { if (!isDestroyed()) Ui.toast(this, message); });
    }

    /** Runs a file change off the UI thread, then refreshes. */
    private void change(Job job) { change(job, null); }

    private void change(Job job, Runnable after) {
        Store.IO.execute(() -> {
            try { job.run(); }
            catch (IOException | RuntimeException e) { error("That didn't work"); }
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                reload();
                if (after != null) after.run();
            });
        });
    }

    private void edit(String inFolder, String note) {
        startActivity(new Intent(this, EditorActivity.class)
                .putExtra("folder", inFolder).putExtra("note", note));
    }

    private void newNote() {
        if (folder != null) { edit(folder, null); return; }
        if (folders.size() == 1) { edit(folders.get(0).title, null); return; }
        if (folders.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Create a folder first")
                    .setMessage("Notes live inside folders. Create one, then start writing.")
                    .setPositiveButton("New Folder", (d, w) -> ask(null, name -> edit(name, null)))
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        String[] names = new String[folders.size()];
        for (int i = 0; i < names.length; i++) names[i] = folders.get(i).title;
        new AlertDialog.Builder(this).setTitle("New note in")
                .setItems(names, (d, w) -> edit(names[w], null)).show();
    }

    private void menu(Item it) {
        String[] actions = it.isFolder ? new String[]{"Rename", "Delete"} : new String[]{"Rename", "Delete", "Move"};
        new AlertDialog.Builder(this).setTitle(it.title)
                .setItems(actions, (d, w) -> {
                    if (w == 0) ask(it, null);
                    else if (w == 2) move(it);
                    else new AlertDialog.Builder(this)
                            .setMessage("Delete \u201C" + it.title + "\u201D" + (it.isFolder ? " and all its notes?" : "?"))
                            .setPositiveButton("Delete", (x, y) -> change(() -> {
                                if (!it.isFolder) QuickAccess.deleteFor(it.file);
                                Store.delete(it.file);
                            }))
                            .setNegativeButton("Cancel", null).show();
                }).show();
    }

    private void move(Item it) {
        File root = folder == null ? dir : dir.getParentFile();
        Store.IO.execute(() -> {
            try {
                List<String> names = new ArrayList<>();
                for (File f : Store.list(root, true))
                    if (!f.getName().equals(it.folderName)) names.add(f.getName());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (names.isEmpty()) { Ui.toast(this, "Create another folder first"); return; }
                    new AlertDialog.Builder(this).setTitle("Move to")
                            .setItems(names.toArray(new String[0]), (d, w) -> change(() -> {
                                File to = Store.folder(root, names.get(w));
                                File target = Store.unique(to, it.title, Store.EXT, null);
                                Store.rename(it.file, target);
                                QuickAccess.followNote(it.file, target);
                            })).show();
                });
            } catch (IOException e) { error("Can't list folders"); }
        });
    }

    private void ask(Item old, Consumer<String> created) {
        EditText in = Ui.dialogInput(this, "Name", old == null ? null : old.title);
        new AlertDialog.Builder(this).setTitle(old == null ? "New folder" : "Rename")
                .setView(Ui.dialogWrap(this, in))
                .setPositiveButton("Save", (d, w) -> {
                    String n = Store.clean(in.getText().toString());
                    if (n.isEmpty() || old != null && n.equals(old.title)) return;
                    String ext = old == null || old.isFolder ? "" : Store.EXT;
                    File parent = old == null ? dir : old.parentDir;
                    String[] made = new String[1];
                    change(() -> {
                        File target = Store.unique(parent, n, ext, old == null ? null : old.file);
                        if (old != null) {
                            Store.rename(old.file, target);
                            if (!old.isFolder) QuickAccess.followNote(old.file, target);
                        } else if (!target.mkdir()) throw new IOException("mkdir");
                        made[0] = target.getName();
                    }, () -> { if (created != null && made[0] != null) created.accept(made[0]); });
                })
                .setNegativeButton("Cancel", null).show();
        in.requestFocus();
    }
}
