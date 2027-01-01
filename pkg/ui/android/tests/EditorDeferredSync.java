package org.bloodlang.ui;

import android.graphics.Color;
import android.view.KeyEvent;
import android.view.View;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;

// UI-thread checks: run(context) needs no native library; runFocusNav(view) takes an attached,
// laid-out, test-owned BloodView (native library loaded). Returns passed count or throws.
public final class EditorDeferredSync {
    private static final int HEADER = 96, ACTION_AT = 76, DEFERRED = 0x00080000, BG = 0x00100000;
    private int passed;
    private final ArrayList<String> failed = new ArrayList<>();
    private EditorDeferredSync() {}

    public static int run(android.content.Context context) {
        BloodView view = new BloodView(context);
        BloodEditor ed = view.editor;
        EditorDeferredSync t = new EditorDeferredSync();
        view.dispatchKeyEvent(down(KeyEvent.KEYCODE_TAB));
        view.tab(false);
        t.check(view.currentFocusNavSeq() == 0L, "detached Tab stays idle");
        t.check(!ed.sync(null, 1f, null, null), "idle null");
        t.check(ed.sync(deferred(), 1f, null, null), "idle deferred");
        t.check(ed.fieldId() == 0L && ed.getVisibility() == View.GONE, "idle stays hidden");
        byte[] a = state(1L, 5L, "hint", "alpha");
        t.check(!ed.sync(a, 1f, null, null), "apply field A");
        t.check(ed.sync(deferred(), 3f, null, null), "active deferred");
        t.check(view.applyEditorSync(deferred(), null, null, false, 0L), "apply deferred");
        t.check(isAlpha(ed), "deferred preserves field A");
        t.check(!ed.sync(a, 1f, null, null), "echo returns false");
        byte[][] bad = {
            new byte[0], new byte[95], Arrays.copyOf(deferred(), 95), Arrays.copyOf(deferred(), 97),
            Arrays.copyOf(deferred(), 100), withInt(new byte[100], ACTION_AT, DEFERRED | BG),
            withInt(new byte[96], ACTION_AT, BG), withInt(a, 84, 99), withInt(a, 84, -1),
            withInt(a, 92, 5), withInt(a, 92, -1),
        };
        for (int i = 0; i < bad.length; i++) t.check(!ed.sync(bad[i], 1f, null, null), "bad #" + i);
        int badBit = -1;
        for (int bit = 0; bit < HEADER * 8 && badBit < 0; bit++) {
            if (bit == ACTION_AT * 8 + 19) continue; // Only ACTION_DEFERRED (bit 19 at 76) is set.
            byte[] p = deferred();
            p[bit / 8] |= (byte) (1 << (bit % 8));
            if (ed.sync(p, 1f, null, null)) badBit = bit;
        }
        t.check(badBit < 0, "reject extra bit " + badBit);
        t.check(isAlpha(ed), "rejected packets preserve field A");
        t.check(!ed.sync(null, 1f, null, null), "null clear");
        t.check(ed.fieldId() == 0L && ed.getVisibility() == View.GONE
                && "".equals(String.valueOf(ed.getText())), "null hides and clears");
        ed.resetSession();
        t.check(ed.sync(deferred(), 1f, null, null), "post-reset deferred");
        t.check(ed.fieldId() == 0L && ed.getVisibility() == View.GONE, "post-reset stays hidden");
        return t.finish();
    }

    public static int runFocusNav(BloodView view) {
        EditorDeferredSync t = new EditorDeferredSync();
        boolean hosted = view.isAttachedToWindow() && view.isLaidOut();
        t.check(hosted, "view attached and laid out");
        if (!hosted) return t.finish();
        BloodEditor ed = view.editor;
        int kA = KeyEvent.KEYCODE_A, kB = KeyEvent.KEYCODE_B, kC = KeyEvent.KEYCODE_C;
        ArrayList<String> got = new ArrayList<>();
        View.OnKeyListener sink = (v, c, e) -> { got.add(ed.fieldId() + ":" + c); return true; };
        view.setOnKeyListener(sink);
        ed.setOnKeyListener(sink);
        try {
            view.applyEditorSync(state(1L, 1L, "A", "one"), null, null, false, 0L);
            if (!ed.isLaidOut()) {
                int ex = View.MeasureSpec.EXACTLY;
                ed.measure(View.MeasureSpec.makeMeasureSpec(200, ex),
                        View.MeasureSpec.makeMeasureSpec(40, ex));
                ed.layout(0, 0, 200, 40);
            }
            long s1 = tabKey(view, got, kA);
            boolean held = view.applyEditorSync(deferred(), null, null, false, s1);
            t.check(s1 != 0L && held && view.currentFocusNavSeq() == s1 && got.isEmpty()
                    && ed.fieldId() == 1L, "deferred holds key");
            view.dispatchKeyEvent(down(kB));
            view.applyEditorSync(state(1L, 1L, "A", "one"), null, null, false, 0L);
            t.check(view.currentFocusNavSeq() == s1 && got.isEmpty(), "stale seq keeps hold");
            view.applyEditorSync(state(2L, 1L, "B", "two"), null, null, false, s1);
            t.drained(view, got, "settle drains in order", "2:" + kA, "2:" + kB);
            long s2 = tabKey(view, got, kC);
            view.applyEditorSync(deferred(), null, null, false, s2);
            t.check(view.currentFocusNavSeq() == s2 && got.isEmpty(), "deferred before null holds");
            view.applyEditorSync(null, null, null, false, s2);
            t.drained(view, got, "null clear drains", "0:" + kC);
            long s3 = tabKey(view, got, kA);
            boolean bad = view.applyEditorSync(withInt(deferred(), 4, 1), null, null, false, s3);
            t.check(!bad, "bad deferred returns false");
            t.drained(view, got, "bad deferred drains", "0:" + kA);
            long s4 = tabKey(view, got, kA);
            view.applyEditorSync(deferred(), null, null, false, s4);
            view.onWindowFocusChanged(false);
            t.check(view.currentFocusNavSeq() == s4, "focus loss keeps hold");
            view.applyEditorSync(state(3L, 1L, "C", "three"), null, null, false, s4);
            t.drained(view, got, "focus loss drops queued keys");
        } finally {
            ed.setOnKeyListener(null);
            view.setOnKeyListener(null);
        }
        return t.finish();
    }

    private static long tabKey(BloodView v, ArrayList<String> got, int code) {
        got.clear();
        v.dispatchKeyEvent(down(KeyEvent.KEYCODE_TAB));
        long seq = v.currentFocusNavSeq();
        v.dispatchKeyEvent(down(code));
        return seq;
    }
    private static boolean isAlpha(BloodEditor ed) {
        return ed.fieldId() == 1L && ed.getVisibility() == View.VISIBLE
                && "alpha".equals(String.valueOf(ed.getText()))
                && "hint".equals(String.valueOf(ed.getHint()))
                && ed.getSelectionStart() == 5 && ed.getSelectionEnd() == 5;
    }
    private static KeyEvent down(int code) { return new KeyEvent(KeyEvent.ACTION_DOWN, code); }
    private static byte[] deferred() { return withInt(new byte[HEADER], ACTION_AT, DEFERRED); }
    private static byte[] withInt(byte[] src, int off, int val) {
        return ByteBuffer.wrap(src.clone()).order(ByteOrder.LITTLE_ENDIAN).putInt(off, val).array();
    }
    private static byte[] state(long id, long rev, String hint, String value) {
        byte[] h = hint.getBytes(StandardCharsets.UTF_8);
        byte[] v = value.getBytes(StandardCharsets.UTF_8);
        ByteBuffer b = ByteBuffer.allocate(96 + h.length + v.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putLong(id).putLong(rev).putInt(v.length).putInt(v.length);
        for (int i = 0; i < 2; i++) b.putFloat(10).putFloat(20).putFloat(200).putFloat(40);
        b.putFloat(16).putFloat(20).putInt(Color.BLACK).putInt(0).putInt(0).putInt(2);
        return b.putInt(Color.GRAY).putInt(h.length).putInt(0).putInt(0).put(h).put(v).array();
    }
    private void drained(BloodView v, ArrayList<String> got, String label, String... want) {
        check(v.currentFocusNavSeq() == 0L && got.equals(Arrays.asList(want)), label);
    }
    private void check(boolean ok, String label) { if (ok) passed++; else failed.add(label); }
    private int finish() {
        if (failed.isEmpty()) return passed;
        throw new AssertionError(passed + " passed, " + failed.size() + " failed: " + failed);
    }
}
