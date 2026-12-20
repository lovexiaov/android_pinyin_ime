LOCAL_PATH:= $(call my-dir)
include $(CLEAR_VARS)

LOCAL_SRC_FILES := \
         $(call all-subdir-java-files) \
         cn/lovexiaov/lite/ime/IPinyinDecoderService.aidl

LOCAL_MODULE := cn.lovexiaov.lite.ime.lib

include $(BUILD_STATIC_JAVA_LIBRARY)
