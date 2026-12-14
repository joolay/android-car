package com.carbox.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ResolveInfo;
import android.os.IBinder;
import android.os.Parcel;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * TEST: talks to the box's phone chip the way BT Phone does (its UiCommand service), to see whether answering, hanging up
 * and dialling work. Settings → System → BT Phone test. The command numbers come from BT Phone 2.0.8.
 */
final class BtTest {
    private static final String DESC = "com.nforetek.bt.aidl.UiCommand", ACTION = "com.nforetek.bt.START_UI_SERVICE";
    private static IBinder bin;
    private static TextView out;
    private static ServiceConnection conn;

    private BtTest() {
    }

    static void show() {
        SettingsPanels.openPage(() -> {
            Context c = MainActivity.I;
            LinearLayout b = Ui.col(c);
            out = Ui.text(c, bin == null ? "Not connected yet" : "Connected", 13, Ui.SUB, false);
            b.addView(out);
            b.addView(Ui.button(c, "1. Connect to the phone chip", true, () -> connect(c)), SettingsPanels.top(8));
            LinearLayout r1 = Ui.row(c);
            r1.addView(Ui.button(c, "Answer", false, () -> call("Answer", 106, 0, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            r1.addView(Ui.button(c, "Reject", false, () -> call("Reject", 107, -1, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            r1.addView(Ui.button(c, "Hang up", false, () -> call("Hang up", 108, -1, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            b.addView(r1, SettingsPanels.top(8));
            LinearLayout r2 = Ui.row(c);
            r2.addView(Ui.button(c, "Redial", false, () -> call("Redial", 104, -1, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            r2.addView(Ui.button(c, "Audio: car", false, () -> call("Audio to car", 110, -1, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            r2.addView(Ui.button(c, "Audio: phone", false, () -> call("Audio to phone", 111, -1, null)), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            b.addView(r2, SettingsPanels.top(6));
            EditText num = new EditText(c);
            num.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
            num.setHint("Number to dial");
            num.setTextColor(Ui.TEXT);
            num.setHintTextColor(Ui.MUTED);
            b.addView(num, SettingsPanels.top(8));
            b.addView(Ui.button(c, "Dial this number", false, () -> call("Dial", 103, -1, num.getText().toString().trim())), SettingsPanels.top(6));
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
        try {
            Intent i = new Intent(ACTION);
            List<ResolveInfo> l = c.getPackageManager().queryIntentServices(i, 0);
            if (l.isEmpty()) {
                say("No service answers " + ACTION);
                return;
            }
            ResolveInfo ri = l.get(0);
            ComponentName cn = new ComponentName(ri.serviceInfo.packageName, ri.serviceInfo.name);
            i.setComponent(cn);
            conn = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName n, IBinder s) {
                    bin = s;
                    say("Connected to " + n.flattenToShortString());
                }

                @Override
                public void onServiceDisconnected(ComponentName n) {
                    bin = null;
                    say("Disconnected");
                }
            };
            say("Found " + cn.flattenToShortString() + ", connecting…" + (l.size() > 1 ? " (" + l.size() + " matches)" : ""));
            if (!c.getApplicationContext().bindService(i, conn, Context.BIND_AUTO_CREATE)) say("Android refused to connect to " + cn.flattenToShortString());
        } catch (Exception e) {
            say("Connect failed: " + e);
        }
    }

    /** arg: an int to send (-1 none); str: a string to send (null none). Answers true/false from the chip. */
    private static void call(String name, int code, int arg, String str) {
        if (bin == null) {
            say("Connect first");
            return;
        }
        Net.bg(() -> {
            Parcel d = Parcel.obtain(), r = Parcel.obtain();
            try {
                d.writeInterfaceToken(DESC);
                if (str != null) d.writeString(str);
                else if (arg >= 0) d.writeInt(arg);
                boolean ok = bin.transact(code, d, r, 0);
                r.readException();
                int res = r.dataAvail() > 0 ? r.readInt() : -9;
                say(name + ": " + (ok ? "sent" : "not accepted") + ", chip says " + (res == -9 ? "nothing" : res != 0 ? "yes" : "no"));
            } catch (Exception e) {
                say(name + " failed: " + e);
            } finally {
                d.recycle();
                r.recycle();
            }
        });
    }
}
