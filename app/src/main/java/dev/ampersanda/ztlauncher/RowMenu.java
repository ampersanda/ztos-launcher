// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.TypedValue;
import android.view.FocusFinder;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The menu of a held row in the app list, as menu_draw() in ztMETRO: the list goes dim and a panel in the
 * theme's ink, as wide as the screen, opens out from its middle under the row, or over it at the bottom.
 */
@SuppressLint("ViewConstructor")
final class RowMenu extends FrameLayout {
    private final View row, dim;
    private final LinearLayout panel;
    /** Holds the panel, which can be taller than a small screen. */
    private final ScrollView sheet;
    private boolean open = true;

    RowMenu(Context c, View row) {
        super(c);
        this.row = row;
        dim = new View(c);
        dim.setBackgroundColor(Look.back & 0x80ffffff);
        dim.setAlpha(0);
        dim.setOnClickListener(v -> close());
        dim.setFocusable(false);
        addView(dim);
        panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        sheet = new ScrollView(c);
        sheet.setBackgroundColor(Look.fore);
        sheet.setVerticalScrollBarEnabled(false);
        sheet.setFocusable(false);
        sheet.setScaleY(0);
        sheet.addView(panel);
        addView(sheet, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void add(CharSequence words, Runnable then) {
        float p = Look.p;
        TextView t = new TextView(getContext());
        t.setText(words);
        t.setTextColor(Look.back);
        t.setTypeface(Look.semilight);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 24 * Look.text);
        t.setSingleLine();
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(Math.round(62 * p));
        t.setPadding(Math.round((AppList.LEFT + 6) * p), 0, Math.round(16 * p), 0);
        t.setForeground(Look.outline(0, 0, 0, 0, 0));
        t.setOnClickListener(v -> {
            if (!open) return;
            close();
            then.run();
        });
        panel.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        int[] at = new int[2], here = new int[2];
        row.getLocationInWindow(at);
        getLocationInWindow(here);
        float p = Look.p, top = at[1] - here[1], y = top + (AppList.ICON + 6) * p;
        if (y + sheet.getHeight() > getHeight()) y = top - 6 * p - sheet.getHeight();
        sheet.setTranslationY(Math.max(0, y));
        sheet.setPivotY(sheet.getHeight() / 2f);
        if (!changed) return;
        dim.animate().alpha(1).setDuration(200);
        sheet.animate().scaleY(1).setDuration(200).setInterpolator(new DecelerateInterpolator());
        if (panel.getChildCount() > 0 && !isInTouchMode()) panel.getChildAt(0).requestFocus();
        if (panel.getChildCount() > 0) panel.getChildAt(0).sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
    }

    /** The keypad stays in the menu. */
    @Override public View focusSearch(View from, int way) { return FocusFinder.getInstance().findNextFocus(this, from, way); }

    boolean open() { return open; }

    void close() {
        if (!open) return;
        open = false;
        dim.animate().alpha(0).setDuration(140);
        sheet.animate().scaleY(0).setDuration(140).withEndAction(() -> {
            if (getParent() != null) ((ViewGroup) getParent()).removeView(this);
        });
    }
}
