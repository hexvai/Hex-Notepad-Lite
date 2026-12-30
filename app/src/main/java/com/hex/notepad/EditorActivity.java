package com.hex.notepad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.os.*;
import android.text.*;
import android.view.View;
import android.widget.*;
import java.io.*;

public class EditorActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable autoSave = this::save;
    private File dir;
    private EditText title, body;
    private TextView status, words;
    private String quickLink, quickKey, manualKey;
    private boolean loaded;
    private int edits;
    // Written only on Store.IO.
    private volatile int savedEdits;
    private volatile String name;
    private String savedBody = "", savedTitle = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            dir = Store.folder(Store.root(this), getIntent().getStringExtra("folder"));
            name = state != null ? state.getString("name") : getIntent().getStringExtra("note");
            if (name != null) Store.note(dir, name);
        } catch (IOException e) { fail(); return; }

        setContentView(R.layout.activity_editor);
        title = findViewById(R.id.title);
        body = findViewById(R.id.body);
        status = findViewById(R.id.status);
        words = findViewById(R.id.words);
        String inFolder = getIntent().getStringExtra("folder");
        ((TextView) findViewById(R.id.folderLabel)).setText(inFolder == null ? "" : inFolder);
        findViewById(R.id.back).setOnClickListener(v -> onBackPressed());
        bind(R.id.copyAll, () -> Ui.copy(this, body.getText().toString()));
        bind(R.id.paste, this::paste);
        bind(R.id.share, this::share);
        bind(R.id.addCode, this::addCode);
        bind(R.id.snippets, this::snippets);
        bind(R.id.addKey, this::editKey);
        findViewById(R.id.quickLinkCopy).setOnClickListener(v -> {
            if (quickLink != null) Ui.copyExact(this, quickLink);
        });
        findViewById(R.id.quickKeyCopy).setOnClickListener(v -> {
            if (quickKey != null) Ui.copyExact(this, quickKey);
        });
        findViewById(R.id.quickKeyEdit).setOnClickListener(v -> { if (loaded) editKey(); });
        title.setEnabled(false);
        body.setEnabled(false);

        String draft = state == null ? null : state.getString("draft");
        String draftTitle = state == null ? null : state.getString("draftTitle");
        String open = name;
        Store.IO.execute(() -> {
            try {
                String text = open == null ? "" : Store.read(Store.note(dir, open));
                String manual = open == null ? null : QuickAccess.manualKey(Store.note(dir, open));
                ui.post(() -> { manualKey = manual; show(open == null ? "" : open, text, draftTitle, draft); });
            } catch (IOException | RuntimeException | OutOfMemoryError e) { ui.post(this::fail); }
        });
    }

    private void show(String t, String text, String draftTitle, String draft) {
        if (isFinishing() || isDestroyed()) return;
        savedTitle = t;
        savedBody = text;
        title.setText(draft != null ? draftTitle : t);
        body.setText(draft != null ? draft : text);
        if (body.getText().toString().contains("```")) codeMode();
        title.setEnabled(true);
        body.setEnabled(true);
        loaded = true;
        setStatus(t.isEmpty() ? "Auto-save on" : "● Saved", t.isEmpty() ? Ui.SECONDARY : Ui.ACCENT);
        updateWords();
        refreshQuick();
        TextWatcher w = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                edits++;
                setStatus("Editing…", Ui.SECONDARY);
                updateWords();
                refreshQuick();
                ui.removeCallbacks(autoSave);
                ui.postDelayed(autoSave, 800);
            }
        };
        title.addTextChangedListener(w);
        body.addTextChangedListener(w);
        if (draft != null) { edits++; save(); }
    }

    /** Snapshots on the UI thread, writes on Store.IO in order. */
    private void save() {
        ui.removeCallbacks(autoSave);
        if (!loaded || edits == savedEdits) return;
        int version = edits;
        String t = title.getText().toString(), text = body.getText().toString();
        setStatus("Saving…", Ui.SECONDARY);
        Store.IO.execute(() -> {
            boolean ok = persist(t, text);
            if (ok) savedEdits = version;
            ui.post(() -> {
                if (!isDestroyed() && version == edits)
                    setStatus(ok ? "● Saved" : "Not saved. Check storage space.", ok ? Ui.ACCENT : Ui.ERROR);
            });
        });
    }

    private boolean persist(String typed, String text) {
        try {
            if (!dir.isDirectory()) return false;
            if (name == null && typed.trim().isEmpty() && text.trim().isEmpty()) return true;
            if (name != null && typed.equals(savedTitle) && text.equals(savedBody)) return true;
            File old = name == null ? null : Store.note(dir, name);
            File target = old;
            if (old == null || !typed.equals(savedTitle)) {
                String base = Store.clean(typed);
                if (base.isEmpty()) base = name != null ? name : Store.clean(text.trim().split("\n")[0]);
                if (base.isEmpty()) base = "Note";
                target = Store.unique(dir, base, Store.EXT, old);
            }
            if (old != null && !old.equals(target)) {
                Store.rename(old, target);
                QuickAccess.followNote(old, target);
                name = Store.title(target);
            }
            Store.write(target, text);
            name = Store.title(target);
            savedTitle = typed;
            savedBody = text;
            return true;
        } catch (IOException | RuntimeException e) { return false; }
    }

    /** Waits for queued writes. Used only when leaving the screen. */
    private void flush() {
        save();
        try { Store.IO.submit(() -> {}).get(); }
        catch (Exception e) { Thread.currentThread().interrupt(); }
    }

    @Override protected void onPause() { super.onPause(); if (loaded) save(); }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (!loaded) { out.putString("name", name); return; }
        flush();
        out.putString("name", name);
        // Keep unsaved text if the write failed (size limit of the system Bundle).
        if (edits != savedEdits && body.length() < 100_000) {
            out.putString("draft", body.getText().toString());
            out.putString("draftTitle", title.getText().toString());
        }
    }

    @Override public void onBackPressed() {
        if (loaded) flush();
        if (!loaded || edits == savedEdits) { super.onBackPressed(); return; }
        new AlertDialog.Builder(this).setMessage("This note could not be saved.")
                .setPositiveButton("Stay", null)
                .setNegativeButton("Discard changes", (d, w) -> { loaded = false; finish(); }).show();
    }

    @Override protected void onDestroy() {
        ui.removeCallbacks(autoSave);
        super.onDestroy();
    }

    private void fail() {
        Ui.toast(this, "Can't open this note");
        finish();
    }

    /** Monospace and no autocorrect, so keyboards don't alter code. */
    private void codeMode() {
        int a = body.getSelectionStart(), b = body.getSelectionEnd();
        body.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        body.setTypeface(android.graphics.Typeface.MONOSPACE);
        if (a >= 0 && b >= 0) body.setSelection(a, b);
    }

    /** Wraps the selection, or inserts an empty block at the cursor. */
    private void addCode() {
        int x = Math.max(0, body.getSelectionStart()), y = Math.max(0, body.getSelectionEnd());
        int a = Math.min(x, y), b = Math.max(x, y);
        String open = (a > 0 && body.getText().charAt(a - 1) != '\n' ? "\n" : "") + "```\n";
        String code = body.getText().subSequence(a, b).toString();
        codeMode();
        body.getText().replace(a, b, open + code + "\n```\n");
        body.setSelection(a + open.length() + code.length());
        body.requestFocus();
    }

    private void snippets() {
        java.util.List<Snippets.Item> items = Snippets.find(body.getText().toString());
        if (items.isEmpty()) { Ui.toast(this, "No link or code block in this note"); return; }
        String[] labels = new String[items.size()];
        for (int i = 0; i < labels.length; i++) {
            Snippets.Item it = items.get(i);
            String t = it.text.length() > 120 ? it.text.substring(0, 120) + "…" : it.text;
            labels[i] = (it.link ? "Link · " : "Code · ") + t;
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Tap to copy, hold to open link")
                .setItems(labels, (d, i) -> Ui.copy(this, items.get(i).text)).show();
        dialog.getListView().setOnItemLongClickListener((l, v, i, id) -> {
            if (!items.get(i).link) return false;
            String url = items.get(i).text;
            if (url.regionMatches(true, 0, "www.", 0, 4)) url = "https://" + url;
            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))); }
            catch (ActivityNotFoundException e) { Ui.toast(this, "No app can open this link"); }
            dialog.dismiss();
            return true;
        });
    }

    /** Shows Link/Key quick-copy rows when present; never changes the note text. */
    private void refreshQuick() {
        String text = body.getText().toString();
        if (text.length() > 8000) text = text.substring(0, 8000);
        quickLink = QuickAccess.findLink(text);
        quickKey = manualKey != null ? manualKey : QuickAccess.findKey(text);
        findViewById(R.id.quickLink).setVisibility(quickLink == null ? View.GONE : View.VISIBLE);
        findViewById(R.id.quickKey).setVisibility(quickKey == null ? View.GONE : View.VISIBLE);
        findViewById(R.id.quickSection).setVisibility(
                quickLink == null && quickKey == null ? View.GONE : View.VISIBLE);
        if (quickLink != null) ((TextView) findViewById(R.id.quickLinkText)).setText(quickLink);
        if (quickKey != null) ((TextView) findViewById(R.id.quickKeyText)).setText(quickKey);
        ((TextView) findViewById(R.id.addKey)).setText(quickKey == null ? "Add key" : "Edit key");
    }

    /** Manually add/edit the key. Stored beside the note, not inside its text. */
    private void editKey() {
        flush();
        if (name == null) { Ui.toast(this, "Write something first, then add a key"); return; }
        EditText in = Ui.dialogInput(this, "Key, e.g. 16373938383837:727282828", quickKey);
        in.setTypeface(android.graphics.Typeface.MONOSPACE);
        new AlertDialog.Builder(this).setTitle(quickKey == null ? "Add key" : "Edit key")
                .setMessage("Saved with this note. The note text itself is not changed. "
                        + "Clear the field and save to remove a manually added key.")
                .setView(Ui.dialogWrap(this, in))
                .setPositiveButton("Save", (d, w) -> {
                    String value = in.getText().toString().trim();
                    if (value.contains(" ") || value.contains("\n")) {
                        Ui.toast(this, "Key can't contain spaces");
                        return;
                    }
                    String noteName = name;
                    Store.IO.execute(() -> {
                        try {
                            QuickAccess.saveManualKey(Store.note(dir, noteName), value);
                            ui.post(() -> {
                                if (isDestroyed()) return;
                                manualKey = value.isEmpty() ? null : value;
                                refreshQuick();
                                Ui.toast(this, value.isEmpty() ? "Key removed" : "Key saved");
                            });
                        } catch (IOException e) {
                            ui.post(() -> { if (!isDestroyed()) Ui.toast(this, "Couldn't save the key"); });
                        }
                    });
                })
                .setNegativeButton("Cancel", null).show();
        in.requestFocus();
    }

    private void bind(int id, Runnable r) {
        findViewById(id).setOnClickListener(v -> { if (loaded) r.run(); });
    }

    private void setStatus(String text, int color) {
        status.setText(text);
        status.setTextColor(color);
    }

    private void updateWords() {
        String text = body.getText().toString().trim();
        int n = text.isEmpty() ? 0 : text.split("\\s+").length;
        words.setText(n == 1 ? "1 word" : n + " words");
    }

    private void share() {
        if (body.length() > 100_000) { Ui.toast(this, "Note too large to share as text"); return; }
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT, body.getText().toString()), "Share"));
    }

    private void paste() {
        ClipData c = ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
        if (c == null || c.getItemCount() == 0) { Ui.toast(this, "Nothing to paste"); return; }
        CharSequence s = c.getItemAt(0).coerceToText(this);
        int a = Math.max(0, body.getSelectionStart()), b = Math.max(0, body.getSelectionEnd());
        body.getText().replace(Math.min(a, b), Math.max(a, b), s);
    }
}
