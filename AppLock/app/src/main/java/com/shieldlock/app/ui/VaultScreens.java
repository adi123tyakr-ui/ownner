package com.shieldlock.app.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import com.shieldlock.app.R;
import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.CryptoCore;
import com.shieldlock.app.core.Vault;
import com.shieldlock.app.service.VaultShareProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.shieldlock.app.ui.Theme.dp;

public final class VaultScreens {
    private VaultScreens() {}

    static final String NOTES = "notes", PASSWORDS = "passwords";

    /** Base for every vault screen: shows the vault unlock panel whenever the vault session has expired. */
    abstract static class VaultBase extends Screen {
        private LockPanel panel;

        abstract View content();

        @Override public void onHidden() { if (panel != null) panel.dispose(); }

        @Override public boolean scrolls() { return unlocked(); }

        boolean unlocked() {
            if (MainActivity.decoy) { Vault.unlock(Vault.DECOY); return true; }
            return Vault.isUnlocked(a) && Vault.MAIN.equals(Vault.space());
        }

        @Override public final View build() {
            if (panel != null) { panel.dispose(); panel = null; }
            if (unlocked()) { Vault.touch(); return content(); }
            panel = new LockPanel(a, LockPanel.VAULT, null, new LockPanel.Callback() {
                @Override public void onResult(Auth.Outcome o) {
                    if (o == Auth.Outcome.OK) { Vault.unlock(Vault.MAIN); refresh(); }
                }
            });
            return panel;
        }

        @Override public View headerAction() {
            if (MainActivity.decoy || !unlocked()) return null;
            ImageView lock = Ui.icon(a, R.drawable.ic_lock, Theme.text, 44);
            lock.setPadding(dp(10), dp(10), dp(10), dp(10)); lock.setBackground(Ui.ripple(Ui.round(Theme.surface, 22), 22));
            lock.setContentDescription("Lock vault now");
            lock.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { Vault.lockNow(); Vault.cleanupTemp(a); a.rebuild(); }
            });
            return lock;
        }
    }

    // ================================================================== Vault home

    public static final class VaultHome extends VaultBase {
        private static final int REQ_IMPORT = 51;
        private String tab = Vault.PHOTO;
        private boolean deleteOriginals = true;

        @Override public String title() { return MainActivity.decoy ? "Private files" : "Private vault"; }
        @Override public String tab() { return "vault"; }
        @Override public boolean isRoot() { return true; }

        @Override View content() {
            LinearLayout l = Ui.col(a);
            List<Vault.Item> all = Vault.items(a, null);
            Map<String, Integer> counts = new HashMap<>();
            for (Vault.Item it : all) counts.put(it.kind, (counts.containsKey(it.kind) ? counts.get(it.kind) : 0) + 1);

            LinearLayout hero = Ui.card(a);
            hero.setBackground(Ui.gradient(Theme.alpha(Theme.PURPLE, 0.30f), Theme.alpha(Theme.accent, 0.18f), 24));
            LinearLayout hr = Ui.row(a);
            hr.addView(Ui.iconBadge(a, R.drawable.ic_vault, Theme.PURPLE, 48));
            LinearLayout ht = Ui.col(a);
            ht.setPadding(dp(14), 0, 0, 0);
            ht.addView(Ui.h2(a, all.size() + " encrypted item" + (all.size() == 1 ? "" : "s")));
            ht.addView(Ui.caption(a, Ui.bytes(Vault.totalBytes(a)) + " · AES-256-GCM · auto-locks after inactivity"));
            hr.addView(ht, Ui.weight(1));
            hero.addView(hr);
            l.addView(hero);

            String[][] tabs = {{Vault.PHOTO, "Photos"}, {Vault.VIDEO, "Videos"}, {Vault.DOC, "Documents"}, {Vault.FILE, "Files"}};
            HorizontalScrollView hs = new HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = Ui.row(a);
            chips.setPadding(0, dp(12), 0, dp(4));
            for (final String[] t : tabs) {
                Integer n = counts.get(t[0]);
                chips.addView(Ui.chip(a, t[1] + " " + (n == null ? 0 : n), t[0].equals(tab), new View.OnClickListener() {
                    @Override public void onClick(View v) { tab = t[0]; refresh(); }
                }));
            }
            hs.addView(chips);
            l.addView(hs);

            l.addView(Ui.pair(a,
                    tile(R.drawable.ic_doc, "Notes", Vault.count(a, NOTES) + " notes", new Notes()),
                    tile(R.drawable.ic_key, "Passwords", Vault.count(a, PASSWORDS) + " saved", new Passwords())));

            LinearLayout ac = Ui.row(a);
            ac.setPadding(0, dp(8), 0, 0);
            ac.addView(Ui.primary(a, "Add files", new View.OnClickListener() {
                @Override public void onClick(View v) { pick(); }
            }), Ui.weight(1));
            l.addView(ac);

            List<Vault.Item> items = Vault.items(a, tab);
            if (items.isEmpty()) {
                l.addView(Ui.empty(a, R.drawable.ic_vault, "Nothing here yet",
                        "Tap \"Add files\" to move photos, videos or documents into the encrypted vault."));
                return l;
            }
            if (Vault.PHOTO.equals(tab) || Vault.VIDEO.equals(tab)) {
                GridLayout g = new GridLayout(a);
                g.setColumnCount(3);
                g.setPadding(0, dp(10), 0, 0);
                int w = (a.getResources().getDisplayMetrics().widthPixels - dp(32 + 12)) / 3;
                for (final Vault.Item it : items) {
                    FrameLayout f = new FrameLayout(a);
                    GridLayout.LayoutParams p = new GridLayout.LayoutParams();
                    p.width = w; p.height = w;
                    p.setMargins(dp(2), dp(2), dp(2), dp(2));
                    f.setLayoutParams(p);
                    final ImageView iv = new ImageView(a);
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    iv.setBackground(Ui.round(Theme.surface2, 10));
                    iv.setClipToOutline(true);
                    iv.setContentDescription(it.name);
                    f.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    if (Vault.VIDEO.equals(it.kind)) {
                        ImageView play = Ui.icon(a, R.drawable.ic_play, Theme.WHITE, 32);
                        f.addView(play, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
                    } else loadThumb(it.id, iv, w);
                    f.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { go(new ItemViewer(it.id)); }
                    });
                    g.addView(f);
                }
                l.addView(g);
            } else {
                LinearLayout c = Ui.card(a);
                for (final Vault.Item it : items) {
                    c.addView(Ui.listRow(a, Vault.DOC.equals(it.kind) ? R.drawable.ic_doc : R.drawable.ic_folder, Theme.PURPLE, it.name,
                            Ui.bytes(it.size) + " · " + Ui.ago(it.added), null, new View.OnClickListener() {
                                @Override public void onClick(View v) { go(new ItemViewer(it.id)); }
                            }));
                }
                l.addView(c);
            }
            return l;
        }

        private View tile(int icon, String title, String sub, final Screen target) {
            LinearLayout t = Ui.card(a);
            t.addView(Ui.iconBadge(a, icon, Theme.PURPLE, 36));
            t.addView(Ui.margin(Ui.title(a, title), 0, 8, 0, 0));
            t.addView(Ui.caption(a, sub));
            t.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { go(target); } });
            return t;
        }

        private void loadThumb(final String id, final ImageView iv, final int size) {
            a.work(new MainActivity.Bg<Bitmap>() {
                @Override public Bitmap run() { return Vault.thumbnail(a, id, size); }
            }, new MainActivity.Done<Bitmap>() {
                @Override public void done(Bitmap r, Exception e) { if (r != null) iv.setImageBitmap(r); }
            });
        }

        private void pick() {
            LinearLayout v = Ui.col(a);
            v.setPadding(dp(20), dp(8), dp(20), 0);
            v.addView(Ui.body(a, "Selected files are encrypted into the vault. ShieldLock then asks the source app to delete the original."));
            final CheckBox cb = new CheckBox(a);
            cb.setText("Delete originals after import");
            cb.setTextColor(Theme.text);
            cb.setChecked(deleteOriginals);
            v.addView(cb);
            v.addView(Ui.caption(a, "Some apps (e.g. a gallery that doesn't allow deletion) keep the original; the vault will tell you when that happens."));
            Dialogs.view(a, "Add to vault", v, "Choose files", new Runnable() {
                @Override public void run() {
                    deleteOriginals = cb.isChecked();
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    if (Vault.PHOTO.equals(tab)) i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*"});
                    else if (Vault.VIDEO.equals(tab)) i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*"});
                    a.startActivityForResult(i, REQ_IMPORT);
                }
            });
        }

        @Override public void onActivityResult(int req, int res, Intent data) {
            if (req != REQ_IMPORT || res != Activity.RESULT_OK || data == null) return;
            final List<Uri> uris = new ArrayList<>();
            ClipData cd = data.getClipData();
            if (cd != null) for (int i = 0; i < cd.getItemCount(); i++) uris.add(cd.getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
            final boolean del = deleteOriginals;
            Ui.toast(a, "Encrypting " + uris.size() + " file(s)…");
            a.work(new MainActivity.Bg<int[]>() {
                @Override public int[] run() {
                    int ok = 0, kept = 0, failed = 0;
                    for (Uri u : uris) {
                        try {
                            Vault.Item it = Vault.importUri(a, u, del);
                            ok++;
                            if (it.originalKept) kept++;
                        } catch (Exception e) { failed++; }
                    }
                    return new int[]{ok, kept, failed};
                }
            }, new MainActivity.Done<int[]>() {
                @Override public void done(int[] r, Exception e) {
                    if (r == null) { Ui.toast(a, "Import failed"); return; }
                    String msg = r[0] + " file(s) encrypted";
                    if (r[2] > 0) msg += ", " + r[2] + " failed";
                    if (r[1] > 0) msg += ". " + r[1] + " original(s) could not be deleted by the source app — delete them manually.";
                    if (r[1] > 0 || r[2] > 0) Dialogs.info(a, "Import finished", msg); else Ui.toast(a, msg);
                    refresh();
                }
            });
        }
    }

    // ================================================================== Item viewer

    public static final class ItemViewer extends VaultBase {
        private static final int REQ_EXPORT = 52;
        private final String id;
        private File temp;

        ItemViewer(String id) { this.id = id; }

        @Override public String title() { Vault.Item it = Vault.find(a, id); return it == null ? "Item" : it.name; }

        @Override public void onHidden() {
            super.onHidden();
            if (temp != null) { //noinspection ResultOfMethodCallIgnored
                temp.delete(); temp = null;
            }
        }

        @Override View content() {
            final Vault.Item it = Vault.find(a, id);
            if (it == null) return Ui.empty(a, R.drawable.ic_warning, "Item not found", "It may have been deleted.");
            LinearLayout l = Ui.col(a);
            if (Vault.PHOTO.equals(it.kind)) {
                final ImageView iv = new ImageView(a);
                iv.setAdjustViewBounds(true);
                iv.setBackground(Ui.round(Theme.surface2, 16));
                iv.setClipToOutline(true);
                iv.setContentDescription(it.name);
                l.addView(iv, Ui.lp(Ui.MATCH, Ui.WRAP));
                a.work(new MainActivity.Bg<Bitmap>() {
                    @Override public Bitmap run() { return Vault.thumbnail(a, id, 1600); }
                }, new MainActivity.Done<Bitmap>() {
                    @Override public void done(Bitmap r, Exception e) {
                        if (r != null) iv.setImageBitmap(r); else Ui.toast(a, "Could not decode image");
                    }
                });
            } else if (Vault.VIDEO.equals(it.kind)) {
                final FrameLayout box = new FrameLayout(a);
                box.setBackground(Ui.round(0xFF000000, 16));
                final TextView wait = Ui.caption(a, "Decrypting video…");
                wait.setGravity(Gravity.CENTER);
                box.addView(wait, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
                l.addView(box, Ui.lp(Ui.MATCH, Ui.WRAP));
                l.addView(Ui.caption(a, "For playback the video is decrypted to app-private cache and deleted when you leave this screen or lock the vault."));
                a.work(new MainActivity.Bg<File>() {
                    @Override public File run() throws Exception { return Vault.decryptToTemp(a, id); }
                }, new MainActivity.Done<File>() {
                    @Override public void done(File f, Exception e) {
                        if (f == null) { wait.setText("Could not decrypt video"); return; }
                        if (a.current() != ItemViewer.this) { //noinspection ResultOfMethodCallIgnored
                            f.delete(); return;
                        }
                        temp = f;
                        box.removeAllViews();
                        VideoView vv = new VideoView(a);
                        MediaController mc = new MediaController(a);
                        mc.setAnchorView(vv);
                        vv.setMediaController(mc);
                        vv.setVideoURI(Uri.fromFile(f));
                        box.addView(vv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(260), Gravity.CENTER));
                        vv.start();
                    }
                });
            } else {
                LinearLayout c = Ui.card(a);
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.addView(Ui.iconBadge(a, Vault.DOC.equals(it.kind) ? R.drawable.ic_doc : R.drawable.ic_folder, Theme.PURPLE, 64));
                c.addView(Ui.margin(Ui.title(a, it.name), 0, 10, 0, 0));
                c.addView(Ui.caption(a, it.mime));
                c.addView(Ui.primary(a, "Open with…", new View.OnClickListener() {
                    @Override public void onClick(View v) { openWith(it, Intent.ACTION_VIEW); }
                }));
                l.addView(c);
            }

            LinearLayout info = Ui.card(a);
            info.addView(Ui.listRow(a, R.drawable.ic_info, Theme.accent, "Size", Ui.bytes(it.size), null, null));
            info.addView(Ui.listRow(a, R.drawable.ic_history, Theme.accent, "Added", Ui.time(it.added), null, null));
            if (it.originalKept) info.addView(Ui.listRow(a, R.drawable.ic_warning, Theme.AMBER, "Original still exists",
                    "The source app didn't allow deletion. Delete the original manually.", null, null));
            l.addView(info);

            LinearLayout b = Ui.row(a);
            b.addView(Ui.secondary(a, "Share", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dialogs.confirm(a, "Share securely?", "The decrypted file is streamed once to the app you choose via a one-time link (valid 5 minutes). That app can keep its own copy.",
                            "Share", new Runnable() { @Override public void run() { openWith(it, Intent.ACTION_SEND); } });
                }
            }), Ui.weight(1));
            b.addView(Ui.space(a, 8), Ui.lp(dp(8), 1));
            b.addView(Ui.secondary(a, "Export", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType(it.mime).putExtra(Intent.EXTRA_TITLE, it.name);
                    a.startActivityForResult(i, REQ_EXPORT);
                }
            }), Ui.weight(1));
            l.addView(b);
            l.addView(Ui.danger(a, "Delete from vault", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dialogs.confirm(a, "Delete permanently?", "\"" + it.name + "\" will be removed from the vault. This cannot be undone.", "Delete",
                            new Runnable() {
                                @Override public void run() { Vault.delete(a, id); a.pop(); }
                            });
                }
            }));
            return l;
        }

        private void openWith(Vault.Item it, String action) {
            Uri u = VaultShareProvider.share(it);
            Intent i = new Intent(action);
            if (Intent.ACTION_SEND.equals(action)) i.setType(it.mime).putExtra(Intent.EXTRA_STREAM, u);
            else i.setDataAndType(u, it.mime);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Vault.touch();
            a.openExternal(Intent.createChooser(i, Intent.ACTION_SEND.equals(action) ? "Share" : "Open with"));
        }

        @Override public void onActivityResult(int req, int res, final Intent data) {
            if (req != REQ_EXPORT || res != Activity.RESULT_OK || data == null || data.getData() == null) return;
            a.work(new MainActivity.Bg<Boolean>() {
                @Override public Boolean run() throws Exception { Vault.export(a, id, data.getData()); return true; }
            }, new MainActivity.Done<Boolean>() {
                @Override public void done(Boolean r, Exception e) { Ui.toast(a, r != null ? "Exported (decrypted copy saved)" : "Export failed"); }
            });
        }
    }

    // ================================================================== Notes

    public static final class Notes extends VaultBase {
        private String query = "";

        @Override public String title() { return "Secure notes"; }

        @Override View content() {
            LinearLayout l = Ui.col(a);
            final EditText search = Ui.input(a, "Search notes", InputType.TYPE_CLASS_TEXT);
            search.setText(query);
            search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override public boolean onEditorAction(TextView v, int id, android.view.KeyEvent e) {
                    query = search.getText().toString(); refresh(); return true;
                }
            });
            l.addView(search);
            l.addView(Ui.primary(a, "New note", new View.OnClickListener() {
                @Override public void onClick(View v) { go(new NoteEditor(null)); }
            }));
            JSONArray arr = Vault.list(a, NOTES);
            LinearLayout c = Ui.card(a);
            int shown = 0;
            String q = query.toLowerCase();
            for (int i = arr.length() - 1; i >= 0; i--) {
                final JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String t = o.optString("title"), body = o.optString("body");
                if (!q.isEmpty() && !t.toLowerCase().contains(q) && !body.toLowerCase().contains(q)) continue;
                String preview = body.length() > 80 ? body.substring(0, 80) + "…" : body;
                c.addView(Ui.listRow(a, R.drawable.ic_doc, Theme.PURPLE, t.isEmpty() ? "Untitled" : t,
                        preview.replace('\n', ' ') + "\n" + Ui.ago(o.optLong("updated")), null, new View.OnClickListener() {
                            @Override public void onClick(View v) { go(new NoteEditor(o.optString("id"))); }
                        }));
                shown++;
            }
            if (shown == 0) c.addView(Ui.caption(a, query.isEmpty() ? "No notes yet. Notes are encrypted with AES-256-GCM." : "No matching notes."));
            l.addView(c);
            return l;
        }
    }

    public static final class NoteEditor extends VaultBase {
        private final String id;
        private EditText title, body;
        private boolean saved = false;

        NoteEditor(String id) { this.id = id; }

        @Override public String title() { return id == null ? "New note" : "Edit note"; }

        private JSONObject existing() {
            if (id == null) return null;
            JSONArray arr = Vault.list(a, NOTES);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && id.equals(o.optString("id"))) return o;
            }
            return null;
        }

        @Override View content() {
            LinearLayout l = Ui.col(a);
            JSONObject o = existing();
            title = Ui.input(a, "Title", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            body = Ui.input(a, "Write your note…", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            body.setMinLines(10);
            body.setGravity(Gravity.TOP | Gravity.START);
            body.setSingleLine(false);
            if (o != null) { title.setText(o.optString("title")); body.setText(o.optString("body")); }
            l.addView(title);
            l.addView(Ui.margin(body, 0, 8, 0, 0));
            l.addView(Ui.caption(a, "Keyboard suggestions are disabled for the note body so your keyboard doesn't learn its content."));
            l.addView(Ui.primary(a, "Save", new View.OnClickListener() {
                @Override public void onClick(View v) { save(); a.pop(); }
            }));
            if (o != null) l.addView(Ui.danger(a, "Delete note", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dialogs.confirm(a, "Delete note?", "This cannot be undone.", "Delete", new Runnable() {
                        @Override public void run() { Vault.remove(a, NOTES, id); saved = true; a.pop(); }
                    });
                }
            }));
            return l;
        }

        private void save() {
            if (saved || title == null) return;
            String t = title.getText().toString().trim(), b = body.getText().toString();
            if (t.isEmpty() && b.trim().isEmpty()) return;
            try {
                JSONObject o = existing();
                JSONObject rec = o != null ? o : new JSONObject();
                rec.put("title", t);
                rec.put("body", b);
                Vault.save(a, NOTES, rec);
                saved = true;
            } catch (Exception e) {
                Ui.toast(a, "Could not save note");
            }
        }

        /** Leaving with back saves too, so nothing typed is lost. */
        @Override public boolean onBack() { if (unlocked()) save(); return false; }
    }

    // ================================================================== Password manager

    public static final class Passwords extends VaultBase {
        private String query = "";

        @Override public String title() { return "Passwords"; }

        @Override View content() {
            LinearLayout l = Ui.col(a);
            JSONArray arr = Vault.list(a, PASSWORDS);

            // health audit: weak and reused passwords
            Map<String, Integer> seen = new HashMap<>();
            int weak = 0;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String p = o.optString("password");
                if (CryptoCore.strength(p) <= 1) weak++;
                String h = CryptoCore.sha256Hex(p.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                seen.put(h, (seen.containsKey(h) ? seen.get(h) : 0) + 1);
            }
            int reused = 0;
            for (int n : seen.values()) if (n > 1) reused += n;
            l.addView(Ui.pair(a, Ui.stat(a, String.valueOf(arr.length()), "Saved logins", R.drawable.ic_key, Theme.accent),
                    Ui.stat(a, String.valueOf(weak + reused), "Weak or reused", R.drawable.ic_warning, weak + reused > 0 ? Theme.AMBER : Theme.GREEN)));

            final EditText search = Ui.input(a, "Search", InputType.TYPE_CLASS_TEXT);
            search.setText(query);
            search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override public boolean onEditorAction(TextView v, int id, android.view.KeyEvent e) {
                    query = search.getText().toString(); refresh(); return true;
                }
            });
            l.addView(Ui.margin(search, 0, 8, 0, 0));
            LinearLayout b = Ui.row(a);
            b.addView(Ui.primary(a, "Add login", new View.OnClickListener() {
                @Override public void onClick(View v) { go(new PasswordEditor(null)); }
            }), Ui.weight(1));
            b.addView(Ui.space(a, 8), Ui.lp(dp(8), 1));
            b.addView(Ui.secondary(a, "Generator", new View.OnClickListener() {
                @Override public void onClick(View v) { generatorDialog(a, null); }
            }), Ui.weight(1));
            l.addView(b);

            LinearLayout c = Ui.card(a);
            int shown = 0;
            String q = query.toLowerCase();
            for (int i = arr.length() - 1; i >= 0; i--) {
                final JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String t = o.optString("title"), u = o.optString("username"), url = o.optString("url");
                if (!q.isEmpty() && !(t + " " + u + " " + url).toLowerCase().contains(q)) continue;
                String p = o.optString("password");
                String h = CryptoCore.sha256Hex(p.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                boolean bad = CryptoCore.strength(p) <= 1 || seen.get(h) > 1;
                final String pw = p;
                c.addView(Ui.listRow(a, R.drawable.ic_key, bad ? Theme.AMBER : Theme.accent, t.isEmpty() ? url : t,
                        u + (bad ? "\n" + (CryptoCore.strength(p) <= 1 ? "Weak password" : "Reused password") : ""),
                        Ui.chip(a, "Copy", false, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                OnboardingScreens.SecureClipboard.copy(a, "password", pw);
                                Vault.touch();
                                Ui.toast(a, "Copied — clipboard clears in " + com.shieldlock.app.core.Settings.clipboardClearSeconds(a) + " s");
                            }
                        }), new View.OnClickListener() {
                            @Override public void onClick(View v) { go(new PasswordEditor(o.optString("id"))); }
                        }));
                shown++;
            }
            if (shown == 0) c.addView(Ui.caption(a, query.isEmpty() ? "No saved logins yet." : "No matches."));
            l.addView(c);
            l.addView(Ui.caption(a, "Passwords are stored encrypted on this phone only. ShieldLock has no autofill service and no cloud sync; copy a password and paste it into the app or site."));
            return l;
        }
    }

    /** Password generator dialog. If {@code target} is set, "Use" fills it; otherwise "Copy" copies securely. */
    static void generatorDialog(final MainActivity a, final EditText target) {
        LinearLayout v = Ui.col(a);
        v.setPadding(dp(20), dp(8), dp(20), 0);
        final TextView out = Ui.text(a, "", 18, Theme.text, Ui.MONO);
        out.setTextIsSelectable(true);
        out.setPadding(dp(10), dp(12), dp(10), dp(12));
        out.setBackground(Ui.round(Theme.surface2, 10));
        final TextView strength = Ui.caption(a, "");
        final TextView lenLabel = Ui.body(a, "");
        final SeekBar len = new SeekBar(a);
        len.setMax(56);
        len.setProgress(12); // 8 + 12 = 20
        final CheckBox up = box(a, "Uppercase", true), dg = box(a, "Digits", true), sy = box(a, "Symbols", true);
        final Runnable gen = new Runnable() {
            @Override public void run() {
                int n = 8 + len.getProgress();
                lenLabel.setText("Length: " + n);
                String p = CryptoCore.generatePassword(n, up.isChecked(), dg.isChecked(), sy.isChecked());
                out.setText(p);
                String[] lv = {"Very weak", "Weak", "Fair", "Strong", "Very strong"};
                strength.setText("Strength: " + lv[CryptoCore.strength(p)]);
            }
        };
        len.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) { gen.run(); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        View.OnClickListener re = new View.OnClickListener() { @Override public void onClick(View x) { gen.run(); } };
        up.setOnClickListener(re); dg.setOnClickListener(re); sy.setOnClickListener(re);
        v.addView(out);
        v.addView(strength);
        v.addView(lenLabel);
        v.addView(len);
        v.addView(up); v.addView(dg); v.addView(sy);
        v.addView(Ui.ghost(a, "Regenerate", re));
        gen.run();
        Dialogs.view(a, "Password generator", v, target != null ? "Use" : "Copy", new Runnable() {
            @Override public void run() {
                if (target != null) target.setText(out.getText());
                else {
                    OnboardingScreens.SecureClipboard.copy(a, "password", out.getText().toString());
                    Ui.toast(a, "Copied securely");
                }
            }
        });
    }

    private static CheckBox box(MainActivity a, String t, boolean on) {
        CheckBox c = new CheckBox(a);
        c.setText(t);
        c.setTextColor(Theme.text);
        c.setChecked(on);
        return c;
    }

    public static final class PasswordEditor extends VaultBase {
        private final String id;

        PasswordEditor(String id) { this.id = id; }

        @Override public String title() { return id == null ? "Add login" : "Edit login"; }

        private JSONObject existing() {
            if (id == null) return null;
            JSONArray arr = Vault.list(a, PASSWORDS);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && id.equals(o.optString("id"))) return o;
            }
            return null;
        }

        @Override View content() {
            LinearLayout l = Ui.col(a);
            final JSONObject o = existing();
            final EditText t = Ui.input(a, "Name (e.g. Gmail)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            final EditText url = Ui.input(a, "Website or app", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            final EditText u = Ui.input(a, "Username or email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            final EditText p = Ui.input(a, "Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            final EditText n = Ui.input(a, "Notes", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            if (o != null) {
                t.setText(o.optString("title")); url.setText(o.optString("url")); u.setText(o.optString("username"));
                p.setText(o.optString("password")); n.setText(o.optString("notes"));
            }
            final TextView str = Ui.caption(a, "");
            p.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
                @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
                @Override public void afterTextChanged(android.text.Editable s) {
                    String[] lv = {"Very weak", "Weak", "Fair", "Strong", "Very strong"};
                    str.setText(s.length() == 0 ? "" : "Strength: " + lv[CryptoCore.strength(s.toString())]);
                    Vault.touch();
                }
            });
            if (o != null) str.setText("Strength: " + new String[]{"Very weak", "Weak", "Fair", "Strong", "Very strong"}[CryptoCore.strength(o.optString("password"))]);
            for (EditText e : new EditText[]{t, url, u, p}) l.addView(Ui.margin(e, 0, 6, 0, 0));
            l.addView(str);
            LinearLayout pr = Ui.row(a);
            pr.addView(Ui.chip(a, "Show", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    boolean hidden = (p.getInputType() & InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0;
                    p.setInputType(InputType.TYPE_CLASS_TEXT | (hidden ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
                    ((TextView) v).setText(hidden ? "Hide" : "Show");
                }
            }));
            pr.addView(Ui.chip(a, "Generate", false, new View.OnClickListener() {
                @Override public void onClick(View v) { generatorDialog(a, p); }
            }));
            pr.addView(Ui.chip(a, "Copy", false, new View.OnClickListener() {
                @Override public void onClick(View v) { OnboardingScreens.SecureClipboard.copy(a, "password", p.getText().toString()); Ui.toast(a, "Copied securely"); }
            }));
            l.addView(pr);
            l.addView(Ui.margin(n, 0, 6, 0, 0));
            l.addView(Ui.primary(a, "Save", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (t.getText().toString().trim().isEmpty() && url.getText().toString().trim().isEmpty()) { Ui.toast(a, "Enter a name or website"); return; }
                    if (p.getText().length() == 0) { Ui.toast(a, "Enter a password"); return; }
                    try {
                        JSONObject rec = o != null ? o : new JSONObject();
                        rec.put("title", t.getText().toString().trim());
                        rec.put("url", url.getText().toString().trim());
                        rec.put("username", u.getText().toString().trim());
                        rec.put("password", p.getText().toString());
                        rec.put("notes", n.getText().toString());
                        Vault.save(a, PASSWORDS, rec);
                        a.pop();
                    } catch (Exception e) {
                        Ui.toast(a, "Could not save");
                    }
                }
            }));
            if (o != null) l.addView(Ui.danger(a, "Delete login", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dialogs.confirm(a, "Delete login?", "This cannot be undone.", "Delete", new Runnable() {
                        @Override public void run() { Vault.remove(a, PASSWORDS, id); a.pop(); }
                    });
                }
            }));
            return l;
        }
    }

    // ================================================================== Decoy home

    /**
     * Shown after unlocking with the decoy PIN. It is a fully working, separate space (its own
     * encrypted files, notes and passwords) that contains nothing from the real vault and shows no
     * real settings, app list or security history.
     */
    public static final class DecoyHome extends Screen {
        @Override public String title() { return "ShieldLock"; }
        @Override public boolean isRoot() { return true; }

        @Override public View build() {
            Vault.unlock(Vault.DECOY);
            LinearLayout l = Ui.col(a);
            LinearLayout hero = Ui.card(a);
            hero.setGravity(Gravity.CENTER_HORIZONTAL);
            Views.ShieldView sv = new Views.ShieldView(a);
            sv.setState(0);
            hero.addView(sv, Ui.lp(dp(120), dp(120)));
            TextView ph = Ui.h2(a, "Protected");
            ph.setGravity(Gravity.CENTER);
            hero.addView(ph, Ui.lp(Ui.MATCH, Ui.WRAP));
            TextView ps = Ui.caption(a, "Your private space");
            ps.setGravity(Gravity.CENTER);
            hero.addView(ps, Ui.lp(Ui.MATCH, Ui.WRAP));
            l.addView(hero);
            LinearLayout c = Ui.card(a);
            c.addView(Ui.listRow(a, R.drawable.ic_vault, Theme.PURPLE, "Private files", Vault.items(a, null).size() + " items", null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new VaultHome()); } }));
            c.addView(Ui.listRow(a, R.drawable.ic_doc, Theme.PURPLE, "Notes", Vault.count(a, NOTES) + " notes", null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new Notes()); } }));
            c.addView(Ui.listRow(a, R.drawable.ic_key, Theme.accent, "Passwords", Vault.count(a, PASSWORDS) + " saved", null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new Passwords()); } }));
            l.addView(c);
            l.addView(Ui.secondary(a, "Lock", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Vault.lockNow();
                    Auth.endSession();
                    MainActivity.decoy = false;
                    a.restartFlow();
                }
            }));
            return l;
        }
    }

}
