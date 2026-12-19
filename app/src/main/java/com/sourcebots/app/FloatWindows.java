package com.sourcebots.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * v0.7.3 floating windows inside SourceBots: replies, references, pictures and pages that stack, drag (title bar),
 * resize (corner grip), collapse, maximize (double-tap the title) and close. They live only inside the app's own
 * window (no drawing over other apps) and are hidden, also from TalkBack, whenever the app locks.
 */
final class FloatWindows {
    interface Speaker { void speak(String text); }

    private final MainActivity a;
    private final FrameLayout layer;
    private final FloatLogic.Stack stack = new FloatLogic.Stack(FloatLogic.MAX_WINDOWS);
    private final Map<String, Win> wins = new LinkedHashMap<>();
    private int opened = 0;
    private boolean locked = false;

    private final class Win {
        String id, title;
        FrameLayout root;
        LinearLayout body;
        View content, foot;
        FloatLogic.Box box, restore;
        boolean collapsed = false;
        Runnable onClose;
    }

    FloatWindows(MainActivity a) {
        this.a = a;
        layer = new FrameLayout(a) {
            @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
                super.onSizeChanged(w, h, ow, oh);
                post(FloatWindows.this::clampAll);   // screen turned or split-screen: keep every window reachable
            }
        };
        layer.setClipChildren(true);
    }

    View layer() { return layer; }
    int count() { return wins.size(); }

    /** Titles, top window first. */
    List<String[]> list() {
        List<String[]> out = new ArrayList<>();
        for (int i = stack.ids.size() - 1; i >= 0; i--) { Win w = wins.get(stack.ids.get(i)); if (w != null) out.add(new String[]{w.id, w.title}); }
        return out;
    }

    /** The app locked or unlocked: windows hide under the lock and come back after the code. */
    /** v0.7.8: things to stop the moment the app locks (the Rundown's speech). */
    final List<Runnable> onLock = new ArrayList<>();

    void setLocked(boolean on) {
        locked = on;
        if (on) for (Runnable r : new ArrayList<>(onLock)) try { r.run(); } catch (Exception ignored) {}
        layer.setVisibility(on ? View.GONE : View.VISIBLE);
        layer.setImportantForAccessibility(on ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    void closeAll() { for (String id : new ArrayList<>(wins.keySet())) close(id); }

    void front(String id) {
        Win w = wins.get(id);
        if (w == null) return;
        stack.front(id);
        w.root.bringToFront();
        restyle();
    }

    // ===== Kinds of window =====

    /** A reply, reference or page: selectable text with Copy (and Speak when given). */
    String openText(String kind, String text, Speaker speaker) {
        TextView tv = new TextView(a);
        tv.setText(text);
        tv.setTextSize(15);
        tv.setTextColor(a.th.dialogText);
        tv.setTextIsSelectable(true);
        tv.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8));
        ScrollView sc = new ScrollView(a);
        sc.addView(tv);
        LinearLayout foot = footRow();
        foot.addView(link("Copy", "Copy this text", v -> a.copy(text)));
        if (speaker != null) foot.addView(link("Speak", "Read this aloud", v -> speaker.speak(text)));
        return open(FloatLogic.title(kind, text, 40), sc, foot, 0.62f, 0.5f, null);
    }

    /** A picture from the tablet, decoded at up to true 4K (3840 px on its longest side, v0.8.3). */
    void openPicture(final Uri uri, final String name) {
        a.bg.execute(() -> {
            Bitmap bm = null; String err = null;
            try { bm = decode(a, uri, FloatLogic.UHD); } catch (Exception e) { err = e.getMessage(); }
            final Bitmap b = bm; final String er = err;
            a.ui.post(() -> {
                if (b == null) { a.toast("Couldn't open that picture" + (er == null ? "" : ": " + er)); return; }
                ImageView iv = new ImageView(a);
                iv.setImageBitmap(b);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setAdjustViewBounds(true);
                iv.setContentDescription("Picture" + (name == null ? "" : ": " + name));
                iv.setBackgroundColor(Color.BLACK);
                float ratio = b.getHeight() / (float) Math.max(1, b.getWidth());
                open("Picture" + (name == null || name.isEmpty() ? "" : ": " + FloatLogic.title("", name, 30).replaceFirst("^: ", "")), iv, null, 0.6f, Math.min(0.7f, 0.6f * ratio * layerAspect() + 0.06f), b::recycle);
            });
        });
    }

    /** Scratch pad page: free notes kept on this tablet only (files/scratch.txt). */
    String openScratch() {
        for (Win w : wins.values()) if ("Scratch pad".equals(w.title)) { front(w.id); return w.id; }
        final File f = new File(a.getFilesDir(), "scratch.txt");
        EditText et = new EditText(a);
        et.setText(Store.read(f, ""));
        et.setTextSize(15);
        et.setTextColor(a.th.dialogText);
        et.setHintTextColor(a.th.hint);
        et.setHint("Notes stay on this tablet. Don't put passwords here.");
        et.setGravity(Gravity.TOP);
        et.setBackgroundColor(Color.TRANSPARENT);
        et.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8));
        final Runnable save = () -> { try { Store.write(f, et.getText().toString()); } catch (Exception ignored) {} };
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable e) { a.ui.removeCallbacks(save); a.ui.postDelayed(save, 600); }
        });
        LinearLayout foot = footRow();
        foot.addView(link("Copy", "Copy the notes", v -> a.copy(et.getText().toString())));
        return open("Scratch pad", et, foot, 0.5f, 0.42f, save);
    }

    /** v0.7.8: a window with its own content and buttons (the Rundown). One of each title stays open. */
    String openPanel(String title, View content, LinearLayout foot, float wFrac, float hFrac, Runnable onClose) {
        List<String> same = new ArrayList<>();
        for (Win w : wins.values()) if (title.equals(w.title)) same.add(w.id);
        for (String id : same) close(id);
        return open(title, content, foot, wFrac, hFrac, onClose);
    }

    boolean isOpen(String id) { return id != null && wins.containsKey(id); }

    // ===== Window frame =====

    @SuppressLint("ClickableViewAccessibility")
    private String open(String title, View content, LinearLayout foot, float wFrac, float hFrac, Runnable onClose) {
        final Win w = new Win();
        w.id = UUID.randomUUID().toString();
        w.title = title;
        w.onClose = onClose;
        w.content = content;
        w.foot = foot;
        String evicted = stack.open(w.id);
        if (evicted != null) { close(evicted); a.toast("Closed the oldest window (up to " + FloatLogic.MAX_WINDOWS + " stay open)."); }
        w.root = new FrameLayout(a) {
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN && !w.id.equals(stack.top())) front(w.id);   // a tap anywhere brings it to the front
                return false;
            }
        };
        w.root.setElevation(a.dp(10));
        w.root.setClickable(true);   // taps on a window don't fall through to the chat behind it
        w.body = new LinearLayout(a);
        w.body.setOrientation(LinearLayout.VERTICAL);
        w.root.addView(w.body, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(a.dp(12), 0, a.dp(2), 0);
        TextView t = new TextView(a);
        t.setText(title);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setTextSize(14);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setTextColor(a.th.dialogAccent);
        t.setContentDescription("Window: " + title + ". Drag to move, double-tap to fill the screen.");
        bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final TextView col = barBtn("\u2013", "Collapse window");
        col.setOnClickListener(v -> { tick(v); collapse(w, !w.collapsed); col.setText(w.collapsed ? "\u25A2" : "\u2013"); col.setContentDescription(w.collapsed ? "Expand window" : "Collapse window"); });
        bar.addView(col);
        TextView x = barBtn("\u2715", "Close window");
        x.setOnClickListener(v -> { tick(v); close(w.id); });
        bar.addView(x);
        w.body.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, titleH()));
        View line = new View(a);
        line.setBackgroundColor(a.th.fieldStroke);
        w.body.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, a.dp(1))));
        w.body.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout bottom = new LinearLayout(a);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        if (foot != null) bottom.addView(foot, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        else bottom.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
        TextView grip = new TextView(a);
        grip.setText("\u25E2");
        grip.setTextSize(18);
        grip.setTextColor(a.th.fieldStroke);
        grip.setGravity(Gravity.CENTER);
        grip.setContentDescription("Resize: drag this corner");
        bottom.addView(grip, new LinearLayout.LayoutParams(a.dp(40), a.dp(36)));
        w.foot = bottom;
        w.body.addView(bottom);

        // drag by the title bar; double-tap fills the screen or puts it back
        final float[] down = new float[2];
        final FloatLogic.Box[] start = new FloatLogic.Box[1];
        final long[] lastUp = {0};
        View.OnTouchListener mover = (v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: down[0] = e.getRawX(); down[1] = e.getRawY(); start[0] = w.box.copy(); return true;
                case MotionEvent.ACTION_MOVE:
                    apply(w, FloatLogic.drag(start[0], (int) (e.getRawX() - down[0]), (int) (e.getRawY() - down[1]), layer.getWidth(), layer.getHeight(), minW(), minH(w), keep(), titleH()));
                    return true;
                case MotionEvent.ACTION_UP:
                    boolean tap = Math.abs(e.getRawX() - down[0]) < a.dp(8) && Math.abs(e.getRawY() - down[1]) < a.dp(8);
                    long now = SystemClock.uptimeMillis();
                    if (tap && now - lastUp[0] < 320) { toggleMax(w); lastUp[0] = 0; } else lastUp[0] = tap ? now : 0;
                    return true;
                default: return true;
            }
        };
        bar.setOnTouchListener(mover);
        t.setOnTouchListener(mover);
        grip.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: down[0] = e.getRawX(); down[1] = e.getRawY(); start[0] = w.box.copy(); if (w.collapsed) collapse(w, false); return true;
                case MotionEvent.ACTION_MOVE:
                    apply(w, FloatLogic.resize(start[0], (int) (e.getRawX() - down[0]), (int) (e.getRawY() - down[1]), layer.getWidth(), layer.getHeight(), minW(), minH(w)));
                    return true;
                default: return true;
            }
        });

        int aw = Math.max(layer.getWidth(), a.dp(320)), ah = Math.max(layer.getHeight(), a.dp(400));
        w.box = FloatLogic.place(opened++, aw, ah, (int) (aw * wFrac), (int) (ah * hFrac), a.dp(28), minW(), a.dp(160));
        wins.put(w.id, w);
        layer.addView(w.root, new FrameLayout.LayoutParams(w.box.w, w.box.h));
        apply(w, w.box);
        restyle();
        w.root.announceForAccessibility("Opened window " + title);
        return w.id;
    }

    void close(String id) {
        Win w = wins.remove(id);
        stack.close(id);
        if (w == null) return;
        layer.removeView(w.root);
        if (w.onClose != null) try { w.onClose.run(); } catch (Exception ignored) {}
        if (wins.isEmpty()) opened = 0;
        restyle();
    }

    private void collapse(Win w, boolean on) {
        w.collapsed = on;
        w.content.setVisibility(on ? View.GONE : View.VISIBLE);
        w.foot.setVisibility(on ? View.GONE : View.VISIBLE);
        ViewGroup.LayoutParams lp = w.root.getLayoutParams();
        lp.height = on ? titleH() + a.dp(2) : w.box.h;
        w.root.setLayoutParams(lp);
    }

    private void toggleMax(Win w) {
        if (w.collapsed) collapse(w, false);
        if (w.restore != null) { FloatLogic.Box r = w.restore; w.restore = null; apply(w, FloatLogic.clamp(r, layer.getWidth(), layer.getHeight(), minW(), minH(w), keep(), titleH())); }
        else { w.restore = w.box.copy(); apply(w, FloatLogic.maximized(layer.getWidth(), layer.getHeight(), a.dp(8))); }
    }

    private void apply(Win w, FloatLogic.Box b) {
        w.box = b;
        w.root.setX(b.x);
        w.root.setY(b.y);
        ViewGroup.LayoutParams lp = w.root.getLayoutParams();
        if (lp != null) { lp.width = b.w; lp.height = w.collapsed ? titleH() + a.dp(2) : b.h; w.root.setLayoutParams(lp); }
    }

    private void clampAll() {
        if (layer.getWidth() == 0 || layer.getHeight() == 0) return;
        for (Win w : wins.values()) apply(w, FloatLogic.clamp(w.box, layer.getWidth(), layer.getHeight(), minW(), minH(w), keep(), titleH()));
    }

    /** The top window gets a brighter gold edge so it is clear which one is in front. */
    private void restyle() {
        String top = stack.top();
        for (Win w : wins.values()) {
            boolean on = w.id.equals(top);
            w.root.setBackground(a.rounded(a.th.dialogBg, on ? MainActivity.c("#FFC9824B") : a.th.fieldStroke, 14));
            w.root.setElevation(a.dp(on ? 14 : 6));
            w.root.setAlpha(on ? 1f : 0.97f);
        }
    }

    // ===== Small parts =====

    LinearLayout footRow() {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(a.dp(4), 0, 0, 0);
        return r;
    }

    TextView link(String s, String desc, View.OnClickListener l) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(13);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(a.th.meta);
        t.setPadding(a.dp(10), a.dp(8), a.dp(8), a.dp(8));
        t.setContentDescription(desc);
        t.setOnClickListener(v -> { tick(v); l.onClick(v); });
        return t;
    }

    private TextView barBtn(String s, String desc) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(17);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(a.th.dialogAccent);
        t.setContentDescription(desc);
        t.setLayoutParams(new LinearLayout.LayoutParams(a.dp(40), titleH()));
        return t;
    }

    private static void tick(View v) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }
    private int titleH() { return a.dp(40); }
    private int minW() { return a.dp(200); }
    private int minH(Win w) { return a.dp(140); }
    private int keep() { return a.dp(72); }
    private float layerAspect() { return layer.getHeight() == 0 ? 1f : layer.getWidth() / (float) layer.getHeight(); }

    static Bitmap decode(Context c, Uri uri, int maxSide) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
        if (o.outWidth <= 0 || o.outHeight <= 0) throw new Exception("not a picture");
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = FloatLogic.sampleKeepAtLeast(o.outWidth, o.outHeight, maxSide);   // v0.8.3: 4K finish
        Bitmap bm;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) { bm = BitmapFactory.decodeStream(in, null, d); }
        if (bm == null) throw new Exception("not a picture");
        int side = Math.max(bm.getWidth(), bm.getHeight());
        if (side > maxSide) {
            float k = maxSide / (float) side;
            Bitmap sc = Bitmap.createScaledBitmap(bm, Math.max(1, Math.round(bm.getWidth() * k)), Math.max(1, Math.round(bm.getHeight() * k)), true);
            if (sc != bm) bm.recycle();
            bm = sc;
        }
        return bm;
    }
}
