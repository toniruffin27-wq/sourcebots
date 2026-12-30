package com.sourcebots.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v0.6 screens: GitHub & Play Store setup, Change an app, Create a new app, build progress, Install, Revert, Send to Play.
 * Every commit, revert, secret and Play upload waits for Kate's confirm. Installs always go through Android's installer.
 * SourceBots never rewrites or loads its own code while running: its own changes arrive only as a new APK she installs.
 */
final class BuildUi {
    static final int REQ_PLAY_JSON = 16;
    private final MainActivity a;
    private final SharedPreferences prefs;
    private String playJsonRepo;

    BuildUi(MainActivity a) { this.a = a; this.prefs = a.prefs; }

    // ---------- apps list (built-in + created) ----------
    List<BuildLogic.Repo> repos() {
        List<BuildLogic.Repo> out = new ArrayList<>();
        for (BuildLogic.Repo r : BuildLogic.BUILT_IN) out.add(r);
        try {
            JSONArray g = new JSONArray(prefs.getString("genApps", "[]"));
            for (int i = 0; i < g.length(); i++) {
                JSONObject o = g.getJSONObject(i);
                out.add(new BuildLogic.Repo(o.getString("label"), o.getString("repo"), o.getString("pkg"), prefs.getString("pin:" + o.getString("pkg"), null)));
            }
        } catch (Exception ignored) {}
        return out;
    }
    private void addGen(String label, String repo, String pkg) {
        try {
            JSONArray g = new JSONArray(prefs.getString("genApps", "[]"));
            g.put(new JSONObject().put("label", label).put("repo", repo).put("pkg", pkg));
            prefs.edit().putString("genApps", g.toString()).apply();
        } catch (Exception ignored) {}
    }

    // ---------- Settings → GitHub & Play Store ----------
    void showSetup() {
        LinearLayout box = a.dialogBox();
        a.section(box, "GitHub");
        box.addView(a.dialogTextSmall("SourceBots changes and builds your apps on GitHub (private repos under " + BuildLogic.OWNER + "). Paste a fine-grained token below. It is encrypted with Android Keystore and only sent to api.github.com."));
        final EditText tok = a.field(box, "GitHub fine-grained token", "", true);
        tok.setHint(GitHub.hasToken(prefs) ? "Saved and encrypted. Leave blank to keep it." : "github_pat_\u2026");
        a.section(box, "AI for code edits");
        box.addView(a.dialogTextSmall("Your own OpenRouter key, used only to propose code changes. Encrypted with Android Keystore and only sent to openrouter.ai. SourceBots ships with no key."));
        final EditText key = a.field(box, "OpenRouter key", "", true);
        key.setHint(KeyBox.hasSecret(prefs, CodeAi.S_KEY) ? "Saved and encrypted. Leave blank to keep it." : "Paste your key here");
        final EditText model = a.field(box, "Model (blank = best free model)", CodeAi.model(prefs), false);
        model.setHint("blank = best free model");
        a.addBtn(box, "Pick a free model\u2026", v -> pickFreeModel(model, true));
        box.addView(a.dialogTextSmall("Brain mode now: " + Brain.modeLabel(Brain.mode(prefs)) + " (change it in Settings \u2192 Brain). If the free model is busy or you're offline, Sev on this tablet answers instead (start it in Termux: sh ~/sev/sev-start)."));
        final TextView st = a.dialogTextSmall("");
        box.addView(st);
        Runnable save = () -> {
            String t = tok.getText().toString().trim(), k = key.getText().toString().trim(), m = model.getText().toString().trim();
            String why = BuildLogic.refuseModel(m, CodeAi.allowPaid(prefs));
            if (why != null) { st.setText(why); return; }
            prefs.edit().putString("codeModel", m).apply();
            try {
                if (!t.isEmpty()) KeyBox.putSecret(prefs, GitHub.S_TOKEN, t);
                if (!k.isEmpty()) KeyBox.putSecret(prefs, CodeAi.S_KEY, k);
                tok.setText(""); key.setText("");
                st.setText("Saved.");
            } catch (Exception e) { st.setText("Couldn't encrypt: " + MainActivity.errText(e)); }
        };
        a.addBtn(box, "Save", v -> save.run());
        a.addBtn(box, "Test GitHub access", v -> {
            save.run();
            st.setText("Checking\u2026");
            a.bg.execute(() -> {
                StringBuilder b = new StringBuilder();
                try {
                    b.append("Signed in as ").append(GitHub.login(prefs)).append('\n');
                    for (BuildLogic.Repo r : repos()) {
                        try { b.append(GitHub.repoExists(prefs, r.repo) ? "\u2713 " : "\u2717 not found: ").append(r.repo).append('\n'); }
                        catch (Exception e) { b.append("\u2717 ").append(r.repo).append(": ").append(MainActivity.errText(e)).append('\n'); }
                    }
                } catch (Exception e) { b.append(MainActivity.errText(e)); }
                a.ui.post(() -> st.setText(b.toString().trim()));
            });
        });
        if (GitHub.hasToken(prefs)) a.addBtn(box, "Remove saved GitHub token", v -> { KeyBox.removeSecret(prefs, GitHub.S_TOKEN); st.setText("GitHub token removed."); });
        if (KeyBox.hasSecret(prefs, CodeAi.S_KEY)) a.addBtn(box, "Remove saved AI key", v -> { KeyBox.removeSecret(prefs, CodeAi.S_KEY); st.setText("AI key removed."); });

        a.section(box, "Make the GitHub token (once)");
        steps(box, "gh", new String[][]{
                {"Open GitHub \u2192 Settings \u2192 Developer settings \u2192 Fine-grained tokens \u2192 Generate new token (signed in as " + BuildLogic.OWNER + ").", "https://github.com/settings/personal-access-tokens/new"},
                {"Token name: SourceBots. Expiration: your choice (90 days is a good balance; you'll paste a new one when it runs out). Resource owner: " + BuildLogic.OWNER + ".", null},
                {"Repository access: select only Source-Hub, great-source-ai, source-reader-ai, sourcebots and source-music for the five-app ecosystem. Administration and Secrets are only needed if you also create brand-new repos from the template.", null},
                {"Repository permissions: Contents \u2192 Read and write; Issues \u2192 Read and write; Pull requests \u2192 Read and write; Actions \u2192 Read and write; Workflows \u2192 Read and write (only if dispatching workflows); Metadata \u2192 Read-only (set automatically). Nothing under Account permissions. Existing tokens need Issues and Pull requests added.", null},
                {"Tap Generate token, copy it (it starts with github_pat_), paste it above and tap Save, then Test GitHub access.", null},
        });

        a.section(box, "Play Store (optional)");
        a.addBtn(box, "Play Store setup guide\u2026", v -> showPlayGuide());
        a.showThemed(a.themedDialog("GitHub & Play Store").setView(a.wrap(box)).setPositiveButton("Close", null));
    }

    /** Numbered steps with a checkbox each (remembered) and a tappable link when there is one. */
    private void steps(LinearLayout box, String id, String[][] steps) {
        for (int i = 0; i < steps.length; i++) {
            final String k = "chk:" + id + ":" + i;
            CheckBox cb = new CheckBox(a);
            cb.setText((i + 1) + ". " + steps[i][0]);
            cb.setTextColor(a.th.dialogText);
            cb.setTextSize(14);
            cb.setButtonTintList(android.content.res.ColorStateList.valueOf(MainActivity.c("#D4AF5A")));
            cb.setChecked(prefs.getBoolean(k, false));
            cb.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean(k, on).apply());
            box.addView(cb);
            if (steps[i][1] != null) {
                final String url = steps[i][1];
                TextView l = a.dialogTextSmall("\u2197 " + url);
                l.setTextColor(a.th.dialogAccent);
                l.setPaintFlags(l.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
                l.setPadding(a.dp(32), 0, 0, a.dp(6));
                l.setContentDescription("Open " + url);
                l.setOnClickListener(v -> { try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { a.toast("No browser found"); } });
                box.addView(l);
            }
        }
    }

    void showPlayGuide() {
        LinearLayout box = a.dialogBox();
        box.addView(a.dialogTextSmall("Tick each step as you finish it. SourceBots never pays for anything or creates accounts for you."));
        steps(box, "play", new String[][]{
                {"Create a Google Play Console developer account. Google charges a one-time $25 fee, which you pay yourself.", "https://play.google.com/console/signup"},
                {"In Play Console tap Create app, then upload the first app bundle (AAB) by hand under Testing \u2192 Internal testing. Use 'Save the AAB to Downloads' below to get the file from the newest GitHub build. Google only accepts the API upload after this first manual one.", "https://play.google.com/console"},
                {"Personal developer accounts must run a closed test with at least 12 testers for 14 days in a row before the app can go public (Production).", "https://support.google.com/googleplay/android-developer/answer/14151465"},
                {"In Google Cloud: create a project, enable the Google Play Android Developer API, create a service account and download its JSON key. Then in Play Console \u2192 Users and permissions, invite the service account's email and give it release rights for the app.", "https://console.cloud.google.com/apis/library/androidpublisher.googleapis.com"},
                {"Add the JSON key to the app's GitHub repo as a secret: use 'Add Play JSON key\u2026' below and pick the file. SourceBots encrypts it for GitHub; the key never goes to the AI.", null},
                {"After that, 'Send to Play Store' on the app (Change or create apps) uploads a new build to Internal testing, after you confirm.", null},
        });
        box.addView(a.dialogTextSmall("\u26A0 Google may reject apps with unfiltered or adult content, and apps signed with a debug key. Great Source AI and Sevz are signed with a debug key today, so Play needs a separate upload key for them (repo secrets PLAY_UPLOAD_KEYSTORE_B64, PLAY_UPLOAD_STORE_PASSWORD, PLAY_UPLOAD_KEY_PASSWORD, PLAY_UPLOAD_KEY_ALIAS), and the Play copy can't update a copy installed from SourceBots (different signer). New apps made in SourceBots get their own release key."));
        final List<BuildLogic.Repo> rs = repos();
        for (final BuildLogic.Repo r : rs) {
            a.section(box, r.label);
            a.addBtn(box, "Save the AAB to Downloads", v -> saveAab(r));
            a.addBtn(box, "Add Play JSON key\u2026", v -> pickPlayJson(r));
        }
        a.showThemed(a.themedDialog("Play Store setup").setView(a.wrap(box)).setPositiveButton("Close", null));
    }

    private void saveAab(final BuildLogic.Repo r) {
        a.toast("Looking for the newest build\u2026");
        a.bg.execute(() -> {
            try {
                GitHub.Run run = GitHub.latestRun(prefs, r.repo, GitHub.WORKFLOW);
                if (run == null || !"success".equals(run.conclusion)) throw new Exception("No finished build yet for " + r.label + ".");
                String gradle = GitHub.file(prefs, r.repo, "app/build.gradle", run.sha);
                String tag = BuildLogic.tag(BuildLogic.versionName(gradle), run.number);
                GitHub.Asset as = GitHub.releaseAssetEnding(prefs, r.repo, tag, ".aab");
                if (as == null) throw new Exception("The build " + tag + " has no AAB attached.");
                File f = new File(a.getCacheDir(), "dl.aab");
                GitHub.downloadAsset(prefs, r.repo, as.id, f);
                a.saveToDownloads(f, as.name);
                a.ui.post(() -> a.toast("Saved " + as.name + " to Download/SourceBots"));
            } catch (Exception e) { a.ui.post(() -> a.notDone(MainActivity.errText(e))); }
        });
    }

    private void pickPlayJson(BuildLogic.Repo r) {
        playJsonRepo = r.repo;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try { a.startActivityForResult(i, REQ_PLAY_JSON); } catch (Exception e) { a.toast("No file picker found"); }
    }

    void onPlayJson(Uri uri) {
        final String repo = playJsonRepo;
        if (repo == null) return;
        try (InputStream in = a.getContentResolver().openInputStream(uri)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream(); Installer.copy(in, b);
            if (b.size() > 64 * 1024) throw new Exception("That file is too big to be a service-account key.");
            final byte[] json = b.toByteArray();
            JSONObject o = new JSONObject(new String(json, StandardCharsets.UTF_8));
            if (!"service_account".equals(o.optString("type"))) throw new Exception("That isn't a Google service-account JSON key.");
            final String email = o.optString("client_email");
            a.showThemed(a.themedDialog("Add Play key to " + repo + "?").setView(a.dialogText("Service account: " + email + "\n\nIt is encrypted for GitHub and saved as the repo secret PLAY_SERVICE_ACCOUNT_JSON. SourceBots doesn't keep a copy."))
                    .setPositiveButton("Cancel", null)
                    .setNegativeButton("Add", (x, y) -> a.bg.execute(() -> {
                        try { GitHub.setSecret(prefs, repo, "PLAY_SERVICE_ACCOUNT_JSON", json); a.conns.log("GITHUB", null, "Play key for " + repo, "secret saved", true); a.ui.post(() -> a.toast("Play key saved to " + repo)); }
                        catch (Exception e) { a.ui.post(() -> a.notDone(MainActivity.errText(e))); }
                    })));
        } catch (Exception e) { a.notDone(MainActivity.errText(e)); }
    }

    /** Lists free OpenRouter models (live, no key needed) and fills the field with the one she taps. */
    void pickFreeModel(final EditText target, final boolean forCode) {
        a.toast("Loading free models\u2026");
        a.bg.execute(() -> {
            List<String> ids;
            try { ids = FreeModels.fetch(prefs); } catch (Exception e) { ids = FreeModels.cached(prefs); }
            final List<String> list = ids;
            a.ui.post(() -> {
                if (list.isEmpty()) { a.notDone("Couldn't load the free model list. Leave the field blank to use the best free model automatically."); return; }
                final String[] items = new String[list.size() + 1];
                items[0] = "Automatic (best free: " + BuildLogic.pickFree(list, forCode) + ")";
                for (int i = 0; i < list.size(); i++) items[i + 1] = list.get(i);
                a.showThemed(a.themedDialog("Free models (" + list.size() + ")").setItems(items, (x, which) -> target.setText(which == 0 ? "" : list.get(which - 1))).setPositiveButton("Close", null));
            });
        });
    }

    // ---------- bot tool entry points (each still asks Kate before it changes anything) ----------
    BuildLogic.Repo find(String name) {
        String n = name == null ? "" : name.trim().toLowerCase(java.util.Locale.US);
        for (BuildLogic.Repo r : repos()) {
            String l = r.label.toLowerCase(java.util.Locale.US);
            if (n.isEmpty()) continue;
            if (l.startsWith(n) || n.startsWith(l.replace(" (this app)", "")) || r.repo.endsWith("/" + BuildLogic.slug(n)) || r.pkg.equalsIgnoreCase(n)
                    || (n.equals("gsai") && r.pkg.equals("com.unfiltered.chat"))) return r;
        }
        return null;
    }
    private BuildLogic.Repo need(String name) {
        BuildLogic.Repo r = find(name);
        if (r == null) a.notDone("SourceBots doesn't know an app called \u201C" + name + "\u201D. Open Change or create apps to pick one.");
        else if (!GitHub.hasToken(prefs)) { a.notDone("Paste your GitHub token first: Settings \u2192 GitHub & Play Store."); return null; }
        return r;
    }
    void toolChange(String app, String text) {
        BuildLogic.Repo r = need(app); if (r == null) return;
        confirm("Ask the AI to change " + r.label + "?", text + "\n\nYou'll see the exact edits and confirm before anything is committed or built.", "Ask the AI", () -> propose(r, text, null));
    }
    void toolCreate(String name, String what) { askCreatePrefilled(name, what); }
    void toolBuild(String app) {
        BuildLogic.Repo r = need(app); if (r == null) return;
        confirm("Build " + r.label + " again?", "GitHub builds the current code (about 2\u20135 minutes, uses your free Actions minutes).", "Build", () -> a.bg.execute(() -> {
            try { GitHub.dispatch(prefs, r.repo, GitHub.WORKFLOW, null); a.ui.post(() -> watch(r, null, null)); } catch (Exception e) { a.ui.post(() -> a.notDone(MainActivity.errText(e))); }
        }));
    }
    void toolInstall(String app) { BuildLogic.Repo r = need(app); if (r != null) watch(r, null, null); }
    void toolRevert(String app) { BuildLogic.Repo r = need(app); if (r != null) revert(r); }
    void toolPlay(String app) { BuildLogic.Repo r = need(app); if (r != null) sendToPlay(r); }

    // ---------- Change or create apps ----------
    void showApps() {
        LinearLayout box = a.dialogBox();
        if (!GitHub.hasToken(prefs) || !KeyBox.hasSecret(prefs, CodeAi.S_KEY)) {
            box.addView(a.dialogTextSmall("\u26A0 First paste your GitHub token and AI key: Settings \u2192 GitHub & Play Store."));
            a.addBtn(box, "Open GitHub & Play Store setup", v -> { a.closeDialogs(); showSetup(); });
        }
        box.addView(a.dialogTextSmall("Describe a change in plain words. The AI proposes edits, you review and confirm, GitHub builds it, SourceBots checks the APK and you tap Install. SourceBots never changes itself while running; its own updates arrive as a new APK you install."));
        for (final BuildLogic.Repo r : repos()) {
            a.section(box, r.label);
            Installer.Info in = Installer.installed(a.getPackageManager(), r.pkg);
            box.addView(a.dialogTextSmall(r.repo + "\nInstalled: " + (in == null ? "not installed" : in.versionName + " (" + in.vc + ")")));
            a.addBtn(box, "Change this app\u2026", v -> askChange(r));
            a.addBtn(box, "Newest build \u2192 Install", v -> { a.closeDialogs(); watch(r, null, null); });
            a.addBtn(box, "Build again now", v -> confirm("Build " + r.label + " again?", "GitHub builds the current code (about 2\u20135 minutes, uses your free Actions minutes).", "Build", () -> a.bg.execute(() -> {
                try { GitHub.dispatch(prefs, r.repo, GitHub.WORKFLOW, null); a.ui.post(() -> { a.closeDialogs(); watch(r, null, null); }); } catch (Exception e) { a.ui.post(() -> a.notDone(MainActivity.errText(e))); }
            })));
            a.addBtn(box, "Revert last change\u2026", v -> revert(r));
            a.addBtn(box, "Send to Play Store\u2026", v -> sendToPlay(r));
        }
        a.section(box, "New app");
        a.addBtn(box, "\u2726 Create a new app\u2026", v -> askCreate());
        a.showThemed(a.themedDialog("Change or create apps").setView(a.wrap(box)).setPositiveButton("Close", null));
    }

    private void confirm(String title, String text, String yes, Runnable r) {
        a.showThemed(a.themedDialog(title).setView(a.wrap(a.withText(text))).setPositiveButton("Cancel", null).setNegativeButton(yes, (x, y) -> r.run()));
    }

    private EditText multi(LinearLayout box, String label) {
        EditText e = a.field(box, label, "", false);
        e.setSingleLine(false); e.setMinLines(4); e.setMaxLines(12);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        return e;
    }

    private void askChange(final BuildLogic.Repo r) {
        LinearLayout box = a.dialogBox();
        box.addView(a.dialogTextSmall("What should change in " + r.label + "? Plain words are fine, e.g. \"make the send button bigger and green\"."));
        final EditText req = multi(box, "The change");
        a.showThemed(a.themedDialog("Change " + r.label).setView(a.wrap(box)).setPositiveButton("Cancel", null).setNegativeButton("Ask the AI", (x, y) -> {
            String q = req.getText().toString().trim();
            if (q.length() < 4) { a.toast("Describe the change first"); return; }
            propose(r, q, null);
        }));
    }

    /** Busy dialog with a status line that background work can update. */
    private TextView busy(String title, String first) {
        LinearLayout box = a.dialogBox();
        TextView t = a.dialogTextSmall(first);
        box.addView(t);
        a.showThemed(a.themedDialog(title).setView(a.wrap(box)).setPositiveButton("Hide", null));
        return t;
    }
    private void say(TextView t, String s) { a.ui.post(() -> t.setText(s)); }

    /** extra = files to add to the same commit (new app naming); may be null. */
    private void propose(final BuildLogic.Repo r, final String request, final Map<String, String> extra) {
        final String block = BuildPolicy.screen(request);   // v0.8.7: only minors and explicit sexual content are refused
        if (block != null) { a.notDone(block); return; }
        final TextView st = busy("Working on " + r.label, "Reading the repo\u2026");
        a.bg.execute(() -> {
            try {
                String head = GitHub.headSha(prefs, r.repo);
                List<String> paths = new ArrayList<>(); Map<String, Long> sizes = new LinkedHashMap<>();
                for (GitHub.Entry e : GitHub.tree(prefs, r.repo, head)) if (BuildLogic.listable(e.path)) { paths.add(e.path); sizes.put(e.path, e.size); }
                say(st, "Asking the AI which files it needs (" + paths.size() + " files in the repo)\u2026");
                BuildLogic.Plan pick = BuildLogic.parse(CodeAi.pickFiles(prefs, r.label, paths, request));
                Map<String, String> files = new LinkedHashMap<>();
                for (String f : pick.files) {
                    if (files.size() >= CodeAi.MAX_FILES) break;
                    if (!sizes.containsKey(f) || sizes.get(f) > 400_000) continue;
                    String txt = GitHub.file(prefs, r.repo, f, head);
                    if (txt != null) files.put(f, txt);
                }
                // v0.8.7: the build setup always comes along, so the AI can turn on Kotlin, Compose or AndroidX in the same reply
                for (String f : new String[]{"build.gradle", "build.gradle.kts", "app/build.gradle", "app/build.gradle.kts", "settings.gradle", "settings.gradle.kts", "gradle.properties", "gradle/libs.versions.toml", "app/src/main/AndroidManifest.xml"}) {
                    if (files.containsKey(f) || !sizes.containsKey(f) || sizes.get(f) > 400_000) continue;
                    String txt = GitHub.file(prefs, r.repo, f, head);
                    if (txt != null) files.put(f, txt);
                }
                if (extra != null) for (Map.Entry<String, String> e : extra.entrySet()) if (!files.containsKey(e.getKey())) { String t = GitHub.file(prefs, r.repo, e.getKey(), head); if (t != null) files.put(e.getKey(), t); }
                say(st, "The AI is writing the change (reading " + files.size() + " files; this can take a minute or two)\u2026");
                BuildLogic.Plan plan = BuildLogic.parse(CodeAi.edits(prefs, r.label, files, paths, request));
                Map<String, String> changed = BuildLogic.check(plan, files, paths);
                if (extra != null) changed.putAll(extra);
                if (changed.isEmpty()) { final String sum = plan.summary; a.ui.post(() -> { a.closeDialogs(); a.notDone("The AI made no edits." + (sum.isEmpty() ? "" : "\n\n" + sum)); }); return; }
                if (BuildLogic.mentionsGrok(String.join("\n", changed.values()))) throw new Exception("The AI's change mentions a blocked vendor. Nothing was changed; try again.");
                final String headF = head;
                final Map<String, String> before = files;
                a.ui.post(() -> { a.closeDialogs(); review(r, request, plan.summary, before, changed, headF); });
            } catch (Exception e) { a.ui.post(() -> { a.closeDialogs(); a.notDone(MainActivity.errText(e)); }); }
        });
    }

    private void review(final BuildLogic.Repo r, String request, String summary, Map<String, String> before, final Map<String, String> changed, final String head) {
        LinearLayout box = a.dialogBox();
        box.addView(a.dialogTextSmall("Written by: " + CodeAi.lastBrain));
        a.section(box, "What changes");
        box.addView(a.dialogTextSmall(summary.isEmpty() ? "(The AI gave no summary.)" : summary));
        a.section(box, "Files");
        StringBuilder all = new StringBuilder();
        int add = 0, del = 0;
        for (Map.Entry<String, String> e : changed.entrySet()) {
            String d = BuildLogic.diff(e.getKey(), before.get(e.getKey()), e.getValue());
            int[] c = BuildLogic.counts(d); add += c[0]; del += c[1];
            box.addView(a.dialogTextSmall("\u2022 " + e.getKey() + "  (+" + c[0] + " \u2212" + c[1] + ")"));
            all.append(d).append('\n');
        }
        box.addView(a.dialogTextSmall("Then SourceBots raises the version number, commits to a work branch named bots/<task-id>, opens a pull request, and asks GitHub to build that branch. Nothing is committed directly to main."));
        a.section(box, "Exact changes");
        box.addView(diffView(all.length() > 80_000 ? all.substring(0, 80_000) + "\n\u2026 (cut for display)" : all.toString()));
        final int fa = add, fd = del;
        a.showThemed(a.themedDialog("Review the change").setView(a.wrap(box)).setPositiveButton("Cancel", null).setNegativeButton("Confirm & build", (x, y) -> commitAndBuild(r, request, changed, head, fa, fd)));
    }

    private View diffView(String text) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (String l : text.split("\n")) {
            int s = sb.length(); sb.append(l).append('\n');
            int col = l.startsWith("+ ") || l.startsWith("+++") ? Color.rgb(46, 160, 67) : l.startsWith("- ") || l.startsWith("---") ? Color.rgb(218, 54, 51) : l.startsWith("@@") ? Color.rgb(120, 120, 200) : 0;
            if (col != 0) sb.setSpan(new ForegroundColorSpan(col), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView t = new TextView(a);
        t.setText(sb); t.setTypeface(Typeface.MONOSPACE); t.setTextSize(11); t.setTextColor(a.th.dialogText); t.setTextIsSelectable(true);
        HorizontalScrollView h = new HorizontalScrollView(a); h.addView(t);
        return h;
    }

    private void commitAndBuild(final BuildLogic.Repo r, final String request, final Map<String, String> changed, final String head, int add, int del) {
        final TextView st = busy("Building " + r.label, "Saving the change to GitHub\u2026");
        a.bg.execute(() -> {
            try {
                String cur = GitHub.headSha(prefs, r.repo);
                if (!cur.equals(head)) throw new Exception("The repo changed while you were reviewing. Nothing was committed; ask again.");
                Map<String, String> all = new LinkedHashMap<>(changed);
                String gradle = all.containsKey("app/build.gradle") ? all.get("app/build.gradle") : GitHub.file(prefs, r.repo, "app/build.gradle", head);
                Installer.Info inst = Installer.installed(a.getPackageManager(), r.pkg);
                String bumped = BuildLogic.bump(gradle, inst == null ? 0 : inst.vc);
                all.put("app/build.gradle", bumped);
                String msg = "SourceBots change: " + oneLine(request, 70) + "\n\n" + oneLine(request, 2000) + "\n\n(+" + add + " -" + del + ", confirmed by Kate in SourceBots)";
                String taskId = "change-" + Long.toString(System.currentTimeMillis(), 36);
                GitHub.Change change = GitHub.commitWork(prefs, r.repo, "main", head, all, msg, taskId,
                        "SourceBots change: " + oneLine(request, 70), msg);
                a.conns.log("GITHUB", null, "branch " + r.repo, change.branch + " " + change.sha.substring(0, 7), true);
                if (change.warning != null) a.conns.log("GITHUB", null, "pull request " + r.repo, change.warning, false);
                else if (change.prNumber > 0) a.conns.log("GITHUB", null, "pull request " + r.repo, "#" + change.prNumber + " " + change.prUrl, true);
                GitHub.dispatch(prefs, r.repo, GitHub.WORKFLOW, null, change.branch);
                a.ui.post(() -> { a.closeDialogs(); watch(r, change.sha, BuildLogic.versionName(bumped)); });
            } catch (Exception e) { a.ui.post(() -> { a.closeDialogs(); a.notDone(MainActivity.errText(e)); }); }
        });
    }
    private static String oneLine(String s, int n) { s = s.replaceAll("\\s+", " ").trim(); return s.length() > n ? s.substring(0, n - 1) + "\u2026" : s; }

    /** Follows the build for sha (or the newest build when sha is null), then downloads, checks and offers Install. */
    void watch(final BuildLogic.Repo r, final String sha, final String versionName) {
        LinearLayout box = a.dialogBox();
        final TextView st = a.dialogTextSmall("Looking for the build\u2026");
        final TextView steps = a.dialogTextSmall("");
        steps.setTypeface(Typeface.MONOSPACE); steps.setTextSize(12);
        box.addView(st); box.addView(steps);
        final boolean[] stop = {false};
        final AlertDialog d = a.showThemed(a.themedDialog(r.label + " build").setView(a.wrap(box)).setPositiveButton("Hide", null));
        d.setOnDismissListener(x -> stop[0] = true);
        a.bg.execute(() -> {
            try {
                GitHub.Run run = null;
                for (int i = 0; i < 30 && run == null && !stop[0]; i++) {
                    run = sha == null ? GitHub.latestRun(prefs, r.repo, GitHub.WORKFLOW) : GitHub.runFor(prefs, r.repo, sha, GitHub.WORKFLOW);
                    if (run == null) Thread.sleep(4000);
                }
                if (run == null) { if (!stop[0]) say(st, "GitHub hasn't started a build yet. Check again from Change or create apps \u2192 Newest build."); return; }
                final int noteId = ("build-" + r.repo).hashCode();
                EcoNotify.status(a, noteId, "Build started: " + r.label, "Workflow " + run.number + " is running on " + (run.branch == null || run.branch.isEmpty() ? r.repo : run.branch) + ".");
                long started = System.currentTimeMillis();
                while (!stop[0] && !"completed".equals(run.status) && System.currentTimeMillis() - started < 60 * 60_000L) {
                    final String words = BuildLogic.runWords(run.status, run.conclusion) + "  (run " + run.number + ", " + (System.currentTimeMillis() - started) / 60000 + " min)";
                    final String pr = GitHub.progress(prefs, r.repo, run.id, false);
                    a.ui.post(() -> { st.setText(words); steps.setText(pr); });
                    Thread.sleep(10_000);
                    run = GitHub.getRun(prefs, r.repo, run.id);
                }
                if (stop[0]) return;
                final String pr = GitHub.progress(prefs, r.repo, run.id, !"success".equals(run.conclusion));
                final GitHub.Run fin = run;
                final long elapsedMs = Math.max(0, System.currentTimeMillis() - started);
                if ("success".equals(run.conclusion)) {
                    EcoNotify.status(a, noteId, "Build finished: " + r.label, "Build #" + run.number + " passed in " + Math.max(1, (elapsedMs + 500) / 1000) + " s.");
                } else {
                    EcoNotify.issue(a, noteId, "Build failed: " + r.label, "Build #" + run.number + " finished with " + run.conclusion + " after " + Math.max(1, (elapsedMs + 500) / 1000) + " s. Self-Healing CI will try to diagnose it.");
                }
                a.ui.post(() -> { st.setText(BuildLogic.runWords(fin.status, fin.conclusion)); steps.setText(pr); });
                if (!"success".equals(run.conclusion)) {
                    a.conns.log("GITHUB", null, "build " + r.repo, "failed run " + run.number + " -> starting Self-Healing CI", false);
                    SelfHealingCi.Diagnosis diag = SelfHealingCi.diagnose(pr, 1);
                    a.issueError("BUILD_FAILED", "Build #" + run.number + " failed for " + r.repo + ": " + diag.summary(), "build watch");
                    try { EcosystemBus.broadcast(a, EcosystemBusLogic.EVT_CI_STATUS, new JSONObject().put("repo", r.repo).put("run", run.number).put("status", "healing").put("diagnosis", diag.summary())); } catch (Exception ignored) {}
                    boolean healed = false;
                    String curSha = run.sha;
                    for (int healTry = 1; healTry <= SelfHealingCi.DEFAULT_MAX_ATTEMPTS && !stop[0] && !healed; healTry++) {
                        final int ht = healTry;
                        say(st, "Self-Healing CI (" + ht + "/" + SelfHealingCi.DEFAULT_MAX_ATTEMPTS + "): " + diag.rootCause);
                        try {
                            String headSha = curSha;
                            Map<String, String> repoFiles = new LinkedHashMap<>();
                            for (String wf : new String[]{".github/workflows/build.yml", ".github/workflows/ci.yml"}) {
                                String content = GitHub.file(prefs, r.repo, wf, headSha);
                                if (content != null) repoFiles.put(wf, content);
                            }
                            if (!diag.file.isEmpty() && !repoFiles.containsKey(diag.file)) {
                                String fc = GitHub.file(prefs, r.repo, diag.file, headSha);
                                if (fc != null) repoFiles.put(diag.file, fc);
                            }
                            Map<String, String> fixes = SelfHealingCi.applyDeterministicFixes(repoFiles, diag);
                            if (fixes.isEmpty() && KeyBox.hasSecret(prefs, CodeAi.S_KEY)) {
                                String prompt = SelfHealingCi.repairPrompt("Fix CI failure in " + r.label, diag, pr, ht);
                                List<String> paths = new ArrayList<>();
                                for (GitHub.Entry e : GitHub.tree(prefs, r.repo, headSha)) if (BuildLogic.listable(e.path)) paths.add(e.path);
                                BuildLogic.Plan pick = BuildLogic.parse(CodeAi.pickFiles(prefs, r.label, paths, prompt));
                                Map<String, String> orig = new LinkedHashMap<>(repoFiles);
                                for (String fp : pick.files) {
                                    if (orig.size() >= CodeAi.MAX_FILES) break;
                                    if (!orig.containsKey(fp)) { String txt = GitHub.file(prefs, r.repo, fp, headSha); if (txt != null) orig.put(fp, txt); }
                                }
                                BuildLogic.Plan plan = BuildLogic.parse(CodeAi.edits(prefs, r.label, orig, paths, prompt));
                                Map<String, String> aiEdits = BuildLogic.check(plan, orig, paths);
                                if (aiEdits != null && !aiEdits.isEmpty() && !BuildLogic.mentionsGrok(String.join("\n", aiEdits.values()))) {
                                    fixes.putAll(aiEdits);
                                }
                            }
                            if (fixes.isEmpty()) break;
                            String gradle = fixes.containsKey("app/build.gradle") ? fixes.get("app/build.gradle") : GitHub.file(prefs, r.repo, "app/build.gradle", headSha);
                            if (gradle != null) {
                                Installer.Info instNow = Installer.installed(a.getPackageManager(), r.pkg);
                                fixes.put("app/build.gradle", BuildLogic.bump(gradle, instNow == null ? 0 : instNow.vc));
                            }
                            String healMsg = "Self-Healing CI fix #" + ht + ": " + oneLine(diag.rootCause, 65);
                            GitHub.Change fix = GitHub.commitWork(prefs, r.repo, "main", headSha, fixes, healMsg,
                                    "heal-" + run.number + "-" + ht + "-" + Long.toString(System.currentTimeMillis(), 36),
                                    "Self-Healing CI fix #" + ht, healMsg);
                            curSha = fix.sha;
                            a.conns.log("GITHUB", null, "self-heal " + r.repo, "attempt " + ht + " " + curSha.substring(0, 7) + " on " + fix.branch, true);
                            if (fix.warning != null) a.conns.log("GITHUB", null, "pull request " + r.repo, fix.warning, false);
                            GitHub.dispatch(prefs, r.repo, GitHub.WORKFLOW, null, fix.branch);
                            GitHub.Run retryRun = null;
                            for (int w = 0; w < 30 && retryRun == null && !stop[0]; w++) {
                                retryRun = GitHub.runFor(prefs, r.repo, curSha, GitHub.WORKFLOW);
                                if (retryRun == null) Thread.sleep(4000);
                            }
                            if (retryRun == null) break;
                            long t0 = System.currentTimeMillis();
                            while (!stop[0] && !"completed".equals(retryRun.status) && System.currentTimeMillis() - t0 < 45 * 60_000L) {
                                final String rw = "Self-Healing CI #" + ht + ": " + BuildLogic.runWords(retryRun.status, retryRun.conclusion);
                                final String rpr = GitHub.progress(prefs, r.repo, retryRun.id, false);
                                a.ui.post(() -> { st.setText(rw); steps.setText(rpr); });
                                Thread.sleep(10_000);
                                retryRun = GitHub.getRun(prefs, r.repo, retryRun.id);
                            }
                            if (stop[0]) return;
                            run = retryRun;
                            if ("success".equals(run.conclusion)) {
                                healed = true;
                                try { EcosystemBus.broadcast(a, EcosystemBusLogic.EVT_CI_HEALED, new JSONObject().put("repo", r.repo).put("run", run.number).put("attempts", ht)); } catch (Exception ignored) {}
                            } else {
                                String nextLog = GitHub.progress(prefs, r.repo, run.id, true);
                                diag = SelfHealingCi.diagnose(nextLog, 1);
                            }
                        } catch (Exception healEx) {
                            say(st, "Self-Healing CI stopped: " + MainActivity.errText(healEx));
                            break;
                        }
                    }
                    if (!healed) {
                        say(st, "Refused broken build (Strict Rule #1): " + diag.summary());
                        return;
                    }
                }
                String vn = versionName != null ? versionName : BuildLogic.versionName(GitHub.file(prefs, r.repo, "app/build.gradle", run.sha));
                String tag = BuildLogic.tag(vn, run.number);
                say(st, "Build finished. Downloading " + tag + "\u2026");
                GitHub.Asset as = GitHub.releaseAsset(prefs, r.repo, tag);
                if (as == null) throw new Exception("The build finished but release " + tag + " has no APK.");
                File f = Installer.apkFile(a, r.pkg);
                GitHub.downloadAsset(prefs, r.repo, as.id, f);
                Installer.Info info = Installer.inspect(a.getPackageManager(), f);
                Installer.Info inst = Installer.installed(a.getPackageManager(), r.pkg);
                String cert = r.cert != null ? r.cert : prefs.getString("pin:" + r.pkg, null);
                if (cert == null && info.cert != null && r.pkg.equals(info.pkg)) cert = info.cert;   // new app: pin the signer of its first build
                UpdateLogic.App app = new UpdateLogic.App(r.label, r.pkg, "", cert == null ? "" : cert, "");
                String why = UpdateLogic.refuse(app, info.pkg, info.cert, info.vc, inst == null ? null : inst.cert, inst == null ? 0 : inst.vc);
                if (why == null && inst != null && info.vc == inst.vc) why = "That build is the version already installed (" + info.vc + ").";
                if (why != null) { f.delete(); a.conns.log("GITHUB", null, "check " + as.name, why, false); final String w = why; say(st, w); return; }
                if (r.cert == null && prefs.getString("pin:" + r.pkg, null) == null) prefs.edit().putString("pin:" + r.pkg, info.cert).apply();
                a.conns.log("GITHUB", null, "check " + as.name, "ready " + info.versionName + " (" + info.vc + ")", true);
                final Installer.Info fi = info;
                a.ui.post(() -> {
                    st.setText("Ready: " + fi.versionName + " (" + fi.vc + "). Package and signing key checked, not a downgrade.");
                    LinearLayout row = (LinearLayout) st.getParent();
                    a.addBtn(row, "Install " + r.label + " " + fi.versionName, v -> install(r, f, fi));
                });
            } catch (Exception e) { if (!stop[0]) { say(st, MainActivity.errText(e)); a.issueError("BUILD_WATCH", MainActivity.errText(e), "build watch"); } }
        });
    }

    private void install(final BuildLogic.Repo r, final File f, final Installer.Info info) {
        if (!a.getPackageManager().canRequestPackageInstalls()) { a.openInstallPermission(); return; }
        a.showThemed(a.themedDialog("Install " + r.label + "?").setView(a.dialogText(info.versionName + " (" + info.vc + ")\n\nAndroid's installer opens next and asks you again." + (r.pkg.equals(a.getPackageName()) ? "\n\nSourceBots closes while it updates itself. Your bots, chats and settings stay." : "")))
                .setPositiveButton("Cancel", null)
                .setNegativeButton("Install", (x, y) -> {
                    try { Installer.install(a, f, r.pkg); a.conns.log("INSTALL", null, r.label, "handed to Android installer", true); }
                    catch (Exception e) { a.notDone(MainActivity.errText(e)); }
                }));
    }

    // ---------- Revert ----------
    private void revert(final BuildLogic.Repo r) {
        final TextView st = busy("Revert " + r.label, "Reading the last change\u2026");
        a.bg.execute(() -> {
            try {
                String head = GitHub.headSha(prefs, r.repo);
                GitHub.CommitInfo c = GitHub.commitInfo(prefs, r.repo, head);
                if (!c.message.startsWith("SourceBots change:") || c.parent == null) {
                    final String m = c.message.split("\n")[0];
                    a.ui.post(() -> { a.closeDialogs(); a.notDone("The newest commit isn't a SourceBots change, so there's nothing to revert here.\n\nNewest: " + m); });
                    return;
                }
                Map<String, String> files = new LinkedHashMap<>();
                StringBuilder list = new StringBuilder();
                for (String[] f : c.files) {
                    if (f[0].equals("app/build.gradle")) continue;
                    if (BuildLogic.refusePath(f[0]) != null) continue;
                    files.put(f[0], "added".equals(f[1]) ? null : GitHub.file(prefs, r.repo, f[0], c.parent));
                    list.append("\u2022 ").append(f[0]).append("added".equals(f[1]) ? " (added by the change: removed again)" : " (back to before)").append('\n');
                }
                String parentGradle = GitHub.file(prefs, r.repo, "app/build.gradle", c.parent);
                String headGradle = GitHub.file(prefs, r.repo, "app/build.gradle", head);
                String g = BuildLogic.bump(parentGradle, Math.max(BuildLogic.versionCode(headGradle), 0));
                // build.gradle goes back to the parent's file too, but with a version above the current one
                files.put("app/build.gradle", g);
                final String title = c.message.split("\n")[0];
                final String vn = BuildLogic.versionName(g);
                a.ui.post(() -> {
                    a.closeDialogs();
                    confirm("Revert this change?", title + "\n\n" + list + "\nThe version number still goes up (" + vn + ") so Android accepts the install. GitHub then builds it.", "Revert & build", () -> {
                        final TextView s2 = busy("Revert " + r.label, "Saving\u2026");
                        a.bg.execute(() -> {
                            try {
                                String revMsg = "SourceBots revert: " + title.replaceFirst("^SourceBots change: ", "") + "\n\nReverts " + head.substring(0, 7) + " (confirmed by Kate in SourceBots)";
                                GitHub.Change change = GitHub.commitWork(prefs, r.repo, "main", head, files, revMsg,
                                        "revert-" + Long.toString(System.currentTimeMillis(), 36), "SourceBots revert: " + title.replaceFirst("^SourceBots change: ", ""), revMsg);
                                a.conns.log("GITHUB", null, "revert " + r.repo, "branch " + change.branch + " " + change.sha.substring(0, 7), true);
                                if (change.warning != null) a.conns.log("GITHUB", null, "pull request " + r.repo, change.warning, false);
                                GitHub.dispatch(prefs, r.repo, GitHub.WORKFLOW, null, change.branch);
                                a.ui.post(() -> { a.closeDialogs(); watch(r, change.sha, vn); });
                            } catch (Exception e) { a.ui.post(() -> { a.closeDialogs(); a.notDone(MainActivity.errText(e)); }); }
                        });
                    });
                });
            } catch (Exception e) { a.ui.post(() -> { a.closeDialogs(); a.notDone(MainActivity.errText(e)); }); }
        });
    }

    // ---------- Play ----------
    private void sendToPlay(final BuildLogic.Repo r) {
        a.bg.execute(() -> {
            try {
                boolean has = GitHub.hasRepoSecret(prefs, r.repo, "PLAY_SERVICE_ACCOUNT_JSON");
                a.ui.post(() -> {
                    if (!has) { a.notDone("Play isn't set up for " + r.label + " yet. Follow Settings \u2192 GitHub & Play Store \u2192 Play Store setup guide."); return; }
                    confirm("Send " + r.label + " to the Play Store?", "GitHub builds an app bundle from the current code and uploads it to Play Console \u2192 Internal testing (as a draft until your first manual release). Nobody outside your testers sees it.", "Send", () -> a.bg.execute(() -> {
                        try {
                            GitHub.dispatch(prefs, r.repo, GitHub.PLAY_WORKFLOW, new JSONObject().put("status", "draft"));
                            a.conns.log("GITHUB", null, "Play upload " + r.repo, "started", true);
                            a.ui.post(() -> a.toast("Started. It shows under Actions in the repo; Play Console shows the draft when it's done."));
                        } catch (Exception e) { a.ui.post(() -> a.notDone(MainActivity.errText(e))); }
                    }));
                });
            } catch (Exception e) { a.ui.post(() -> a.notDone(MainActivity.errText(e))); }
        });
    }

    // ---------- Create a new app ----------
    private void askCreate() { askCreatePrefilled("", ""); }
    private void askCreatePrefilled(String preName, String preWhat) {
        LinearLayout box = a.dialogBox();
        box.addView(a.dialogTextSmall("SourceBots makes a new private repo from your app template, the AI writes the first version, GitHub builds it with its own new signing key, and you tap Install."));
        final EditText name = a.field(box, "App name", preName == null ? "" : preName, false);
        final EditText what = multi(box, "What should it do?");
        if (preWhat != null) what.setText(preWhat);
        a.showThemed(a.themedDialog("Create a new app").setView(a.wrap(box)).setPositiveButton("Cancel", null).setNegativeButton("Next", (x, y) -> {
            final String n = name.getText().toString().trim(), w = what.getText().toString().trim();
            List<String> have = new ArrayList<>(); for (BuildLogic.Repo r : repos()) have.add(r.repo);
            String why = BuildLogic.refuseAppName(n, have);
            if (why == null && w.length() < 8) why = "Describe what the app should do.";
            if (why == null) why = BuildPolicy.screen(n + "\n" + w);   // v0.8.7: only minors and explicit sexual content are refused
            if (why != null) { a.notDone(why); return; }
            final String slug = BuildLogic.slug(n), pkg = BuildLogic.packageFor(n), repo = BuildLogic.OWNER + "/" + slug;
            confirm("Create " + n + "?", "New private repo: " + repo + "\nApp id: " + pkg + "\n\nYour GitHub token is saved once as the repo secret SETUP_TOKEN so the first build can store the app's new signing key; the build removes it right after.", "Create", () -> create(n, w, slug, pkg, repo));
        }));
    }

    private void create(final String name, final String what, final String slug, final String pkg, final String repo) {
        final TextView st = busy("Creating " + name, "Making the repo\u2026");
        a.bg.execute(() -> {
            try {
                if (GitHub.repoExists(prefs, repo)) throw new Exception("A repo called " + repo + " already exists.");
                GitHub.createFromTemplate(prefs, BuildLogic.TEMPLATE, BuildLogic.OWNER, slug, "Made with SourceBots: " + oneLine(what, 200));
                String head = null;
                for (int i = 0; i < 20 && head == null; i++) { try { head = GitHub.headSha(prefs, repo); } catch (Exception e) { Thread.sleep(3000); } }
                if (head == null) throw new Exception("GitHub made the repo but it isn't ready yet. Try Change this app in a minute.");
                say(st, "Saving the one-time setup secret\u2026");
                GitHub.setSecret(prefs, repo, "SETUP_TOKEN", KeyBox.getSecret(prefs, GitHub.S_TOKEN).getBytes(StandardCharsets.UTF_8));
                addGen(name, repo, pkg);
                String props = GitHub.file(prefs, repo, "gradle.properties", head);
                Map<String, String> extra = new LinkedHashMap<>();
                extra.put("gradle.properties", BuildLogic.appProps(props == null ? "" : props, name, pkg));
                a.conns.log("GITHUB", null, "create " + repo, "repo made", true);
                final BuildLogic.Repo r = new BuildLogic.Repo(name, repo, pkg, null);
                a.ui.post(() -> { a.closeDialogs(); propose(r, "This is a brand-new app called \"" + name + "\" made from a minimal template. Write its first version. What it should do: " + what, extra); });
            } catch (Exception e) { a.ui.post(() -> { a.closeDialogs(); a.notDone(MainActivity.errText(e)); }); }
        });
    }
}
