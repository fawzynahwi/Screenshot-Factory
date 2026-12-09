package dev.bouncyshot;

import android.app.Application;

import java.util.concurrent.CopyOnWriteArraySet;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/** Keeps the connection to the Xposed framework (Vector) so the settings screen can write prefs. */
public class App extends Application implements XposedServiceHelper.OnServiceListener {

    public interface Listener {
        void onServiceStateChanged(XposedService service);
    }

    private static volatile XposedService service;
    private static final CopyOnWriteArraySet<Listener> listeners = new CopyOnWriteArraySet<>();

    public static XposedService getService() {
        return service;
    }

    public static void addListener(Listener l, boolean notifyNow) {
        listeners.add(l);
        if (notifyNow) l.onServiceStateChanged(service);
    }

    public static void removeListener(Listener l) {
        listeners.remove(l);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        XposedServiceHelper.registerListener(this);
    }

    @Override
    public void onServiceBind(XposedService s) {
        service = s;
        for (Listener l : listeners) l.onServiceStateChanged(s);
    }

    @Override
    public void onServiceDied(XposedService s) {
        service = null;
        for (Listener l : listeners) l.onServiceStateChanged(null);
    }
}
