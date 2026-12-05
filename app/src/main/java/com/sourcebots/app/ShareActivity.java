package com.sourcebots.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/**
 * v0.7.1: receives text shared from other apps (Android Share menu). It only forwards the text to MainActivity,
 * which asks for the app lock first, then lets her pick a bot. The text becomes a draft in that bot's message box;
 * nothing is sent or run until she taps SEND. Non-text shares are ignored with a short note.
 */
public class ShareActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String text = "";
        try {
            Intent in = getIntent();
            if (in != null && ShareLogic.isTextShare(in.getAction(), in.getType())) text = ShareLogic.clean(in.getCharSequenceExtra(Intent.EXTRA_TEXT));
        } catch (Exception ignored) {}
        if (text.isEmpty()) {
            Toast.makeText(this, "SourceBots can only take shared text.", Toast.LENGTH_LONG).show();
        } else {
            startActivity(new Intent(this, MainActivity.class).putExtra(ShareLogic.EXTRA, text)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
        finish();
    }
}
