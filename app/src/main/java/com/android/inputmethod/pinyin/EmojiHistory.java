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

package com.android.inputmethod.pinyin;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** Remembers recently used emoji, persisted locally. */
public class EmojiHistory {
  private static final String TAG = "EmojiHistory";
  private static final String PREFS_NAME = "emoji_history";
  private static final String KEY_RECENT = "recent";
  private static final int MAX_RECENT = 21;

  private static EmojiHistory sInstance;

  public static synchronized EmojiHistory getInstance(Context context) {
    if (null == sInstance) {
      sInstance = new EmojiHistory(context.getApplicationContext());
    }
    return sInstance;
  }

  private final SharedPreferences mPrefs;
  private final ArrayList<String> mRecent = new ArrayList<String>();

  private EmojiHistory(Context context) {
    mPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    load();
  }

  public List<String> getRecent() {
    return new ArrayList<String>(mRecent);
  }

  public void record(String emoji) {
    if (TextUtils.isEmpty(emoji)) return;
    for (int i = mRecent.size() - 1; i >= 0; i--) {
      if (emoji.equals(mRecent.get(i))) mRecent.remove(i);
    }
    mRecent.add(0, emoji);
    while (mRecent.size() > MAX_RECENT) {
      mRecent.remove(mRecent.size() - 1);
    }
    save();
  }

  public void clear() {
    mRecent.clear();
    save();
  }

  private void load() {
    String raw = mPrefs.getString(KEY_RECENT, null);
    if (TextUtils.isEmpty(raw)) return;
    try {
      JSONArray array = new JSONArray(raw);
      for (int i = 0; i < array.length() && mRecent.size() < MAX_RECENT; i++) {
        String value = array.optString(i, null);
        if (!TextUtils.isEmpty(value)) mRecent.add(value);
      }
    } catch (Exception e) {
      Log.w(TAG, "Unable to load recent emoji", e);
    }
  }

  private void save() {
    try {
      JSONArray array = new JSONArray();
      for (String value : mRecent) array.put(value);
      mPrefs.edit().putString(KEY_RECENT, array.toString()).apply();
    } catch (Exception e) {
      Log.w(TAG, "Unable to save recent emoji", e);
    }
  }
}
