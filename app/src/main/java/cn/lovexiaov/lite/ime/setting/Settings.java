/*
 * Copyright (C) 2009 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package cn.lovexiaov.lite.ime.setting;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;
import android.preference.PreferenceManager;

/**
 * Class used to maintain settings.
 */
public class Settings {
  private static final String ANDPY_CONFS_KEYSOUND_KEY = "Sound";
  private static final String ANDPY_CONFS_VIBRATE_KEY = "Vibrate";
  private static final String ANDPY_CONFS_PREDICTION_KEY = "Prediction";

  /** Preference key for keyboard height scale (must match settings.xml). */
  public static final String KEY_KEYBOARD_HEIGHT = "setting_keyboard_height";
  /** Preference key for collapsing the candidate strip while idle. */
  public static final String KEY_AUTO_COLLAPSE = "setting_auto_collapse_candidates";
  /** Preference key for sentence-start auto-capitalization in English. */
  public static final String KEY_AUTO_CAP = "setting_auto_cap";
  /** Preference key for the double-space period shortcut. */
  public static final String KEY_DOUBLE_SPACE = "setting_double_space_period";
  /** Preference key for one-handed keyboard alignment. */
  public static final String KEY_ONE_HANDED = "setting_one_handed";
  /** Preference key for Q..P digit superscripts. */
  public static final String KEY_DIGIT_SUPERSCRIPT = "setting_digit_superscript";
  /** Preference key for the subtle space-bar cursor-slide hint. */
  public static final String KEY_SPACE_SLIDE_HINT = "setting_space_slide_hint";

  public static final int ONE_HANDED_OFF = 0;
  public static final int ONE_HANDED_LEFT = 1;
  public static final int ONE_HANDED_RIGHT = 2;

  public static boolean isAutoCapitalizeEnabled(Context context) {
    if (null == context) return true;
    return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
        .getBoolean(KEY_AUTO_CAP, true);
  }

  public static boolean isDoubleSpacePeriodEnabled(Context context) {
    if (null == context) return true;
    return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
        .getBoolean(KEY_DOUBLE_SPACE, true);
  }

  public static int getOneHandedMode(Context context) {
    if (null == context) return ONE_HANDED_OFF;
    String value = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
        .getString(KEY_ONE_HANDED, "off");
    if ("left".equals(value)) return ONE_HANDED_LEFT;
    if ("right".equals(value)) return ONE_HANDED_RIGHT;
    return ONE_HANDED_OFF;
  }

  public static boolean isDigitSuperscriptEnabled(Context context) {
    if (null == context) return true;
    return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
        .getBoolean(KEY_DIGIT_SUPERSCRIPT, true);
  }

  public static boolean isSpaceSlideHintEnabled(Context context) {
    if (null == context) return true;
    return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
        .getBoolean(KEY_SPACE_SLIDE_HINT, true);
  }

  public static boolean isAutoCollapseCandidates(Context context) {
    if (null == context) return true;
    return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
        .getBoolean(KEY_AUTO_COLLAPSE, true);
  }

  public static String getKeyboardHeightValue(Context context) {
    if (null == context) return "1.0";
    return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
        .getString(KEY_KEYBOARD_HEIGHT, "1.0");
  }

  private static boolean mKeySound;
  private static boolean mVibrate;
  private static boolean mPrediction;

  private static Settings mInstance = null;

  private static int mRefCount = 0;

  private static SharedPreferences mSharedPref = null;

  protected Settings(SharedPreferences pref) {
    mSharedPref = pref;
    initConfs();
  }

  public static Settings getInstance(SharedPreferences pref) {
    if (mInstance == null) {
      mInstance = new Settings(pref);
    }
    mRefCount++;
    return mInstance;
  }

  public static void writeBack() {
    if (null == mSharedPref) return;
    Editor editor = mSharedPref.edit();
    editor.putBoolean(ANDPY_CONFS_VIBRATE_KEY, mVibrate);
    editor.putBoolean(ANDPY_CONFS_KEYSOUND_KEY, mKeySound);
    editor.putBoolean(ANDPY_CONFS_PREDICTION_KEY, mPrediction);
    editor.apply();
  }

  public static void releaseInstance() {
    mRefCount--;
    if (mRefCount == 0) {
      mInstance = null;
    }
  }

  private void initConfs() {
    mKeySound = mSharedPref.getBoolean(ANDPY_CONFS_KEYSOUND_KEY, true);
    mVibrate = mSharedPref.getBoolean(ANDPY_CONFS_VIBRATE_KEY, false);
    mPrediction = mSharedPref.getBoolean(ANDPY_CONFS_PREDICTION_KEY, true);
  }

  public static boolean getKeySound() {
    return mKeySound;
  }

  public static void setKeySound(boolean v) {
    if (mKeySound == v) return;
    mKeySound = v;
  }

  public static boolean getVibrate() {
    return mVibrate;
  }

  public static void setVibrate(boolean v) {
    if (mVibrate == v) return;
    mVibrate = v;
  }

  public static boolean getPrediction() {
    return mPrediction;
  }

  public static void setPrediction(boolean v) {
    if (mPrediction == v) return;
    mPrediction = v;
  }
}
