// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The keyboard of ztMETRO, for every app: letters, figures and signs, and 24 faces. What is typed goes to the
 * app that asked for it and nowhere else: nothing is kept, and the launcher has no internet permission.
 */
// ponytail: no trackpad dot, key sounds, likely-letter touch targets or key height setting yet; ztMETRO has them
public final class Keyboard extends InputMethodService {
    /** ztMETRO's default key height, and its most when the phone lies on its side. */
    private static final int HIGH = 56, HIGH_WIDE = 38, REPEAT_AFTER_MS = 450, REPEAT_MS = 60;
    private Board board;
    private int page, stamp = -1;
    private boolean shift;

    @Override public View onCreateInputView() {
        look();
        board = new Board(this);
        return board;
    }

    /** The launcher's colours, read again only when they were changed. */
    private void look() {
        int now = Look.prefs(this).getInt("stamp", 0);
        if (Look.regular == null || now != stamp) Look.read(this);
        stamp = now;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        look();
        int kind = info.inputType & InputType.TYPE_MASK_CLASS;
        page = kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE || kind == InputType.TYPE_CLASS_DATETIME ? Keys.SYMBOLS : Keys.LETTERS;
        shift = capital();
        board.lay();
    }

    /** The app stays in sight, also when the phone lies on its side. */
    @Override public boolean onEvaluateFullscreenMode() { return false; }

    /** Over the keys is room for the key shown again above the finger. It is not the keyboard's: the app is seen and touched there. */
    @Override public void onComputeInsets(Insets out) {
        super.onComputeInsets(out);
        if (board == null || !isInputViewShown()) return;
        int[] at = new int[2];
        board.getLocationInWindow(at);
        int top = at[1] + board.over;
        out.contentTopInsets = out.visibleTopInsets = top;
        out.touchableInsets = Insets.TOUCHABLE_INSETS_REGION;
        out.touchableRegion.set(at[0], top, at[0] + board.getWidth(), at[1] + board.getHeight());
    }

    /** Whether the app wants a capital here, as at the start of a sentence. */
    private boolean capital() {
        InputConnection to = getCurrentInputConnection();
        EditorInfo info = getCurrentInputEditorInfo();
        return page == Keys.LETTERS && to != null && info != null && info.inputType != InputType.TYPE_NULL && to.getCursorCapsMode(info.inputType) != 0;
    }

    private void type(Keys.Key k) {
        InputConnection to = getCurrentInputConnection();
        int was = page;
        switch (k.act) {
            case Keys.SHIFT:
                shift = !shift;
                break;
            case Keys.PAGE:
                page = page == Keys.LETTERS ? Keys.SYMBOLS : Keys.LETTERS;
                shift = capital();
                break;
            case Keys.EMOJI:
                page = page == Keys.EMOJIS ? Keys.LETTERS : Keys.EMOJIS;
                shift = capital();
                break;
            case Keys.BACK:
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL); // the app takes away a whole face, or what is selected
                shift = capital();
                break;
            case Keys.ENTER:
                sendKeyChar('\n'); // what the app wants of it: go, search, send, or a new line
                shift = capital();
                break;
            default:
                if (to == null) return;
                String s = k.act == Keys.SPACE ? " " : shift && k.single ? k.label.toUpperCase(Locale.ROOT) : k.label;
                to.commitText(s, 1);
                shift = capital(); // shift is for one key
        }
        if (page != was) board.lay();
        board.invalidate();
    }

    /** The keys. */
    @SuppressLint("ViewConstructor")
    private final class Board extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private List<Keys.Key> keys = new ArrayList<>();
        private Keys.Key pressed;
        private boolean repeated;
        private int finger;
        /** Room over the keys for the key shown again above the finger. */
        int over;
        private float high;
        private final Runnable repeat = this::repeat;

        /** The system's bar under the keys: the keyboard's colour goes on under it. */
        private int under;

        @SuppressWarnings("deprecation")
        Board(Context c) {
            super(c);
            setOnApplyWindowInsetsListener((v, in) -> {
                if (under != in.getSystemWindowInsetBottom()) {
                    under = in.getSystemWindowInsetBottom();
                    requestLayout();
                }
                return in;
            });
        }

        @Override protected void onMeasure(int w, int h) {
            float p = Look.p;
            int width = MeasureSpec.getSize(w);
            boolean wide = width > getResources().getDisplayMetrics().heightPixels;
            high = (wide ? HIGH_WIDE : HIGH) * p;
            over = Math.round(high + 10 * p);
            setMeasuredDimension(width, over + Math.round(Keys.GAP * p + 4 * high) + under);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { lay(); }

        void lay() {
            pressed = null;
            removeCallbacks(repeat);
            if (getWidth() > 0) keys = Keys.layout(page, getWidth(), high, Keys.GAP * Look.p);
            invalidate();
        }

        // ---- touches

        @Override public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked(), i = e.getActionIndex();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                if (pressed != null && !repeated) type(pressed); // the next finger is down before the last is up: both are typed
                finger = e.getPointerId(i);
                press(Keys.at(keys, e.getX(i), e.getY(i) - over));
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            } else if (action == MotionEvent.ACTION_MOVE) {
                int at = e.findPointerIndex(finger);
                Keys.Key k = at < 0 || pressed == null ? pressed : Keys.at(keys, e.getX(at), e.getY(at) - over);
                if (k != pressed) press(k);
            } else if (action == MotionEvent.ACTION_CANCEL) {
                press(null);
            } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) && e.getPointerId(i) == finger) {
                Keys.Key k = pressed;
                boolean typed = repeated;
                press(null);
                if (k != null && !typed) type(k);
            }
            return true;
        }

        private void press(Keys.Key k) {
            pressed = k;
            repeated = false;
            removeCallbacks(repeat);
            if (k != null && k.act == Keys.BACK) postDelayed(repeat, REPEAT_AFTER_MS);
            invalidate();
        }

        /** Backspace held down takes away again and again. */
        private void repeat() {
            if (pressed == null) return;
            Keys.Key k = pressed;
            type(k);
            if (pressed != k) return; // the keys were laid out anew
            repeated = true;
            postDelayed(repeat, REPEAT_MS);
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(repeat);
            super.onDetachedFromWindow();
        }

        // ---- drawing, as draw_osk() in ztMETRO

        @Override protected void onDraw(Canvas c) {
            boolean light = Look.back != 0xff000000;
            float p = Look.p;
            c.translate(0, over);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(light ? 0xffcccccc : 0xff000000);
            c.drawRect(0, 0, getWidth(), getHeight() - over, paint);
            for (Keys.Key k : keys) {
                boolean on = k == pressed || k.act == Keys.SHIFT && shift;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(on ? Look.accent : k.single ? (light ? 0xfff5f5f5 : 0xff333333) : light ? 0xffe0e0e0 : 0xff1f1f1f);
                c.drawRect(k.x, k.y, k.x + k.w, k.y + k.h, paint);
                paint.setColor(light && !on ? Look.fore : 0xffffffff);
                if (k.label == null) icon(c, k, k.x + k.w / 2, k.y + k.h / 2, 9 * p);
                else words(c, shown(k), k.act == Keys.CHAR && !k.single ? 24 : k.single ? 20 : 13, k.x + k.w / 2, k.y + k.h / 2);
            }
            if (pressed == null || !pressed.single) return;
            // the key under the finger again, larger, above it
            float w = pressed.w + 16 * p, h = high + 10 * p, x = Math.max(0, Math.min(getWidth() - w, pressed.x + pressed.w / 2 - w / 2)), y = pressed.y - h;
            paint.setColor(Look.accent);
            c.drawRect(x, y, x + w, y + h, paint);
            paint.setColor(0xffffffff);
            words(c, shown(pressed), 34, x + w / 2, y + h / 2);
        }

        private String shown(Keys.Key k) { return shift && k.single ? k.label.toUpperCase(Locale.ROOT) : k.label; }

        private void words(Canvas c, String s, float size, float cx, float cy) {
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(Look.regular);
            paint.setTextSize(size * Look.p);
            paint.setTextAlign(Paint.Align.CENTER);
            c.drawText(s, cx, cy - (paint.ascent() + paint.descent()) / 2, paint);
        }

        /** Line glyphs in a box 2u wide, as draw_icon_vector() in ztMETRO. */
        private void icon(Canvas c, Keys.Key k, float cx, float cy, float u) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.2f * Look.p, u * 0.14f));
            paint.setStrokeCap(Paint.Cap.SQUARE);
            paint.setStrokeJoin(Paint.Join.MITER);
            path.rewind();
            c.save();
            c.translate(cx, cy);
            if (k.act == Keys.SHIFT) {
                line(u, 0, -0.8f, 0.75f, -0.05f, 0.35f, -0.05f, 0.35f, 0.7f, -0.35f, 0.7f, -0.35f, -0.05f, -0.75f, -0.05f);
                path.close();
                if (shift) paint.setStyle(Paint.Style.FILL_AND_STROKE);
            } else if (k.act == Keys.BACK) {
                line(u, -0.9f, 0, -0.35f, -0.55f, 0.9f, -0.55f, 0.9f, 0.55f, -0.35f, 0.55f);
                path.close();
                line(u, 0, -0.25f, 0.5f, 0.25f);
                line(u, 0.5f, -0.25f, 0, 0.25f);
            } else if (k.act == Keys.ENTER) {
                line(u, 0.7f, -0.6f, 0.7f, 0.2f, -0.7f, 0.2f);
                line(u, -0.25f, -0.25f, -0.7f, 0.2f, -0.25f, 0.65f);
            } else {
                // the smiley of the Windows Phone 8.1 keyboard
                paint.setStrokeCap(Paint.Cap.ROUND);
                c.drawCircle(0, 0, u * 0.78f, paint);
                c.drawArc(-u * 0.48f, -u * 0.52f, u * 0.48f, u * 0.44f, 36, 108, false, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(-u * 0.28f, -u * 0.2f, u * 0.1f, paint);
                c.drawCircle(u * 0.28f, -u * 0.2f, u * 0.1f, paint);
            }
            c.drawPath(path, paint);
            c.restore();
        }

        private void line(float u, float... at) {
            path.moveTo(at[0] * u, at[1] * u);
            for (int i = 2; i < at.length; i += 2) path.lineTo(at[i] * u, at[i + 1] * u);
        }
    }
}
