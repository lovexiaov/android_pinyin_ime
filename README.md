# IMELite（PinyinIME 自用版）

基于 [bu2zhouzhu/PinyinIME](https://github.com/bu2zhouzhu/PinyinIME)（提取自 AOSP）改造的离线中文拼音输入法，只给自己用。

## 特点

- 纯离线：无联网、无语音、无云同步，输入法本身不申请任何危险权限（仅振动）。
- 轻量：release APK 约 1.6 MB，原生解码器，不做滑行输入等重功能。
- 26 键 QWERTY 主布局，支持中英混输、联想、自造词。
- 工具面板：点键盘上的「工具」键打开，分「剪贴 / 常用语 / 表情」三页。
  - 剪贴板：本地保留最近 40 条文本，两行预览，点选即上屏；支持置顶、单条删除、清空确认。
  - 常用语：本地保存，最多 200 条，在面板里点选上屏；支持新增、编辑、删除和清空，独立于拼音候选。
  - 表情：Emoji 与颜文字，记录最近使用的 Emoji（最多 21 个）；较老系统自动使用系统字体支持的 Emoji 子集。
- 键上手势：
  - 空格键左右滑动移动光标（中文空闲 / 英文状态可用，选词时不触发）。
  - 删除键上滑清空整个输入框并提示，下滑可撤销恢复文本与光标；页面内按键或点击其他位置后自动失效。
- 英文输入：句首自动大写、双击 Shift 锁定大写、双击空格插入句号加空格。
- 模糊音：在「IMELite设置 → 模糊音」里按需开关 z/zh、c/ch、s/sh、n/l、f/h、r/l、an/ang、en/eng、in/ing；默认开启常用的几组。
- 深色界面：统一的深色键盘、候选条、设置页与对话框，圆角按键、蓝色按下反馈；非中文布局下自动收起空的候选条。
- 设置项：键盘高度（紧凑 / 标准 / 偏高 / 大号，默认标准）、中文空闲时自动收起候选条（默认关闭），并可在设置中确认清空剪贴板历史、常用语和词库学习数据。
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

### GitHub Actions 自动发版

推 `v*` 标签会自动构建 release APK 并创建 GitHub Release，版本号直接来自标签：

```bash
git tag v1.0.0
git push origin v1.0.0
# v1.2.3 → versionName=1.2.3, versionCode=10203
```

仓库 Secrets 需要配置与 VideoLite 共用的同一套 keystore：

| Secret | 内容 |
| --- | --- |
| `KEYSTORE_BASE64` | keystore 文件的 base64 |
| `KEYSTORE_PASSWORD` | storePassword |
| `KEY_ALIAS` | keyAlias |
| `KEY_PASSWORD` | keyPassword |

也可以在 Actions 页面手动触发 `Release APK` 并填写已有或新的 tag。发布产物名为 `IMELite-<tag>.apk`。

## 兼容性说明

- 原生库通过 `-Wl,-z,max-page-size=16384` 做了 16 KB 页对齐，同一个 APK 在 4 KB 和 16 KB 页设备上都能直接加载，`minSdk 19` 不变，不需要为 Android 15+ 单独出包。
- 目标 SDK 36；输入法窗口自行处理导航栏内边距，避免手势条压住最底排按键。
- 可用 `zipalign -c -P 16 -v 4 app-debug.apk` 检查包内 `.so` 的 16 KB 对齐。
