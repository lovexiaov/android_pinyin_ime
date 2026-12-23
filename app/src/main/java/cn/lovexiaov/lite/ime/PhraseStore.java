/*
 * Copyright (C) 2026 The Android Pinyin IME contributors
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

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/**
 * Local-only store for user-defined common phrases (常用语).
 * Phrases are persisted as a JSON string array in private SharedPreferences.
 */
public class PhraseStore {
  private static final String TAG = "PhraseStore";
  private static final String PREFS_NAME = "user_phrases";
  private static final String KEY_PHRASES = "phrases";

  private static final int MAX_PHRASES = 200;
  private static final int MAX_PHRASE_LENGTH = 1000;

  private static PhraseStore sInstance;

  public static synchronized PhraseStore getInstance(Context context) {
    if (null == sInstance) {
      sInstance = new PhraseStore(context.getApplicationContext());
    }
    return sInstance;
  }

  private final SharedPreferences mPrefs;
  private final ArrayList<String> mPhrases = new ArrayList<String>();

  private PhraseStore(Context context) {
    this(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE));
  }

  /** Visible for tests. */
  PhraseStore(SharedPreferences prefs) {
    mPrefs = prefs;
    load();
  }

  public List<String> getPhrases() {
    return new ArrayList<String>(mPhrases);
  }

  public String getPhrase(int index) {
    if (index < 0 || index >= mPhrases.size()) return null;
    return mPhrases.get(index);
  }

  public boolean addPhrase(String text) {
    String value = normalize(text);
    if (null == value) return false;
    // Move duplicates to the top instead of storing them twice.
    for (int i = mPhrases.size() - 1; i >= 0; i--) {
      if (value.equals(mPhrases.get(i))) mPhrases.remove(i);
    }
    mPhrases.add(0, value);
    while (mPhrases.size() > MAX_PHRASES) {
      mPhrases.remove(mPhrases.size() - 1);
    }
    save();
    return true;
  }

  public boolean updatePhrase(int index, String text) {
    if (index < 0 || index >= mPhrases.size()) return false;
    String value = normalize(text);
    if (null == value) return false;
    // Editing a phrase without changing its text must be a no-op. Removing it
    // first and then setting the same index would overwrite the next phrase.
    if (value.equals(mPhrases.get(index))) return true;
    for (int i = mPhrases.size() - 1; i >= 0; i--) {
      if (i == index) continue;
      if (value.equals(mPhrases.get(i))) {
        mPhrases.remove(i);
        if (i < index) index--;
      }
    }
    mPhrases.set(index, value);
    save();
    return true;
  }

  public boolean removePhrase(int index) {
    if (index < 0 || index >= mPhrases.size()) return false;
    mPhrases.remove(index);
    save();
    return true;
  }

  public void clear() {
    mPhrases.clear();
    save();
  }

  private static String normalize(String text) {
    if (null == text) return null;
    String value = text.trim();
    if (value.length() == 0) return null;
    if (value.length() > MAX_PHRASE_LENGTH) {
      value = value.substring(0, MAX_PHRASE_LENGTH);
    }
    return value;
  }

  private void load() {
    String raw = mPrefs.getString(KEY_PHRASES, null);
    if (null == raw || raw.length() == 0) return;
    try {
      JSONArray array = new JSONArray(raw);
      for (int i = 0; i < array.length() && mPhrases.size() < MAX_PHRASES; i++) {
        String value = normalize(array.optString(i, null));
        if (null != value) mPhrases.add(value);
      }
    } catch (Exception e) {
      Log.w(TAG, "Unable to load phrases", e);
    }
  }

  private void save() {
    try {
      JSONArray array = new JSONArray();
      for (String phrase : mPhrases) array.put(phrase);
      mPrefs.edit().putString(KEY_PHRASES, array.toString()).apply();
    } catch (Exception e) {
      Log.w(TAG, "Unable to save phrases", e);
    }
  }
}
