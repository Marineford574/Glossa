package com.batchmine.pocket;

import android.view.HapticFeedbackConstants;
import android.view.View;

/** A light tick under the finger, so that you know without looking that it was taken (24 Dec 2026). Follows the phone's own setting for vibrations. */
final class Buzz {
    private Buzz() { }

    static void tick(View v) {
        if (v == null) return;
        try { v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); } catch (RuntimeException ignored) { /* a phone without it */ }
    }
}
