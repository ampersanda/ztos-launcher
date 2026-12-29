// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.text.InputType;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The keyboard of ztMETRO, for every app: letters, figures and signs, and 24 faces. What is typed goes to the
 * app that asked for it and nowhere else: only the word being typed is known, to guess its next letter, and never a password.
 */
public final class Keyboard extends InputMethodService {
    /** The most a key is high when the phone lies on its side. */
    private static final int HIGH_WIDE = 38, REPEAT_AFTER_MS = 450, REPEAT_MS = 60;
    private Board board;
    private int page, stamp = -1, tall = Keys.HIGH;
    private boolean shift, secret;
    /** The word being typed, in small letters, and the words it may become. */
    private String typed = "";
    private String[] words = {};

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
        int was = tall;
        tall = Keys.high(Look.prefs(this).getInt("keys", Keys.HIGH));
        if (board != null && was != tall) board.requestLayout();
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        look();
        int kind = info.inputType & InputType.TYPE_MASK_CLASS;
        page = kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE || kind == InputType.TYPE_CLASS_DATETIME ? Keys.SYMBOLS : Keys.LETTERS;
        int sort = info.inputType & InputType.TYPE_MASK_VARIATION;
        // a password is not shown again large over the finger
        secret = kind == InputType.TYPE_CLASS_TEXT && (sort == InputType.TYPE_TEXT_VARIATION_PASSWORD || sort == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
            || kind == InputType.TYPE_CLASS_NUMBER && sort == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        typed = "";
        words = Keys.words(getResources().getConfiguration().getLocales().get(0).getLanguage());
        shift = capital();
        board.lay();
    }

    /** The cursor went elsewhere, not on by a letter: what was typed there is another word. */
    @Override public void onUpdateSelection(int was, int wasEnd, int now, int nowEnd, int from, int to) {
        super.onUpdateSelection(was, wasEnd, now, nowEnd, from, to);
        if (Math.abs(now - was) > 1 || now != nowEnd) typed = "";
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

    /** The cursor goes as the finger does. Up and down only where there are lines to go to: elsewhere they would leave the field. */
    private void cursor(int dx, int dy) {
        EditorInfo info = getCurrentInputEditorInfo();
        boolean lines = info == null || info.inputType == InputType.TYPE_NULL || (info.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        for (int i = 0; i < Math.abs(dx); i++) sendDownUpKeyEvents(dx < 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT);
        for (int i = 0; lines && i < Math.abs(dy); i++) sendDownUpKeyEvents(dy < 0 ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_DPAD_DOWN);
    }

    /** Whether the phone has number keys of its own, as a flip phone does. */
    static boolean keypad() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual() || d.getKeyboardType() != InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC) continue;
            boolean[] has = d.hasKeys(KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_9);
            if (has[0] && has[1]) return true;
        }
        return false;
    }

    /** To a keyboard that types letters with a keypad: Traditional T9, or Kika, which the CAT S22 Flip comes with. Otherwise the one before this. */
    private boolean handOver() {
        for (InputMethodInfo m : getSystemService(InputMethodManager.class).getEnabledInputMethodList()) {
            if (!m.getPackageName().matches(".*(tt9|kika).*")) continue;
            switchInputMethod(m.getId());
            return true;
        }
        return switchToPreviousInputMethod();
    }

    /** The keys of a phone's own keypad have letters on them, which this keyboard can't type. Until one is pressed it stays: the user chose it. */
    @Override public boolean onKeyDown(int code, KeyEvent e) {
        EditorInfo info = getCurrentInputEditorInfo();
        InputDevice from = e.getDevice();
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9 && from != null && from.getKeyboardType() == InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC
            && info != null && (info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT && handOver()) return true;
        return super.onKeyDown(code, e);
    }

    /** The phone's own key sounds. Android keeps them quiet while the phone is on silent or vibrate. */
    private void sound(Keys.Key k) {
        if (k == null || !Look.prefs(this).getBoolean("sounds", true)) return;
        getSystemService(AudioManager.class).playSoundEffect(k.act == Keys.BACK ? AudioManager.FX_KEYPRESS_DELETE
            : k.act == Keys.ENTER ? AudioManager.FX_KEYPRESS_RETURN
            : k.act == Keys.SPACE ? AudioManager.FX_KEYPRESS_SPACEBAR : AudioManager.FX_KEYPRESS_STANDARD, -1);
    }

    private void type(Keys.Key k) {
        InputConnection to = getCurrentInputConnection();
        int was = page;
        if (k.act == Keys.BACK) typed = typed.substring(0, Math.max(0, typed.length() - 1));
        else if (k.act != Keys.SHIFT) typed = !secret && k.single && Character.isLetter(k.label.charAt(0)) ? typed + k.label : "";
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
        /** The finger on the dot, or -1; and whether it moves the cursor yet. */
        private int dot = -1;
        private boolean pad;
        private float lastX, lastY, downX, downY;
        private final Runnable hold = this::pad;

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
            high = (wide ? Math.min(tall, HIGH_WIDE) : tall) * p;
            over = Math.round(high + 10 * p);
            setMeasuredDimension(width, over + Math.round(Keys.GAP * p + 4 * high) + under);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { lay(); }

        void lay() {
            pressed = null;
            dot = -1;
            pad = false;
            removeCallbacks(repeat);
            removeCallbacks(hold);
            if (getWidth() > 0) keys = Keys.layout(page, getWidth(), high, Keys.GAP * Look.p);
            invalidate();
        }

        // ---- touches

        @Override public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked(), i = e.getActionIndex();
            if (dot >= 0) return dot(e, action, i);
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                float gap = Keys.GAP * Look.p, x = e.getX(i), y = e.getY(i) - over;
                if (Math.hypot(x - Keys.dotX(getWidth(), gap), y - Keys.dotY(high, gap)) <= 14 * Look.p) {
                    press(null); // a key held down is not typed when the dot is taken
                    dot = e.getPointerId(i);
                    lastX = downX = x;
                    lastY = downY = y;
                    postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                    return true;
                }
                if (pressed != null && !repeated) type(pressed); // the next finger is down before the last is up: both are typed
                finger = e.getPointerId(i);
                press(key(e.getX(i), e.getY(i)));
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                sound(pressed);
            } else if (action == MotionEvent.ACTION_MOVE) {
                int at = e.findPointerIndex(finger);
                Keys.Key k = at < 0 || pressed == null ? pressed : key(e.getX(at), e.getY(at));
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

        /** The dot between shift and z: held or dragged, the keys become a trackpad for the cursor, as in ztMETRO. */
        private boolean dot(MotionEvent e, int action, int i) {
            float p = Look.p;
            int at = e.findPointerIndex(dot);
            if (action == MotionEvent.ACTION_CANCEL || at < 0 || (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) && i == at) {
                dot = -1;
                pad = false;
                removeCallbacks(hold);
                invalidate();
            } else if (action == MotionEvent.ACTION_MOVE) {
                float x = e.getX(at), y = e.getY(at) - over;
                if (!pad && Math.hypot(x - downX, y - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) pad();
                if (!pad) return true;
                int dx = Keys.steps(x - lastX, 10 * p, 32), dy = Keys.steps(y - lastY, 18 * p, 16);
                cursor(dx, dy);
                lastX += dx * 10 * p;
                lastY += dy * 18 * p;
            }
            return true;
        }

        private void pad() {
            if (dot < 0 || pad) return;
            pad = true;
            removeCallbacks(hold);
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            invalidate();
        }

        private Keys.Key key(float x, float y) { return Keys.at(keys, x, y - over, Keys.GAP * Look.p, words, typed); }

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
            sound(k);
            type(k);
            if (pressed != k) return; // the keys were laid out anew
            repeated = true;
            postDelayed(repeat, REPEAT_MS);
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(repeat);
            removeCallbacks(hold);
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
            paint.setStyle(Paint.Style.FILL);
            if (pad) {
                paint.setColor(light ? 0xffebebeb : 0xff141414);
                c.drawRect(0, 0, getWidth(), getHeight() - over, paint);
                paint.setColor(light ? 0xff666666 : 0xff8c8c8c);
                words(c, getContext().getString(R.string.keyboard_cursor), 16, getWidth() / 2f, (Keys.GAP * p + 4 * high) / 2);
            }
            // the dot stays small; what takes the finger around it is larger
            float dotX = Keys.dotX(getWidth(), Keys.GAP * p), dotY = Keys.dotY(high, Keys.GAP * p);
            paint.setColor(Look.back);
            c.drawCircle(dotX, dotY, 10 * p, paint);
            paint.setColor(Look.accent);
            c.drawCircle(dotX, dotY, 3.5f * p, paint);
            if (pressed == null || !pressed.single || secret) return;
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
