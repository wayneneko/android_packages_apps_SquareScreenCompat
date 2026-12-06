/*
 * Copyright (C) 2026 The Android Open Source Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.squarescreencompat;

import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.view.ContextThemeWrapper;
import android.widget.ArrayAdapter;

import java.util.Set;

/**
 * Quick Settings tile for inspecting and switching the Square Screen Compatibility mode of the
 * current foreground app or embedded Mini Program in 2 taps.
 *
 * <p>Compatible with Android 14–17 AOSP Quick Settings as well as custom system QS panels.
 */
public class ScreenCompatTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTileState();
    }

    @Override
    public void onClick() {
        super.onClick();
        final ScreenCompatDisplayProfile profile = ScreenCompatDisplayProfile.from(this);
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

        final ContextThemeWrapper themedCtx = new ContextThemeWrapper(
                this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        final ArrayAdapter<String> adapter = ScreenCompatConfig.createModeListAdapter(
                themedCtx, profile, modes, currentMode);

        final AlertDialog dialog = new AlertDialog.Builder(themedCtx)
                .setTitle(target.displayLabel)
                .setAdapter(adapter, (d, which) -> {
                    if (which >= 0 && which < modes.length) {
                        final String selected = modes[which];
                        if (target.isWechatMiniProgram) {
                            ScreenCompatConfig.setWechatMiniProgramMode(this, profile, selected);
                        } else {
                            ScreenCompatConfig.setPackageMode(
                                    this, exemptPackages, target.packageName, selected);
                        }
                        updateTileState();
                    }
                    d.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        showDialog(dialog);
    }

    private void updateTileState() {
        final Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        tile.setLabel(getString(R.string.screen_compat_tile_label));

        final ScreenCompatDisplayProfile profile = ScreenCompatDisplayProfile.from(this);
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
