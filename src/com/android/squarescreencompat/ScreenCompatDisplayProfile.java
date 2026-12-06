/*
 * Copyright (C) 2026 The Android Open Source Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.squarescreencompat;

import android.content.Context;
import android.content.res.Resources;
import android.hardware.display.DisplayManager;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Display;

import androidx.annotation.NonNull;

/**
 * Resolution- and density-independent display profile computed dynamically from the device's
 * primary panel and framework {@code config_squareScreenCompat*} resources.
 *
 * <p>Uses runtime {@link Resources#getIdentifier} lookups with safe defaults so this APK remains
 * 100% source-compatible across Android 14–17 AOSP trees even before framework symbol exports.
 */
public final class ScreenCompatDisplayProfile {

    private static final float DEFAULT_MAX_ASPECT_RATIO = 1.45f;
    private static final int DEFAULT_FOLD_TARGET_SW_DP = 606;
    private static final int DEFAULT_TALL_23_HEIGHT_DP = 720;
    private static final int DEFAULT_TALL_169_HEIGHT_DP = 768;
    private static final String DEFAULT_MINI_PROGRAM_MODE = ScreenCompatConfig.MODE_TALL_2_3;

    private static final float ASPECT_TALL_2_3 = 1.5f;
    private static final float ASPECT_TALL_16_9 = 16f / 9f;

    public final boolean enabled;
    public final boolean eligibleSquareDisplay;
    public final int nativeWidthPx;
    public final int nativeHeightPx;
    public final int nativeDpi;
    public final int nativeSwDp;
    public final String nativeAspectLabel;

    public final int foldDpi;
    public final int foldSwDp;

    public final boolean tall23Available;
    public final int tall23Dpi;
    public final int tall23WidthDp;
    public final int tall23HeightDp;
    public final int tall23Rpx;

    public final int tall169Dpi;
    public final int tall169WidthDp;
    public final int tall169HeightDp;
    public final int tall169Rpx;

    public final String defaultMiniProgramMode;
    public final String[] configuredExemptPackages;

    private ScreenCompatDisplayProfile(
            boolean enabled,
            boolean eligibleSquareDisplay,
            int nativeWidthPx,
            int nativeHeightPx,
            int nativeDpi,
            int nativeSwDp,
            @NonNull String nativeAspectLabel,
            int foldDpi,
            int foldSwDp,
            boolean tall23Available,
            int tall23Dpi,
            int tall23WidthDp,
            int tall23HeightDp,
            int tall23Rpx,
            int tall169Dpi,
            int tall169WidthDp,
            int tall169HeightDp,
            int tall169Rpx,
            @NonNull String defaultMiniProgramMode,
            @NonNull String[] configuredExemptPackages) {
        this.enabled = enabled;
        this.eligibleSquareDisplay = eligibleSquareDisplay;
        this.nativeWidthPx = nativeWidthPx;
        this.nativeHeightPx = nativeHeightPx;
        this.nativeDpi = nativeDpi;
        this.nativeSwDp = nativeSwDp;
        this.nativeAspectLabel = nativeAspectLabel;
        this.foldDpi = foldDpi;
        this.foldSwDp = foldSwDp;
        this.tall23Available = tall23Available;
        this.tall23Dpi = tall23Dpi;
        this.tall23WidthDp = tall23WidthDp;
        this.tall23HeightDp = tall23HeightDp;
        this.tall23Rpx = tall23Rpx;
        this.tall169Dpi = tall169Dpi;
        this.tall169WidthDp = tall169WidthDp;
        this.tall169HeightDp = tall169HeightDp;
        this.tall169Rpx = tall169Rpx;
        this.defaultMiniProgramMode = defaultMiniProgramMode;
        this.configuredExemptPackages = configuredExemptPackages;
    }

    @NonNull
    public static ScreenCompatDisplayProfile from(@NonNull Context context) {
        final Resources sysRes = Resources.getSystem();
        final boolean enabled = getSystemBool(
                sysRes, "config_squareScreenCompatEnabled", true);
        final float maxAspectRatio = Math.max(1.0f, getSystemFloatDimen(
                sysRes, "config_squareScreenCompatMaxAspectRatio", DEFAULT_MAX_ASPECT_RATIO));
        final int foldTargetSwDp = Math.max(600, getSystemInt(
                sysRes, "config_squareScreenCompatFoldTargetSwDp", DEFAULT_FOLD_TARGET_SW_DP));
        final int targetTall23HeightDp = Math.max(480, getSystemInt(
                sysRes, "config_squareScreenCompatTall23HeightDp", DEFAULT_TALL_23_HEIGHT_DP));
        final int targetTall169HeightDp = Math.max(480, getSystemInt(
                sysRes, "config_squareScreenCompatTall169HeightDp", DEFAULT_TALL_169_HEIGHT_DP));
        final String defaultMpMode = ScreenCompatConfig.normalizeMode(
                getSystemString(sysRes, "config_squareScreenCompatDefaultMiniProgramMode",
                        DEFAULT_MINI_PROGRAM_MODE),
                DEFAULT_MINI_PROGRAM_MODE);
        final String[] exemptPackages = getSystemStringArray(
                sysRes, "config_squareScreenCompatExemptPackages");

        int widthPx = 1440;
        int heightPx = 1440;
        int baseDpi = DisplayMetrics.DENSITY_DEVICE_STABLE;

        final DisplayManager dm = context.getSystemService(DisplayManager.class);
        final Display display = dm != null ? dm.getDisplay(Display.DEFAULT_DISPLAY) : null;
        if (display != null) {
            final DisplayMetrics realMetrics = new DisplayMetrics();
            display.getRealMetrics(realMetrics);
            if (realMetrics.widthPixels > 0 && realMetrics.heightPixels > 0) {
                widthPx = realMetrics.widthPixels;
                heightPx = realMetrics.heightPixels;
            }
            if (realMetrics.densityDpi > 0) {
                baseDpi = realMetrics.densityDpi;
            }
        } else {
            final DisplayMetrics dmFallback = context.getResources().getDisplayMetrics();
            if (dmFallback.widthPixels > 0 && dmFallback.heightPixels > 0) {
                widthPx = dmFallback.widthPixels;
                heightPx = dmFallback.heightPixels;
            }
            if (dmFallback.densityDpi > 0) {
                baseDpi = dmFallback.densityDpi;
            }
        }

        final int shortSidePx = Math.min(widthPx, heightPx);
        final int longSidePx = Math.max(widthPx, heightPx);
        final float physicalRatio = longSidePx / (float) Math.max(1, shortSidePx);
        final boolean eligible = enabled && physicalRatio <= maxAspectRatio;

        final float baseDensity = baseDpi * DisplayMetrics.DENSITY_DEFAULT_SCALE;
        final int nativeSwDp = Math.max(1, (int) (shortSidePx / baseDensity + 0.5f));
        final String aspectLabel = formatAspectLabel(widthPx, heightPx);

        final int foldDpi = clampDpi(Math.min(baseDpi, (int) Math.floor(
                (shortSidePx * (double) DisplayMetrics.DENSITY_DEFAULT) / foldTargetSwDp)));
        final float foldDensity = foldDpi * DisplayMetrics.DENSITY_DEFAULT_SCALE;
        final int foldSwDp = Math.max(1, (int) (shortSidePx / foldDensity + 0.5f));

        final boolean tall23Available = (heightPx / (float) Math.max(1, widthPx)) < 1.46f;
        final int tall23Dpi = clampDpi(Math.min(baseDpi, Math.round(
                (heightPx * (float) DisplayMetrics.DENSITY_DEFAULT) / targetTall23HeightDp)));
        final float tall23Density = tall23Dpi * DisplayMetrics.DENSITY_DEFAULT_SCALE;
        final int tall23WidthPx = Math.min(widthPx, Math.round(heightPx / ASPECT_TALL_2_3));
        final int tall23WidthDp = Math.max(1, (int) (tall23WidthPx / tall23Density + 0.5f));
        final int tall23HeightDp = Math.max(1, (int) (heightPx / tall23Density + 0.5f));
        final int tall23Rpx = Math.round(750f * tall23HeightDp / tall23WidthDp);

        final int tall169Dpi = clampDpi(Math.min(baseDpi, Math.round(
                (heightPx * (float) DisplayMetrics.DENSITY_DEFAULT) / targetTall169HeightDp)));
        final float tall169Density = tall169Dpi * DisplayMetrics.DENSITY_DEFAULT_SCALE;
        final int tall169WidthPx = Math.min(widthPx, Math.round(heightPx / ASPECT_TALL_16_9));
        final int tall169WidthDp = Math.max(1, (int) (tall169WidthPx / tall169Density + 0.5f));
        final int tall169HeightDp = Math.max(1, (int) (heightPx / tall169Density + 0.5f));
        final int tall169Rpx = Math.round(750f * tall169HeightDp / tall169WidthDp);

        return new ScreenCompatDisplayProfile(
                enabled,
                eligible,
                widthPx,
                heightPx,
                baseDpi,
                nativeSwDp,
                aspectLabel,
                foldDpi,
                foldSwDp,
                tall23Available,
                tall23Dpi,
                tall23WidthDp,
                tall23HeightDp,
                tall23Rpx,
                tall169Dpi,
                tall169WidthDp,
                tall169HeightDp,
                tall169Rpx,
                defaultMpMode,
                exemptPackages);
    }

    private static int clampDpi(int dpi) {
        return Math.max(DisplayMetrics.DENSITY_LOW,
                Math.min(DisplayMetrics.DENSITY_XXXHIGH, dpi));
    }

    @NonNull
    private static String formatAspectLabel(int w, int h) {
        if (w <= 0 || h <= 0) {
            return "1:1";
        }
        final float ratio = w / (float) h;
        if (Math.abs(ratio - 1.0f) < 0.04f) {
            return "1:1";
        }
        final int[][] commonRatios = new int[][] {
                { 5, 6 }, { 6, 5 },
                { 4, 5 }, { 5, 4 },
                { 3, 4 }, { 4, 3 },
                { 5, 7 }, { 7, 5 },
                { 2, 3 }, { 3, 2 },
        };
        for (int[] pair : commonRatios) {
            final float candidate = pair[0] / (float) pair[1];
            if (Math.abs(ratio - candidate) < 0.03f) {
                return pair[0] + ":" + pair[1];
            }
        }
        final int divisor = gcd(w, h);
        final int rw = w / divisor;
        final int rh = h / divisor;
        if (rw <= 20 && rh <= 20) {
            return rw + ":" + rh;
        }
        return String.format(java.util.Locale.US, "%.2f:1", ratio);
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            final int t = a % b;
            a = b;
            b = t;
        }
        return Math.max(1, a);
    }

    private static boolean getSystemBool(@NonNull Resources res, @NonNull String name,
            boolean fallback) {
        final int id = res.getIdentifier(name, "bool", "android");
        if (id == 0) {
            return fallback;
        }
        try {
            return res.getBoolean(id);
        } catch (Resources.NotFoundException e) {
            return fallback;
        }
    }

    private static int getSystemInt(@NonNull Resources res, @NonNull String name, int fallback) {
        final int id = res.getIdentifier(name, "integer", "android");
        if (id == 0) {
            return fallback;
        }
        try {
            return res.getInteger(id);
        } catch (Resources.NotFoundException e) {
            return fallback;
        }
    }

    private static float getSystemFloatDimen(@NonNull Resources res, @NonNull String name,
            float fallback) {
        final int id = res.getIdentifier(name, "dimen", "android");
        if (id == 0) {
            return fallback;
        }
        try {
            final TypedValue tv = new TypedValue();
            res.getValue(id, tv, true);
            if (tv.type == TypedValue.TYPE_FLOAT) {
                return tv.getFloat();
            }
        } catch (Resources.NotFoundException ignored) {
        }
        return fallback;
    }

    @NonNull
    private static String getSystemString(@NonNull Resources res, @NonNull String name,
            @NonNull String fallback) {
        final int id = res.getIdentifier(name, "string", "android");
        if (id == 0) {
            return fallback;
        }
        try {
            final String val = res.getString(id);
            return val != null ? val : fallback;
        } catch (Resources.NotFoundException e) {
            return fallback;
        }
    }

    @NonNull
    private static String[] getSystemStringArray(@NonNull Resources res, @NonNull String name) {
        final int id = res.getIdentifier(name, "array", "android");
        if (id == 0) {
            return new String[0];
        }
        try {
            final String[] arr = res.getStringArray(id);
            return arr != null ? arr : new String[0];
        } catch (Resources.NotFoundException e) {
            return new String[0];
        }
    }
}
