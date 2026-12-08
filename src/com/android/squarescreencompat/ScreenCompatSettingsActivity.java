/*
 * Copyright (C) 2026 The Android Open Source Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.squarescreencompat;

import android.os.Bundle;
import android.view.View;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

public class ScreenCompatSettingsActivity extends CollapsingToolbarBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScreenCompatConfig.applyTapjackingProtection(getWindow());
        final View content = findViewById(android.R.id.content);
        if (content != null) {
            content.setFilterTouchesWhenObscured(true);
        }

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction().replace(
                    com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                    new ScreenCompatSettingsFragment()).commit();
        }
    }
}
