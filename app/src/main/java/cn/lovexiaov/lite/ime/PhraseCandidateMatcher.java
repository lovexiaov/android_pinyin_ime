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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Matches user-defined common phrases (常用语) against the composing Pinyin
 * string, using either the first 3 characters or a custom letter prefix.
 *
 * <p>Offline-only: operates purely on the local phrase list and ASCII letters
 * typed by the user. No network or dictionary dependency.
 */
public class PhraseCandidateMatcher {
  /** Maximum number of phrase hits injected into the candidate row. */
  public static final int MAX_HITS = 3;

  private static Map<Character, String[]> sHanziPinyin;

  private PhraseCandidateMatcher() {}

  /** Loads the compact Hanzi-to-Pinyin table from raw resources once. */
  public static synchronized void init(Context context) {
    if (null != sHanziPinyin || null == context) return;
    Map<Character, String[]> map = new HashMap<Character, String[]>();
    InputStream is = context.getResources().openRawResource(R.raw.hanzi_pinyin);
    BufferedReader reader = null;
    try {
      reader = new BufferedReader(new InputStreamReader(is, Charset.forName("UTF-8")));
      String line;
      while (null != (line = reader.readLine())) {
        int eq = line.indexOf('=');
        if (eq != 1) continue;
        char ch = line.charAt(0);
        String[] pys = line.substring(eq + 1).split("\\|");
        map.put(ch, pys);
      }
    } catch (IOException e) {
      map.clear();
    } finally {
      if (null != reader) try { reader.close(); } catch (IOException e) {}
    }
    sHanziPinyin = map;
  }

  /** Visible for tests: inject a custom Hanzi-to-Pinyin table. */
  public static synchronized void setHanziPinyinForTest(Map<Character, String[]> table) {
    sHanziPinyin = table;
  }

  /** Returns phrase texts whose key matches the composing Pinyin prefix. */
  public static List<String> match(List<String> phrases, String pinyin) {
    List<String> hits = new ArrayList<String>();
    if (null == phrases || null == pinyin || pinyin.length() < 2) return hits;
    String normalized = pinyin.toLowerCase();
    for (String phrase : phrases) {
      if (null == phrase || phrase.length() == 0) continue;
      List<String> keys = matchKeys(phrase);
      boolean matched = false;
      for (String key : keys) {
        if (normalized.startsWith(key) || key.startsWith(normalized)) {
          matched = true;
          break;
        }
      }
      if (matched) {
        hits.add(phrase);
        if (hits.size() >= MAX_HITS) break;
      }
    }
    return hits;
  }

  /** Returns all trigger keys for a phrase (custom code or first 3 chars' Pinyin). */
  public static List<String> matchKeys(String phrase) {
    List<String> keys = new ArrayList<String>();
    if (null == phrase) return keys;
    int arrow = phrase.indexOf("->");
    if (arrow > 0 && arrow <= 8) {
      String code = phrase.substring(0, arrow).trim().toLowerCase();
      if (isAsciiLetters(code) && code.length() >= 2) {
        keys.add(code);
        return keys;
      }
    }
    Map<Character, String[]> table = sHanziPinyin;
    if (null == table) {
      String fallback = matchKey(phrase);
      if (null != fallback) keys.add(fallback);
      return keys;
    }
    // Build Pinyin prefix keys for the first up to 3 characters, supporting
    // polyphonic readings by capped cartesian expansion (<= 8 combinations).
    int len = Math.min(3, phrase.length());
    List<String> partial = new ArrayList<String>();
    partial.add("");
    int total = 1;
    for (int i = 0; i < len; i++) {
      char c = phrase.charAt(i);
      String[] pys = table.get(c);
      if (null == pys || pys.length == 0) break;
      List<String> next = new ArrayList<String>();
      for (String prefix : partial) {
        for (String py : pys) {
          if (total >= 8) break;
          next.add(prefix + py);
          total++;
        }
        if (total >= 8) break;
      }
      partial = next;
      for (String key : partial) {
        if (key.length() >= 2 && !keys.contains(key)) keys.add(key);
      }
    }
    return keys;
  }

  /**
   * Builds the trigger key for a phrase:
   * <ul>
   *   <li>If the phrase starts with a custom prefix like {@code vmail -> ...},
   *       use the part before {@code ->} (letters only, length 2..8).</li>
   *   <li>Otherwise use the first 3 characters of the phrase (or fewer for
   *       short phrases), so typing the first 3 Chinese chars' Pinyin brings
   *       the whole phrase up.</li>
   * </ul>
   */
  public static String matchKey(String phrase) {
    if (null == phrase) return null;
    int arrow = phrase.indexOf("->");
    if (arrow > 0 && arrow <= 8) {
      String code = phrase.substring(0, arrow).trim().toLowerCase();
      if (isAsciiLetters(code) && code.length() >= 2) return code;
    }
    int end = Math.min(3, phrase.length());
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < end; i++) {
      char c = phrase.charAt(i);
      if (Character.isLetterOrDigit(c) || c == '_') sb.append(Character.toLowerCase(c));
    }
    String key = sb.toString();
    // Only ASCII keys can be triggered by Pinyin letters; a Chinese-only key
    // (e.g. a phrase starting with 中文) would never match any typing.
    return key.length() >= 2 && isAsciiLetters(key) ? key : null;
  }

  /** True for phrases that should be offered as a candidate for {@code pinyin}. */
  public static boolean isPhraseCandidate(String phrase, String pinyin) {
    return matchKey(phrase) != null
        && match(java.util.Collections.singletonList(phrase), pinyin).size() > 0;
  }

  private static boolean isAsciiLetters(String s) {
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if ((c < 'a' || c > 'z') && (c < '0' || c > '9')) return false;
    }
    return true;
  }
}
