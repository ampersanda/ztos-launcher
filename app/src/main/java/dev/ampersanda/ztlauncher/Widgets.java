// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.os.Build;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;

/** Android's widgets as tiles. A widget's tile has the key "w/" and the number Android gave the widget. */
final class Widgets {
    static final int BIND = 11, CONFIGURE = 12;
    private static final String KEY = "w/";
    final AppWidgetHost host;
    private final AppWidgetManager manager;
    private final Activity activity;
    private final IntConsumer added;
    private int pending;

    Widgets(Activity a, IntConsumer added) {
        activity = a;
        this.added = added;
        host = new AppWidgetHost(a.getApplicationContext(), 1);
        manager = AppWidgetManager.getInstance(a);
    }

    static boolean is(String key) { return key.startsWith(KEY); }

    static String key(int id) { return KEY + id; }

    private static int id(String key) {
        try {
            return Integer.parseInt(key.substring(KEY.length()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    List<AppWidgetProviderInfo> of(Apps.App a) {
        List<AppWidgetProviderInfo> all = new ArrayList<>();
        for (AppWidgetProviderInfo i : manager.getInstalledProvidersForPackage(a.component.getPackageName(), a.user)) {
            if ((i.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0) all.add(i);
        }
        return all;
    }

    /** Asks the user first if Android wants that, then the widget's own settings if it has any. */
    void add(AppWidgetProviderInfo info) {
        pending = host.allocateAppWidgetId();
        if (manager.bindAppWidgetIdIfAllowed(pending, info.getProfile(), info.provider, null)) {
            configure();
        } else {
            activity.startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile()), BIND);
        }
    }

    private void configure() {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(pending);
        if (info == null) {
            drop();
            return;
        }
        int optional = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE | AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL;
        boolean skip = info.configure == null || Build.VERSION.SDK_INT >= 31 && (info.widgetFeatures & optional) == optional;
        if (!skip) {
            try {
                host.startAppWidgetConfigureActivityForResult(activity, pending, 0, CONFIGURE, null);
                return;
            } catch (RuntimeException e) {
                // its settings cannot be opened: shown as it is
            }
        }
        done();
    }

    private void done() {
        int id = pending;
        pending = 0;
        added.accept(id);
    }

    private void drop() {
        if (pending != 0) host.deleteAppWidgetId(pending);
        pending = 0;
    }

    void result(int request, int result) {
        if (pending == 0 || request != BIND && request != CONFIGURE) return;
        if (result != Activity.RESULT_OK) drop();
        else if (request == BIND) configure();
        else done();
    }

    /** Null if the widget's app is gone. */
    TileView tile(String key, int size) {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id(key));
        if (info == null) return null;
        Apps.App a = new Apps.App();
        a.key = key;
        a.component = info.provider;
        a.user = info.getProfile();
        a.label = info.loadLabel(activity.getPackageManager());
        if (size < 0) {
            float d = activity.getResources().getDisplayMetrics().density;
            size = info.minHeight > 190 * d ? Grid.LARGE : info.minWidth > 130 * d ? Grid.WIDE : Grid.MEDIUM;
        }
        TileView t = new TileView(activity, a, size);
        AppWidgetHostView v = host.createView(activity, id(key), info);
        v.setPadding(0, 0, 0, 0);
        t.hold(v);
        return t;
    }

    void delete(String key) { host.deleteAppWidgetId(id(key)); }

    /** Lets go of widgets that are on no tile, for instance when adding one was interrupted. */
    void keepOnly(Set<String> keys) {
        for (int id : host.getAppWidgetIds()) if (id != pending && !keys.contains(key(id))) host.deleteAppWidgetId(id);
    }
}
