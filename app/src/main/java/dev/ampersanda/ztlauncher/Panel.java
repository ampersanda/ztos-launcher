// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;
import java.util.function.IntConsumer;

/** A question to the user, as draw_dialog() in ztMETRO: a panel as wide as the screen that slides down from the top. Dark in either theme. */
final class Panel extends Dialog {
    private static final int INK = 0xffffffff, PAPER = 0xff1f1f1f, PAD = 24, GAP = 12;
    private final LinearLayout all, buttons;

    Panel(Activity a, CharSequence title) {
        super(a, R.style.Metro_Panel);
        float p = Look.p;
        all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setBackgroundColor(PAPER);
        all.setClipToPadding(false);
        all.setClipChildren(false);
        int side = Math.round(PAD * p);
        all.setPadding(side, side, side, Math.round(20 * p));
        all.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(side, in.getSystemWindowInsetTop() + Math.round(16 * p), side, Math.round(20 * p));
            return in.consumeSystemWindowInsets();
        });
        TextView head = words(a, title, 20);
        head.setTypeface(Typeface.create(Look.regular, Typeface.BOLD));
        head.setAccessibilityHeading(true);
        all.addView(head);
        buttons = new LinearLayout(a);
        buttons.setClipChildren(false);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        at.topMargin = Math.round(20 * p);
        all.addView(buttons, at);
        setContentView(all);
        setTitle(title); // read out
        getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        getWindow().setGravity(Gravity.TOP);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR);
        all.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    static TextView words(Context c, CharSequence text, float size) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(INK);
        t.setTypeface(Look.regular);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * Look.text);
        return t;
    }

    Panel text(int text) {
        put(words(getContext(), getContext().getString(text), 15), 0);
        return this;
    }

    /** Things to choose one of. */
    Panel choose(ListAdapter rows, IntConsumer then) {
        ListView list = new ListView(getContext());
        list.setAdapter(rows);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setSelector(Look.outline(INK, PAPER, 0, 0, 0, 0, 0));
        list.setDrawSelectorOnTop(true);
        // the panel lets outlines out of their views; rows that do not fit must stay in the list, not go on under the buttons
        list.setOutlineProvider(ViewOutlineProvider.BOUNDS);
        list.setClipToOutline(true);
        list.setOnItemClickListener((l, v, i, id) -> {
            dismiss();
            then.accept(i);
        });
        put(list, 1);
        return this;
    }

    private void put(View v, float weight) {
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        at.topMargin = Math.round(GAP * Look.p);
        all.addView(v, all.indexOfChild(buttons), at);
    }

    /** then: what it does besides closing the panel. */
    Panel button(int text, Runnable then) {
        float p = Look.p;
        TextView t = words(getContext(), getContext().getString(text).toLowerCase(java.util.Locale.getDefault()), 15);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Math.round(40 * p));
        t.setPadding(Math.round(6 * p), 0, Math.round(6 * p), 0);
        GradientDrawable edge = new GradientDrawable();
        edge.setStroke(Math.round(2 * p), INK);
        t.setBackground(edge);
        t.setForeground(Look.outline(INK, PAPER, 0, -6, -6, -6, -6)); // around the button's own line
        t.setOnClickListener(v -> {
            dismiss();
            then.run();
        });
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        if (buttons.getChildCount() > 0) at.leftMargin = Math.round(GAP * p);
        buttons.addView(t, at);
        return this;
    }

    /** C closes it, as it does the menus. */
    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code != KeyEvent.KEYCODE_DEL && code != KeyEvent.KEYCODE_CLEAR) return super.onKeyDown(code, e);
        cancel();
        return true;
    }
}
