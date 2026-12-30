package com.sourcebots.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * v0.6 "SourceBots Hands" accessibility service. Kate turns it on in Android Settings > Accessibility.
 * It does nothing on its own: it only acts while a task she approved is running (HandsRun), shows a Stop button
 * on screen the whole time, refuses password fields, Settings and installers, and only works in apps she allowed.
 */
public final class HandsService extends AccessibilityService {
    static volatile HandsService on;
    private LinearLayout overlay;
    private TextView overlayText;

    @Override protected void onServiceConnected() { on = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}
    @Override public boolean onUnbind(Intent i) { HandsRun.stopAll("Hands was turned off"); hideOverlay(); on = null; return super.onUnbind(i); }

    static final class Elem { int index; String text; boolean click, edit, scroll, password; Rect r = new Rect(); AccessibilityNodeInfo node; }
    static final class Screen { String pkg = ""; final List<Elem> elems = new ArrayList<>(); String text() {
        StringBuilder b = new StringBuilder("App on screen: ").append(pkg).append('\n');
        for (Elem e : elems) {
            b.append('[').append(e.index).append("] ").append(e.edit ? "(text field) " : e.click ? "(button) " : e.scroll ? "(scrollable) " : "");
            b.append(e.password ? "(password field: never type here)" : e.text).append('\n');
        }
        return b.toString();
    } }

    Screen read() {
        Screen s = new Screen();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return s;
        s.pkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
        walk(root, s, 0);
        return s;
    }
    private void walk(AccessibilityNodeInfo n, Screen s, int depth) {
        if (n == null || depth > 40 || s.elems.size() >= 120) return;
        if (!n.isVisibleToUser()) return;
        CharSequence t = n.getText(), d = n.getContentDescription();
        String txt = (t != null ? t.toString() : "") + (d != null && (t == null || !d.toString().contentEquals(t)) ? (t != null ? " / " : "") + d : "");
        txt = txt.replaceAll("\\s+", " ").trim();
        if (txt.length() > 160) txt = txt.substring(0, 160) + "\u2026";
        boolean useful = n.isClickable() || n.isEditable() || n.isScrollable() || !txt.isEmpty();
        if (useful) {
            Elem e = new Elem();
            e.index = s.elems.size(); e.click = n.isClickable(); e.edit = n.isEditable(); e.scroll = n.isScrollable(); e.password = n.isPassword();
            e.text = e.password ? "" : txt; n.getBoundsInScreen(e.r); e.node = n;
            s.elems.add(e);
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), s, depth + 1);
    }

    /** Runs one command on the given screen. Returns what happened in plain words (shown and logged). */
    String act(HandsLogic.Cmd c, Screen s) throws Exception {
        switch (c.kind) {
            case "BACK": if (!performGlobalAction(GLOBAL_ACTION_BACK)) throw new Exception("Android refused Back."); return "Pressed Back";
            case "HOME": if (!performGlobalAction(GLOBAL_ACTION_HOME)) throw new Exception("Android refused Home."); return "Went Home";
            case "WAIT": return "Waited";
            case "OPEN": {
                Intent i = getPackageManager().getLaunchIntentForPackage(c.text);
                if (i == null) throw new Exception("No app " + c.text + " to open.");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return "Opened " + c.text;
            }
            case "SCROLL": {
                for (Elem e : s.elems) if (e.scroll) { if (e.node.performAction("up".equals(c.text) ? AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return "Scrolled " + c.text; break; }
                Rect full = new Rect(); if (!s.elems.isEmpty()) s.elems.get(0).node.getBoundsInScreen(full);
                int cx = full.centerX(), y1 = full.top + full.height() * 3 / 4, y2 = full.top + full.height() / 4;
                if (!swipe(cx, "up".equals(c.text) ? y2 : y1, cx, "up".equals(c.text) ? y1 : y2)) throw new Exception("Couldn't scroll " + c.text + ".");
                return "Swiped " + c.text;
            }
            case "TAP": {
                Elem e = pick(s, c.index);
                if (e.node.isClickable() && e.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "Tapped [" + e.index + "] " + e.text;
                if (!tapAt(e.r.centerX(), e.r.centerY())) throw new Exception("Couldn't tap [" + e.index + "].");
                return "Tapped [" + e.index + "] " + e.text;
            }
            case "TYPE": {
                Elem e = pick(s, c.index);
                if (e.password) throw new Exception("That's a password field. Hands never types passwords; please type it yourself.");
                String why = HandsLogic.refuseType(c.text);
                if (why != null) throw new Exception(why);
                Bundle b = new Bundle(); b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, c.text);
                if (!e.node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) throw new Exception("Couldn't type into [" + e.index + "].");
                return "Typed into [" + e.index + "]: " + c.text;
            }
            default: throw new Exception("Unknown step " + c.kind);
        }
    }
    private Elem pick(Screen s, int i) throws Exception { if (i < 0 || i >= s.elems.size()) throw new Exception("There is no element [" + i + "] on screen."); return s.elems.get(i); }
    private boolean tapAt(int x, int y) { Path p = new Path(); p.moveTo(x, y); return dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build(), null, null); }
    private boolean swipe(int x1, int y1, int x2, int y2) { Path p = new Path(); p.moveTo(x1, y1); p.lineTo(x2, y2); return dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, 350)).build(), null, null); }

    // ----- always-visible status + Stop button while a task runs -----
    void showOverlay(String text) {
        if (overlay == null) {
            WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            float d = getResources().getDisplayMetrics().density;
            overlay = new LinearLayout(this);
            overlay.setGravity(Gravity.CENTER_VERTICAL);
            overlay.setPadding((int) (12 * d), (int) (8 * d), (int) (8 * d), (int) (8 * d));
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.parseColor("#F00E1F19"), Color.parseColor("#F007120E")});
            g.setCornerRadius(18 * d); g.setStroke((int) d, Color.parseColor("#D4AF5A"));
            overlay.setBackground(g);
            overlayText = new TextView(this);
            overlayText.setTextColor(Color.parseColor("#E6CB8A")); overlayText.setTextSize(13); overlayText.setMaxLines(3);
            overlay.addView(overlayText, new LinearLayout.LayoutParams((int) (260 * d), LinearLayout.LayoutParams.WRAP_CONTENT));
            Button stop = new Button(this);
            stop.setText("STOP"); stop.setTextColor(Color.WHITE); stop.setAllCaps(true);
            GradientDrawable sg = new GradientDrawable(); sg.setColor(Color.parseColor("#C62828")); sg.setCornerRadius(14 * d);
            stop.setBackground(sg);
            stop.setContentDescription("Stop SourceBots Hands now");
            stop.setOnClickListener(v -> { HandsRun.stopAll("Stopped by you"); AutonomyEngine.stopAll("Stopped by you"); });
            overlay.addView(stop, new LinearLayout.LayoutParams((int) (84 * d), (int) (44 * d)));
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; lp.y = (int) (24 * d);
            wm.addView(overlay, lp);
        }
        overlayText.setText("\u270B SourceBots Hands: " + text);
    }
    void hideOverlay() {
        if (overlay == null) return;
        try { ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(overlay); } catch (Exception ignored) {}
        overlay = null; overlayText = null;
    }
}
