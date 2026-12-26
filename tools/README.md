# 离线评测工具

## 语料候选命中率

```bash
c++ -std=c++11 -I/tmp/stub -Iapp/src/main/jni/include \
  tools/corpus_eval.cpp app/src/main/jni/share/*.cpp -o /tmp/corpus_eval
/tmp/corpus_eval
```

需要可编译的 `android/log.h` 桩（仅用于宿主评测，不参与 APK 构建）。
评测覆盖 39 组多音字与日常词，输出 Top-1 / Top-3 命中率。
