package com.carbox.joolzcar;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Settings → Diagnostics. Right now: the BT Phone test (talks to BT Phone's TechBTService through BtClient).
 * Assumed working from Car Launcher 0.58's own version of this; a place to add more car-box diagnostics later
 * (map tile cache, GPS fix, Spotify token, update channel, etc).
 */
final class Diagnostics {
    private static Messenger svc;
    private static TextView out;
    private static ServiceConnection conn;

    private Diagnostics() {
    }

    private static final Messenger replyTo = new Messenger(new Handler(android.os.Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message m) {
            say(m.getData().getString("text"));
        }
    });

    /** Content for the Diagnostics settings category (right card). */
    static android.view.View content(Context c) {
        LinearLayout b = Ui.col(c);
        b.addView(Ui.text(c, "BT Phone test", 15, Ui.text(c), true));
        out = Ui.text(c, svc == null ? "Not connected yet" : "Connected", 13, Ui.sub(c), false);
        b.addView(out, Ui.top(c, 4));
        b.addView(Ui.button(c, "1. Connect to the phone chip", true, () -> connect(c)), Ui.top(c, 8));

        LinearLayout r1 = Ui.row(c);
        r1.addView(Ui.button(c, "Answer", false, () -> send(BtClient.ANSWER, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        r1.addView(Ui.button(c, "Reject", false, () -> send(BtClient.REJECT, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        r1.addView(Ui.button(c, "Hang up", false, () -> send(BtClient.HANGUP, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        b.addView(r1, Ui.top(c, 8));

        LinearLayout r2 = Ui.row(c);
        r2.addView(Ui.button(c, "Status", false, () -> send(BtClient.STATUS, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        r2.addView(Ui.button(c, "Audio: car", false, () -> send(BtClient.AUDIO_CAR, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        r2.addView(Ui.button(c, "Audio: phone", false, () -> send(BtClient.AUDIO_PHONE, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        b.addView(r2, Ui.top(c, 6));

        EditText num = new EditText(c);
        num.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        num.setHint("Number to dial");
        num.setTextColor(Ui.text(c));
        num.setHintTextColor(Ui.sub(c));
        b.addView(num, Ui.top(c, 8));
        b.addView(Ui.button(c, "Dial this number", false, () -> send(BtClient.DIAL, num.getText().toString().trim())), Ui.top(c, 6));

        android.view.View div = new android.view.View(c);
        div.setBackgroundColor(Ui.border(c));
        b.addView(div, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1)) {{ topMargin = Ui.dp(c, 16); bottomMargin = Ui.dp(c, 12); }});

        b.addView(Updater.settingsContent(c));

        return b;
    }

    private static void say(String s) {
        Trace.event("BT test: " + s);
        Ui.ui.post(() -> {
            if (out != null) out.setText(s);
        });
    }

    private static void connect(Context c) {
        if (svc != null) {
            send(BtClient.CONNECT, null);
            return;
        }
        Intent i = new Intent(c, BtClient.class);
        conn = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName n, IBinder b) {
                svc = new Messenger(b);
                send(BtClient.CONNECT, null);
            }

            @Override
            public void onServiceDisconnected(ComponentName n) {
                svc = null;
                say("Disconnected");
            }
        };
        say("Starting the helper process…");
        c.getApplicationContext().bindService(i, conn, Context.BIND_AUTO_CREATE);
    }

    private static void send(int what, String arg) {
        if (svc == null) {
            say("Connect first");
            return;
        }
        Message m = Message.obtain(null, what);
        m.replyTo = replyTo;
        if (arg != null) {
            Bundle b = new Bundle();
            b.putString("num", arg);
            m.setData(b);
        }
        try {
            svc.send(m);
        } catch (Exception e) {
            say("Send failed: " + e);
        }
    }
}
