package com.carbox.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * TEST: talks to the box's phone chip through BT Phone's own TechBTService (the chip-independent route, found by
 * reading BT Phone's code), to see whether answering, hanging up and dialling work. Settings → System → BT Phone
 * test. The actual talking happens in BtClient, which runs in a separate process so BT Phone's permission check
 * lets it through.
 */
final class BtTest {
    private static Messenger svc;
    private static TextView out;
    private static ServiceConnection conn;

    private BtTest() {
    }

    private static final Messenger replyTo = new Messenger(new Handler(android.os.Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message m) {
            say(m.getData().getString("text"));
        }
    });

    static void show() {
        SettingsPanels.openPage(() -> {
            Context c = MainActivity.I;
            LinearLayout b = Ui.col(c);
            out = Ui.text(c, svc == null ? "Not connected yet" : "Connected", 13, Ui.SUB, false);
            b.addView(out);
            b.addView(Ui.button(c, "1. Connect to the phone chip", true, () -> connect(c)), SettingsPanels.top(8));
            LinearLayout r1 = Ui.row(c);
            r1.addView(Ui.button(c, "Answer", false, () -> send(BtClient.ANSWER, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            r1.addView(Ui.button(c, "Reject", false, () -> send(BtClient.REJECT, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            r1.addView(Ui.button(c, "Hang up", false, () -> send(BtClient.HANGUP, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            b.addView(r1, SettingsPanels.top(8));
            LinearLayout r2 = Ui.row(c);
            r2.addView(Ui.button(c, "Status", false, () -> send(BtClient.STATUS, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            r2.addView(Ui.button(c, "Audio: car", false, () -> send(BtClient.AUDIO_CAR, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            r2.addView(Ui.button(c, "Audio: phone", false, () -> send(BtClient.AUDIO_PHONE, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            b.addView(r2, SettingsPanels.top(6));
            EditText num = new EditText(c);
            num.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
            num.setHint("Number to dial");
            num.setTextColor(Ui.TEXT);
            num.setHintTextColor(Ui.MUTED);
            b.addView(num, SettingsPanels.top(8));
            b.addView(Ui.button(c, "Dial this number", false, () -> send(BtClient.DIAL, num.getText().toString().trim())), SettingsPanels.top(6));
            return Panels.panel("BT Phone test", b, 520, 360);
        });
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
