/*
 * Copyright (C) 2026 The Android Open Source Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.squarescreencompat;

import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.view.ContextThemeWrapper;
import android.widget.Button;

import java.util.Set;

/**
 * Quick Settings tile for inspecting and switching the Square Screen Compatibility mode of the
 * current foreground app or embedded Mini Program with explicit restart confirmation and keyguard
 * unlock enforcement.
 */
public class ScreenCompatTileService extends TileService {

    private AlertDialog mActiveDialog;

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTileState();
    }

    @Override
    public void onStopListening() {
        dismissActiveDialog();
        super.onStopListening();
    }

    @Override
    public void onDestroy() {
        dismissActiveDialog();
        super.onDestroy();
    }

    private void dismissActiveDialog() {
        if (mActiveDialog != null) {
            mActiveDialog.dismiss();
            mActiveDialog = null;
        }
    }

    @Override
    public void onClick() {
        super.onClick();
        if (isLocked()) {
            unlockAndRun(this::handleUnlockedClick);
            return;
        }
        handleUnlockedClick();
    }

    private void handleUnlockedClick() {
        final ScreenCompatDisplayProfile profile = ScreenCompatDisplayProfile.from(this);
        if (!profile.eligibleSquareDisplay) {
            updateTileState();
            return;
        }
        final Set<String> exemptPackages = ScreenCompatConfig.resolveExemptPackages(this, profile);
        final ScreenCompatConfig.ForegroundTarget target =
                ScreenCompatConfig.resolveForegroundTarget(this, exemptPackages);
        if (target == null) {
            final Intent intent = new Intent(this, ScreenCompatSettingsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            final PendingIntent pi = PendingIntent.getActivity(
                    this, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            startActivityAndCollapse(pi);
            return;
        }

        final String[] modes = target.isWechatMiniProgram
                ? ScreenCompatConfig.getMiniProgramModes(profile)
                : ScreenCompatConfig.getAppModes(profile);
        final String currentMode = target.isWechatMiniProgram
                ? ScreenCompatConfig.getWechatMiniProgramMode(this, profile)
                : ScreenCompatConfig.getPackageMode(this, exemptPackages, target.packageName);
        final String warningMessage = target.isWechatMiniProgram
                ? getString(R.string.screen_compat_restart_warning_mp)
                : getString(R.string.screen_compat_restart_warning_app, target.displayLabel);

        dismissActiveDialog();

        final boolean nightMode = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        final int dialogTheme = nightMode
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        final ContextThemeWrapper themedCtx = new ContextThemeWrapper(this, dialogTheme);
        final AlertDialog[] dialogRef = new AlertDialog[1];
        final ScreenCompatConfig.ModePickerContent pickerContent =
                ScreenCompatConfig.createConfirmableModePickerView(
                        themedCtx,
                        profile,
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

        final AlertDialog dialog = new AlertDialog.Builder(themedCtx)
                .setTitle(target.displayLabel)
                .setView(pickerContent.rootView)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.screen_compat_apply_restart, (d, which) -> {
                    final String selected = pickerContent.getSelectedMode();
                    if (!selected.equals(currentMode)) {
                        if (target.isWechatMiniProgram) {
                            ScreenCompatConfig.setWechatMiniProgramMode(this, profile, selected);
                        } else {
                            ScreenCompatConfig.setPackageMode(
                                    this, exemptPackages, target.packageName, selected);
                        }
                        updateTileState();
                    }
                })
                .create();
        dialogRef[0] = dialog;
        // Apply SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS and touch filtering before
        // addView() runs inside showDialog(dialog) so there is zero 1-frame tapjacking window.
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
        showDialog(dialog);
    }

    private void updateTileState() {
        final Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        tile.setLabel(getString(R.string.screen_compat_tile_label));

        final ScreenCompatDisplayProfile profile = ScreenCompatDisplayProfile.from(this);
        if (!profile.eligibleSquareDisplay) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            tile.setSubtitle(getString(R.string.screen_compat_tile_unsupported_display));
            tile.updateTile();
            return;
        }

        if (isLocked()) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.setSubtitle(getString(R.string.screen_compat_tile_locked));
            tile.updateTile();
            return;
        }

        final Set<String> exemptPackages = ScreenCompatConfig.resolveExemptPackages(this, profile);
        final ScreenCompatConfig.ForegroundTarget target =
                ScreenCompatConfig.resolveForegroundTarget(this, exemptPackages);
        if (target == null) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.setSubtitle(getString(R.string.screen_compat_tile_unavailable));
            tile.updateTile();
            return;
        }

        final String mode = target.isWechatMiniProgram
                ? ScreenCompatConfig.getWechatMiniProgramMode(this, profile)
                : ScreenCompatConfig.getPackageMode(this, exemptPackages, target.packageName);
        final String shortMode = ScreenCompatConfig.getModeShortLabel(this, profile, mode);
        tile.setState(ScreenCompatConfig.MODE_DEFAULT.equals(mode)
                ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE);
        tile.setSubtitle(target.displayLabel + " · " + shortMode);
        tile.updateTile();
    }
}
