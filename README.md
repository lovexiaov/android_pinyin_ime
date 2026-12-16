# BB 输入法（PinyinIME 自用版）

基于 [bu2zhouzhu/PinyinIME](https://github.com/bu2zhouzhu/PinyinIME)（提取自 AOSP）改造的离线中文拼音输入法，只给自己用。

## 特点

- 纯离线：无联网、无语音、无云同步，输入法本身不申请任何危险权限（仅振动）。
- 轻量：APK 约 1.7 MB，原生解码器，不做滑行输入等重功能。
- 26 键 QWERTY 主布局，支持中英混输、联想、自造词。
- 剪贴板历史：快捷键「剪贴」打开面板，保留最近 40 条文本，点击即上屏，可一键清空。
- 模糊音：在「BB输入法设置 → 模糊音」里按需开关 z/zh、c/ch、s/sh、n/l、f/h、r/l、an/ang、en/eng、in/ing；默认开启常用的几组。
- 深色界面：统一的深色键盘与候选条、圆角按键、蓝色按下反馈；非中文布局下自动收起空的候选条。
- 支持 Android 4.4（API 19）及以上。

## 构建

需要 JDK 17 与 Android SDK（compileSdk 36、NDK 25.2.9519653）。SDK 路径写在 `local.properties`（`sdk.dir=...`）或用 `ANDROID_HOME` 环境变量。

```bash
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell ime enable com.android.inputmethod.pinyin/.PinyinIME
adb shell ime set com.android.inputmethod.pinyin/.PinyinIME
```

命令行安装后如果默认输入法被系统换回，重新执行 `ime set` 即可。

### 发布签名（可选）

默认 release 也用 debug 签名，方便自己侧载。想用正式签名，在仓库根目录建 `keystore.properties`（已加入 `.gitignore`）：

```properties
storeFile=keystore/selfuse.jks
storePassword=******
keyAlias=selfuse
keyPassword=******
```

然后 `./gradlew assembleRelease`。

## 兼容性说明

- 原生库通过 `-Wl,-z,max-page-size=16384` 做了 16 KB 页对齐，同一个 APK 在 4 KB 和 16 KB 页设备上都能直接加载，`minSdk 19` 不变，不需要为 Android 15+ 单独出包。
- 目标 SDK 36；输入法窗口自行处理导航栏内边距，避免手势条压住最底排按键。
- 可用 `zipalign -c -P 16 -v 4 app-debug.apk` 检查包内 `.so` 的 16 KB 对齐。
