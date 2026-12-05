package com.sourcebots.app;

import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SourceBots v0.5 free animated clips, made on this tablet from pictures Kate picks (same method as GSAI v1.0.5).
 * This is NOT true AI video: a slow zoom and pan (Ken Burns) on each picture with 1 s crossfades,
 * 8 s, 1024×1024, 30 fps, H.264, no audio, encoded in-app with MediaCodec + MediaMuxer.
 */
final class ClipMaker {
    private ClipMaker() {}

    static final int SIZE = 1024;
    static final int FPS = 30;
    static final float SECONDS = 8f;
    static final float XFADE = 1f;
    static final float ZOOM = 1.18f;
    static final int PICTURES = 3;
    static final String MOVIE_DIR = "Movies/SourceBots/";
    static final String KIND = "animated clip made from pictures (not true AI video)";

    interface Progress { void frame(int done, int total); }

    // ---------- requests ----------

    static final class Request {
        final boolean animateLast; final String prompt;
        Request(boolean animateLast, String prompt) { this.animateLast = animateLast; this.prompt = prompt; }
    }

    private static final Pattern ANIMATE = Pattern.compile(
            "\\b(animate|bring)\\b.{0,30}\\b(last|latest|recent|that|this|my)\\b.{0,20}\\b(picture|pic|image|photo|drawing)s?\\b"
            + "|\\b(turn|make)\\b.{0,12}\\b(last|latest|that|this|my)\\b.{0,20}\\b(picture|pic|image|photo)\\b.{0,12}\\binto\\b.{0,12}\\b(a |an )?(video|clip|animation)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MAKE = Pattern.compile(
            "^\\s*(?:hey\\s+\\w+[,!]?\\s+)?(?:please\\s+)?(?:can you\\s+|could you\\s+|would you\\s+)?(?:please\\s+)?"
            + "(?:make|create|generate|do|render|give me|show me)\\s+(?:me\\s+)?(?:a|an|another|one more)?\\s*(?:short\\s+|quick\\s+|little\\s+|new\\s+)?"
            + "(?:video|clip|animated clip|animation|movie)\\s+(?:of|about|showing|with)\\s+(.+?)[.!?]*\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** A clip request in the user's own words, or null. */
    static Request parse(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.isEmpty() || t.length() > 2048) return null;
        if (ANIMATE.matcher(t).find()) return new Request(true, null);
        Matcher m = MAKE.matcher(t);
        if (m.find()) {
            String p = m.group(1).trim();
            if (!p.isEmpty()) return new Request(false, p);
        }
        return null;
    }

    // ---------- the same adult-content block as pictures ----------

    private static final Pattern ADULT = Pattern.compile(
            "\\b(porn\\w*|nsfw|nude\\w*|naked|nudity|topless|bottomless|sex|sexual\\w*|sexy|erotic\\w*|explicit|xxx|hentai|"
            + "genital\\w*|penis|vagina\\w*|nipple\\w*|boob\\w*|breasts|lingerie|stripper|strip\\s?tease|orgasm\\w*|fetish\\w*|onlyfans|undress\\w*)\\b",
            Pattern.CASE_INSENSITIVE);
    static final String ADULT_REFUSAL = "I can't make explicit or sexual pictures or clips. Try a different idea.";

    static boolean adult(String prompt) { return prompt != null && ADULT.matcher(prompt).find(); }

    // ---------- timing (same plan as Sev's) ----------

    static float ease(float x) { x = Math.max(0f, Math.min(1f, x)); return (float) (0.5 - 0.5 * Math.cos(Math.PI * x)); }

    static float xfade(int n) { return n == 1 ? 0f : Math.min(XFADE, SECONDS / (n * 2f)); }
    static float segment(int n) { return (SECONDS + (n - 1) * xfade(n)) / n; }
    static int totalFrames() { return Math.round(SECONDS * FPS); }

    /** {cx0, cy0, cx1, cy1, z0, z1}: a different gentle move for each picture. */
    static float[] move(int i) {
        float[][] base = {
                {0.5f, 0.5f, 0.56f, 0.46f, 1.0f, ZOOM},
                {0.44f, 0.55f, 0.5f, 0.5f, ZOOM, 1.0f},
                {0.5f, 0.42f, 0.45f, 0.56f, 1.03f, ZOOM},
                {0.56f, 0.5f, 0.44f, 0.5f, ZOOM, 1.04f}};
        return base[i % base.length];
    }

    /** Source window {x0, y0, k} for picture i at time t (k = window / SIZE). */
    static float[] window(int i, int n, float t) {
        float seg = segment(n), step = seg - xfade(n);
        float u = ease((t - i * step) / seg);
        float[] mv = move(i);
        float z = mv[4] + (mv[5] - mv[4]) * u;
        float cx = mv[0] + (mv[2] - mv[0]) * u, cy = mv[1] + (mv[3] - mv[1]) * u;
        float win = SIZE / z;
        float x0 = Math.min(Math.max(cx * SIZE - win / 2f, 0f), SIZE - win);
        float y0 = Math.min(Math.max(cy * SIZE - win / 2f, 0f), SIZE - win);
        return new float[]{x0, y0, win / SIZE};
    }

    /** {current picture, previous picture or -1, blend 0..1 of current over previous}. */
    static float[] layer(int n, float t) {
        if (n <= 1) return new float[]{0, -1, 1};
        float xf = xfade(n), step = segment(n) - xf;
        int i = Math.min(n - 1, (int) (t / step));
        if (i > 0 && xf > 0 && t < (i - 1) * step + segment(n)) return new float[]{i, i - 1, ease((t - i * step) / xf)};
        return new float[]{i, -1, 1};
    }

    // ---------- pictures ----------

    /** Centre-crop to square and fit to 1024 (never upscales a 1024 picture; smaller ones are scaled to fill). */
    static Bitmap square(byte[] data) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (b == null) return null;
        return squareOf(b);
    }

    static Bitmap squareOf(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        if (w == SIZE && h == SIZE) return b;
        int s = Math.min(w, h);
        Bitmap c = Bitmap.createBitmap(b, (w - s) / 2, (h - s) / 2, s, s);
        return s == SIZE ? c : Bitmap.createScaledBitmap(c, SIZE, SIZE, true);
    }

    // ---------- render + encode ----------

    static void drawFrame(Canvas cv, List<Bitmap> pics, float t, Paint p, Matrix m) {
        int n = pics.size();
        float[] ly = layer(n, t);
        int cur = (int) ly[0], prev = (int) ly[1];
        cv.drawColor(Color.BLACK);
        if (prev >= 0) { p.setAlpha(255); drawPic(cv, pics.get(prev), window(prev, n, t), p, m); }
        p.setAlpha(prev >= 0 ? Math.round(255 * ly[2]) : 255);
        drawPic(cv, pics.get(cur), window(cur, n, t), p, m);
        p.setAlpha(255);
    }

    private static void drawPic(Canvas cv, Bitmap b, float[] w, Paint p, Matrix m) {
        float z = 1f / w[2];
        m.reset();
        m.setTranslate(-w[0], -w[1]);
        m.postScale(z, z);
        cv.drawBitmap(b, m, p);
    }

    /** Renders the clip into {@code out} (.mp4). Throws with a plain message on failure. */
    static void render(List<Bitmap> pics, File out, Progress prog) throws Exception {
        if (pics == null || pics.isEmpty()) throw new Exception("no pictures to animate");
        int total = totalFrames();
        MediaFormat fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, SIZE, SIZE);
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000);
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
        fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        MediaMuxer mux = null;
        boolean started = false, muxStarted = false;
        try {
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start(); started = true;
            if (out.exists()) out.delete();
            mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            Bitmap frame = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(frame);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            Matrix m = new Matrix();
            int[] px = new int[SIZE * SIZE];
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int track = -1, fed = 0, written = 0;
            boolean inDone = false, outDone = false;
            long deadline = System.currentTimeMillis() + 10 * 60_000L;
            while (!outDone) {
                if (System.currentTimeMillis() > deadline) throw new Exception("the encoder stopped responding");
                if (!inDone) {
                    int ix = enc.dequeueInputBuffer(10_000);
                    if (ix >= 0) {
                        long pts = fed * 1_000_000L / FPS;
                        if (fed >= total) {
                            enc.queueInputBuffer(ix, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            drawFrame(cv, pics, fed / (float) FPS, p, m);
                            frame.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE);
                            Image img = enc.getInputImage(ix);
                            int size;
                            if (img != null) { fillYuv(img, px); size = SIZE * SIZE * 3 / 2; }
                            else {
                                ByteBuffer bb = enc.getInputBuffer(ix);
                                size = fillI420(bb, px);
                            }
                            enc.queueInputBuffer(ix, 0, size, pts, 0);
                            fed++;
                            if (prog != null) prog.frame(fed, total);
                        }
                    }
                }
                int ox = enc.dequeueOutputBuffer(info, 10_000);
                if (ox == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(enc.getOutputFormat());
                    mux.start(); muxStarted = true;
                } else if (ox >= 0) {
                    ByteBuffer ob = enc.getOutputBuffer(ox);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                    if (info.size > 0 && ob != null && muxStarted) {
                        ob.position(info.offset); ob.limit(info.offset + info.size);
                        mux.writeSampleData(track, ob, info);
                        written++;
                    }
                    enc.releaseOutputBuffer(ox, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
            frame.recycle();
            if (written == 0) throw new Exception("the encoder wrote no frames");
        } finally {
            try { if (started) enc.stop(); } catch (Exception ignored) {}
            try { enc.release(); } catch (Exception ignored) {}
            if (mux != null) {
                try { if (muxStarted) mux.stop(); } catch (Exception ignored) {}
                try { mux.release(); } catch (Exception ignored) {}
            }
        }
        if (!out.exists() || out.length() < 1000) throw new Exception("the clip file came out empty");
    }

    /** BT.601 limited range, into whatever plane layout the codec gave us. */
    static void fillYuv(Image img, int[] px) {
        Image.Plane[] pl = img.getPlanes();
        ByteBuffer yB = pl[0].getBuffer(), uB = pl[1].getBuffer(), vB = pl[2].getBuffer();
        int yRow = pl[0].getRowStride(), yPix = pl[0].getPixelStride();
        int uRow = pl[1].getRowStride(), uPix = pl[1].getPixelStride();
        int vRow = pl[2].getRowStride(), vPix = pl[2].getPixelStride();
        for (int y = 0; y < SIZE; y++) {
            int base = y * SIZE, yo = y * yRow;
            for (int x = 0; x < SIZE; x++) {
                int c = px[base + x];
                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                yB.put(yo + x * yPix, (byte) (((66 * r + 129 * g + 25 * b + 128) >> 8) + 16));
            }
        }
        for (int y = 0; y < SIZE / 2; y++) {
            for (int x = 0; x < SIZE / 2; x++) {
                int c = px[(2 * y) * SIZE + 2 * x];
                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                uB.put(y * uRow + x * uPix, (byte) (((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128));
                vB.put(y * vRow + x * vPix, (byte) (((112 * r - 94 * g - 18 * b + 128) >> 8) + 128));
            }
        }
    }

    /** Fallback for encoders without getInputImage: planar I420. */
    static int fillI420(ByteBuffer bb, int[] px) {
        int ySize = SIZE * SIZE, q = ySize / 4;
        byte[] out = new byte[ySize + 2 * q];
        for (int i = 0; i < ySize; i++) {
            int c = px[i]; int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            out[i] = (byte) (((66 * r + 129 * g + 25 * b + 128) >> 8) + 16);
        }
        for (int y = 0; y < SIZE / 2; y++) for (int x = 0; x < SIZE / 2; x++) {
            int c = px[(2 * y) * SIZE + 2 * x]; int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            out[ySize + y * (SIZE / 2) + x] = (byte) (((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128);
            out[ySize + q + y * (SIZE / 2) + x] = (byte) (((112 * r - 94 * g - 18 * b + 128) >> 8) + 128);
        }
        bb.clear(); bb.put(out);
        return out.length;
    }

    // ---------- Movies/SourceBots ----------

    static final class Clip {
        final Uri uri; final String name; final long added;
        Clip(Uri uri, String name, long added) { this.uri = uri; this.name = name; this.added = added; }
    }

    static Uri saveToMovies(Context c, File f) throws Exception {
        if (Build.VERSION.SDK_INT < 29) throw new Exception("Saving to the Gallery needs Android 10 or newer.");
        for (Clip k : list(c)) if (k.name.equals(f.getName())) return k.uri;
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
        v.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, MOVIE_DIR);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri col = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Uri u = c.getContentResolver().insert(col, v);
        if (u == null) throw new Exception("Android didn't let me add it to the Gallery.");
        try (OutputStream o = c.getContentResolver().openOutputStream(u); InputStream in = new FileInputStream(f)) {
            if (o == null) throw new Exception("couldn't open the Gallery file");
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        } catch (Exception e) {
            try { c.getContentResolver().delete(u, null, null); } catch (Exception ignored) {}
            throw e;
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
        c.getContentResolver().update(u, done, null, null);
        return u;
    }

    static List<Clip> list(Context c) {
        List<Clip> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT < 29) return out;
        String[] cols = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_ADDED};
        String sel = "(" + MediaStore.MediaColumns.RELATIVE_PATH + "=? OR " + MediaStore.MediaColumns.RELATIVE_PATH + "=?) AND "
                + MediaStore.MediaColumns.OWNER_PACKAGE_NAME + "=?";
        String[] args = {MOVIE_DIR, "Movies/SourceBots", c.getPackageName()};
        Uri col = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        try (Cursor cur = c.getContentResolver().query(col, cols, sel, args, MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
            if (cur != null) while (cur.moveToNext())
                out.add(new Clip(ContentUris.withAppendedId(col, cur.getLong(0)), cur.getString(1), cur.getLong(2)));
        } catch (Exception ignored) {}
        return out;
    }

    static boolean delete(Context c, Uri u) {
        try { return c.getContentResolver().delete(u, null, null) > 0; } catch (Exception e) { return false; }
    }

    static String clipName() {
        return "SourceBots-clip-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new java.util.Date())
                + "-" + Integer.toHexString((int) (System.nanoTime() & 0xFFFFF)) + ".mp4";
    }
}
