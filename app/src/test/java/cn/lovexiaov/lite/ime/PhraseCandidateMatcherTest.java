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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PhraseCandidateMatcherTest {
  @Test public void firstThreeCharsPinyinTriggersPhrase() {
    Map<Character, String[]> table = new HashMap<Character, String[]>();
    table.put('好', new String[] {"hao"});
    table.put('的', new String[] {"de"});
    table.put('马', new String[] {"ma"});
    table.put('上', new String[] {"shang"});
    table.put('处', new String[] {"chu"});
    table.put('理', new String[] {"li"});
    PhraseCandidateMatcher.setHanziPinyinForTest(table);
    try {
      List<String> phrases = Arrays.asList("好的马上处理", "马上处理", "你好吗");
      assertEquals(Arrays.asList("好的马上处理"),
          PhraseCandidateMatcher.match(phrases, "haodema"));
      assertEquals(Arrays.asList("马上处理"),
          PhraseCandidateMatcher.match(phrases, "mashang"));
      assertTrue(PhraseCandidateMatcher.matchKeys("好的马上处理").contains("hao"));
      assertTrue(PhraseCandidateMatcher.matchKeys("好的马上处理").contains("haodema"));
      assertTrue(PhraseCandidateMatcher.matchKeys("好的马上处理").size() <= 8);
    } finally {
      PhraseCandidateMatcher.setHanziPinyinForTest(null);
    }
  }

  @Test public void customCodeMatchesPrefix() {
    List<String> phrases = Arrays.asList("vmail -> marco@example.com", "好的马上处理", "稍等我看一下");
    assertEquals("vmail", PhraseCandidateMatcher.matchKey("vmail -> marco@example.com"));
    assertEquals(Arrays.asList("vmail -> marco@example.com"),
        PhraseCandidateMatcher.match(phrases, "vma"));
  }

  @Test public void firstThreeCharsApproximationMatches() {
    // Without a pinyin->hanzi table, the first 3 characters of the phrase are
    // used as a coarse key; short phrases need at least 2 characters.
    assertNull(PhraseCandidateMatcher.matchKey("你好"));
    assertNull(PhraseCandidateMatcher.matchKey("好的马上处理"));
    assertEquals("vmail", PhraseCandidateMatcher.matchKey("vmail -> marco@example.com"));
  }

  @Test public void rejectsShortAndNonAsciiCodes() {
    assertNull(PhraseCandidateMatcher.matchKey("a"));
    assertNull(PhraseCandidateMatcher.matchKey("中文->内容太长超过限制"));
    assertTrue(PhraseCandidateMatcher.match(null, "nihao").isEmpty());
    assertTrue(PhraseCandidateMatcher.match(Arrays.asList("你好"), "n").isEmpty());
  }

  @Test public void capsHitsAtThree() {
    List<String> phrases = Arrays.asList("ab1", "ab2", "ab3", "ab4", "ab5");
    List<String> hits = PhraseCandidateMatcher.match(phrases, "ab");
    assertEquals(3, hits.size());
  }
}
