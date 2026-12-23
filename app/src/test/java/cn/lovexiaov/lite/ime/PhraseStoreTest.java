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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

public class PhraseStoreTest {

  @Test public void addMovesDuplicateToTopAndPersists() {
    FakePrefs prefs = new FakePrefs();
    PhraseStore store = new PhraseStore(prefs);
    assertTrue(store.addPhrase("一"));
    assertTrue(store.addPhrase("二"));
    assertTrue(store.addPhrase("三"));
    assertTrue(store.addPhrase("一"));
    assertEquals(list("一", "三", "二"), store.getPhrases());

    PhraseStore reloaded = new PhraseStore(prefs);
    assertEquals(list("一", "三", "二"), reloaded.getPhrases());
  }

  @Test public void updateSameContentDoesNotDeleteNextPhrase() {
    PhraseStore store = storeWith("A", "B", "C");
    assertTrue(store.updatePhrase(1, "B"));
    assertEquals(list("A", "B", "C"), store.getPhrases());
  }

  @Test public void updateToExistingValueRemovesDuplicate() {
    PhraseStore store = storeWith("A", "B", "C");
    assertTrue(store.updatePhrase(2, "A"));
    assertEquals(list("B", "A"), store.getPhrases());

    PhraseStore second = storeWith("A", "B", "C");
    assertTrue(second.updatePhrase(0, "C"));
    assertEquals(list("C", "B"), second.getPhrases());
  }

  @Test public void rejectsInvalidInputAndHandlesCapacity() {
    PhraseStore store = new PhraseStore(new FakePrefs());
    assertFalse(store.addPhrase(null));
    assertFalse(store.addPhrase("   "));
    assertFalse(store.updatePhrase(0, "x"));
    assertFalse(store.removePhrase(0));

    for (int i = 0; i < 205; i++) {
      assertTrue(store.addPhrase("p" + i));
    }
    List<String> phrases = store.getPhrases();
    assertEquals(200, phrases.size());
    assertEquals("p204", phrases.get(0));
    assertEquals("p5", phrases.get(199));
  }

  @Test public void trimsAndCapsPhraseLength() {
    PhraseStore store = new PhraseStore(new FakePrefs());
    assertTrue(store.addPhrase("  hello  "));
    assertEquals("hello", store.getPhrase(0));

    StringBuilder longText = new StringBuilder();
    for (int i = 0; i < 1005; i++) longText.append('x');
    assertTrue(store.addPhrase(longText.toString()));
    assertEquals(1000, store.getPhrase(0).length());
  }

  @Test public void removeAndClearWork() {
    PhraseStore store = storeWith("A", "B", "C");
    assertTrue(store.removePhrase(1));
    assertEquals(list("A", "C"), store.getPhrases());
    store.clear();
    assertTrue(store.getPhrases().isEmpty());
  }

  private static PhraseStore storeWith(String... values) {
    FakePrefs prefs = new FakePrefs();
    PhraseStore store = new PhraseStore(prefs);
    // addPhrase inserts at the top, so add in reverse to get the requested
    // order.
    for (int i = values.length - 1; i >= 0; i--) {
      assertTrue(store.addPhrase(values[i]));
    }
    return store;
  }

  private static List<String> list(String... values) {
    List<String> result = new ArrayList<String>();
    for (String value : values) result.add(value);
    return result;
  }

  /** Minimal in-memory SharedPreferences implementation for local unit tests. */
  private static final class FakePrefs implements SharedPreferences {
    private final Map<String, Object> mValues = new HashMap<String, Object>();

    @Override public Map<String, ?> getAll() {
      return new HashMap<String, Object>(mValues);
    }

    @Override public String getString(String key, String defValue) {
      Object value = mValues.get(key);
      return value instanceof String ? (String) value : defValue;
    }

    @Override public Set<String> getStringSet(String key, Set<String> defValues) {
      return new HashSet<String>();
    }

    @Override public int getInt(String key, int defValue) { return defValue; }

    @Override public long getLong(String key, long defValue) { return defValue; }

    @Override public float getFloat(String key, float defValue) { return defValue; }

    @Override public boolean getBoolean(String key, boolean defValue) { return defValue; }

    @Override public boolean contains(String key) { return mValues.containsKey(key); }

    @Override public Editor edit() {
      return new Editor() {
        private final Map<String, Object> mPending = new HashMap<String, Object>();
        private boolean mClear;

        @Override public Editor putString(String key, String value) {
          mPending.put(key, value);
          return this;
        }

        @Override public Editor putStringSet(String key, Set<String> values) {
          mPending.put(key, values);
          return this;
        }

        @Override public Editor putInt(String key, int value) {
          mPending.put(key, value);
          return this;
        }

        @Override public Editor putLong(String key, long value) {
          mPending.put(key, value);
          return this;
        }

        @Override public Editor putFloat(String key, float value) {
          mPending.put(key, value);
          return this;
        }

        @Override public Editor putBoolean(String key, boolean value) {
          mPending.put(key, value);
          return this;
        }

        @Override public Editor remove(String key) {
          mPending.put(key, null);
          return this;
        }

        @Override public Editor clear() {
          mClear = true;
          return this;
        }

        @Override public boolean commit() {
          apply();
          return true;
        }

        @Override public void apply() {
          if (mClear) mValues.clear();
          for (Map.Entry<String, Object> entry : mPending.entrySet()) {
            if (entry.getValue() == null) mValues.remove(entry.getKey());
            else mValues.put(entry.getKey(), entry.getValue());
          }
        }
      };
    }

    @Override public void registerOnSharedPreferenceChangeListener(
        OnSharedPreferenceChangeListener listener) {}

    @Override public void unregisterOnSharedPreferenceChangeListener(
        OnSharedPreferenceChangeListener listener) {}
  }
}
