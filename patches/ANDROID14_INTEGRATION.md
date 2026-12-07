# Android 14 方屏/类方屏应用与微信小程序兼容补丁接入指南

配套补丁文件：`0001-SquareScreenCompat-all-in-one-android14.patch`（适用于 Android 14 AOSP `android-14.0.0_r1` ～ `r75` 及基于 Android 14 的高通/联发科 BSP 工程）。

---

## 一、功能说明

在不修改系统全局 DPI / 最小宽度（保证短信与系统界面维持单栏布局）的前提下，为 `1:1`、`6:5`、`5:4`、`4:3` 等方屏或类方屏设备（任意分辨率自适应，如 `720×720`、`1440×1440`、`1080×1440`）提供单应用与微信小程序兼容能力：

- **系统默认（`default`）**：原生满屏显示。
- **折叠大屏（`fold_600`）**：满屏无黑边，自动将该应用最小宽度缩放至 `sw606dp`，激活 Instagram 等应用的侧边导航栏与短视频全高居中布局。
- **宽幅竖屏（`tall_2_3`，`480×720dp` / `1125rpx`）**：**微信小程序默认档位**（仅作用于微信 `:appbrand*` 小程序进程与任务栈，微信聊天主界面保持原生满屏）。
- **标准手机（`tall_16_9`，`432×768dp` / `1333rpx`）**：解决写死高度不滚动的登录页、弹窗遮挡与竖屏游戏。
- **交互入口**：自动注入 **「设置 → 显示 → 方屏应用兼容」** 页面与下拉快捷设置 **「方屏兼容」** 磁贴；在 `2:3` / `9:16` 模式下支持**双击左右纯黑边**靠左、居中或靠右单手贴边。

---

## 二、接入步骤（仅需 2 步）

### 第 1 步：在 `frameworks/base` 合入补丁

在 Android 14 源码根目录执行：

```bash
git -C frameworks/base am -3 /path/to/0001-SquareScreenCompat-all-in-one-android14.patch
```

> 若 `frameworks/base` 未使用 Git 提交管理，可直接应用工作区补丁：
> ```bash
> git -C frameworks/base apply -3 /path/to/0001-SquareScreenCompat-all-in-one-android14.patch
> ```

### 第 2 步：在机型 Makefile 中加入包名

在目标方屏/类方屏设备的 `device.mk` 中添加：

```makefile
PRODUCT_PACKAGES += \
    SquareScreenCompat
```

完成后正常整编刷机即可（特权权限白名单与纯黑窄边/双击贴边 Overlay 已通过 `Android.bp` 的 `required` 自动打包，无需额外配置 SELinux 或手写 Overlay）。

---

## 三、可选参数调整（通常保持默认即可）

默认仅在主屏长短边比 `<= 1.45` 的设备上自动生效（常规 `16:9` / `20:9` 手机自动跳过）。如需在特定设备上调整默认值，可在设备自身的 `frameworks/base/core/res/res/values/config.xml` Overlay 中按需覆盖：

```xml
<!-- 生效的最大屏幕长短边比例阈值（默认 1.45） -->
<item name="config_squareScreenCompatMaxAspectRatio" format="float" type="dimen">1.45</item>

<!-- 折叠大屏模式目标最小宽度（默认 606dp） -->
<integer name="config_squareScreenCompatFoldTargetSwDp">606</integer>

<!-- 微信小程序默认档位：tall_2_3（默认）/ tall_16_9 / default -->
<string name="config_squareScreenCompatDefaultMiniProgramMode" translatable="false">tall_2_3</string>

<!-- 额外豁免包名（系统桌面与输入法已自动豁免） -->
<string-array name="config_squareScreenCompatExemptPackages" translatable="false" />
```

---

## 四、刷机后快速验证

1. **检查服务与默认规则是否就绪**（输出含 `enabled=true`、`miniProgramMode=tall_2_3` 即代表生效）：
   ```bash
   adb shell "dumpsys activity processes | grep -A 6 SquareScreenCompatPolicy"
   ```
2. **命令行快速测试单应用切换**：
   ```bash
   # 可选值：default | fold_600 | tall_2_3 | tall_16_9
   adb shell settings put secure square_screen_compat_packages "com.android.deskclock=tall_16_9"
   ```
3. **界面验证**：进入「设置 → 显示 → 方屏应用兼容」，或编辑下拉快捷设置面板拖出「方屏兼容」磁贴即可使用。
