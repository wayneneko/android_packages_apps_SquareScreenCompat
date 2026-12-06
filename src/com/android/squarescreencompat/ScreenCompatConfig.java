/*
 * Copyright (C) 2026 The Android Open Source Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.squarescreencompat;

import static android.app.WindowConfiguration.ACTIVITY_TYPE_STANDARD;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.ArraySet;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Device-agnostic Settings.Secure persistence, dynamic launcher/IME exemption discovery,
 * foreground task inspection (Android 14–17 AOSP compatible), and mode picker adapter for
 * Square Screen Compatibility.
 */
public final class ScreenCompatConfig {

    public static final String SECURE_KEY_PACKAGES = "square_screen_compat_packages";
    public static final String SECURE_KEY_MINI_PROGRAM = "square_screen_compat_wechat_mp";

    // Transparent read fallbacks for legacy P26 keys.
    public static final String LEGACY_SECURE_KEY_PACKAGES = "p26_screen_compat_packages";
    public static final String LEGACY_SECURE_KEY_MINI_PROGRAM = "p26_screen_compat_wechat_mp";

    public static final String MODE_DEFAULT = "default";
    public static final String MODE_FOLD_600 = "fold_600";
    public static final String MODE_TALL_2_3 = "tall_2_3";
    public static final String MODE_TALL_16_9 = "tall_16_9";

    public static final String WECHAT_PACKAGE = "com.tencent.mm";
    private static final String WECHAT_APPBRAND_CLASS_PREFIX = "com.tencent.mm.plugin.appbrand.";

    private static final Set<String> CORE_EXEMPT_PACKAGES;
    static {
        final ArraySet<String> set = new ArraySet<>();
        set.add("android");
        set.add("com.android.systemui");
        set.add("com.android.settings");
        set.add("com.android.squarescreencompat");
        set.add("org.lineageos.settings.device");
        CORE_EXEMPT_PACKAGES = Collections.unmodifiableSet(set);
    }

    private ScreenCompatConfig() {}

    @NonNull
    public static Set<String> resolveExemptPackages(@NonNull Context context,
            @NonNull ScreenCompatDisplayProfile profile) {
        final ArraySet<String> exempt = new ArraySet<>(CORE_EXEMPT_PACKAGES);
        for (String extra : profile.configuredExemptPackages) {
            if (!TextUtils.isEmpty(extra)) {
                exempt.add(extra.trim());
            }
        }

        // Dynamically exempt all installed Home launchers (e.g. Launcher3, BB10Launcher, etc.).
        final PackageManager pm = context.getPackageManager();
        final Intent homeIntent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        final List<ResolveInfo> homes = pm.queryIntentActivities(homeIntent, 0);
        if (homes != null) {
            for (ResolveInfo ri : homes) {
                if (ri != null && ri.activityInfo != null
                        && !TextUtils.isEmpty(ri.activityInfo.packageName)) {
                    exempt.add(ri.activityInfo.packageName);
                }
            }
        }

        // Dynamically exempt all installed Input Methods (IMEs).
        final InputMethodManager imm = context.getSystemService(InputMethodManager.class);
        if (imm != null) {
            final List<InputMethodInfo> imes = imm.getInputMethodList();
            if (imes != null) {
                for (InputMethodInfo imi : imes) {
                    if (imi != null && !TextUtils.isEmpty(imi.getPackageName())) {
                        exempt.add(imi.getPackageName());
                    }
                }
            }
        }
        return exempt;
    }

    @NonNull
    public static String[] getAppModes(@NonNull ScreenCompatDisplayProfile profile) {
        if (profile.tall23Available) {
            return new String[] {
                    MODE_DEFAULT,
                    MODE_FOLD_600,
                    MODE_TALL_2_3,
                    MODE_TALL_16_9,
            };
        }
        return new String[] {
                MODE_DEFAULT,
                MODE_FOLD_600,
                MODE_TALL_16_9,
        };
    }

    @NonNull
    public static String[] getMiniProgramModes(@NonNull ScreenCompatDisplayProfile profile) {
        if (profile.tall23Available) {
            return new String[] {
                    MODE_DEFAULT,
                    MODE_TALL_2_3,
                    MODE_TALL_16_9,
            };
        }
        return new String[] {
                MODE_DEFAULT,
                MODE_TALL_16_9,
        };
    }

    @NonNull
    public static String getWechatMiniProgramMode(@NonNull Context context,
            @NonNull ScreenCompatDisplayProfile profile) {
        final ContentResolver resolver = context.getContentResolver();
        final int userId = UserHandle.myUserId();
        String raw = Settings.Secure.getStringForUser(resolver, SECURE_KEY_MINI_PROGRAM, userId);
        if (raw == null) {
            raw = Settings.Secure.getStringForUser(
                    resolver, LEGACY_SECURE_KEY_MINI_PROGRAM, userId);
        }
        if (TextUtils.isEmpty(raw)) {
            return profile.defaultMiniProgramMode;
        }
        return normalizeMode(raw, profile.defaultMiniProgramMode);
    }

    public static void setWechatMiniProgramMode(@NonNull Context context,
            @NonNull ScreenCompatDisplayProfile profile, @NonNull String mode) {
        final String normalized = normalizeMode(mode, profile.defaultMiniProgramMode);
        Settings.Secure.putStringForUser(
                context.getContentResolver(), SECURE_KEY_MINI_PROGRAM, normalized,
                UserHandle.myUserId());
    }

    @Nullable
    private static String readRawPackagesSpec(@NonNull ContentResolver resolver) {
        final int userId = UserHandle.myUserId();
        final String primary = Settings.Secure.getStringForUser(
                resolver, SECURE_KEY_PACKAGES, userId);
        if (primary != null) {
            return primary;
        }
        return Settings.Secure.getStringForUser(resolver, LEGACY_SECURE_KEY_PACKAGES, userId);
    }

    @NonNull
    public static Map<String, String> getPackageModes(@NonNull Context context,
            @NonNull Set<String> exemptPackages) {
        final String raw = readRawPackagesSpec(context.getContentResolver());
        final LinkedHashMap<String, String> map = new LinkedHashMap<>();
        if (TextUtils.isEmpty(raw)) {
            return map;
        }
        final String[] entries = raw.split(";");
        for (String entry : entries) {
            final String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            final int eq = trimmed.indexOf('=');
            if (eq <= 0 || eq >= trimmed.length() - 1) {
                continue;
            }
            final String target = trimmed.substring(0, eq).trim();
            if (target.indexOf('/') >= 0) {
                // Component-prefix rules (pkg/classPrefix=mode) are preserved untouched.
                continue;
            }
            final String mode = normalizeMode(trimmed.substring(eq + 1).trim(), MODE_DEFAULT);
            if (!exemptPackages.contains(target) && !MODE_DEFAULT.equals(mode)) {
                map.put(target, mode);
            }
        }
        return map;
    }

    @NonNull
    public static String getPackageMode(@NonNull Context context,
            @NonNull Set<String> exemptPackages, @NonNull String packageName) {
        return getPackageModes(context, exemptPackages).getOrDefault(packageName, MODE_DEFAULT);
    }

    public static void setPackageMode(@NonNull Context context,
            @NonNull Set<String> exemptPackages, @NonNull String packageName,
            @NonNull String mode) {
        if (exemptPackages.contains(packageName)) {
            return;
        }
        final ContentResolver resolver = context.getContentResolver();
        final String raw = readRawPackagesSpec(resolver);
        final Map<String, String> pkgMap = getPackageModes(context, exemptPackages);
        final List<String> preservedComponentEntries = extractComponentEntries(raw);

        final String normalized = normalizeMode(mode, MODE_DEFAULT);
        if (MODE_DEFAULT.equals(normalized)) {
            pkgMap.remove(packageName);
        } else {
            pkgMap.put(packageName, normalized);
        }

        final StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : pkgMap.entrySet()) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        for (String compEntry : preservedComponentEntries) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append(compEntry);
        }
        Settings.Secure.putStringForUser(
                resolver, SECURE_KEY_PACKAGES, sb.toString(), UserHandle.myUserId());
    }

    @NonNull
    private static List<String> extractComponentEntries(@Nullable String raw) {
        if (TextUtils.isEmpty(raw)) {
            return Collections.emptyList();
        }
        final List<String> list = new ArrayList<>();
        for (String entry : raw.split(";")) {
            final String trimmed = entry.trim();
            final int eq = trimmed.indexOf('=');
            if (eq > 0 && trimmed.substring(0, eq).indexOf('/') > 0) {
                list.add(trimmed);
            }
        }
        return list;
    }

    @NonNull
    public static String normalizeMode(@Nullable String raw, @NonNull String fallback) {
        if (raw == null) {
            return fallback;
        }
        switch (raw.trim()) {
            case MODE_DEFAULT:
                return MODE_DEFAULT;
            case MODE_FOLD_600:
                return MODE_FOLD_600;
            case MODE_TALL_2_3:
                return MODE_TALL_2_3;
            case MODE_TALL_16_9:
                return MODE_TALL_16_9;
            default:
                return fallback;
        }
    }

    @NonNull
    public static String getModeTitle(@NonNull Context context,
            @NonNull ScreenCompatDisplayProfile profile, @NonNull String mode) {
        switch (mode) {
            case MODE_FOLD_600:
                return context.getString(R.string.screen_compat_mode_fold_600_title,
                        profile.nativeAspectLabel, profile.foldSwDp);
            case MODE_TALL_2_3:
                return context.getString(R.string.screen_compat_mode_tall_2_3_title,
                        profile.tall23WidthDp, profile.tall23HeightDp);
            case MODE_TALL_16_9:
                return context.getString(R.string.screen_compat_mode_tall_16_9_title,
                        profile.tall169WidthDp, profile.tall169HeightDp);
            case MODE_DEFAULT:
            default:
                return context.getString(R.string.screen_compat_mode_default_title,
                        profile.nativeAspectLabel, profile.nativeSwDp);
        }
    }

    @NonNull
    public static String getModeDescription(@NonNull Context context,
            @NonNull ScreenCompatDisplayProfile profile, @NonNull String mode) {
        switch (mode) {
            case MODE_FOLD_600:
                return context.getString(R.string.screen_compat_mode_fold_600_desc,
                        profile.foldDpi);
            case MODE_TALL_2_3:
                return context.getString(R.string.screen_compat_mode_tall_2_3_desc,
                        profile.tall23Rpx);
            case MODE_TALL_16_9:
                return context.getString(R.string.screen_compat_mode_tall_16_9_desc,
                        profile.tall169Rpx);
            case MODE_DEFAULT:
            default:
                return context.getString(R.string.screen_compat_mode_default_desc,
                        profile.nativeWidthPx, profile.nativeHeightPx, profile.nativeDpi);
        }
    }

    @NonNull
    public static String getModeShortLabel(@NonNull Context context,
            @NonNull ScreenCompatDisplayProfile profile, @NonNull String mode) {
        switch (mode) {
            case MODE_FOLD_600:
                return context.getString(R.string.screen_compat_short_fold_600, profile.foldSwDp);
            case MODE_TALL_2_3:
                return context.getString(R.string.screen_compat_short_tall_2_3);
            case MODE_TALL_16_9:
                return context.getString(R.string.screen_compat_short_tall_16_9);
            case MODE_DEFAULT:
            default:
                return context.getString(R.string.screen_compat_short_default,
                        profile.nativeAspectLabel);
        }
    }

    public static final class ForegroundTarget {
        public final String packageName;
        public final String displayLabel;
        public final boolean isWechatMiniProgram;

        ForegroundTarget(@NonNull String packageName, @NonNull String displayLabel,
                boolean isWechatMiniProgram) {
            this.packageName = packageName;
            this.displayLabel = displayLabel;
            this.isWechatMiniProgram = isWechatMiniProgram;
        }
    }

    /**
     * Resolves the topmost visible standard-type task on {@link Display#DEFAULT_DISPLAY} using the
     * stable SDK {@link ActivityManager#getRunningTasks(int)} API (with {@code REAL_GET_TASKS}),
     * avoiding internal {@code IActivityTaskManager} AIDL signature differences across Android 14
     * through Android 17.
     */
    @Nullable
    @SuppressWarnings("deprecation")
    public static ForegroundTarget resolveForegroundTarget(@NonNull Context context,
            @NonNull Set<String> exemptPackages) {
        final ActivityManager am = context.getSystemService(ActivityManager.class);
        if (am == null) {
            return null;
        }
        final List<ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(8);
        if (tasks == null) {
            return null;
        }
        final PackageManager pm = context.getPackageManager();
        for (ActivityManager.RunningTaskInfo task : tasks) {
            if (task == null || !task.isVisible || task.displayId != Display.DEFAULT_DISPLAY) {
                continue;
            }
            if (task.configuration.windowConfiguration.getActivityType()
                    != ACTIVITY_TYPE_STANDARD) {
                continue;
            }
            final ComponentName top = task.topActivity != null
                    ? task.topActivity : task.baseActivity;
            if (top == null) {
                continue;
            }
            final String pkg = top.getPackageName();
            if (exemptPackages.contains(pkg)) {
                continue;
            }
            final boolean isWechatMp = WECHAT_PACKAGE.equals(pkg)
                    && (top.getClassName().startsWith(WECHAT_APPBRAND_CLASS_PREFIX)
                            || (task.baseActivity != null
                                    && task.baseActivity.getClassName()
                                            .startsWith(WECHAT_APPBRAND_CLASS_PREFIX)));
            if (isWechatMp) {
                return new ForegroundTarget(
                        WECHAT_PACKAGE,
                        context.getString(R.string.screen_compat_wechat_mp_dialog_title),
                        true);
            }
            String label = pkg;
            try {
                final ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                final CharSequence cs = pm.getApplicationLabel(ai);
                if (!TextUtils.isEmpty(cs)) {
                    label = cs.toString();
                }
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            return new ForegroundTarget(pkg, label, false);
        }
        return null;
    }

    @NonNull
    public static ArrayAdapter<String> createModeListAdapter(@NonNull Context themedContext,
            @NonNull ScreenCompatDisplayProfile profile, @NonNull String[] modes,
            @NonNull String currentMode) {
        return new ArrayAdapter<String>(themedContext, 0, modes) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView,
                    @NonNull ViewGroup parent) {
                final RowHolder holder;
                if (convertView == null) {
                    holder = createModeRow(themedContext);
                    convertView = holder.root;
                    convertView.setTag(holder);
                } else {
                    holder = (RowHolder) convertView.getTag();
                }
                final String mode = modes[position];
                holder.titleView.setText(getModeTitle(themedContext, profile, mode));
                holder.summaryView.setText(getModeDescription(themedContext, profile, mode));
                holder.radioButton.setChecked(mode.equals(currentMode));
                return convertView;
            }
        };
    }

    private static final class RowHolder {
        final LinearLayout root;
        final TextView titleView;
        final TextView summaryView;
        final RadioButton radioButton;

        RowHolder(LinearLayout root, TextView titleView, TextView summaryView,
                RadioButton radioButton) {
            this.root = root;
            this.titleView = titleView;
            this.summaryView = summaryView;
            this.radioButton = radioButton;
        }
    }

    @NonNull
    private static RowHolder createModeRow(@NonNull Context context) {
        final float density = context.getResources().getDisplayMetrics().density;
        final int padH = Math.round(24f * density);
        final int padV = Math.round(12f * density);
        final int gap = Math.round(16f * density);
        final int summaryTopGap = Math.round(4f * density);

        final LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPaddingRelative(padH, padV, padH, padV);

        final TypedValue selectableBg = new TypedValue();
        if (context.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, selectableBg, true)) {
            root.setBackgroundResource(selectableBg.resourceId);
        }

        final LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.setMarginEnd(gap);

        final TextView titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        final TypedValue primaryColor = new TypedValue();
        if (context.getTheme().resolveAttribute(
                android.R.attr.textColorPrimary, primaryColor, true)) {
            titleView.setTextColor(primaryColor.resourceId != 0
                    ? context.getColor(primaryColor.resourceId) : primaryColor.data);
        }
        textCol.addView(titleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView summaryView = new TextView(context);
        summaryView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        final TypedValue secondaryColor = new TypedValue();
        if (context.getTheme().resolveAttribute(
                android.R.attr.textColorSecondary, secondaryColor, true)) {
            summaryView.setTextColor(secondaryColor.resourceId != 0
                    ? context.getColor(secondaryColor.resourceId) : secondaryColor.data);
        }
        final LinearLayout.LayoutParams summaryLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        summaryLp.topMargin = summaryTopGap;
        textCol.addView(summaryView, summaryLp);

        root.addView(textCol, textLp);

        final RadioButton radio = new RadioButton(context);
        radio.setClickable(false);
        radio.setFocusable(false);
        root.addView(radio, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return new RowHolder(root, titleView, summaryView, radio);
    }
}
