#
# Copyright (C) 2026 The Android Open Source Project
# SPDX-License-Identifier: Apache-2.0
#
# Inherit this makefile in any square or near-square device's device.mk:
#   $(call inherit-product, packages/apps/SquareScreenCompat/square_compat.mk)
#

PRODUCT_PACKAGES += \
    SquareScreenCompat \
    SquareScreenCompatOverlay
