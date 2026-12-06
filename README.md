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
2. 对 `frameworks/base` 合入精简框架补丁（仅含 `SquareScreenCompatPolicy` 与 4 处轻量挂载钩子，不含应用重复源码）：
   ```bash
   git -C frameworks/base am packages/apps/SquareScreenCompat/patches/0001-wm-SquareScreenCompat-framework-only.patch
   ```
3. 在目标方屏/类方屏机型的 `device.mk` 中继承一行配置：
   ```makefile
   $(call inherit-product, packages/apps/SquareScreenCompat/square_compat.mk)
   ```

---

## 接入方式二：单文件独立补丁模式（同步给其他第三方 Android OS）

若不希望额外添加外部仓库，直接将 `patches/0001-SquareScreenCompat-all-in-one.patch` 拷贝给目标系统：

1. 在目标系统的 `frameworks/base` 中一键打入（已包含 WindowManager 策略、微信小程序隔离、`packages/SquareScreenCompat` 特权应用及 `SquareScreenCompatOverlay`）：
   ```bash
   git -C frameworks/base am 0001-SquareScreenCompat-all-in-one.patch
   ```
2. 在目标设备 `device.mk` 中添加：
   ```makefile
   PRODUCT_PACKAGES += SquareScreenCompat
   ```

---

## Android 14 AOSP (`android-14.0.0_r*`) 接入说明

- `SquareScreenCompat` 应用与 `SquareScreenCompatOverlay` 在 **Android 14 AOSP** 上**零修改直接编译**。
- 框架侧可直接拷贝 `patches/android14/SquareScreenCompatPolicy.java` 覆盖 `services/core/java/com/android/server/wm/SquareScreenCompatPolicy.java`，并在 `ActivityRecord.java` 中添加包级方法：
  ```java
  void setLetterboxBoundsForAspectRatio(@NonNull Rect bounds) {
      mLetterboxBoundsForAspectRatio = bounds;
  }
  ```
  以及在 `ActivityRecord.applyAspectRatio()` 的 `default:` 分支中补入近方屏条件 `containingBounds.width() <= containingBounds.height()` 即可。
