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

package cn.lovexiaov.lite.ime;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.content.res.Resources;
import android.os.IBinder;
import android.preference.PreferenceManager;
import android.util.Log;
import cn.lovexiaov.lite.ime.common.Environment;
import java.io.FileDescriptor;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;
import java.util.Vector;

/**
 * This class is used to separate the input method kernel in an individual
 * service so that both IME and IME-syncer can use it.
 */
public class PinyinDecoderService extends Service {
  native static boolean nativeImOpenDecoder(byte fn_sys_dict[], byte fn_usr_dict[]);

  native static boolean nativeImOpenDecoderFd(FileDescriptor fd, long startOffset, long length,
      byte fn_usr_dict[]);

  native static void nativeImSetMaxLens(int maxSpsLen, int maxHzsLen);

  native static void nativeImSetFuzzyMask(int mask);

  native static boolean nativeImCloseDecoder();

  native static int nativeImSearch(byte pyBuf[], int pyLen);

  native static int nativeImDelSearch(int pos, boolean is_pos_in_splid,
      boolean clear_fixed_this_step);

  native static void nativeImResetSearch();

  native static int nativeImAddLetter(byte ch);

  native static String nativeImGetPyStr(boolean decoded);

  native static int nativeImGetPyStrLen(boolean decoded);

  native static int[] nativeImGetSplStart();

  native static String nativeImGetChoice(int choiceId);

  native static int nativeImChoose(int choiceId);

  native static int nativeImCancelLastChoice();

  native static int nativeImGetFixedLen();

  native static boolean nativeImCancelInput();

  native static boolean nativeImFlushCache();

  native static boolean nativeImClearUserDict();
  native static boolean nativeImPinCandidateLemma(int candId);
  native static boolean nativeImRemoveCandidateLemma(int candId);

  native static int nativeImGetPredictsNum(String fixedStr);

  native static String nativeImGetPredictItem(int predictNo);

  // Sync related
  native static String nativeSyncUserDict(byte[] user_dict, String tomerge);

  native static boolean nativeSyncBegin(byte[] user_dict);

  native static boolean nativeSyncFinish();

  native static String nativeSyncGetLemmas();

  native static int nativeSyncPutLemmas(String tomerge);

  native static int nativeSyncGetLastCount();

  native static int nativeSyncGetTotalCount();

  native static boolean nativeSyncClearLastGot();

  native static int nativeSyncGetCapacity();

  // Fuzzy Pinyin mask bits. Keep in sync with SpellingParser (splparser.h).
  public static final int FUZZY_ZH_Z = 1 << 0;
  public static final int FUZZY_CH_C = 1 << 1;
  public static final int FUZZY_SH_S = 1 << 2;
  public static final int FUZZY_N_L = 1 << 3;
  public static final int FUZZY_F_H = 1 << 4;
  public static final int FUZZY_R_L = 1 << 5;
  public static final int FUZZY_AN_ANG = 1 << 6;
  public static final int FUZZY_EN_ENG = 1 << 7;
  public static final int FUZZY_IN_ING = 1 << 8;
  public static final int FUZZY_TYPO_TOLERANCE = 1 << 9;

  private final static int MAX_PATH_FILE_LENGTH = 100;
  private static boolean inited = false;
  private static boolean sNativeLoaded = false;

  private String mUsr_dict_file;

  static {
    try {
      System.loadLibrary("jni_pinyinime");
      sNativeLoaded = true;
    } catch (UnsatisfiedLinkError ule) {
      Log.e("PinyinDecoderService", "WARNING: Could not load jni_pinyinime natives", ule);
    }
  }

  /**
   * Reads the fuzzy Pinyin settings and builds the native bit mask.
   */
  public static int readFuzzyMask(Context context) {
    SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
    int mask = 0;
    // Spelling typo tolerance is independent of the dialect fuzzy-Pinyin
    // master switch, so it stays active even when fuzzy rules are off.
    if (prefs.getBoolean(context.getString(R.string.setting_typo_tolerance), false)) {
      mask |= FUZZY_TYPO_TOLERANCE;
    }
    if (!prefs.getBoolean(context.getString(R.string.setting_fuzzy_enabled), true)) {
      return mask;
    }
    if (prefs.getBoolean(context.getString(R.string.setting_fuzzy_zh_z), true))
      mask |= FUZZY_ZH_Z;
    if (prefs.getBoolean(context.getString(R.string.setting_fuzzy_ch_c), true))
      mask |= FUZZY_CH_C;
    if (prefs.getBoolean(context.getString(R.string.setting_fuzzy_sh_s), true))
      mask |= FUZZY_SH_S;
    if (prefs.getBoolean(context.getString(R.string.setting_fuzzy_n_l), true))
      mask |= FUZZY_N_L;
    if (prefs.getBoolean(context.getString(R.string.setting_fuzzy_f_h), false))
      mask |= FUZZY_F_H;
    if (prefs.getBoolean(context.getString(R.string.setting_fuzzy_r_l), false))
      mask |= FUZZY_R_L;
    if (prefs.getBoolean(context.getString(R.string.setting_fuzzy_an_ang), true))
      mask |= FUZZY_AN_ANG;
    if (prefs.getBoolean(context.getString(R.string.setting_fuzzy_en_eng), true))
      mask |= FUZZY_EN_ENG;
    if (prefs.getBoolean(context.getString(R.string.setting_fuzzy_in_ing), true))
      mask |= FUZZY_IN_ING;
    return mask;
  }

  /**
   * Applies the fuzzy Pinyin settings to the native decoder. The decoder and
   * the settings UI share one process, so no IPC is required.
   */
  public static void applyFuzzyMaskFromPrefs(Context context) {
    if (!sNativeLoaded) return;
    nativeImSetFuzzyMask(readFuzzyMask(context));
  }

  // Get file name of the specified dictionary
  private boolean getUsrDictFileName(byte usr_dict[]) {
    if (null == usr_dict || null == mUsr_dict_file) {
      return false;
    }
    // The buffer must also hold the trailing '\0'.
    if (mUsr_dict_file.length() >= usr_dict.length) {
      Log.e("PinyinDecoderService", "User dictionary path is too long: " + mUsr_dict_file);
      return false;
    }

    for (int i = 0; i < mUsr_dict_file.length(); i++)
      usr_dict[i] = (byte) mUsr_dict_file.charAt(i);
    usr_dict[mUsr_dict_file.length()] = 0;

    return true;
  }

  private void initPinyinEngine() {
    if (!sNativeLoaded) {
      Log.e("PinyinDecoderService", "Native library is unavailable; decoding is disabled");
      return;
    }

    byte usr_dict[];
    usr_dict = new byte[MAX_PATH_FILE_LENGTH];

    // Here is how we open a built-in dictionary for access through
    // a file descriptor...
    AssetFileDescriptor afd = null;
    try {
      afd = getResources().openRawResourceFd(R.raw.dict_pinyin);
      if (Environment.getInstance().needDebug()) {
        Log.i("foo", "Dict: start="
            + afd.getStartOffset()
            + ", length="
            + afd.getLength()
            + ", fd="
            + afd.getParcelFileDescriptor());
      }
      if (getUsrDictFileName(usr_dict)) {
        inited = nativeImOpenDecoderFd(afd.getFileDescriptor(), afd.getStartOffset(),
            afd.getLength(), usr_dict);
      }
      if (!inited) {
        Log.e("PinyinDecoderService", "Failed to open the pinyin dictionary");
      }
    } catch (Resources.NotFoundException e) {
      Log.e("PinyinDecoderService", "Built-in pinyin dictionary is missing", e);
    } finally {
      if (null != afd) {
        try {
          afd.close();
        } catch (IOException e) {
          // Ignore: the decoder has already consumed the descriptor.
        }
      }
    }
  }

  @Override public void onCreate() {
    super.onCreate();
    mUsr_dict_file = getFileStreamPath("usr_dict.dat").getPath();
    // This is a hack to make sure our "files" directory has been
    // created.
    try {
      openFileOutput("dummy", 0).close();
    } catch (FileNotFoundException e) {
    } catch (IOException e) {
    }

    initPinyinEngine();
    applyFuzzyMaskFromPrefs(this);
  }

  @Override public void onDestroy() {
    if (sNativeLoaded) {
      nativeImCloseDecoder();
    }
    inited = false;
    super.onDestroy();
  }

  private final IPinyinDecoderService.Stub mBinder = new IPinyinDecoderService.Stub() {
    public int getInt() {
      return 12345;
    }

    public void setMaxLens(int maxSpsLen, int maxHzsLen) {
      nativeImSetMaxLens(maxSpsLen, maxHzsLen);
    }

    public int imSearch(byte[] pyBuf, int pyLen) {
      return nativeImSearch(pyBuf, pyLen);
    }

    public int imDelSearch(int pos, boolean is_pos_in_splid, boolean clear_fixed_this_step) {
      return nativeImDelSearch(pos, is_pos_in_splid, clear_fixed_this_step);
    }

    public void imResetSearch() {
      nativeImResetSearch();
    }

    public int imAddLetter(byte ch) {
      return nativeImAddLetter(ch);
    }

    public String imGetPyStr(boolean decoded) {
      return nativeImGetPyStr(decoded);
    }

    public int imGetPyStrLen(boolean decoded) {
      return nativeImGetPyStrLen(decoded);
    }

    public int[] imGetSplStart() {
      return nativeImGetSplStart();
    }

    public String imGetChoice(int choiceId) {
      return nativeImGetChoice(choiceId);
    }

    public String imGetChoices(int choicesNum) {
      String retStr = null;
      for (int i = 0; i < choicesNum; i++) {
        if (null == retStr) {
          retStr = nativeImGetChoice(i);
        } else {
          retStr += " " + nativeImGetChoice(i);
        }
      }
      return retStr;
    }

    public List<String> imGetChoiceList(int choicesStart, int choicesNum, int sentFixedLen) {
      Vector<String> choiceList = new Vector<String>();
      for (int i = choicesStart; i < choicesStart + choicesNum; i++) {
        String retStr = nativeImGetChoice(i);
        if (0 == i) retStr = retStr.substring(sentFixedLen);
        choiceList.add(retStr);
      }
      return choiceList;
    }

    public int imChoose(int choiceId) {
      return nativeImChoose(choiceId);
    }

    public int imCancelLastChoice() {
      return nativeImCancelLastChoice();
    }

    public int imGetFixedLen() {
      return nativeImGetFixedLen();
    }

    public boolean imCancelInput() {
      return nativeImCancelInput();
    }

    public void imFlushCache() {
      nativeImFlushCache();
    }

    public int imGetPredictsNum(String fixedStr) {
      return nativeImGetPredictsNum(fixedStr);
    }

    public String imGetPredictItem(int predictNo) {
      return nativeImGetPredictItem(predictNo);
    }

    public List<String> imGetPredictList(int predictsStart, int predictsNum) {
      Vector<String> predictList = new Vector<String>();
      for (int i = predictsStart; i < predictsStart + predictsNum; i++) {
        predictList.add(nativeImGetPredictItem(i));
      }
      return predictList;
    }

    public String syncUserDict(String tomerge) {
      byte usr_dict[];
      usr_dict = new byte[MAX_PATH_FILE_LENGTH];

      if (getUsrDictFileName(usr_dict)) {
        return nativeSyncUserDict(usr_dict, tomerge);
      }
      return null;
    }

    public boolean syncBegin() {
      byte usr_dict[];
      usr_dict = new byte[MAX_PATH_FILE_LENGTH];

      if (getUsrDictFileName(usr_dict)) {
        return nativeSyncBegin(usr_dict);
      }
      return false;
    }

    public void syncFinish() {
      nativeSyncFinish();
    }

    public int syncPutLemmas(String tomerge) {
      return nativeSyncPutLemmas(tomerge);
    }

    public String syncGetLemmas() {
      return nativeSyncGetLemmas();
    }

    public int syncGetLastCount() {
      return nativeSyncGetLastCount();
    }

    public int syncGetTotalCount() {
      return nativeSyncGetTotalCount();
    }

    public void syncClearLastGot() {
      nativeSyncClearLastGot();
    }

    public int imSyncGetCapacity() {
      return nativeSyncGetCapacity();
    }

    @Override public boolean imPinCandidateLemma(int candId) {
      return nativeImPinCandidateLemma(candId);
    }

    @Override public boolean imRemoveCandidateLemma(int candId) {
      return nativeImRemoveCandidateLemma(candId);
    }

    /** Exports learned lemmas as UTF-16 sync records ("pinyin,word,freq,lmt;"). */
    @Override public String exportUserDict() {
      if (!syncBegin()) return null;
      StringBuilder out = new StringBuilder();
      try {
        String chunk;
        while (null != (chunk = syncGetLemmas())) {
          if (chunk.length() == 0) break;
          out.append(chunk);
          int count = syncGetLastCount();
          if (count <= 0) break;
          syncClearLastGot();
        }
      } finally {
        syncFinish();
      }
      return out.toString();
    }

    /** Imports UTF-16 sync records; returns the number of newly added lemmas. */
    @Override public int importUserDict(String data) {
      if (null == data || data.length() == 0) return 0;
      if (!syncBegin()) return 0;
      int added = 0;
      try {
        // put_lemmas expects records separated by ';', terminated with a final ';'.
        String normalized = data.endsWith(";") ? data : data + ";";
        added = nativeSyncPutLemmas(normalized);
      } finally {
        syncFinish();
      }
      return added;
    }

    public boolean clearUserDict() {
      if (!sNativeLoaded) return false;
      boolean cleared = nativeImClearUserDict();
      if (!cleared) {
        Log.w("PinyinDecoderService", "Native user dictionary clear failed");
      }
      return cleared;
    }
  };

  @Override public IBinder onBind(Intent intent) {
    return mBinder;
  }
}
