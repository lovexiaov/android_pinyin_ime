# IMELite（PinyinIME 自用版）

基于 [bu2zhouzhu/PinyinIME](https://github.com/bu2zhouzhu/PinyinIME)（提取自 AOSP）改造的离线中文拼音输入法，只给自己用。

## 特点

- 纯离线：无联网、无语音、无云同步，输入法本身不申请任何危险权限（仅振动）。
- 轻量：release APK 约 1.9 MB，原生解码器，不做滑行输入等重功能。
- 26 键 QWERTY 主布局，支持中英混输、联想、自造词。
- 工具面板：点空闲快捷栏的「剪贴 / 常用语 / 表情」、候选栏右端「工具」键或输入法菜单打开，分「剪贴 / 常用语 / 表情 / 编辑」四页；切换工具面板时键盘总高度不变。
  - 剪贴板：本地保留最近 40 条文本，两行预览，点选即上屏；支持置顶、单条删除、清空确认。
  - 常用语：本地保存，最多 200 条，支持新增、编辑、删除和清空；既可在面板里点选，也可用 `vmail -> 邮箱` 这类自定义字母前缀或**前 3 字拼音**（如 `haodema` 调出「好的马上处理」）在拼音候选栏直接上屏（最多注入 3 条常用语候选）。
  - 表情：Emoji 与颜文字，记录最近使用的 Emoji（最多 21 个）；较老系统自动使用系统字体支持的 Emoji 子集。
- 键上手势：
  - 空格键左右滑动移动光标（中文空闲 / 英文状态可用，选词时不触发），空格两端有轻微 `‹ ›` 提示（可关闭）。
  - 删除键上滑清空整个输入框并提示，下滑可撤销恢复文本与光标，左滑删除一个词；页面内按键或点击其他位置后自动失效。首次按删除键弹出一次手势提示气泡。
- 候选栏与工具：空闲态显示「剪贴 / 常用语 / 表情 / 设置」快捷栏；输入拼音时显示浅蓝胶囊拼音串、候选词与常驻「工具」入口（进入工具面板再返回不会丢失拼音编码）。长按候选词可「置顶到首位 / 删除词条」（仅对个人词库有效）。Q~P 右上角显示数字角标，可直接上滑输入数字（角标可关闭）。
- 英文输入：句首自动大写、双击 Shift 锁定大写、双击空格插入句号加空格。
- 模糊音与拼写容错：设置 →「更多习惯 → 模糊音」二级页里按需开关 9 组规则（默认开启常用的几组），并有独立的「拼写容错」开关（默认开启），支持相邻字母倒置与 QWERTY 相邻键替换，如 `shenem` → 「什么」；总开关关闭时 9 组规则自动禁用。
- 本地快捷规则：输入 `rq` 得当前日期、`sj` / `sj:s` 得当前时间、`r1234`（或 `R1234`）得「壹仟贰佰叁拾肆元整」，不联网、不依赖脚本引擎。
- 个人词库备份：设置 →「数据」可导出个人词库为 UTF-16LE 文本 `Download/IMELite-userdict.txt`，也可从备份文本导入（合并，不覆盖）。
- 浅色界面：统一的浅色圆角键帽、白色候选条、蓝色按下反馈；非中文布局下自动收起候选条，中文空闲时也可自动收起顶部栏。
- 设置页：分组卡片「输入手感 / 输入习惯 / 更多习惯 / 数据 / 关于」，整页可上下滚动；包含键盘高度（紧凑 / 标准 / 偏高 / 大号，默认标准）、单手模式、字母键数字角标、空格滑移提示、空闲自动收起顶部栏（默认开启）、模糊音二级页、个人词库导出/导入，以及清空剪贴板历史、常用语和词库学习数据。
- 支持 Android 4.4（API 19）及以上。

## 构建

需要 JDK 17 与 Android SDK（compileSdk 36、NDK 25.2.9519653）。SDK 路径写在 `local.properties`（`sdk.dir=...`）或用 `ANDROID_HOME` 环境变量。

```bash
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell ime enable cn.lovexiaov.lite.ime/.PinyinIME
adb shell ime set cn.lovexiaov.lite.ime/.PinyinIME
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
