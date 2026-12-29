// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RemoteViews;
import android.widget.TextView;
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
        host = new AppWidgetHost(a.getApplicationContext(), 1) {
            @Override protected AppWidgetHostView onCreateView(Context c, int id, AppWidgetProviderInfo info) { return new Square(c); }
        };
        manager = AppWidgetManager.getInstance(a);
    }

    /** A widget with square corners, as tiles have. */
    private static final class Square extends AppWidgetHostView {
        Square(Context c) { super(c); }

        /** To Android a widget is a world of its own, so the arrows end here: at its edge the keypad stays where it is. */
        @Override public View focusSearch(View from, int way) {
            View next = super.focusSearch(from, way);
            return next == null ? from : next;
        }

        @Override public void updateAppWidget(RemoteViews views) {
            TileView tile = getParent() instanceof TileView ? (TileView) getParent() : null;
            android.graphics.Rect at = tile == null ? null : tile.button();
            super.updateAppWidget(views);
            if (at != null) post(() -> tile.stay(at));
            if (Look.square) post(() -> square(this));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (Look.square) square(this);
        }

        private void square(Square all) {
            View content = getChildCount() > 0 ? getChildAt(0) : null;
            if (content != null) {
                content.setScaleX(1);
                content.setScaleY(1);
                content.setTranslationX(0);
                content.setTranslationY(0);
            }
            square((View) all);
        }

        // ponytail: only backgrounds nearly as wide as the tile, so small round buttons stay round.
        // A background that is a picture with rounded corners: a plain one gets its own colour
        // behind it, and a photo is enlarged until its corners are outside the tile, which cuts
        // a little off its edges.
        private void square(View v) {
            v.setClipToOutline(false);
            if (v.getWidth() >= getWidth() * 0.8f) {
                square(v.getBackground());
                if (v instanceof ImageView && v.getHeight() >= getHeight() * 0.8f) {
                    Drawable d = ((ImageView) v).getDrawable();
                    square(d);
                    if (d instanceof BitmapDrawable) fill((ImageView) v, ((BitmapDrawable) d).getBitmap());
                }
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) square(g.getChildAt(i));
            }
        }

        private Bitmap seen;
        private int round;
        private boolean plain;

        private void fill(ImageView v, Bitmap b) {
            if (b == null || b.getWidth() < 8 || b.getHeight() < 8) return;
            if (b != seen) {
                seen = b;
                round = 0;
                try {
                    Bitmap px = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
                    int w = px.getWidth(), h = px.getHeight(), edge = px.getPixel(w / 2, 1);
                    // how far along the top the corner is see-through
                    while (round < w / 2 && px.getPixel(round, 0) >>> 24 < 128) round++;
                    plain = edge >>> 24 == 255 && edge == px.getPixel(w / 2, h - 2) && edge == px.getPixel(1, h / 2) && edge == px.getPixel(w - 2, h / 2);
                    if (plain) v.setTag(edge);
                } catch (RuntimeException e) {
                    round = 0; // a picture that cannot be read keeps its corners
                }
            }
            if (round == 0) return;
            if (plain) {
                if (v.getBackground() == null) v.setBackgroundColor((Integer) v.getTag());
                return;
            }
            android.graphics.Rect at = new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight());
            offsetDescendantRectToMyCoords(v, at);
            View content = getChildAt(0);
            // a square inside the rounded picture touches the arcs 0.3 of the radius in from the edges
            float in = v.getImageMatrix().mapRadius(round) * 0.3f + 1;
            if (at.width() <= 4 * in || at.height() <= 4 * in) return;
            float k = Math.max(getWidth() / (at.width() - 2 * in), getHeight() / (at.height() - 2 * in));
            content.setPivotX(at.exactCenterX() - content.getLeft());
            content.setPivotY(at.exactCenterY() - content.getTop());
            content.setScaleX(k);
            content.setScaleY(k);
            content.setTranslationX(getWidth() / 2f - at.exactCenterX());
            content.setTranslationY(getHeight() / 2f - at.exactCenterY());
        }

        private static void square(Drawable d) {
            if (d instanceof GradientDrawable) {
                ((GradientDrawable) d.mutate()).setCornerRadius(0);
            } else if (d instanceof LayerDrawable) {
                LayerDrawable l = (LayerDrawable) d;
                for (int i = 0; i < l.getNumberOfLayers(); i++) square(l.getDrawable(i));
            } else if (d instanceof DrawableWrapper) {
                square(((DrawableWrapper) d).getDrawable());
            }
        }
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

    /** The tile a widget gets at first. */
    private int size(AppWidgetProviderInfo info) {
        float d = activity.getResources().getDisplayMetrics().density;
        return info.minHeight > 190 * d ? Grid.LARGE : info.minWidth > 130 * d ? Grid.WIDE : Grid.MEDIUM;
    }

    /** An app's widgets to choose from. Many apps give them all the same name, so each has its picture and size. */
    void choose(List<AppWidgetProviderInfo> found) {
        float p = Look.p;
        BaseAdapter rows = new BaseAdapter() {
            @Override public int getCount() { return found.size(); }
            @Override public Object getItem(int i) { return found.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                AppWidgetProviderInfo info = found.get(i);
                LinearLayout row = new LinearLayout(activity);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Math.round(8 * p), Math.round(8 * p), Math.round(8 * p), Math.round(8 * p));
                ImageView picture = new ImageView(activity);
                Drawable d = info.loadPreviewImage(activity, 0);
                picture.setImageDrawable(d != null ? d : info.loadIcon(activity, 0));
                row.addView(picture, new LinearLayout.LayoutParams(Math.round(110 * p), Math.round(76 * p)));
                int size = size(info);
                TextView words = Panel.words(activity, info.loadLabel(activity.getPackageManager()) + "\n"
                    + activity.getString(size == Grid.LARGE ? R.string.tile_large : size == Grid.WIDE ? R.string.tile_wide : R.string.tile_medium), 15);
                words.setPadding(Math.round(14 * p), 0, 0, 0);
                row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                return row;
            }
        };
        new Panel(activity, activity.getString(R.string.add_widget)).choose(rows, i -> add(found.get(i))).button(R.string.cancel, () -> { }).show();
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
        if (size < 0) size = size(info);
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
