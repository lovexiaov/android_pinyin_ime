LOCAL_PATH := $(call my-dir)

### shared library

include $(CLEAR_VARS)

LOCAL_SRC_FILES := \
	android/com_android_inputmethod_pinyin_PinyinDecoderService.cpp \
	share/dictbuilder.cpp \
	share/dictlist.cpp \
	share/dicttrie.cpp \
	share/lpicache.cpp \
	share/matrixsearch.cpp \
	share/mystdlib.cpp \
	share/ngram.cpp \
	share/pinyinime.cpp \
	share/searchutility.cpp \
	share/spellingtable.cpp \
	share/spellingtrie.cpp \
	share/splparser.cpp \
	share/userdict.cpp \
	share/utf16char.cpp \
	share/utf16reader.cpp \
	share/sync.cpp

LOCAL_C_INCLUDES += $(JNI_H_INCLUDE)
LOCAL_MODULE := libjni_pinyinime
# LOCAL_SHARED_LIBRARIES := libcutils_prebuilt libutils
LOCAL_MODULE_TAGS := optional
LOCAL_LDLIBS := -llog
# Align ELF LOAD segments to 16 KB so the same library loads on devices with
# 16 KB pages (Android 15+) without compatibility mode. NDK r28+ does this by
# default; the flag is harmless on 4 KB page devices.
LOCAL_LDFLAGS += -Wl,-z,max-page-size=16384

include $(BUILD_SHARED_LIBRARY)