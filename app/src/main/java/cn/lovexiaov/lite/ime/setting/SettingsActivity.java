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

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceManager;
import android.preference.PreferenceScreen;
import android.util.Log;
import android.widget.Toast;

import cn.lovexiaov.lite.ime.ClipboardHistoryManager;
import cn.lovexiaov.lite.ime.IPinyinDecoderService;
import cn.lovexiaov.lite.ime.PhraseStore;
import cn.lovexiaov.lite.ime.PinyinDecoderService;
import cn.lovexiaov.lite.ime.R;

/**
 * Setting activity of Pinyin IME.
 */
public class SettingsActivity extends PreferenceActivity
    implements Preference.OnPreferenceChangeListener, Preference.OnPreferenceClickListener {

  private static final String TAG = "SettingsActivity";

  private static final int[] FUZZY_RULE_KEYS = {
      R.string.setting_fuzzy_zh_z,
      R.string.setting_fuzzy_ch_c,
      R.string.setting_fuzzy_sh_s,
      R.string.setting_fuzzy_n_l,
      R.string.setting_fuzzy_f_h,
      R.string.setting_fuzzy_r_l,
      R.string.setting_fuzzy_an_ang,
      R.string.setting_fuzzy_en_eng,
      R.string.setting_fuzzy_in_ing
  };

  private CheckBoxPreference mKeySoundPref;
  private CheckBoxPreference mVibratePref;
  private CheckBoxPreference mPredictionPref;
  private CheckBoxPreference mFuzzyEnabledPref;
  private ListPreference mKeyboardHeightPref;
  private ListPreference mOneHandedPref;

  @Override protected void onCreate(Bundle savedInstanceState) {
    setTheme(R.style.SettingsTheme);
    super.onCreate(savedInstanceState);
    // Apply defaults for keys that have never been written, without touching
    // values the user already changed.
    PreferenceManager.setDefaultValues(this, R.xml.settings, true);
    addPreferencesFromResource(R.xml.settings);

    PreferenceScreen prefSet = getPreferenceScreen();

    mKeySoundPref =
        (CheckBoxPreference) prefSet.findPreference(getString(R.string.setting_sound_key));
    mVibratePref =
        (CheckBoxPreference) prefSet.findPreference(getString(R.string.setting_vibrate_key));
    mPredictionPref =
        (CheckBoxPreference) prefSet.findPreference(getString(R.string.setting_prediction_key));
    PreferenceScreen fuzzyScreen =
        (PreferenceScreen) prefSet.findPreference(getString(R.string.setting_fuzzy_screen_key));
    mFuzzyEnabledPref = fuzzyScreen == null ? null :
        (CheckBoxPreference) fuzzyScreen.findPreference(getString(R.string.setting_fuzzy_enabled));
    mKeyboardHeightPref =
        (ListPreference) prefSet.findPreference(getString(R.string.setting_keyboard_height_key));
    mOneHandedPref =
        (ListPreference) prefSet.findPreference(getString(R.string.setting_one_handed_key));

    prefSet.setOnPreferenceChangeListener(this);
    if (null != mFuzzyEnabledPref) {
      mFuzzyEnabledPref.setOnPreferenceChangeListener(this);
    }
    if (null != mKeyboardHeightPref) {
      mKeyboardHeightPref.setOnPreferenceChangeListener(this);
    }
    if (null != mOneHandedPref) {
      mOneHandedPref.setOnPreferenceChangeListener(this);
    }
    Preference clearClipboard = prefSet.findPreference(
        getString(R.string.setting_clear_clipboard_key));
    if (null != clearClipboard) clearClipboard.setOnPreferenceClickListener(this);
    Preference clearPhrases = prefSet.findPreference(
        getString(R.string.setting_clear_phrases_key));
    if (null != clearPhrases) clearPhrases.setOnPreferenceClickListener(this);
    Preference clearLearning = prefSet.findPreference(
        getString(R.string.setting_clear_learning_key));
    Preference exportUserDict = prefSet.findPreference(
        getString(R.string.setting_export_userdict_key));
    if (null != exportUserDict) exportUserDict.setOnPreferenceClickListener(this);
    Preference importUserDict = prefSet.findPreference(
        getString(R.string.setting_import_userdict_key));
    if (null != importUserDict) importUserDict.setOnPreferenceClickListener(this);
    if (null != clearLearning) clearLearning.setOnPreferenceClickListener(this);

    Settings.getInstance(PreferenceManager.getDefaultSharedPreferences(getApplicationContext()));

    updateWidgets();
  }

  @Override protected void onResume() {
    super.onResume();
    updateWidgets();
  }

  @Override protected void onDestroy() {
    Settings.releaseInstance();
    super.onDestroy();
  }

  @Override protected void onPause() {
    super.onPause();
    Settings.setKeySound(mKeySoundPref.isChecked());
    Settings.setVibrate(mVibratePref.isChecked());
    Settings.setPrediction(mPredictionPref.isChecked());

    Settings.writeBack();

    // Fuzzy Pinyin toggles take effect immediately; the decoder runs in the
    // same process as this activity.
    PinyinDecoderService.applyFuzzyMaskFromPrefs(getApplicationContext());
  }

  @Override public boolean onPreferenceChange(Preference preference, Object newValue) {
    if (preference == mKeyboardHeightPref && null != newValue) {
      updateKeyboardHeightSummary(String.valueOf(newValue));
    } else if (preference == mOneHandedPref && null != newValue) {
      updateOneHandedSummary(String.valueOf(newValue));
    } else if (preference == mFuzzyEnabledPref && null != newValue) {
      updateFuzzyRulePrefsEnabled(Boolean.TRUE.equals(newValue));
      getWindow().getDecorView().post(new Runnable() {
        @Override public void run() {
          PinyinDecoderService.applyFuzzyMaskFromPrefs(getApplicationContext());
        }
      });
    }
    return true;
  }

  @Override public boolean onPreferenceClick(Preference preference) {
    String key = preference.getKey();
    if (null == key) return false;
    if (key.equals(getString(R.string.setting_clear_clipboard_key))) {
      confirmClear(R.string.setting_clear_clipboard_message, new Runnable() {
        @Override public void run() {
          ClipboardHistoryManager.getInstance(SettingsActivity.this).clear();
        }
      });
      return true;
    }
    if (key.equals(getString(R.string.setting_clear_phrases_key))) {
      confirmClear(R.string.setting_clear_phrases_message, new Runnable() {
        @Override public void run() {
          PhraseStore.getInstance(SettingsActivity.this).clear();
        }
      });
      return true;
    }
    if (key.equals(getString(R.string.setting_export_userdict_key))) {
      exportUserDict();
      return true;
    }
    if (key.equals(getString(R.string.setting_import_userdict_key))) {
      importUserDict();
      return true;
    }
    if (key.equals(getString(R.string.setting_clear_learning_key))) {
      confirmClear(R.string.setting_clear_learning_message, new Runnable() {
        @Override public void run() {
          clearLearningData();
        }
      });
      return true;
    }
    return false;
  }

  private void confirmClear(int messageRes, final Runnable onConfirmed) {
    new AlertDialog.Builder(this)
        .setTitle(R.string.setting_clear_confirm_title)
        .setMessage(messageRes)
        .setPositiveButton(R.string.setting_clear_ok,
            new DialogInterface.OnClickListener() {
              @Override public void onClick(DialogInterface dialog, int which) {
                onConfirmed.run();
              }
            })
        .setNegativeButton(android.R.string.cancel, null)
        .show();
  }

  private static final int REQUEST_IMPORT_USERDICT = 4321;

  private void withDecoder(DecoderAction action) {
    Intent intent = new Intent(this, PinyinDecoderService.class);
    final ServiceConnection connection = new ServiceConnection() {
      @Override public void onServiceConnected(ComponentName name, IBinder binder) {
        try {
          IPinyinDecoderService decoder = IPinyinDecoderService.Stub.asInterface(binder);
          if (null != decoder) action.run(decoder);
        } catch (RemoteException e) {
          Log.w(TAG, "Decoder call failed", e);
        } finally {
          try { unbindService(this); } catch (IllegalArgumentException e) {}
        }
      }
      @Override public void onServiceDisconnected(ComponentName name) {}
    };
    try {
      bindService(intent, connection, Context.BIND_AUTO_CREATE);
    } catch (SecurityException e) {
      Log.w(TAG, "Unable to bind decoder service", e);
    }
  }

  private interface DecoderAction {
    void run(IPinyinDecoderService decoder) throws RemoteException;
  }

  private void exportUserDict() {
    withDecoder(new DecoderAction() {
      @Override public void run(IPinyinDecoderService decoder) throws RemoteException {
        String content = decoder.exportUserDict();
        if (null == content || content.length() == 0) {
          Toast.makeText(SettingsActivity.this, R.string.setting_userdict_export_empty,
              Toast.LENGTH_SHORT).show();
          return;
        }
        try {
          File dir = Environment.getExternalStoragePublicDirectory(
              Environment.DIRECTORY_DOWNLOADS);
          if (null == dir || (!dir.exists() && !dir.mkdirs())) {
            dir = getExternalFilesDir(null);
          }
          if (null == dir) throw new IOException("No external files dir");
          File out = new File(dir, "IMELite-userdict.txt");
          FileOutputStream fos = new FileOutputStream(out, false);
          try {
            fos.write(content.getBytes("UTF-16LE"));
          } finally {
            fos.close();
          }
          Toast.makeText(SettingsActivity.this, R.string.setting_userdict_export_done,
              Toast.LENGTH_SHORT).show();
        } catch (IOException e) {
          Log.w(TAG, "Unable to export user dictionary", e);
          Toast.makeText(SettingsActivity.this, R.string.setting_userdict_export_failed,
              Toast.LENGTH_SHORT).show();
        }
      }
    });
  }

  private void importUserDict() {
    Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
    intent.setType("text/plain");
    intent.addCategory(Intent.CATEGORY_OPENABLE);
    try {
      startActivityForResult(Intent.createChooser(intent, getString(R.string.setting_import_userdict_title)),
          REQUEST_IMPORT_USERDICT);
    } catch (ActivityNotFoundException e) {
      Toast.makeText(this, R.string.setting_userdict_import_failed, Toast.LENGTH_SHORT).show();
    }
  }

  @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);
    if (REQUEST_IMPORT_USERDICT != requestCode || RESULT_OK != resultCode
        || null == data || null == data.getData()) return;
    final Uri uri = data.getData();
    withDecoder(new DecoderAction() {
      @Override public void run(IPinyinDecoderService decoder) throws RemoteException {
        String content = null;
        InputStream is = null;
        try {
          is = getContentResolver().openInputStream(uri);
          if (null != is) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            content = new String(bos.toByteArray(), "UTF-16LE");
          }
        } catch (Exception e) {
          Log.w(TAG, "Unable to read user dictionary file", e);
        } finally {
          if (null != is) try { is.close(); } catch (IOException e) {}
        }
        if (null == content || content.trim().length() == 0) {
          Toast.makeText(SettingsActivity.this, R.string.setting_userdict_import_empty,
              Toast.LENGTH_SHORT).show();
          return;
        }
        int added = decoder.importUserDict(content);
        Toast.makeText(SettingsActivity.this,
            getString(R.string.setting_userdict_import_done, added),
            Toast.LENGTH_SHORT).show();
      }
    });
  }

  private void clearLearningData() {
    Intent intent = new Intent(this, PinyinDecoderService.class);
    final ServiceConnection connection = new ServiceConnection() {
      @Override public void onServiceConnected(ComponentName name, IBinder service) {
        IPinyinDecoderService decoder = IPinyinDecoderService.Stub.asInterface(service);
        boolean cleared = false;
        try {
          if (null != decoder) cleared = decoder.clearUserDict();
        } catch (RemoteException e) {
          Log.w(TAG, "Unable to clear user dictionary", e);
        }
        Toast.makeText(SettingsActivity.this,
            cleared ? R.string.setting_clear_learning_done
                    : R.string.setting_clear_learning_failed,
            Toast.LENGTH_SHORT).show();
        try {
          unbindService(this);
        } catch (IllegalArgumentException e) {
          // Already unbound.
        }
      }

      @Override public void onServiceDisconnected(ComponentName name) {
      }
    };
    try {
      if (!bindService(intent, connection, Context.BIND_AUTO_CREATE)) {
        Log.w(TAG, "Unable to bind decoder service to clear learning data");
      }
    } catch (SecurityException e) {
      Log.w(TAG, "Unable to bind decoder service", e);
    }
  }

  private void updateWidgets() {
    mKeySoundPref.setChecked(Settings.getKeySound());
    mVibratePref.setChecked(Settings.getVibrate());
    mPredictionPref.setChecked(Settings.getPrediction());
    if (null != mFuzzyEnabledPref) {
      updateFuzzyRulePrefsEnabled(mFuzzyEnabledPref.isChecked());
    }
    if (null != mKeyboardHeightPref) {
      updateKeyboardHeightSummary(mKeyboardHeightPref.getValue());
    }
    if (null != mOneHandedPref) {
      updateOneHandedSummary(mOneHandedPref.getValue());
    }
  }

  private void updateKeyboardHeightSummary(String value) {
    if (null == mKeyboardHeightPref) return;
    int index = mKeyboardHeightPref.findIndexOfValue(value);
    if (index >= 0) {
      mKeyboardHeightPref.setSummary(mKeyboardHeightPref.getEntries()[index]);
    }
  }

  private void updateOneHandedSummary(String value) {
    if (null == mOneHandedPref) return;
    int index = mOneHandedPref.findIndexOfValue(value);
    if (index >= 0) {
      mOneHandedPref.setSummary(mOneHandedPref.getEntries()[index]);
    }
  }

  private void updateFuzzyRulePrefsEnabled(boolean enabled) {
    PreferenceScreen root = getPreferenceScreen();
    if (null == root) return;
    PreferenceScreen fuzzyScreen =
        (PreferenceScreen) root.findPreference(getString(R.string.setting_fuzzy_screen_key));
    if (null == fuzzyScreen) return;
    for (int keyRes : FUZZY_RULE_KEYS) {
      Preference pref = fuzzyScreen.findPreference(getString(keyRes));
      if (null != pref) pref.setEnabled(enabled);
    }
  }

}
