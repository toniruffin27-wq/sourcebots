package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** All bots, their chat histories and their tasks, kept as JSON in the app's private storage. Nothing leaves the tablet. */
final class Store {
    static final String[] STATUSES = {"To do", "In progress", "Needs you", "Done"};

    static final class Bot {
        String id = UUID.randomUUID().toString();
        String name = "", tagline = "", instructions = "", greeting = "";
        String glyph = "star", color = "gold", card = "gilded", photo = null;
        // v0.6 profile
        String shape = "circle", hex = "", voice = "", job = "", description = "", personality = "", personalityCustom = "";
        float pitch = 1f, rate = 1f;
        List<String> starters = new ArrayList<>();
        long created = System.currentTimeMillis();

        JSONObject json() throws Exception {
            JSONObject o = new JSONObject().put("id", id).put("name", name).put("tagline", tagline).put("instructions", instructions)
                    .put("greeting", greeting).put("glyph", glyph).put("color", color).put("card", card).put("created", created);
            if (photo != null) o.put("photo", photo);
            o.put("shape", shape).put("hex", hex).put("voice", voice).put("job", job).put("description", description)
                    .put("personality", personality).put("personalityCustom", personalityCustom).put("pitch", (double) pitch).put("rate", (double) rate);
            JSONArray s = new JSONArray(); for (String x : starters) s.put(x); o.put("starters", s);
            return o;
        }
        static Bot from(JSONObject o) {
            Bot b = new Bot();
            b.id = o.optString("id", b.id); b.name = o.optString("name"); b.tagline = o.optString("tagline");
            b.instructions = o.optString("instructions"); b.greeting = o.optString("greeting");
            b.glyph = o.optString("glyph", "star"); b.color = o.optString("color", "gold"); b.card = o.optString("card", "gilded");
            b.photo = o.has("photo") ? o.optString("photo") : null; b.created = o.optLong("created", b.created);
            b.shape = o.optString("shape", "circle"); b.hex = o.optString("hex", ""); b.voice = o.optString("voice", "");
            b.job = o.optString("job", ""); b.description = o.optString("description", ""); b.personality = o.optString("personality", "");
            b.personalityCustom = o.optString("personalityCustom", ""); b.pitch = (float) o.optDouble("pitch", 1); b.rate = (float) o.optDouble("rate", 1);
            JSONArray s = o.optJSONArray("starters");
            if (s != null) for (int i = 0; i < s.length(); i++) b.starters.add(s.optString(i));
            return b;
        }
        Bot copy() { try { return from(json()); } catch (Exception e) { return this; } }
    }

    static final class Msg {
        String role, text; long t = System.currentTimeMillis();
        Msg(String role, String text) { this.role = role; this.text = text; }
    }

    static final class Task {
        String id = UUID.randomUUID().toString(), botId, title, status = "To do";
        long created = System.currentTimeMillis(), updated = created;
    }

    private final File dir;
    final List<Bot> bots = new ArrayList<>();
    final List<Task> tasks = new ArrayList<>();

    Store(File filesDir) {
        dir = filesDir;
        new File(dir, "chats").mkdirs();
        new File(dir, "avatars").mkdirs();
        try {
            JSONArray a = new JSONArray(read(new File(dir, "bots.json"), "[]"));
            for (int i = 0; i < a.length(); i++) bots.add(Bot.from(a.getJSONObject(i)));
        } catch (Exception ignored) {}
        try {
            JSONArray a = new JSONArray(read(new File(dir, "tasks.json"), "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i); Task t = new Task();
                t.id = o.optString("id", t.id); t.botId = o.optString("botId"); t.title = o.optString("title");
                t.status = o.optString("status", "To do"); t.created = o.optLong("created"); t.updated = o.optLong("updated");
                tasks.add(t);
            }
        } catch (Exception ignored) {}
    }

    File avatarFile(String name) { return new File(new File(dir, "avatars"), name); }

    Bot bot(String id) { for (Bot b : bots) if (b.id.equals(id)) return b; return null; }

    /** v0.8.11 confirmed bot delete: removes the bot, its tasks, its chat file and its own picture. */
    void removeBot(String id) {
        Bot b = bot(id); if (b == null) return;
        bots.remove(b);
        for (java.util.Iterator<Task> it = tasks.iterator(); it.hasNext(); ) if (id.equals(it.next().botId)) it.remove();
        new File(dir, "chats/" + id + ".json").delete();
        if (b.photo != null && !b.photo.isEmpty()) { File f = avatarFile(b.photo); boolean shared = false; for (Bot o : bots) if (b.photo.equals(o.photo)) shared = true; if (!shared) f.delete(); }
        saveBots(); saveTasks();
    }

    void saveBots() {
        try { JSONArray a = new JSONArray(); for (Bot b : bots) a.put(b.json()); write(new File(dir, "bots.json"), a.toString()); } catch (Exception ignored) {}
    }

    void saveTasks() {
        try {
            JSONArray a = new JSONArray();
            for (Task t : tasks) a.put(new JSONObject().put("id", t.id).put("botId", t.botId).put("title", t.title)
                    .put("status", t.status).put("created", t.created).put("updated", t.updated));
            write(new File(dir, "tasks.json"), a.toString());
        } catch (Exception ignored) {}
    }

    List<Msg> messages(String botId) {
        List<Msg> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(read(new File(dir, "chats/" + botId + ".json"), "[]"));
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); Msg m = new Msg(o.optString("role"), o.optString("text")); m.t = o.optLong("t"); out.add(m); }
        } catch (Exception ignored) {}
        return out;
    }

    void saveMessages(String botId, List<Msg> list) {
        try {
            JSONArray a = new JSONArray();
            for (Msg m : list) a.put(new JSONObject().put("role", m.role).put("text", m.text).put("t", m.t));
            write(new File(dir, "chats/" + botId + ".json"), a.toString());
        } catch (Exception ignored) {}
    }

    int openTasks(String botId) { int n = 0; for (Task t : tasks) if (botId.equals(t.botId) && !"Done".equals(t.status)) n++; return n; }

    static String read(File f, String def) {
        if (!f.exists()) return def;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()]; int o = 0, n;
            while (o < b.length && (n = in.read(b, o, b.length - o)) > 0) o += n;
            return new String(b, 0, o, StandardCharsets.UTF_8);
        } catch (Exception e) { return def; }
    }

    static void write(File f, String s) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(s.getBytes(StandardCharsets.UTF_8)); out.getFD().sync(); }
        if (!tmp.renameTo(f)) throw new Exception("save failed");
    }
}
