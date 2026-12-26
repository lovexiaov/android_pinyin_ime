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

import java.util.ArrayList;
import java.util.List;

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

  private PhraseCandidateMatcher() {}

  /** Returns phrase texts whose key matches the composing Pinyin prefix. */
  public static List<String> match(List<String> phrases, String pinyin) {
    List<String> hits = new ArrayList<String>();
    if (null == phrases || null == pinyin || pinyin.length() < 2) return hits;
    String normalized = pinyin.toLowerCase();
    for (String phrase : phrases) {
      if (null == phrase || phrase.length() == 0) continue;
      String key = matchKey(phrase);
      if (null == key) continue;
      if (normalized.startsWith(key) || key.startsWith(normalized)) {
        hits.add(phrase);
        if (hits.size() >= MAX_HITS) break;
      }
    }
    return hits;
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
