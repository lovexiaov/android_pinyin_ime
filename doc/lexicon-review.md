# PinyinIME 词库与字库调研报告

- 调研日期：2026-12-19
- 调研对象：`android_pinyin_ime` 当前工作区（包含尚未提交的常用语/工具面板等改动）
- 调研方式：静态代码审查 + 词库数据统计，未修改代码、未在真机做运行时验证
- 相关源码与数据：
  - `app/src/main/jni/data/rawdict_utf16_65105_freq.txt`
  - `app/src/main/jni/data/valid_utf16.txt`
  - `app/src/main/res/raw/dict_pinyin.dat`
  - `app/src/main/jni/share/dictbuilder.cpp`
  - `app/src/main/jni/command/pinyinime_dictbuilder.cpp`
  - `app/src/main/jni/share/userdict.cpp`、`app/src/main/jni/include/userdict.h`
  - `app/src/main/jni/share/matrixsearch.cpp`
  - `app/src/main/jni/share/splparser.cpp`
  - `app/src/main/java/com/android/inputmethod/pinyin/PinyinDecoderService.java`
  - `app/src/main/java/com/android/inputmethod/pinyin/PhraseStore.java`
  - `app/src/main/java/com/android/inputmethod/pinyin/setting/SettingsActivity.java`

---

## 1. 结论摘要

| 维度 | 现状 | 主要问题 |
|---|---|---|
| 内置字库（单字） | 16,462 个单字，覆盖绝大多数常用简体、繁体和常见异体字 | 没有 CJK 扩展区、兼容汉字区和生僻异体字；繁体单字候选排序靠后 |
| 内置词库（多字词） | 约 48,069 条多字词，最长 4 字 | 只覆盖简体词，几乎没有繁体词；词条偏旧，缺少现代新词；无 5 字及以上词组 |
| 原生用户词库 | 会自动学习候选 0 多字句/组合词 | 只在销毁时写盘、写入非原子、校验弱、损坏会清空、容量无上限；`_put_lemma` 词频更新有计算错误；同步队列无限增长 |
| 常用语 | 本地 SharedPreferences 存储，已接入设置和工具面板 | 独立于拼音候选流程；`updatePhrase` 编辑同内容时会误删下一条 |
| 测试 | 基本空白 | 缺少词库加载/损坏恢复、用户词计分、常用语增删改等测试 |

总体优先级建议：

1. **P0（正确性/数据安全）**：修 `PhraseStore.updatePhrase`、`UserDict::_put_lemma` 词频计算、用户词库原子写入与损坏恢复。
2. **P1（体验/维护性）**：周期性落盘与容量上限、清理用户词库的显式接口、繁体词库/繁体候选排序、内置词库增量更新脚本。
3. **P2（增强项）**：用户词库管理界面（查看/删除/手动添加）、常用语参与拼音输入、CJK 扩展区支持、补齐测试。

---

## 2. 内置词库现状

### 2.1 规模与结构

`rawdict_utf16_65105_freq.txt` 为 UTF-16LE（带 BOM），格式为：

```text
汉字 词频 标记 拼音1 拼音2 ...
```

统计结果：

| 指标 | 数值 |
|---|---|
| 原始行数 | 65,105（首行带 BOM 的条目无效，实际有效约 65,104 条） |
| 单字记录 | 17,036 条（含多音字） |
| 去重后单字 | 16,462 个 |
| 多字词 | 48,069 条 |
| 最长词长 | 4 个汉字 |
| 词长分布 | 1 字 17,036；2 字 34,071；3 字 7,372；4 字 6,626 |

其中单字去重后为 16,461 个基本区汉字（`U+4E00–U+9FFF`）加 `〇`（`U+3007`）。存在少量重复单字记录（例如 `的`、`了`、`嗯`、`哦` 等）。

另外，`valid_utf16.txt` 中有 3 个字符（`瓩`、`瓰`、`甅`）没有对应的单字词条。

### 2.2 现代词覆盖不足

内置词典来自较早的 AOSP 版本，缺少不少现代常用词和缩写：

| 类别 | 缺失示例 |
|---|---|
| 品牌/应用 | 微信、抖音、WiFi、wifi、APP、app、OK |
| 网络/流行语 | 内卷、躺平、网红、元宇宙、视频号、公众号、直播带货 |
| 科技/生活 | 大数据、云计算、共享单车、扫码、充电宝、网约车 |
| 事件词 | 新冠 |

已收录的现代词示例：支付宝、人工智能、芯片、高铁、外卖、网购、直播、财经、股票、基金、核酸、疫情、疫苗、小程序、二维码、华为、小米、淘宝、京东。

### 2.3 字库覆盖情况

#### 常用简体与繁体

| 字集 | 覆盖情况 |
|---|---|
| GB2312 一级简体字 | 3755 / 3755 |
| GB2312 二级简体字 | 2994 / 3008（缺 `匚 冫 冖 阝 凵 廾 擗 辶 屮 肀 钅 疒 衤 虍`，多为部首/偏旁） |
| Big5 一级常用繁体字 | 5400 / 5401（仅缺 `廾`） |
| Big5 二级次常用繁体字 | 7525 / 7536 |
| 基本区 `U+4E00–U+9FFF` | 16,461 / 20,992（缺 4,531 个生僻字） |

结论：

- **常用繁体单字非常全**：`裡/裏、臺/檯/颱、國、學、體、龍、鳳、龜、愛、灣、為、與、從、來、時、間、發、開、關` 等都有独立拼音和词频。
- **常见异体字单字大多收录**：`峯/峰、羣/群、牀/床、祕/秘、迴/回、綑/捆、汙/污、蹟/跡/迹、韻/韵、傑/杰、貓/猫、夠/够、強/强、棄/弃、麵/麪、鬱/郁、籲/吁、纔/才、隻/只、祇/衹、鐘/鍾、髮/發、乾/幹/榦、後/后、鑑/鑒` 等。
- 部分网络/方言/生僻字也有：`囧、烎、砼、冇、睇、佢、唔、〇`。

#### 繁体多字词几乎空白

多字词基本只覆盖简体；含非 GB2312 字符的多字词仅有 3 个专名：`陶喆`、`宏碁`、`徐若瑄`。

以下常见繁体词全部缺失（对应简体词存在）：

```text
臺灣 台灣 繁體 漢字 電腦 電話 軟體 網路
裡面 後面 頭髮 乾淨 颱風 檯燈 麵條
發現 說話 國家 學校 學生 醫生 醫院 圖書館
```

因此输入 `taiwan` 时无法一次选出 `臺灣`，只能逐字选择；其它繁体词同理。

#### 繁体/异体单字候选排序靠后

即使单字已收录，由于词频较低，在同一拼音候选中排名靠后。按词频从高到低统计的示例：

| 拼音 | 单字及排名 | 同音候选总数 |
|---|---|---|
| `tai` | `台` 第 2，`臺` 第 17 | 35 |
| `li` | `里` 第 1，`裡` 第 25，`裏` 第 27 | 190 |
| `fa` | `发` 第 1，`發` 第 7，`髮` 第 10 | 23 |
| `mian` | `面` 第 1，`麵` 第 13 | 34 |
| `wan` | `湾` 第 6，`灣` 第 37 | 65 |
| `hou` | `后` 第 1，`後` 第 3 | 30 |
| `gan` | `干` 第 1，`乾` 第 11，`幹` 第 17 | 45 |

即“能打出来，但不好选出来”，缺少繁体模式或繁体优先策略。

#### 生僻异体字与粤语字缺口

- 缺失异体/生僻字示例：`麫、槑、氼、巭、嘦、嫑、忈、靐、龖、㵘`
- 缺失粤语常用字：`嘅、啲、咗、嘢、冚、攞`
- 已收录 `冇、睇、佢、唔`

#### 无 CJK 扩展区与兼容汉字

- 没有 CJK 扩展 A/B/C/D/E/F/G 区字符（如 `𠮷、𠀀、𡈼`）。
- 没有 CJK 兼容汉字区（`U+F900–FAFF`、`U+2F800–2FA1F`）。
- 引擎按 UTF-16 `char16`/BMP 处理，扩展区字符属于辅助平面（代理对），当前数据结构和查找流程都未支持。

### 2.4 词库构建链路

- 入口：`app/src/main/jni/command/pinyinime_dictbuilder.cpp` + `app/src/main/jni/command/Makefile`。
- 默认路径写死为 `../data/rawdict_utf16_65105_freq.txt`、`../data/valid_utf16.txt`，输出 `../../res/raw/dict_pinyin.dat`。
- `app/src/main/jni/include/dictdef.h` 中 `___BUILD_MODEL___` 宏默认被注释。
- Gradle 构建没有重新生成 `dict_pinyin.dat` 的任务，词库更新依赖手工编译工具、手工替换资源。
- `dictbuilder.cpp` 会过滤长度超过 4 的词条，并使用 `valid_utf16.txt` 做字表校验。

建议把“增量词表 + 生成脚本/构建任务”固化下来，避免直接修改老 rawdict 或手工替换二进制文件。

---

## 3. 原生用户词库（`usr_dict.dat`）

### 3.1 学习机制

- 学习入口主要在 `MatrixSearch`：
  - `try_add_cand0_to_userdict()`：候选 0 为多字句子/短语时加入用户词库；
  - `add_lma_to_userdict()`：由选中的词条组合成新词时加入；
  - 命中已有用户词时通过 `update_lemma()` 增加词频。
- 单字或非候选 0 的普通系统词通常不会触发新词学习。
- 用户词通过系统词库同一套候选排序参与竞争，词频计分含时间衰减和总词频归一化。

### 3.2 持久化与数据安全

1. **只在 Service 销毁时写盘**
   - 主要路径是 `PinyinDecoderService.onDestroy() → nativeImCloseDecoder() → MatrixSearch::close() → UserDict::flush_cache()`。
   - Android 后台回收进程不一定走 `onDestroy()`，异常退出也可能跳过写盘，最近的选词、词频更新及尚未写出的新词会丢失。

2. **写入非原子**
   - `userdict.cpp` 的 `write_back()` 直接 `open(dict_file_, O_WRONLY)` 原地覆盖，没有临时文件、`fsync`、`rename` 或备份。
   - 写入过程中被杀/掉电可能留下损坏的 `usr_dict.dat`。

3. **校验不充分，损坏后直接清空**
   - `validate()` 只检查 4 字节版本号和文件总大小是否匹配尾部 `UserDictInfo`，未校验内部偏移、`lemma_count`、`lemma_size`、`sync_count` 等字段的合法性。
   - 校验失败后 `reset()` 会直接重建空词库，缺少备份恢复，用户全部学习记录会静默丢失。
   - 恶意或损坏文件还可能造成异常内存分配或越界读取。

4. **加载使用 `trylock`**
   - `UserDict::load()` 使用 `pthread_mutex_trylock(&g_mutex_)`，锁被占用时直接返回失败，可能导致启动时整个用户词库未加载。

### 3.3 容量与回收

- `UserDict::set_limit()` 只在未实际使用的 `sync.cpp` 中调用；`MatrixSearch` 初始化/打开用户词库时没有设置上限。
- 因此 `reclaim()`/`defragment()` 相关容量控制不会启用，`usr_dict.dat` 会持续增长，没有低频淘汰或整理。

### 3.4 词频更新逻辑问题

`UserDict::_put_lemma()` 已存在词条分支：

```cpp
int delta_score = count - scores_[off];
dict_info_.total_nfreq += delta_score;
scores_[off] = build_score(lmt, count);
```

- `scores_[off]` 是“高 16 位修改时间 + 低 16 位词频”的打包值，不是纯词频。
- 直接用它参与加减会污染 `dict_info_.total_nfreq`。
- 直接覆盖为 `count` 也会丢失已有累计词频语义；应使用 `extract_score_freq(scores_[off])` 并明确“覆盖/累加”的规则。
- 可对照 `update_lemma()` 中的正确处理方式（先 `extract_score_freq`/`extract_score_lmt`，再 `build_score`）。

### 3.5 同步队列无限增长

- `userdict.h` 中启用了 `___SYNC_ENABLED___`。
- `update_lemma()` 每次命中用户词都会调用 `queue_lemma_for_sync()`，该函数没有去重，也没有容量上限。
- 目前 Java 侧只有无调用方的 sync 封装，没有真正的同步消费方，`syncs_` 及其落盘数据会随使用不断累积。
- 建议：如果明确不做同步，关闭 `___SYNC_ENABLED___`；否则至少按 offset 去重并限制队列长度。

### 3.6 模糊音与用户词

- `splparser.cpp` 的 `get_splids_parallel()` 会为模糊音生成多个 spelling ID。
- `MatrixSearch::extend_dmi()` 会分别查询系统词库与 `UserDict`，用户词按完整 spelling ID 存储/匹配。
- 整体几何上可工作，但缺少测试验证模糊音下用户词的生成、存储和召回；`add_lma_to_userdict()` 中通过 `get_lemma_splids(..., true)` 获取完整 ID 的路径也需用例覆盖，避免分词/不完全 ID 导致词条加不进去。

---

## 4. 常用语与词库管理界面

### 4.1 `PhraseStore`

- 存储：SharedPreferences `user_phrases` 中的 JSON 字符串数组。
- 限制：最多 200 条，每条最多 1000 字符。
- 它只负责常用语的本地增删改和清空，**不参与拼音解码、候选排序或联想**，与原生学习词库是两套独立数据。

**已确认的 Bug：`updatePhrase()` 编辑成相同内容时会误删下一条**

位置：`app/src/main/java/com/android/inputmethod/pinyin/PhraseStore.java:82`

```java
for (int i = mPhrases.size() - 1; i >= 0; i--) {
  if (value.equals(mPhrases.get(i))) {
    mPhrases.remove(i);
    if (i < index) index--;
    else if (i == index) break;
  }
}
...
mPhrases.set(index, value);
```

示例：列表 `[A, B, C]`，编辑下标 1 但内容仍是 `B`：

1. 循环到 `i == index` 且 `B.equals(B)`，执行 `remove(1)`，列表变为 `[A, C]`；
2. `break` 跳出；
3. 随后 `set(1, "B")` 把 `C` 覆盖掉，结果变成 `[A, B]`。

建议：当 `i == index` 时说明内容未变，直接返回 `true`，不要先删除再 `set`。

### 4.2 清空学习数据实现

- 设置页已接入“清空词库学习数据”和“清空常用语”确认项。
- `PinyinDecoderService.clearUserDict()` 当前实现顺序是：删除 `usr_dict.dat` → `nativeImFlushCache()` → `nativeImCloseDecoder()` → 重新初始化引擎 → 恢复模糊音设置。
- 该实现依赖“文件已删除，close 时写回失败，随后初始化重建空库”的间接链路，比较脆弱。
- 建议提供明确的 native 接口：关闭/释放当前用户词库 → 删除或重置文件 → 重新加载空词库；并给 UI 成功/失败提示。

### 4.3 管理能力缺口

- 目前用户只能管理常用语，不能查看、删除、手动添加单个学习词。
- 常用语与学习词库两套数据对用户不可区分；如果期望“常用语也能被拼音缩略匹配/联想”，需要让候选流程能够查询 `PhraseStore`，或把常用语同步进用户词库。

---

## 5. 测试缺口

当前 `app/src` 下没有单元测试或仪器测试目录。词库相关至少应补充：

1. `PhraseStore`：添加、去重、移动顺序、编辑（包括编辑成相同内容和编辑成已存在内容）、删除、清空、上限裁剪。
2. `UserDict::_put_lemma` / `update_lemma`：同一词反复更新时 `total_nfreq`、词频、时间戳是否正确。
3. 用户词库写盘后重新加载一致性；模拟文件截断/字段越界/版本错误时能否安全拒绝且不丢失备份。
4. 模糊音下用户词的学习与查询。
5. 清空学习数据、清空常用语后的状态与后续输入行为。

---

## 6. 改进建议清单

### P0：正确性与数据安全

| 项目 | 位置 | 建议 |
|---|---|---|
| 常用语编辑误删 | `PhraseStore.java:82` | `i == index` 时直接返回 `true`，避免先删再 `set` |
| 用户词频更新错误 | `userdict.cpp:2053` `_put_lemma` | 使用 `extract_score_freq()` 计算增量，明确覆盖/累加语义 |
| 用户词库落盘可靠性 | `userdict.cpp:1237` `write_back()` | 临时文件 + `fsync` + 原子 `rename`，保留 `.bak` 备份 |
| 损坏文件校验 | `userdict.cpp:1026` `validate()` | 校验所有计数、偏移、对齐和大小边界；失败时尝试备份，不直接清空 |

### P1：体验与维护性

| 项目 | 建议 |
|---|---|
| 落盘时机 | 在 `onFinishInputView`/切回空闲/定时任务中按 dirty 标记轻量写盘，不只依赖 `onDestroy()` |
| 容量控制 | 在 `MatrixSearch` 初始化时调用 `set_limit()`，设置词数/字节上限并启用回收 |
| 学习数据清理 | 增加显式 native reset/reload 接口，替代删除文件后依赖写回失败的链路 |
| 同步队列 | 若不做同步则关闭 `___SYNC_ENABLED___`；否则去重并限制数量 |
| 内置词库更新 | 建立增量词表与可重复执行的生成脚本/Gradle 任务，把现代新词合入 `dict_pinyin.dat` |
| 繁体支持 | 补充繁体词表，或提供繁体候选优先/简繁转换模式，改善 `臺/裡/麵/髮` 等单字排序 |
| 词长限制 | 评估放开 4 字上限或增加短语表支持，使成语、长词组可整词上屏 |

### P2：增强项

- 增加用户词库管理界面：查看、删除、手动添加、导入/导出。
- 让常用语参与拼音候选/联想，或在设置中明确说明二者区别。
- 支持 CJK 扩展区/兼容汉字（需要改引擎存储与查找，成本较高，建议单独评估）。
- 补充词库相关原生与 Java 测试。

---

## 7. 附录：复现/探测词表

- 现代词探测：
  - 缺失：`微信 抖音 内卷 躺平 网红 新冠 共享单车 扫码 元宇宙 大数据 云计算 公众号 视频号 直播带货 充电宝 网约车`
  - 存在：`支付宝 人工智能 芯片 高铁 外卖 网购 直播 财经 股票 基金 核酸 疫情 疫苗 小程序 二维码 华为 小米 淘宝 京东`
- 繁体词探测（均缺失）：
  - `臺灣 台灣 繁體 漢字 電腦 電話 軟體 網路 裡面 後面 頭髮 乾淨 颱風 檯燈 麵條 發現 說話 國家 學校 學生 醫生 醫院 圖書館`
- 异体字探测（存在）：
  - `裡 裏 臺 檯 颱 峯 羣 牀 祕 迴 綑 汙 蹟 跡 韻 傑 貓 夠 強 棄 麵 麪 鬱 籲 纔 隻 祇 衹 鐘 鍾 髮 乾 幹 榦 後 鑑 鑒`
- 生僻/粤语字探测（缺失）：
  - `麫 槑 氼 巭 嘦 嫑 忈 靐 龖 㵘 嘅 啲 咗 嘢 冚 攞`
- 扩展区探测（缺失）：`𠮷 𠮷野家 𠀀 𡈼`
