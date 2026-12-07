# SquareScreenCompat — 通用方屏/类方屏应用与微信小程序兼容套件

零 LineageOS 私有依赖、跨分辨率自适应的纯 AOSP 方屏/类方屏兼容框架（兼容 **Android 14 AOSP 至 Android 17**），支持：
- **`default`（系统默认）**：保持系统原生分辨率与 `densityDpi` 单栏满屏，不破坏短信与系统 UI；
- **`fold_600`（折叠大屏满屏）**：满屏无黑边，动态将单应用 `smallestScreenWidthDp` 映射至 `>= 606dp`，解锁 Instagram 等应用的左侧导航栏与短视频全高居中；
- **`tall_2_3`（宽幅竖屏 `2:3`，`480×720dp` / `1125rpx`）**：**微信小程序（`com.tencent.mm` `AppBrand` 子进程与任务栈）默认档位**，不影响微信聊天与朋友圈满屏显示；
- **`tall_16_9`（标准手机 `9:16`，`432×768dp` / `1333rpx`）**：解决写死高度不滚动的登录页、弹窗遮挡与竖屏游戏；
- **内置纯黑窄边与单手贴边 Overlay（`SquareScreenCompatOverlay`）**：支持双击左右黑边将 `2:3` / `9:16` 窗口靠左、居中或靠右对齐；
- **系统设置页 + 快捷设置磁贴（`TileService`）**：挂载于「设置 → 显示 → 方屏应用兼容」，并提供下拉快捷磁贴两步快切。

---

## 接入方式一：独立仓库模式（推荐自维护多项目共用）

1. 在 `.repo/local_manifests/roomservice.xml` 中引入本仓库：
   ```xml
   <project name="wayneneko/android_packages_apps_SquareScreenCompat" path="packages/apps/SquareScreenCompat" remote="personal" revision="p26-lab" />
   ```
2. 按系统版本对 `frameworks/base` 合入精简框架补丁（仅含 `SquareScreenCompatPolicy` 与轻量挂载点，不含应用重复源码）：
   - **Android 15 / 16 / 17**：
     ```bash
     git -C frameworks/base am -3 packages/apps/SquareScreenCompat/patches/0001-wm-SquareScreenCompat-framework-only.patch
     ```
   - **Android 14 AOSP**：
     ```bash
     git -C frameworks/base am -3 packages/apps/SquareScreenCompat/patches/0001-wm-SquareScreenCompat-framework-only-android14.patch
     ```
3. 在目标方屏/类方屏机型的 `device.mk` 中继承一行配置：
   ```makefile
   $(call inherit-product, packages/apps/SquareScreenCompat/square_compat.mk)
   ```

---

## 接入方式二：单文件独立补丁模式（外发给其他 Android OS）

外发给外部团队或项目时无需添加本仓库，按目标系统版本**仅发送对应的 1 个 `.patch` 文件**：
- **Android 14 AOSP**：`patches/0001-SquareScreenCompat-all-in-one-android14.patch`
- **Android 15 / 16 / 17**：`patches/0001-SquareScreenCompat-all-in-one.patch`

目标项目接入只需两步：
1. 合入补丁：
   ```bash
   git -C frameworks/base am -3 0001-SquareScreenCompat-all-in-one-android14.patch
   ```
2. 在设备 `device.mk` 中添加：
   ```makefile
   PRODUCT_PACKAGES += SquareScreenCompat
   ```
