# 如何做好一款体验超级好的中文输入法 · 产品与工程调研报告

> 调研日期：2026-12-26
> 调研视角：产品专家 / 交互设计 + 输入引擎 + Android 工程
> 调研方法：公开产品评测与交互拆解、学术论文、开源项目文档与源码、竞品实机走查（微信输入法 4.0.5 / Android 15 模拟器）、当前项目 `android_pinyin_ime` 源码与词库审计
> 配套文档：[IMELite UI/UX 设计方案 v2](ime-ui-ux-design.md)、[交互原型](ime-ui-ux-prototype.html)、[词库与字库调研报告](lexicon-review.md)、[走查证据](audit/)

---

## 0. 执行摘要：一句话结论

**「体验超级好」的中文输入法，不是功能最多的那个，而是「准、快、稳、不打扰、可信赖」五件事同时做到 90 分以上的那个。** 其中「准」（候选排序与容错纠错）决定上限，「快」（按键到上屏的延迟与选词步数）决定手感，「不打扰」（无广告、无弹窗、不擅自改状态）决定长期留存，「可信赖」（隐私与数据可控）在中文输入这个品类里是刚需而非加分项。

对 IMELite 这类**离线自用、1.6 MB 级**的输入法，最值得投入的依次是：① 词库质量与用户词自学习；② 容错纠错与模糊音；③ 按键延迟与触摸手势精度；④ 候选栏状态机与高频零层级；⑤ 明确的数据可控与隐私承诺。AI 问答、跨设备同步、皮肤商城等属于「超级 App 生态」的杠杆，不是通用好输入法的必要条件。

---

## 1. 先定义「好」：可度量的体验目标

### 1.1 学术与工业界的评测维度

中文 text entry 的经典评测把「速度」和「准确率」分开度量，再合成单一指标：

- **KSPC（Keystrokes Per Character，每字按键数）**：从敲击到上屏的总按键数 / 输出汉字数，直接反映选词效率；**MSD（Minimum String Distance）错误率**衡量文本正确性；**Correction Penalty（P）**基于 Fitts 定律与 Hick 定律给「回头修改」加惩罚，并转化为近似摊还成本 AAC，用于消除人类个体差异。见 Jiang 等人的 [An Automated Evaluation Metric for Chinese Text Entry (arXiv:0704.3662)](https://arxiv.org/abs/0704.3662)。
- **首候选命中率 / Top-3 命中率**：输入拼音后第一个候选就是目标词的概率，是「准」的最直接代理指标。
- **端到端延迟**：从按键事件到候选刷新/文本上屏。多方工程实践给出的经验阈值：Grammarly 指出键盘每次按键会在「几十毫秒」内并发跑完本地模型与建议流水线，任何几十毫秒的额外开销都会变成可见卡顿（[How Grammarly Built a Native Keyboard for Android](https://www.grammarly.com/blog/engineering/how-grammarly-built-a-native-keyboard-for-android/)）；Android 自定义 IME 工程笔记给出「全链路超过 200ms 用户即可感知迟滞，词典查询应控制在 50ms 内」（[Android Custom IME: InputMethodService, Process Isolation, and Candidates](https://xckevin.com/en/blog/android-custom-ime-inputmethodservice/)）。
- **启动时间**：Grammarly 把启动拆成 cold / warm / hot 三档——键盘是常驻服务，冷启动重建模型时用户会看到空白候选位，应重点压缩。
- **容错率**：拼错（如 `shenme` 打成 `shenem`）后仍能给出正确词的能力，见下文 CHIME。

### 1.2 产品专家视角的五层质量模型

| 层级 | 用户感知 | 关键指标 | 失败体感 |
| --- | --- | --- | --- |
| L1 准 | 「它懂我要打什么」 | 首候选命中率、长词/整句准确率、用户词复用率 | 反复翻页、造词记不住 |
| L2 快 | 「跟得上我的手」 | 按键延迟 < 50ms、候选刷新 < 200ms、KSPC | 打字掉字、候选慢半拍 |
| L3 稳 | 「不会坏、不会乱」 | 崩溃率、词库损坏恢复、状态一致性 | 输入中键盘消失、候选错乱 |
| L4 顺 | 「不用学就会」 | 手势可发现性、误触可撤销、设置可达性 | 隐藏手势靠猜、误清空无法恢复 |
| L5 安 | 「不窥探我」 | 网络请求数、权限数、数据清理能力 | 输入密码被上传、广告弹窗 |

> 产品判断：**L1 与 L2 是「必须做到」，L4 与 L5 是「差异化」，L3 是「一票否决」**。任何一层塌方，用户都会切回系统键盘。

---

## 2. 用户与场景：输入法不是「一个产品」，是「多个场景」

中文输入法每天被唤起数十次，但每次只停留几秒，是典型的**高频、碎片、上下文强依赖**工具。Grammarly 统计其 Android 原生键盘平均每用户每天使用 70+ 次；这个频次意味着**任何学习成本都会被放大 70 倍**。

按场景拆解需求：

| 场景 | 用户目标 | 关键能力 | 常见坑 |
| --- | --- | --- | --- |
| 聊天短句 | 快、带情绪 | 常用语、表情/颜文字、标点成对、拼写检查 | 表情入口太深、误触发送 |
| 长文/工作 | 准、连贯 | 整句输入、长词优先、上下文联想、光标移动 | 候选条频繁打断、整句被截断 |
| 中英混输 | 不用来回切换 | 中文态直出英文词、大小写智能、邮箱/网址识别 | 切模式后状态不记忆（App Store 用户反馈明确抱怨过） |
| 搜索/地址/人名 | 专有名词一次命中 | 用户词库、自造词、通讯录/常去词（离线可选） | 人名无法识别（微信键盘早期被吐槽点） |
| 密码/验证码/银行卡 | 绝对不泄露 | 敏感字段识别、禁用快照与云联想 | 手势清空缓存了密码文本 |
| 单手/大屏/横屏 | 拇指可达 | 单手模式、键盘高度/宽度可调、手势条避让 | 单手切换藏太深、横屏键帽过小 |
| 首次启用 | 30 秒内能用起来 | 极简启用引导、默认即最佳配置 | 6 选 1 布局、强制注册/授权 |

**场景化设计的核心洞察**（来自 [从交互设计角度，深度分析「微信键盘」](https://www.woshipm.com/evaluating/5711905.html) 与 [3600 字拆解微信键盘](https://www.woshipm.com/evaluating/5712648.html) 两篇交互拆解）：微信键盘把「键盘选择」收进二级面板、把「表情入口」做成可开关（关闭后发送键变大）、把「单手模式的低频调节」自动收起成三个点，都是**按使用频率而非功能清单来分配界面资源**——用户一辈子选不了几次键盘，就不该占主屏；表情重度用户需要它，轻度用户不该被它挤占空格/发送键。

---

## 3. 引擎层：好输入法的真正护城河

### 3.1 拼音切分与候选排序

AOSP PinyinIME（本项目即其衍生）采用 `MatrixSearch` + `DictTrie` + `NGram` 的经典架构：输入串先经 `SplParser` 做拼音切分，再在搜索矩阵中联合系统词库与用户词库生成候选，最后用 n-gram 语言模型打分排序（见 `app/src/main/jni/include/matrixsearch.h`、`dicttrie.cpp`）。这套架构轻量、可通过 Binder 独立进程运行（`PinyinDecoderService`），但**上限受制于两件事：词库规模/质量和语言模型上下文长度**。

工程侧的关键选择（[Android Custom IME](https://xckevin.com/en/blog/android-custom-ime-inputmethodservice/)）：
- **Trie / Double-Array Trie** 比 SQLite FTS 在拼音前缀查询上快约 3–5 倍，代价是约 2 倍内存；百万词条级别建议 Double-Array Trie 以兼顾 O(n) 查询与空间。
- **双缓冲 + 主线程只做刷新**：后台线程算候选，主线程 `submitList`，避免并发修改与 UI 闪烁；用户按键间隔通常 100–300ms，查询应 < 50ms。
- **动态自适应语言模型**：经典研究 [A Dynamic and Self-study Language Model Oriented to Chinese Characters Input (2006)](https://doi.org/10.1109/snpd-sawn.2006.3) 提出把通用语言模型与用户语言模型按权重组合，随输入行为自适应——这正是「越用越懂你」的数学基础。

### 3.2 容错纠错：从「模糊音」到「编辑距离」

模糊音（z/zh、n/l、in/ing 等）解决的是**方言与发音习惯**问题；而更广泛的打字错误（漏字母、多字母、替换、相邻键倒置）需要**容错拼音匹配**。

IJCAI 2011 的 [CHIME: An Efficient Error-Tolerant Chinese Pinyin Input Method](https://ijcai.org/proceedings/2011/424) 针对 `shenme` 误打成 `shenem` 这类问题，把拼写错误归为插入、删除、替换、换位四类，用编辑距离度量拼音相似度，在毫秒级返回候选，效果优于当时主流方法。CHIME 的参考文献体系也说明了这条技术线的积累：Kernighan/Brill & Moore 的噪声信道拼写纠错、Chen & Lee 的统计中文拼音输入、Gao 等人的中文语言模型统一框架、Ristad & Yianilos 的学习编辑距离。

**对 IMELite 的启示**：现有 `im_set_fuzzy_mask()` 只覆盖 9 组固定模糊音，属于「规则式容错」；下一步最高性价比的引擎升级是给搜索矩阵加**带权编辑距离/相邻键混淆**的容错分支（可控在 1 次编辑内，避免组合爆炸），而不是盲目堆词库。

### 3.3 词库工程：质量远比数量重要

开源词库的最佳范本是 [Rime 雾凇拼音（rime-ice）](https://dvel.me/posts/rime-ice/)，其设计值逐条学习：

- **分层词库**：`8105` 常用字表（默认）+ `41448` Unihan 大字表（可选）、`base` 两字词与调频、`ext` 扩展词、`tencent` 百万级扩展词（取自腾讯词向量，按权重排序）；另有英文词库 `en` ~20k 词、拆字反查、Emoji 映射、自定义短语。
- **语料来源可追溯**：《通用规范汉字表》、现代汉语常用词表、华宇野风词库、清华大学 [THUOCL](https://github.com/thunlp/THUOCL)、《现代汉语词典》《同义词词林》《新华成语大词典》，词频参考腾讯词向量。
- **全词库注音与多音字治理**：这是最容易被忽略的体验杀手。雾凇明确记录了「没发展」被 `mo fa zhan`（魔法战）打出来的坑，做法是保证大词库每个词只被一种音注音、手动注音其他音、并按权重百分比控制字表读音（如 `de` 权重 ×0.05 > `di`）。「的、长、血、熟、爪、薄」这类多音/文白异读词必须逐条校对。
- **两字词决定舒适度**：两字词重码最多，排序基本决定手感，因此单独成库、逐条注音调频。
- **长词优先 + 以词定字**：把长词提升到第 4 位、用 `[` `]` 取词首/词尾字，解决生僻字与长专名输入。
- **置顶候选不破坏造词**：`pin_cand_filter.lua` 只调整顺序、不创造新编码，避免自定义短语「占死编码」导致无法参与造词。

对照明星产品，微信输入法 3.5.2 也把「长按候选词固定至首位或删除」做进了候选栏（[IT之家报道](https://www.ithome.com/0/981/181.htm)）——**把候选排序的掌控权交给用户**，是离线输入法弥补云端词频不足的低成本高收益手段。

### 3.4 个性化与自学习：本地闭环怎么做

- **用户词库**：记录用户主动选择的多字候选、自造词，按时间衰减与频次加权；必须支持原子写入、容量上限、查看/单条删除/一键清空（Rime 的 `userdb` + 同步导出为可读 txt 是很好的设计）。
- **常用语参与拼音流程**：微信键盘支持「输入前 3 个字或拼音首字母调出常用语」，并可设置单字输入码（如 `vmail` → 邮箱）；IMELite 目前常用语完全独立于拼音候选（只在工具面板点选），这是效率上的明显落差。
- **上下文预测**：`getTextBeforeCursor()` 是跨进程 IPC 且依赖宿主 Editor 实现，可能为空或被截断（[Android Custom IME](https://xckevin.com/en/blog/android-custom-ime-inputmethodservice/)），因此预测必须做降级，不能强依赖。
- **敏感字段保护**：密码/验证码框必须禁用用户词学习、手势清空快照与任何上下文读取。IMELite 的 `handleDeleteGestureUp()` 已做 `isPasswordField()` 判断，方向正确。

---

## 4. 交互层：从「能用」到「丝滑」

### 4.1 候选栏是一个状态机，不是一条固定横幅

Grammarly 的工程博客提出用**状态驱动架构（state-driven / MVI）**管理候选条：候选条要同时容纳拼写候选、下词预测、语法提醒、同义词（用户停顿几秒后切换显示）与提示，靠 visibility 硬切换会失控（[Grammarly Engineering Blog](https://www.grammarly.com/blog/engineering/how-grammarly-built-a-native-keyboard-for-android/)）。

优秀实践的共同点：
1. **有编码 → 候选**：拼音胶囊 + 候选横排 + 展开更多；首候选强调但不刺眼。
2. **空闲 → 归还空间**：或显示高频快捷栏，或整条收起给应用多一行内容（微信输入法走查确认其空闲态不占空白条）。
3. **候选页保留能力入口**：切到候选态不能把剪贴/常用语/表情锁死（IMELite v2 方案的「候选态常驻工具键」即为此）。
4. **候选可控**：长按置顶/删除、翻页后自动回原点（Trime 被吐槽「水平滚动松手后位置乱跳、选完不回原点」正是反例，见 [开源安卓输入法比较：同文 vs 小企鹅](https://allanchain.github.io/blog/post/android-ime/)）。

### 4.2 键盘布局与人体工学

- **数字上标 / 上滑符**：QWERTY 首行右上角标 1–0，或上滑直接出数字，省掉切页；微信键盘需手动开启上滑数字，IMELite 已有 `swipe_up_labels` 可复用。
- **功能键分层**：字母键白底、功能键灰蓝底、主操作键（发送/回车）强调蓝反白；用底色与尺寸建立层级，不靠字号硬凑。
- **底行顺序按拇指热区定**：IMELite 用户最终确认的顺序为 `符 │ 123 │ 空格 │ 中/EN │ 发送`；微信输入法把「中/EN」与「发送」放右侧、空格居中偏左，本质一致。
- **尺寸可调**：微信键盘支持高度与宽度调节，且候选字大小滑杆标出「默认起点」，拖回即恢复（[3600 字拆解](https://www.woshipm.com/evaluating/5712648.html) 评为尼尔森「易取原则」范例）。IMELite 已有 4 档高度与单手模式，缺的是即时视觉锚点。
- **系统导航栏是框架资产**：Android 10/API 29 起手势导航下，IME 窗口底部由系统绘制「◀ 返回 + 手势横条 + 切换输入法」（`android:id/input_method_nav_back` / `input_method_nav_ime_switcher`）；Android 15 强制 edge-to-edge 后，输入法必须通过 `navigationBars().bottom` inset 把键盘顶到它上方（IMELite `PinyinIME.applyBottomInsetPadding()` 已实现）。点「返回」是 `requestHideSelf()` 收起键盘，点「切换输入法」弹系统选择器——**不重绘、不改写点击行为**。

### 4.3 手势与容错：把「隐藏技能」变成「可发现、可反悔」

- **删除键手势是行业共识，但触发方式各有取舍**：微信输入法 1.0.6 引入「长按删除键上滑清空」（[微信输入法官网更新日志](https://z.weixin.qq.com/)），并支持「左拉删除、右拉复原」（[3600 字拆解](https://www.woshipm.com/evaluating/5712648.html)）；新版微信输入法的「按住删除键上滑删整段、下滑撤回」被 [36氪评测](https://m.36kr.com/p/3420730938497159) 点名为效率亮点。IMELite 现有「上滑清空 / 下滑撤销 / 左滑删词」更直接（无需长按），且已在 `SkbContainer` 中做锚点约束与手势/普通点击分离，应保持——**但键帽不要塞小字**，改为首次点按气泡提示 + 清空后明确撤销反馈。
- **空格滑光标**：IMELite 已有，需加轻微 `‹ ›` 视觉提示降低发现成本。
- **防错原则**：微信键盘在手机静音时打开按键声音会主动提示「当前静音」（[3600 字拆解](https://www.woshipm.com/evaluating/5712648.html)）；IMELite 的「清空确认」「删除撤销」属同类思路，可继续扩展到「误触恢复」。
- **触摸分发必须自研**：默认 `onClick`/`onLongClick` 精度不够，键盘要在 `onTouchEvent` 中自己区分 tap / swipe / long-press，并对静态键做脏区域重绘（[Android Custom IME](https://xckevin.com/en/blog/android-custom-ime-inputmethodservice/) 实测可省约 70% 重复绘制）。

### 4.4 工具栏与设置的信息架构

- **频率决定层级**：微信键盘把低频的键盘选择、单手调节收进面板，把高频的剪贴/常用语/表情/设置常驻或一键可达；IMELite v2 采用「空闲态四快捷栏 + 候选态工具键」，并锁定工具面板与键盘同高（`PinyinIME.showToolPanel()` 用 `mInputView.getHeight()`），切换不引起应用重排。
- **工具面板与快捷栏语义必须一致**：快捷栏「剪贴/常用语/表情/设置」而面板「剪贴/常用语/表情/编辑」会造成认知错位（已在原型走查中修正：候选态工具键直达剪贴，Tab 顺序固定为剪贴/常用语/表情/编辑）。
- **设置页分组卡片 + 二级页**：把 9 组模糊音、三类数据清理从平铺长列表中收纳，整页可滚动，主分类不超过 4 组。

---

## 5. 隐私与安全：中文输入法的生死线

2024 年 4 月，多伦多大学 Citizen Lab 发布报告 **Report No. 175《The not-so-silent type》**，系统分析了百度、荣耀、华为、讯飞、OPPO、三星、腾讯、vivo、小米九家厂商的云拼音键盘，发现**九家中八家存在严重加密漏洞，可使网络窃听者完整还原用户按键内容**；此前对搜狗输入法（月活超 4.5 亿）的研究也发现其自定义加密 `EncryptWall` 存在 padding oracle 可解密按键（[Citizen Lab 研究页](https://citizenlab.ca/research/vulnerabilities-across-keyboard-apps-reveal-keystrokes-to-network-eavesdroppers/)；[USENIX Security '15 移动端 IME 泄露研究](https://files.usenix.org/s3fs-public/cdn/sec15-paper-chen-jin.pdf)；[ACM 论文：Chinese IME Network Security Protocols](https://dl.acm.org/doi/pdf/10.1145/3658644.3690302)）。国内安全媒体亦报道「九家厂商仅一家未发现传输问题」（[SecRSS 编译](https://www.secrss.com/articles/65596)）。

> 说明：Citizen Lab 原站在本次检索中超时，结论由 Exa/Tavily 检索摘要、PDF 摘要与多家二手报道交叉印证；具体漏洞细节以原报告为准。

**产品结论**：
1. **云输入能力与按键泄露风险高度相关**。对「自用输入法」而言，纯离线不是保守，而是**用最小架构成本换取最高信任**。
2. **隐私要可验证**：不申请任何危险权限、零网络请求、提供「清空剪贴板 / 清空常用语 / 清空用户词库」的显式入口，并在设置页写明「纯离线·无云同步」。
3. **密码框必须特殊处理**：不学习、不缓存、不弹候选联想、不做快照。

---

## 6. 竞品与开源实现对照

| 项目 | 定位与优势 | 值得借鉴 | 不照搬的理由 |
| --- | --- | --- | --- |
| **微信输入法 4.0.5**（实机走查） | 极简克制、拼写 Plus 场景生态、跨设备、支持 6 布局 + 5 种输入模式；候选栏白底胶囊、工具栏四项常驻、删除键上滑清空/下滑撤销 | 状态机候选栏、频率决定层级、候选可控（长按置顶/删除）、防错提示、键盘高宽可调 | 224 MB 包体、2 GB 级数据、AI/跨端/广告化倾向与自用离线定位冲突 |
| **搜狗 / 百度 / 讯飞 / 豆包** | 超大词库、语音、AI 写作、皮肤生态 | 词库持续运营、语音在长句场景的效率 | 商业化为先、云输入与权限面广、体积大 |
| **Rime + 雾凇拼音** | 开源、纯本地、词库质量与多音字治理标杆、高度可定制、长期周更 | 分层词库、全词库注音、两字词调频、置顶不破坏造词、以词定字、长词优先、自造词可读导出 | YAML 配置门槛高、移动端（Trime）候选横滚体验差、不适合开箱即用 |
| **Trime（同文）** | Rime 安卓前端，按键上下左右划全部可自定义 | 极致自定义能力 | 上手成本高、候选滚动位置乱跳、英文模式 Shift 大写锁定缺失、剪贴板不回主键盘（[实测对比](https://allanchain.github.io/blog/post/android-ime/)） |
| **fcitx5-android（小企鹅）** | 内置拼音、开箱即用、网格选词、剪贴板与设置体验好、接近 Gboard | 开箱即用 + 网格候选视图、原生感 UI | 自定义键盘与九宫格支持弱 |
| **Gboard** | 滑行输入、预测与纠错、多语言 | 滑行输入与 on-device 语言模型思路 | 依赖 Google 服务，国内不可用 |
| **Grammarly Keyboard** | 原生 IME + 状态驱动候选条 + 多流水线 | 状态机 UI、cold/warm/hot 启动优化、输入缓存一致性、UI Automator 测试 | 云端写作分析与本定位无关 |

---

## 7. 落到 IMELite：现状、差距与路线图

### 7.1 现状盘点（结合本仓库事实）

**已有优势**：
- 纯离线、仅振动权限、release ≈ 1.6 MB、支持 API 19+、16KB 页对齐；
- 原生 `MatrixSearch`/`DictTrie`/`NGram` 引擎 + 用户词库，1.0 MB `dict_pinyin.dat`；
- 完整工具面板（剪贴 40 / 常用语 200 / 表情最近 21）、分组手势、9 组模糊音、键盘高度与单手模式、快捷键帽设置；
- 已有 UI/UX 设计方案与可交互原型（`doc/ime-ui-ux-design.md`、`doc/ime-ui-ux-prototype.html`）。

**已识别的关键差距**（部分来自 [词库与字库调研报告](lexicon-review.md)）：

| 维度 | 现状 | 差距 |
| --- | --- | --- |
| 词库 | 16,462 单字、48,069 多字词、最长 4 字 | 仅为雾凇拼音量级的零头；缺 5+ 字长词、新词、繁体词、异形词校对 |
| 用户词库 | 自动学习选中候选 | 销毁时写盘、非原子、无上限、损坏即清空、`_put_lemma` 词频计算有 bug |
| 容错 | 9 组模糊音（规则式） | 无编辑距离容错，拼错字母/换位直接查不到 |
| 常用语 | 独立工具面板点选 | 不参与拼音候选流程，无自定义输入码 |
| 候选排序 | 引擎打分 | 无长按置顶 / 删词的用户控制权 |
| 候选栏 | 空闲四快捷栏 / 候选整条替换 | 已出 v2 方案与原型，待落地 |
| 候选可控 | 无 | 无长按置顶 / 删词 |
| 测试 | 基本空白 | 词库加载/损坏恢复、用户词计分、常用语 CRUD 均无回归用例 |
| 文档 | README 写「深色界面」 | 与 `colors.xml` 浅色主题冲突 |

### 7.2 分阶段路线图（按投入产出比排序）

**P0 · 数据安全与基础手感（最高优先）**
1. 修 `PhraseStore.updatePhrase`、`UserDict::_put_lemma` 词频计算；用户词库改原子写入 + 周期性落盘 + 容量上限 + 损坏恢复。
2. 候选态常驻「工具」入口、候选条降到 0.046 屏高与 20sp 字、空闲自动收起候选条默认开启（已在设计方案落地清单中）。
3. 补齐词库加载/用户词/常用语的单元测试与「输入拼音 → 工具 → 返回继续选词」回归用例。

**P1 · 「准」的跃迁**
4. 引入 1 次编辑距离的容错拼音搜索（插入/删除/替换/相邻键换位），与现有模糊音 mask 合并，控制查询 < 50ms。
5. 词库增量治理：从 THUOCL / 通用规范汉字表 / 雾凇 `base` 词库挑选高质量两字词与长词，逐条注音与调频，重点修多音字（的/长/血/熟/爪/薄）；维护 `extra_dict.txt` 增量脚本。
6. 候选长按「置顶首位 / 删除该词」，把排序控制权交给用户。
7. 删除键首次手势气泡（键帽保持干净）、空格 `‹ ›` 指示；设置页分组卡片 + 模糊音二级页 + 整页滚动。

**P2 · 「快」与「顺」的精修**
8. 数字上标可开关（Q~P 1..0）、底行固定为 `符 │ 123 │ 空格 │ 中/EN │ 发送`、工具面板与键盘严格同高。
9. 常用语接入拼音候选：命中前 3 字或自定义输入码时在候选栏给出快捷项，复用现有 `PhraseStore`。
10. 脏区域重绘与冷启动优化（词库 mmap / 懒加载扩展词库），建立按键延迟基线测量。

**P3 · 可选增强（守住离线底线）**
11. 用户词库导出/导入（可读文本，参考 Rime `userdb.txt`），便于备份与迁移。
12. 以词定字、日期/时间/金额大写等纯本地 Lua 式快捷翻译规则（用原生实现，不引入脚本引擎）。
13. 明确不做：云输入、AI 问答、跨设备同步、皮肤商城、广告与推送。

### 7.3 验收指标建议

| 指标 | 基线 | 目标 |
| --- | --- | --- |
| 按键→候选刷新 P95 | 待测 | < 50ms（全链路 < 200ms） |
| 自测语料首候选命中率 | 待测 | 逐版本提升，记录 Top-1 / Top-3 |
| 候选态工具入口可达性 | 不可达 | 一次点击，且不丢拼音编码 |
| 工具面板切换时应用高度变化 | 0 | 保持 0 |
| 用户词库写盘安全性 | 非原子 | 原子写 + 崩溃恢复 |
| 网络请求数 / 危险权限数 | 0 / 0 | 保持 0 / 0 |
| release APK | ~1.6 MB | 控制在 2.5 MB 内 |

---

## 8. 结语：产品专家的三条判断

1. **中文输入法的「超级体验」是复利，不是功能堆砌。** 词库每修一条多音字、用户词库每少丢一次、候选每少翻一页、延迟每少 10ms，都在用户每天 70 次输入里被乘起来。
2. **克制是最难的产品能力。** 微信键盘的成功在于「把功能藏在场景后面」，它的争议在于「体积和 AI 化」；对自用输入法，正确的一半是克制，另一半是坚决不接云端。
3. **离线输入法完全能做到「超级好用」，前提是把工程力气花在词库质量、容错算法、延迟与数据可靠性上**——这四件事没有一件需要联网，却覆盖了体验Differential的绝大部分。

---

## 参考资料

**产品与交互**
1. [从交互设计角度，深度分析「微信键盘」｜人人都是产品经理](https://www.woshipm.com/evaluating/5711905.html)
2. [3600 字拆解微信键盘丨地主家的小儿子真是又帅又有才｜人人都是产品经理](https://www.woshipm.com/evaluating/5712648.html)
3. [微信键盘全平台体验：最适合微信的输入法，但不适合所有人｜爱范儿](https://www.ifanr.com/app/1552354)
4. [新版微信输入法体验：张小龙站台的产品，承载着微信 AI 的野心？｜36氪](https://m.36kr.com/p/3420730938497159)
5. [微信输入法 3.5.2 版本更新：长按候选词置顶/删除｜IT之家](https://www.ithome.com/0/981/181.htm)
6. [微信输入法官网与更新日志](https://z.weixin.qq.com/)
7. [微信输入法 App Store 用户评价](https://apps.apple.com/cn/app/%E5%BE%AE%E4%BF%A1%E8%BE%93%E5%85%A5%E6%B3%95/id1618175312)
8. [RIME + 雾凇拼音，打造绝佳的开源文字输入体验｜少数派](https://sspai.com/post/89281)

**论文与评测方法**
9. [An Automated Evaluation Metric for Chinese Text Entry (arXiv:0704.3662)](https://arxiv.org/abs/0704.3662)
10. [CHIME: An Efficient Error-Tolerant Chinese Pinyin Input Method (IJCAI 2011)](https://ijcai.org/proceedings/2011/424)
11. [A Dynamic and Self-study Language Model Oriented to Chinese Characters Input (2006)](https://doi.org/10.1109/snpd-sawn.2006.3)
12. [You Shouldn't Collect My Secrets: Thwarting Sensitive Keystroke Leakage in Mobile IME Apps (USENIX Security '15)](https://files.usenix.org/s3fs-public/cdn/sec15-paper-chen-jin.pdf)
13. [The Not-So-Silent Type: Vulnerabilities in Chinese IME Keyboards' Network Security Protocols (ACM)](https://dl.acm.org/doi/pdf/10.1145/3658644.3690302)
14. [Citizen Lab Report No. 175: The Not-So-Silent Type](https://citizenlab.ca/research/vulnerabilities-across-keyboard-apps-reveal-keystrokes-to-network-eavesdroppers/)
15. [八大主流中文手机输入法曝出泄密漏洞｜SecRSS](https://www.secrss.com/articles/65596)

**开源项目与工程实践**
16. [RIME 官网](https://rime.im/) · [RIME 雾凇拼音配置文档](https://dvel.me/posts/rime-ice/) · [iDvel/rime-ice](https://github.com/iDvel/rime-ice)
17. [开源安卓输入法比较：同文 vs 小企鹅](https://allanchain.github.io/blog/post/android-ime/)
18. [fcitx5-android](https://github.com/fcitx5-android/fcitx5-android) · [osfans/trime](https://github.com/osfans/trime)
19. [AOSP PinyinIME: matrixsearch.cpp](https://android.googlesource.com/platform/packages/inputmethods/PinyinIME/+/7898d76cc005bbe1c5893a9f57439561e0771cc8/PinyinIME/jni/share/matrixsearch.cpp)
20. [How Grammarly Built a Native Keyboard for Android](https://www.grammarly.com/blog/engineering/how-grammarly-built-a-native-keyboard-for-android/)
21. [Android Custom IME: InputMethodService, Process Isolation, and Candidates](https://xckevin.com/en/blog/android-custom-ime-inputmethodservice/)

---

## 8. 实施状态回填（2026-12-26）

调研报告 7.2 路线图中的项目已按「完成一项、验证一项、提交一项」逐项落地：

| 报告条目 | 状态 | 提交 / 说明 |
| --- | --- | --- |
| P0-1 用户词库原子写盘/恢复/上限、PhraseStore 修复 | 已具备 | 既有提交 `6e64bb7` 已实现，经核查 |
| P0-2 候选条微信化、工具入口、空闲自动收起 | 已完成 | `1d1a880` |
| P0-3 回归测试 | 已完成 | `1d1a880` + 后续各单项提交；单元测试 13 项全过 |
| P1-4 拼写容错（等长倒置 + 相邻键替换） | 已完成 | `1d1a880`；39 组常用拼音 Top-1 回归 0 差异，原生增量搜索 19µs 均值 |
| P1-5 词库增量治理（现代词 175 条） | 已完成 | `7b33d27`；多音字逐条精校仍待后续 |
| P1-6 候选长按置顶/删除 | 已完成 | `1d1a880` |
| P1-7 手势气泡、空格提示、设置分组卡片/模糊音二级页 | 已完成 | `1d1a880`, `07f49e7`, `8a55923` |
| P2-8 数字上标、确认底行顺序、工具面板同高 | 已完成 | `1d1a880`, `73de6c1` |
| P2-9 常用语接入候选（自定义码 + 前 3 字拼音） | 已完成 | `1d1a880`, `77f1128` |
| P2-10 脏区域重绘 / 冷启动优化 | 已完成 | `9c93073` 按 mDirtyRect 裁剪局部重绘；增量搜索基线 24µs 均值 / 288µs 峰值（容错开），字典加载 699µs |
| P3-12b 以词定字 | 已完成 | `e59e576` 候选长按「取首字/取尾字」 |
| P1-5b 多音字短语精校 | 已完成 | `c601bbc` 补 5 条多音字短语；39 条语料 Top-1 84.6% / Top-3 92.3% |
| 客观语料评测 | 已完成 | `tools/corpus_eval.cpp` 可复现评测 |
| P3-11 用户词库导出/导入 | 已完成 | `0c60521`；修复 AOSP syncs_ 队列 bug，真机导出/导入全链路验证 |
| P3-12 本地快捷规则（日期/时间/金额） | 已完成 | `0c60521`, `d8a2875` |
| P3-13 明确不做云输入/AI/跨端/广告 | 已遵守 | 全程零网络请求、零危险权限 |
