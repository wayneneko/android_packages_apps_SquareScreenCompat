/*
 * Copyright (C) 2026 The Android Open Source Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.squarescreencompat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.ContentObserver;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.SearchView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.MenuProvider;
import androidx.lifecycle.Lifecycle;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pure AndroidX {@link PreferenceFragmentCompat} settings screen compatible across Android 14–17
 * AOSP without requiring Android 15+ {@code SettingsBasePreferenceFragment}.
 */
public class ScreenCompatSettingsFragment extends PreferenceFragmentCompat {

    private static final String KEY_WECHAT_MP = "screen_compat_wechat_mp";
    private static final String KEY_APPS_CATEGORY = "screen_compat_apps_category";
    private static final int MENU_SEARCH_ID = 1001;

    private static final class AppEntry {
        final String packageName;
        final String label;
        final Drawable icon;

        AppEntry(@NonNull String packageName, @NonNull String label, @Nullable Drawable icon) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
        }
    }

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mLoadExecutor = Executors.newSingleThreadExecutor();
    private final List<AppEntry> mAllApps = new ArrayList<>();

    private ScreenCompatDisplayProfile mDisplayProfile;
    private Set<String> mExemptPackages = Collections.emptySet();
    private Preference mWechatMpPref;
    private PreferenceCategory mAppsCategory;
    private AlertDialog mActiveDialog;
    private String mSearchQuery = "";
    private boolean mPackageReceiverRegistered;

    private final ContentObserver mSettingsObserver = new ContentObserver(mHandler) {
        @Override
        public void onChange(boolean selfChange) {
            refreshUi();
        }
    };

    private final BroadcastReceiver mPackageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadAppsAsync();
        }
    };

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        final Context context = requireContext();
        mDisplayProfile = ScreenCompatDisplayProfile.from(context);
        mExemptPackages = ScreenCompatConfig.resolveExemptPackages(context, mDisplayProfile);

        setPreferencesFromResource(R.xml.screen_compat_panel, rootKey);

        mWechatMpPref = findPreference(KEY_WECHAT_MP);
        mAppsCategory = findPreference(KEY_APPS_CATEGORY);

        if (mWechatMpPref != null) {
            mWechatMpPref.setOnPreferenceClickListener(pref -> {
                showWechatMiniProgramDialog();
                return true;
            });
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        view.setFilterTouchesWhenObscured(true);
        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
                final MenuItem searchItem = menu.add(
                        Menu.NONE, MENU_SEARCH_ID, Menu.NONE, R.string.screen_compat_search_hint);
                searchItem.setIcon(android.R.drawable.ic_menu_search);
                searchItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS
                        | MenuItem.SHOW_AS_ACTION_COLLAPSE_ACTION_VIEW);
                final SearchView searchView = new SearchView(requireContext());
                searchView.setQueryHint(getString(R.string.screen_compat_search_hint));
                searchView.setMaxWidth(Integer.MAX_VALUE);
                searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                    @Override
                    public boolean onQueryTextSubmit(String query) {
                        mSearchQuery = query != null ? query.trim() : "";
                        rebuildAppPreferences();
                        return true;
                    }

                    @Override
                    public boolean onQueryTextChange(String newText) {
                        mSearchQuery = newText != null ? newText.trim() : "";
                        rebuildAppPreferences();
                        return true;
                    }
                });
                searchItem.setActionView(searchView);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
                return false;
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
    }

    @Override
    public void onStart() {
        super.onStart();
        final Context context = getContext();
        if (context != null) {
            mDisplayProfile = ScreenCompatDisplayProfile.from(context);
            mExemptPackages = ScreenCompatConfig.resolveExemptPackages(context, mDisplayProfile);

            final String[] keys = new String[] {
                    ScreenCompatConfig.SECURE_KEY_PACKAGES,
                    ScreenCompatConfig.SECURE_KEY_MINI_PROGRAM,
                    ScreenCompatConfig.LEGACY_SECURE_KEY_PACKAGES,
                    ScreenCompatConfig.LEGACY_SECURE_KEY_MINI_PROGRAM,
            };
            for (String key : keys) {
                context.getContentResolver().registerContentObserver(
                        Settings.Secure.getUriFor(key), false, mSettingsObserver);
            }

            if (!mPackageReceiverRegistered) {
                final IntentFilter filter = new IntentFilter();
                filter.addAction(Intent.ACTION_PACKAGE_ADDED);
                filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
                filter.addDataScheme("package");
                context.registerReceiver(mPackageReceiver, filter, Context.RECEIVER_EXPORTED);
                mPackageReceiverRegistered = true;
            }
        }
        refreshWechatMpSummary();
        loadAppsAsync();
    }

    @Override
    public void onStop() {
        final Context context = getContext();
        if (context != null) {
            context.getContentResolver().unregisterContentObserver(mSettingsObserver);
            if (mPackageReceiverRegistered) {
                context.unregisterReceiver(mPackageReceiver);
                mPackageReceiverRegistered = false;
            }
        }
        if (mActiveDialog != null) {
            mActiveDialog.dismiss();
            mActiveDialog = null;
        }
        super.onStop();
    }

    @Override
    public void onDestroy() {
        mLoadExecutor.shutdownNow();
        super.onDestroy();
    }

    private void loadAppsAsync() {
        final Context context = getContext();
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        final ScreenCompatDisplayProfile profileSnapshot = mDisplayProfile;
        mLoadExecutor.execute(() -> {
            final Set<String> exempt = ScreenCompatConfig.resolveExemptPackages(
                    appContext, profileSnapshot);
            final PackageManager pm = appContext.getPackageManager();
            final Intent launchIntent = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER);
            final List<ResolveInfo> resolved = pm.queryIntentActivities(launchIntent, 0);
            final LinkedHashMap<String, AppEntry> map = new LinkedHashMap<>();
            if (resolved != null) {
                for (ResolveInfo ri : resolved) {
                    if (ri == null || ri.activityInfo == null) {
                        continue;
                    }
                    final String pkg = ri.activityInfo.packageName;
                    if (exempt.contains(pkg) || map.containsKey(pkg)) {
                        continue;
                    }
                    final ApplicationInfo ai = ri.activityInfo.applicationInfo;
                    final CharSequence rawLabel = ai != null ? pm.getApplicationLabel(ai) : null;
                    final String label = !TextUtils.isEmpty(rawLabel) ? rawLabel.toString() : pkg;
                    final Drawable icon = ai != null ? pm.getApplicationIcon(ai) : null;
                    map.put(pkg, new AppEntry(pkg, label, icon));
                }
            }

            // Include launcher apps installed in managed profiles (Work Profile, Clone Profile).
            final UserManager um = appContext.getSystemService(UserManager.class);
            final LauncherApps launcherApps = appContext.getSystemService(LauncherApps.class);
            if (um != null && launcherApps != null) {
                for (UserHandle profile : um.getUserProfiles()) {
                    try {
                        final List<LauncherActivityInfo> profileActivities =
                                launcherApps.getActivityList(null, profile);
                        if (profileActivities == null) {
                            continue;
                        }
                        for (LauncherActivityInfo lai : profileActivities) {
                            if (lai == null || lai.getApplicationInfo() == null) {
                                continue;
                            }
                            final String pkg = lai.getApplicationInfo().packageName;
                            if (TextUtils.isEmpty(pkg)
                                    || exempt.contains(pkg)
                                    || map.containsKey(pkg)) {
                                continue;
                            }
                            final CharSequence rawLabel = lai.getLabel();
                            final String label = !TextUtils.isEmpty(rawLabel)
                                    ? rawLabel.toString() : pkg;
                            final Drawable icon = lai.getIcon(0);
                            map.put(pkg, new AppEntry(pkg, label, icon));
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
            }

            // Also surface any non-launcher package that currently has a non-default override
            // (e.g. set via Quick Settings tile or adb) so it can always be inspected and reset.
            final Map<String, String> configured = ScreenCompatConfig.getPackageModes(
                    appContext, exempt);
            for (String pkg : configured.keySet()) {
                if (exempt.contains(pkg) || map.containsKey(pkg)) {
                    continue;
                }
                Drawable icon = null;
                try {
                    final ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    icon = pm.getApplicationIcon(ai);
                } catch (PackageManager.NameNotFoundException ignored) {
                    if (um != null && launcherApps != null) {
                        for (UserHandle profile : um.getUserProfiles()) {
                            try {
                                final ApplicationInfo ai =
                                        launcherApps.getApplicationInfo(pkg, 0, profile);
                                if (ai != null) {
                                    icon = pm.getApplicationIcon(ai);
                                    break;
                                }
                            } catch (PackageManager.NameNotFoundException
                                    | RuntimeException ignoredProfile) {
                            }
                        }
                    }
                }
                final String label = ScreenCompatConfig.resolvePackageLabelAcrossProfiles(
                        appContext, pm, pkg);
                map.put(pkg, new AppEntry(pkg, label, icon));
            }
            final List<AppEntry> loaded = new ArrayList<>(map.values());
            mHandler.post(() -> {
                if (!isAdded()) {
                    return;
                }
                mExemptPackages = exempt;
                mAllApps.clear();
                mAllApps.addAll(loaded);
                rebuildAppPreferences();
            });
        });
    }

    private void refreshUi() {
        refreshWechatMpSummary();
        rebuildAppPreferences();
    }

    private void refreshWechatMpSummary() {
        final Context context = getContext();
        if (context == null || mWechatMpPref == null || mDisplayProfile == null) {
            return;
        }
        if (!mDisplayProfile.eligibleSquareDisplay) {
            mWechatMpPref.setEnabled(false);
            mWechatMpPref.setSummary(R.string.screen_compat_tile_unsupported_display);
            return;
        }
        mWechatMpPref.setEnabled(true);
        final String mode = ScreenCompatConfig.getWechatMiniProgramMode(context, mDisplayProfile);
        final String shortLabel = ScreenCompatConfig.getModeShortLabel(
                context, mDisplayProfile, mode);
        mWechatMpPref.setSummary(context.getString(
                R.string.screen_compat_wechat_mp_summary_format, shortLabel));
    }

    private void rebuildAppPreferences() {
        final Context context = getContext();
        if (context == null || mAppsCategory == null || mDisplayProfile == null) {
            return;
        }
        mAppsCategory.setEnabled(mDisplayProfile.eligibleSquareDisplay);
        final Map<String, String> configuredModes = ScreenCompatConfig.getPackageModes(
                context, mExemptPackages);
        final String queryLower = mSearchQuery.toLowerCase(Locale.ROOT);
        final List<AppEntry> filtered = new ArrayList<>();
        for (AppEntry app : mAllApps) {
            if (!queryLower.isEmpty()
                    && !app.label.toLowerCase(Locale.ROOT).contains(queryLower)
                    && !app.packageName.toLowerCase(Locale.ROOT).contains(queryLower)) {
                continue;
            }
            filtered.add(app);
        }

        final Collator collator = Collator.getInstance();
        filtered.sort((a, b) -> {
            final boolean aCustom = configuredModes.containsKey(a.packageName);
            final boolean bCustom = configuredModes.containsKey(b.packageName);
            if (aCustom != bCustom) {
                return aCustom ? -1 : 1;
            }
            final int cmp = collator.compare(a.label, b.label);
            return cmp != 0 ? cmp : a.packageName.compareTo(b.packageName);
        });

        mAppsCategory.removeAll();
        for (AppEntry app : filtered) {
            final Preference pref = new Preference(context);
            pref.setKey("compat_pkg_" + app.packageName);
            pref.setPersistent(false);
            pref.setTitle(app.label);
            if (app.icon != null) {
                pref.setIcon(app.icon);
            }
            final String mode = configuredModes.getOrDefault(
                    app.packageName, ScreenCompatConfig.MODE_DEFAULT);
            pref.setSummary(ScreenCompatConfig.getModeTitle(context, mDisplayProfile, mode));
            pref.setOnPreferenceClickListener(p -> {
                showAppModeDialog(app);
                return true;
            });
            mAppsCategory.addPreference(pref);
        }
    }

    private void showWechatMiniProgramDialog() {
        final Context context = getContext();
        if (context == null || mDisplayProfile == null) {
            return;
        }
        final String currentMode = ScreenCompatConfig.getWechatMiniProgramMode(
                context, mDisplayProfile);
        final String[] modes = ScreenCompatConfig.getMiniProgramModes(mDisplayProfile);
        showPickerDialog(
                getString(R.string.screen_compat_wechat_mp_title),
                modes,
                currentMode,
                getString(R.string.screen_compat_restart_warning_mp),
                selected -> {
                    ScreenCompatConfig.setWechatMiniProgramMode(context, mDisplayProfile, selected);
                    refreshWechatMpSummary();
                });
    }

    private void showAppModeDialog(@NonNull AppEntry app) {
        final Context context = getContext();
        if (context == null || mDisplayProfile == null) {
            return;
        }
        final String currentMode = ScreenCompatConfig.getPackageMode(
                context, mExemptPackages, app.packageName);
        final String[] modes = ScreenCompatConfig.getAppModes(mDisplayProfile);
        showPickerDialog(
                app.label,
                modes,
                currentMode,
                getString(R.string.screen_compat_restart_warning_app, app.label),
                selected -> {
                    ScreenCompatConfig.setPackageMode(
                            context, mExemptPackages, app.packageName, selected);
                    rebuildAppPreferences();
                });
    }

    private interface OnModeConfirmedListener {
        void onConfirmed(@NonNull String mode);
    }

    private void showPickerDialog(@NonNull CharSequence title, @NonNull String[] modes,
            @NonNull String currentMode, @NonNull CharSequence warningMessage,
            @NonNull OnModeConfirmedListener listener) {
        final Context context = getContext();
        if (context == null || mDisplayProfile == null) {
            return;
        }
        if (mActiveDialog != null) {
            mActiveDialog.dismiss();
            mActiveDialog = null;
        }
        final AlertDialog.Builder builder = new AlertDialog.Builder(context);
        final AlertDialog[] dialogRef = new AlertDialog[1];
        final ScreenCompatConfig.ModePickerContent pickerContent =
                ScreenCompatConfig.createConfirmableModePickerView(
                        builder.getContext(),
                        mDisplayProfile,
                        modes,
                        currentMode,
                        warningMessage,
                        (pendingMode, changed) -> {
                            final AlertDialog dlg = dialogRef[0];
                            if (dlg != null) {
                                final Button applyBtn =
                                        dlg.getButton(DialogInterface.BUTTON_POSITIVE);
                                if (applyBtn != null) {
                                    applyBtn.setEnabled(changed);
                                }
                            }
                        });
        final AlertDialog dialog = builder
                .setTitle(title)
                .setView(pickerContent.rootView)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.screen_compat_apply_restart, (d, which) -> {
                    final String selected = pickerContent.getSelectedMode();
                    if (!selected.equals(currentMode)) {
                        listener.onConfirmed(selected);
                    }
                })
                .create();
        dialogRef[0] = dialog;
        ScreenCompatConfig.applyTapjackingProtection(dialog.getWindow());
        dialog.setOnShowListener(d -> {
            ScreenCompatConfig.applyTapjackingProtection(dialog.getWindow());
            final Button applyBtn = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            if (applyBtn != null) {
                applyBtn.setFilterTouchesWhenObscured(true);
                applyBtn.setEnabled(false);
            }
        });
        dialog.setOnDismissListener(d -> {
            if (mActiveDialog == d) {
                mActiveDialog = null;
            }
        });
        mActiveDialog = dialog;
        dialog.show();
    }
}
