package com.shieldlock.app.ui;

import android.content.Context;
import android.content.res.Configuration;

import com.shieldlock.app.core.Settings;

/** Design tokens. Dark (default), Light and AMOLED-black palettes plus selectable accents. */
public final class Theme {
    private Theme() {}

    public static final int NAVY = 0xFF070D1D, BLACK = 0xFF05070D, BLUE = 0xFF2563EB, PURPLE = 0xFF7C3AED;
    public static final int RED = 0xFFEF4444, RED_DEEP = 0xFFB91C1C, GREEN = 0xFF22C55E, AMBER = 0xFFF59E0B, WHITE = 0xFFFFFFFF;

    public static final String[] ACCENT_NAMES = {"Blue", "Purple", "Cyan", "Emerald", "Rose"};
    public static final int[] ACCENTS = {BLUE, PURPLE, 0xFF0891B2, 0xFF059669, 0xFFE11D48};
    public static final int[] ACCENTS_2 = {PURPLE, 0xFFDB2777, BLUE, 0xFF0891B2, PURPLE};

    public static int bg, bg2, surface, surface2, stroke, text, textDim, textFaint, accent, accent2, onAccent;
    public static boolean dark;
    public static float density = 3f, textScale = 1f;
    public static boolean reduceMotion;

    public static void apply(Context c) {
        density = c.getResources().getDisplayMetrics().density;
        String mode = Settings.str(c, Settings.THEME, "dark");
        boolean sysDark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        dark = !"light".equals(mode) && !("system".equals(mode) && !sysDark);
        boolean amoled = "amoled".equals(mode);
        if (dark) {
            bg = amoled ? 0xFF000000 : NAVY;
            bg2 = amoled ? 0xFF000000 : BLACK;
            surface = amoled ? 0xFF0B0D12 : 0xFF0E1630;
            surface2 = amoled ? 0xFF14171F : 0xFF16214A;
            stroke = amoled ? 0xFF1F2430 : 0xFF243262;
            text = 0xFFF1F5FF;
            textDim = 0xFFA3B1D6;
            textFaint = 0xFF6B7AA6;
        } else {
            bg = 0xFFF3F5FB;
            bg2 = 0xFFE9EDF7;
            surface = 0xFFFFFFFF;
            surface2 = 0xFFEEF2FA;
            stroke = 0xFFD5DCEC;
            text = 0xFF0B1220;
            textDim = 0xFF4A556E;
            textFaint = 0xFF77819A;
        }
        int ai = Math.max(0, Math.min(ACCENTS.length - 1, Settings.integer(c, Settings.ACCENT, 0)));
        accent = ACCENTS[ai];
        accent2 = ACCENTS_2[ai];
        onAccent = WHITE;
        textScale = Settings.bool(c, Settings.LARGE_TEXT, false) ? 1.18f : 1f;
        reduceMotion = Settings.bool(c, Settings.REDUCE_MOTION, false);
    }

    public static int dp(float v) { return Math.round(v * density); }

    public static int alpha(int color, float a) { return (color & 0x00FFFFFF) | (Math.round(a * 255) << 24); }

    /** Color for an event severity (0 info, 1 warning, 2 critical). */
    public static int severity(int s) { return s >= 2 ? RED : s == 1 ? AMBER : accent; }
}
