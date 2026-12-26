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

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/**
 * Pure local quick-translation rules, inspired by Rime's date/time and
 * amount translators. No network, no script engine, no external dependencies.
 *
 * <p>Triggers:
 * <ul>
 *   <li>{@code rq} → current date (e.g. 2026年12月26日 星期六)</li>
 *   <li>{@code sj} → current time (e.g. 09:22 / 09:22:15)</li>
 *   <li>{@code R<number>} → Chinese uppercase amount (e.g. R1234 → 壹仟贰佰叁拾肆元整)</li>
 * </ul>
 */
public class QuickRuleTranslator {
  private QuickRuleTranslator() {}

  public static String translate(String code) {
    if (null == code || code.length() < 2) return null;
    String lower = code.toLowerCase(Locale.ROOT);
    if ("rq".equals(lower)) return date();
    if ("sj".equals(lower)) return time(false);
    if ("sj:s".equals(lower) || "sjm".equals(lower)) return time(true);
    if (lower.charAt(0) == 'r' && code.length() >= 2) {
      String digits = code.substring(1);
      if (digits.matches("[0-9]{1,12}")) {
        String amount = amountToChinese(digits);
        return null != amount ? amount + "元整" : null;
      }
    }
    return null;
  }

  private static String date() {
    Calendar c = Calendar.getInstance();
    String[] week = {"日", "一", "二", "三", "四", "五", "六"};
    return String.format(Locale.CHINA, "%d年%d月%d日 星期%s",
        c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1,
        c.get(Calendar.DAY_OF_MONTH), week[c.get(Calendar.DAY_OF_WEEK) - 1]);
  }

  private static String time(boolean withSeconds) {
    return new SimpleDateFormat(withSeconds ? "HH:mm:ss" : "HH:mm", Locale.CHINA)
        .format(Calendar.getInstance().getTime());
  }

  private static final char[] DIGITS = {'零', '壹', '贰', '叁', '肆', '伍', '陆', '柒', '捌', '玖'};
  private static final String[] UNITS = {"", "拾", "佰", "仟", "万", "拾", "佰", "仟", "亿", "拾", "佰", "仟"};

  /** Converts a non-negative integer digit string to Chinese uppercase financial numerals. */
  public static String amountToChinese(String digits) {
    if (null == digits || digits.length() == 0 || digits.length() > 12) return null;
    StringBuilder result = new StringBuilder();
    boolean zeroPending = false;
    int n = digits.length();
    for (int i = 0; i < n; i++) {
      char ch = digits.charAt(i);
      if (ch < '0' || ch > '9') return null;
      int d = ch - '0';
      int unitIndex = n - 1 - i;
      if (d == 0) {
        zeroPending = result.length() > 0;
        // Keep "万"/"亿" even when the whole group is zero (e.g. 20万3456).
        if (unitIndex == 4 || unitIndex == 8) {
          if (zeroPending && result.length() == 0) {
            result.append('零');
          }
          zeroPending = false;
          result.append(UNITS[unitIndex]);
        }
      } else {
        if (zeroPending) {
          result.append('零');
          zeroPending = false;
        }
        result.append(DIGITS[d]).append(UNITS[unitIndex]);
      }
    }
    return result.length() == 0 ? "零" : result.toString();
  }
}
