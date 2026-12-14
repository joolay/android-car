package com.carbox.launcher;

import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.Parcel;

import java.util.List;

/**
 * Runs in its own process (android:process="com.suding.carbox" in the manifest) because BT Phone's TechBTService
 * only answers callers whose process name is on its own list or starts with "com.suding" — our normal app process
 * isn't. This service does the actual talking to BT Phone; BtTest (in the normal process) sends it commands over
 * a Messenger and gets a line of text back.
 */
public final class BtClient extends Service {
    static final int CONNECT = 1, ANSWER = 2, HANGUP = 3, REJECT = 4, DIAL = 5, AUDIO_CAR = 6, AUDIO_PHONE = 7, STATUS = 8;
    private static final String SDK_DESC = "com.tech.bt_libray.IBTSDKAidlInterface";
    private static final String PHONE_DESC = "com.tech.bt_libray.TechBTPhoneServer";

    private IBinder sdk, phone;
    private ServiceConnection conn;

    private final Handler in = new Handler(android.os.Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message m) {
            Messenger to = m.replyTo;
            switch (m.what) {
                case CONNECT: connect(to); break;
                case ANSWER: cmd(to, "Answer", 11, null); break;
                case HANGUP: cmd(to, "Hang up", 12, null); break;
                case REJECT: cmd(to, "Reject", 20, null); break;
                case DIAL: cmd(to, "Dial", 3, m.getData().getString("num")); break;
                case AUDIO_CAR: cmd(to, "Audio to car", 22, null); break;
                case AUDIO_PHONE: cmd(to, "Audio to phone", 21, null); break;
                case STATUS: status(to); break;
            }
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return new Messenger(in).getBinder();
    }

    private void reply(Messenger to, String text) {
        if (to == null) return;
        Bundle b = new Bundle();
        b.putString("text", text);
        Message m = Message.obtain();
        m.setData(b);
        try {
            to.send(m);
        } catch (Exception ignored) {
        }
    }

    private void connect(Messenger to) {
        try {
            Intent i = new Intent("com.carsyso.bluetooth.TechBTService");
            List<ResolveInfo> l = getPackageManager().queryIntentServices(i, 0);
            if (l.isEmpty()) {
                reply(to, "No service answers com.carsyso.bluetooth.TechBTService");
                return;
            }
            ResolveInfo ri = l.get(0);
            i.setComponent(new ComponentName(ri.serviceInfo.packageName, ri.serviceInfo.name));
            conn = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName n, IBinder s) {
                    sdk = s;
                    phone = getService(sdk, "phone");
                    reply(to, phone != null ? "Connected, phone interface ready" : "Connected to " + n.flattenToShortString() + " but it refused the phone interface (permission?)");
                }

                @Override
                public void onServiceDisconnected(ComponentName n) {
                    sdk = null;
                    phone = null;
                    reply(to, "Disconnected");
                }
            };
            if (!bindService(i, conn, Context.BIND_AUTO_CREATE)) reply(to, "Android refused to connect");
        } catch (Exception e) {
            reply(to, "Connect failed: " + e);
        }
    }

    private static IBinder getService(IBinder sdk, String name) {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(SDK_DESC);
            d.writeString(name);
            sdk.transact(1, d, r, 0);
            r.readException();
            return r.readStrongBinder();
        } catch (Exception e) {
            return null;
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    private void cmd(Messenger to, String label, int code, String arg) {
        if (phone == null) {
            reply(to, "Connect first");
            return;
        }
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(PHONE_DESC);
            if (arg != null) d.writeString(arg);
            phone.transact(code, d, r, 0);
            r.readException();
            reply(to, label + ": sent");
        } catch (Exception e) {
            reply(to, label + " failed: " + e);
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    private void status(Messenger to) {
        if (phone == null) {
            reply(to, "Connect first");
            return;
        }
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(PHONE_DESC);
            phone.transact(8, d, r, 0);
            r.readException();
            int hfp = r.dataAvail() > 0 ? r.readInt() : -1;
            d.recycle();
            r.recycle();
            d = Parcel.obtain();
            r = Parcel.obtain();
            d.writeInterfaceToken(PHONE_DESC);
            phone.transact(9, d, r, 0);
            r.readException();
            String num = r.dataAvail() > 0 ? r.readString() : "";
            reply(to, "HFP state " + hfp + ", number " + (num == null || num.isEmpty() ? "(none)" : num));
        } catch (Exception e) {
            reply(to, "Status failed: " + e);
        } finally {
            d.recycle();
            r.recycle();
        }
    }
}
