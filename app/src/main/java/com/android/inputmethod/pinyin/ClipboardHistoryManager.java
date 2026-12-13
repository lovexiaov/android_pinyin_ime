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

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * A small, fully local clipboard history. It listens for clipboard changes
 * while the IME is alive, de-duplicates entries and keeps the most recent
 * {@link #MAX_ENTRIES} items in SharedPreferences so they survive restarts.
 *
 * Nothing leaves the device: there is no network access in this app.
 */
public class ClipboardHistoryManager implements ClipboardManager.OnPrimaryClipChangedListener {
  private static final String TAG = "ClipboardHistory";
  private static final String PREFS_NAME = "clipboard_history";
  private static final String KEY_ENTRIES = "entries";

  /** How many clips to keep. */
  private static final int MAX_ENTRIES = 40;
  /** Ignore absurdly large clips so the preference file stays small. */
  private static final int MAX_ENTRY_LENGTH = 4000;

  public static class Entry {
    public final String text;
    public final long time;

    Entry(String text, long time) {
      this.text = text;
      this.time = time;
    }
  }

  private static ClipboardHistoryManager sInstance;

  public static synchronized ClipboardHistoryManager getInstance(Context context) {
    if (null == sInstance) {
      sInstance = new ClipboardHistoryManager(context.getApplicationContext());
    }
    return sInstance;
  }

  private final Context mContext;
  private final ClipboardManager mClipboardManager;
  private final SharedPreferences mPrefs;
  private final ArrayList<Entry> mEntries = new ArrayList<Entry>();
  private boolean mListening = false;
  /** Last clip text seen, so re-reading the primary clip does not duplicate. */
  private String mLastCaptured;

  private ClipboardHistoryManager(Context context) {
    mContext = context;
    mClipboardManager = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
    mPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    load();
  }

  public void startListening() {
    if (mListening || null == mClipboardManager) return;
    mClipboardManager.addPrimaryClipChangedListener(this);
    mListening = true;
  }

  public void stopListening() {
    if (!mListening || null == mClipboardManager) return;
    mClipboardManager.removePrimaryClipChangedListener(this);
    mListening = false;
  }

  @Override public void onPrimaryClipChanged() {
    captureCurrent();
  }

  /**
   * Reads the current system clipboard and records it. Safe to call at any
   * time; failures (e.g. clipboard access restricted by the OS) are ignored.
   */
  public void captureCurrent() {
    if (null == mClipboardManager) return;
    try {
      ClipData clip = mClipboardManager.getPrimaryClip();
      if (null == clip || clip.getItemCount() == 0) return;
      CharSequence text = clip.getItemAt(0).coerceToText(mContext);
      if (null != text) {
        String value = text.toString();
        if (value.equals(mLastCaptured)) return;
        mLastCaptured = value;
        addEntry(value);
      }
    } catch (Exception e) {
      Log.w(TAG, "Unable to read the clipboard", e);
    }
  }

  public void addEntry(String text) {
    if (TextUtils.isEmpty(text)) return;
    if (text.length() > MAX_ENTRY_LENGTH) {
      text = text.substring(0, MAX_ENTRY_LENGTH);
    }
    if (!mEntries.isEmpty() && text.equals(mEntries.get(0).text)) {
      return;
    }
    for (int i = mEntries.size() - 1; i >= 0; i--) {
      if (text.equals(mEntries.get(i).text)) mEntries.remove(i);
    }
    mEntries.add(0, new Entry(text, System.currentTimeMillis()));
    while (mEntries.size() > MAX_ENTRIES) {
      mEntries.remove(mEntries.size() - 1);
    }
    save();
  }

  public List<Entry> getEntries() {
    return new ArrayList<Entry>(mEntries);
  }

  public void clear() {
    mEntries.clear();
    save();
  }

  private void load() {
    String raw = mPrefs.getString(KEY_ENTRIES, null);
    if (TextUtils.isEmpty(raw)) return;
    try {
      JSONArray array = new JSONArray(raw);
      for (int i = 0; i < array.length() && mEntries.size() < MAX_ENTRIES; i++) {
        JSONObject item = array.getJSONObject(i);
        String text = item.optString("text", null);
        if (!TextUtils.isEmpty(text)) {
          mEntries.add(new Entry(text, item.optLong("time", 0)));
        }
      }
    } catch (Exception e) {
      Log.w(TAG, "Unable to load clipboard history", e);
    }
  }

  private void save() {
    try {
      JSONArray array = new JSONArray();
      for (Entry entry : mEntries) {
        JSONObject item = new JSONObject();
        item.put("text", entry.text);
        item.put("time", entry.time);
        array.put(item);
      }
      mPrefs.edit().putString(KEY_ENTRIES, array.toString()).apply();
    } catch (Exception e) {
      Log.w(TAG, "Unable to save clipboard history", e);
    }
  }
}
