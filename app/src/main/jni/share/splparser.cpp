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

#include <assert.h>
#include <string.h>
#include "../include/splparser.h"

namespace ime_pinyin {

int SpellingParser::fuzzy_mask_ = 0;

namespace {

// The longest spelling accepted by the dictionary is kMaxPinyinSize (6), but
// the search matrix may probe one character more. Keep some slack.
const int kMaxFuzzySplLen = kMaxPinyinSize + 2;
const int kMaxFuzzyVariants = 12;

bool AddVariant(char variants[][kMaxFuzzySplLen + 1], int &num,
                const char *str, int len) {
  if (len <= 0 || len > kMaxFuzzySplLen || num >= kMaxFuzzyVariants)
    return false;
  for (int i = 0; i < num; i++) {
    if (static_cast<int>(strlen(variants[i])) == len &&
        0 == strncmp(variants[i], str, len))
      return false;
  }
  memcpy(variants[num], str, len);
  variants[num][len] = '\0';
  num++;
  return true;
}

// Bit 9 in the fuzzy mask enables 1-edit typo tolerance (CHIME-style).
const int kFuzzyTypoTolerance = 1 << 9;

// Adjacent QWERTY keys worth treating as a 1-substitution typo.
const char kAdjacentKeys[][3] = {
    "qp", "aw", "ws", "ed", "df", "fg", "gh", "hj", "jk", "kl",
    "az", "sx", "dc", "fv", "gb", "hn", "jm",
    "qa", "ws", "ed", "rf", "tg", "yh", "uj", "ik", "op",
};

void AddTypoVariants(const char *base, int len,
                     char variants[][kMaxFuzzySplLen + 1], int &num) {
  if (len <= 0 || len > kMaxFuzzySplLen)
    return;
  // 1) Transposition of adjacent letters (e.g. shenem -> shenme).
  for (int i = 0; i + 1 < len; i++) {
    if (base[i] == base[i + 1]) continue;
    char v[kMaxFuzzySplLen + 1];
    memcpy(v, base, len);
    v[i] = base[i + 1];
    v[i + 1] = base[i];
    v[len] = '\0';
    AddVariant(variants, num, v, len);
  }
  // 2) Substitution with adjacent QWERTY letters.
  for (int i = 0; i < len; i++) {
    for (size_t k = 0; k < sizeof(kAdjacentKeys) / sizeof(kAdjacentKeys[0]); k++) {
      char a = kAdjacentKeys[k][0], b = kAdjacentKeys[k][1];
      if (base[i] != a && base[i] != b) continue;
      char v[kMaxFuzzySplLen + 1];
      memcpy(v, base, len);
      v[i] = (base[i] == a) ? b : a;
      v[len] = '\0';
      AddVariant(variants, num, v, len);
    }
  }
}

bool EndsWith(const char *str, int len, const char *suffix) {
  int suffix_len = static_cast<int>(strlen(suffix));
  return len >= suffix_len &&
      0 == strncmp(str + len - suffix_len, suffix, suffix_len);
}

void ReplaceSuffix(const char *str, int len, const char *suffix,
                   const char *replacement,
                   char variants[][kMaxFuzzySplLen + 1], int &num) {
  int old_len = static_cast<int>(strlen(suffix));
  if (!EndsWith(str, len, suffix))
    return;
  char v[kMaxFuzzySplLen + 1];
  int prefix_len = len - old_len;
  memcpy(v, str, prefix_len);
  int rep_len = static_cast<int>(strlen(replacement));
  memcpy(v + prefix_len, replacement, rep_len);
  v[prefix_len + rep_len] = '\0';
  AddVariant(variants, num, v, prefix_len + rep_len);
}

// Adds variants produced by changing the initial consonant.
void AddInitialVariants(const char *str, int len, int mask,
                        char variants[][kMaxFuzzySplLen + 1], int &num) {
  char v[kMaxFuzzySplLen + 1];
  if (len >= 2 && str[0] == 'z' && str[1] == 'h') {
    if (mask & SpellingParser::kFuzzyZhZ) {
      v[0] = 'z';
      memcpy(v + 1, str + 2, len - 2);
      AddVariant(variants, num, v, len - 1);
    }
  } else if (str[0] == 'z' && (mask & SpellingParser::kFuzzyZhZ)) {
    v[0] = 'z';
    v[1] = 'h';
    memcpy(v + 2, str + 1, len - 1);
    AddVariant(variants, num, v, len + 1);
  }

  if (len >= 2 && str[0] == 'c' && str[1] == 'h') {
    if (mask & SpellingParser::kFuzzyChC) {
      v[0] = 'c';
      memcpy(v + 1, str + 2, len - 2);
      AddVariant(variants, num, v, len - 1);
    }
  } else if (str[0] == 'c' && (mask & SpellingParser::kFuzzyChC)) {
    v[0] = 'c';
    v[1] = 'h';
    memcpy(v + 2, str + 1, len - 1);
    AddVariant(variants, num, v, len + 1);
  }

  if (len >= 2 && str[0] == 's' && str[1] == 'h') {
    if (mask & SpellingParser::kFuzzyShS) {
      v[0] = 's';
      memcpy(v + 1, str + 2, len - 2);
      AddVariant(variants, num, v, len - 1);
    }
  } else if (str[0] == 's' && (mask & SpellingParser::kFuzzyShS)) {
    v[0] = 's';
    v[1] = 'h';
    memcpy(v + 2, str + 1, len - 1);
    AddVariant(variants, num, v, len + 1);
  }

  if (mask & SpellingParser::kFuzzyNL) {
    if (str[0] == 'n') {
      v[0] = 'l';
      memcpy(v + 1, str + 1, len - 1);
      AddVariant(variants, num, v, len);
    } else if (str[0] == 'l') {
      v[0] = 'n';
      memcpy(v + 1, str + 1, len - 1);
      AddVariant(variants, num, v, len);
    }
  }

  if (mask & SpellingParser::kFuzzyFH) {
    if (str[0] == 'f') {
      v[0] = 'h';
      memcpy(v + 1, str + 1, len - 1);
      AddVariant(variants, num, v, len);
    } else if (str[0] == 'h') {
      v[0] = 'f';
      memcpy(v + 1, str + 1, len - 1);
      AddVariant(variants, num, v, len);
    }
  }

  if (mask & SpellingParser::kFuzzyRL) {
    if (str[0] == 'r') {
      v[0] = 'l';
      memcpy(v + 1, str + 1, len - 1);
      AddVariant(variants, num, v, len);
    } else if (str[0] == 'l') {
      v[0] = 'r';
      memcpy(v + 1, str + 1, len - 1);
      AddVariant(variants, num, v, len);
    }
  }
}

// Adds variants produced by changing the final.
void AddFinalVariants(const char *str, int len, int mask,
                      char variants[][kMaxFuzzySplLen + 1], int &num) {
  if (mask & SpellingParser::kFuzzyAnAng) {
    if (EndsWith(str, len, "ang"))
      ReplaceSuffix(str, len, "ang", "an", variants, num);
    else
      ReplaceSuffix(str, len, "an", "ang", variants, num);
  }
  if (mask & SpellingParser::kFuzzyEnEng) {
    if (EndsWith(str, len, "eng"))
      ReplaceSuffix(str, len, "eng", "en", variants, num);
    else
      ReplaceSuffix(str, len, "en", "eng", variants, num);
  }
  if (mask & SpellingParser::kFuzzyInIng) {
    if (EndsWith(str, len, "ing"))
      ReplaceSuffix(str, len, "ing", "in", variants, num);
    else
      ReplaceSuffix(str, len, "in", "ing", variants, num);
  }
}

}  // namespace

SpellingParser::SpellingParser() {
  spl_trie_ = SpellingTrie::get_cpinstance();
}

void SpellingParser::set_fuzzy_mask(int mask) {
  fuzzy_mask_ = mask;
}

int SpellingParser::get_fuzzy_mask() {
  return fuzzy_mask_;
}

bool SpellingParser::is_valid_to_parse(char ch) {
  return SpellingTrie::is_valid_spl_char(ch);
}

uint16 SpellingParser::splstr_to_idxs(const char *splstr, uint16 str_len,
                                      uint16 spl_idx[], uint16 start_pos[],
                                      uint16 max_size, bool &last_is_pre) {
  if (NULL == splstr || 0 == max_size || 0 == str_len)
    return 0;

  if (!SpellingTrie::is_valid_spl_char(splstr[0]))
    return 0;

  last_is_pre = false;

  const SpellingNode *node_this = spl_trie_->root_;

  uint16 str_pos = 0;
  uint16 idx_num = 0;
  if (NULL != start_pos)
    start_pos[0] = 0;
  bool last_is_splitter = false;

  while (str_pos < str_len) {
    char char_this = splstr[str_pos];
    // all characters outside of [a, z] are considered as splitters
    if (!SpellingTrie::is_valid_spl_char(char_this)) {
      // test if the current node is endable
      uint16 id_this = node_this->spelling_idx;
      if (spl_trie_->if_valid_id_update(&id_this)) {
        spl_idx[idx_num] = id_this;

        idx_num++;
        str_pos++;
        if (NULL != start_pos)
          start_pos[idx_num] = str_pos;
        if (idx_num >= max_size)
          return idx_num;

        node_this = spl_trie_->root_;
        last_is_splitter = true;
        continue;
      } else {
        if (last_is_splitter) {
          str_pos++;
          if (NULL != start_pos)
            start_pos[idx_num] = str_pos;
          continue;
        } else {
          return idx_num;
        }
      }
    }

    last_is_splitter = false;

    SpellingNode *found_son = NULL;

    if (0 == str_pos) {
      if (char_this >= 'a')
        found_son = spl_trie_->level1_sons_[char_this - 'a'];
      else
        found_son = spl_trie_->level1_sons_[char_this - 'A'];
    } else {
      SpellingNode *first_son = node_this->first_son;
      // Because for Zh/Ch/Sh nodes, they are the last in the buffer and
      // frequently used, so we scan from the end.
      for (int i = 0; i < node_this->num_of_son; i++) {
        SpellingNode *this_son = first_son + i;
        if (SpellingTrie::is_same_spl_char(
            this_son->char_this_node, char_this)) {
          found_son = this_son;
          break;
        }
      }
    }

    // found, just move the current node pointer to the the son
    if (NULL != found_son) {
      node_this = found_son;
    } else {
      // not found, test if it is endable
      uint16 id_this = node_this->spelling_idx;
      if (spl_trie_->if_valid_id_update(&id_this)) {
        // endable, remember the index
        spl_idx[idx_num] = id_this;

        idx_num++;
        if (NULL != start_pos)
          start_pos[idx_num] = str_pos;
        if (idx_num >= max_size)
          return idx_num;
        node_this = spl_trie_->root_;
        continue;
      } else {
        return idx_num;
      }
    }

    str_pos++;
  }

  uint16 id_this = node_this->spelling_idx;
  if (spl_trie_->if_valid_id_update(&id_this)) {
    // endable, remember the index
    spl_idx[idx_num] = id_this;

    idx_num++;
    if (NULL != start_pos)
      start_pos[idx_num] = str_pos;
  }

  last_is_pre = !last_is_splitter;

  return idx_num;
}

uint16 SpellingParser::splstr_to_idxs_f(const char *splstr, uint16 str_len,
                                        uint16 spl_idx[], uint16 start_pos[],
                                        uint16 max_size, bool &last_is_pre) {
  uint16 idx_num = splstr_to_idxs(splstr, str_len, spl_idx, start_pos,
                                  max_size, last_is_pre);
  for (uint16 pos = 0; pos < idx_num; pos++) {
    if (spl_trie_->is_half_id_yunmu(spl_idx[pos])) {
      spl_trie_->half_to_full(spl_idx[pos], spl_idx + pos);
      if (pos == idx_num - 1) {
        last_is_pre = false;
      }
    }
  }
  return idx_num;
}

uint16 SpellingParser::splstr16_to_idxs(const char16 *splstr, uint16 str_len,
                                        uint16 spl_idx[], uint16 start_pos[],
                                        uint16 max_size, bool &last_is_pre) {
  if (NULL == splstr || 0 == max_size || 0 == str_len)
    return 0;

  if (!SpellingTrie::is_valid_spl_char(splstr[0]))
    return 0;

  last_is_pre = false;

  const SpellingNode *node_this = spl_trie_->root_;

  uint16 str_pos = 0;
  uint16 idx_num = 0;
  if (NULL != start_pos)
    start_pos[0] = 0;
  bool last_is_splitter = false;

  while (str_pos < str_len) {
    char16 char_this = splstr[str_pos];
    // all characters outside of [a, z] are considered as splitters
    if (!SpellingTrie::is_valid_spl_char(char_this)) {
      // test if the current node is endable
      uint16 id_this = node_this->spelling_idx;
      if (spl_trie_->if_valid_id_update(&id_this)) {
        spl_idx[idx_num] = id_this;

        idx_num++;
        str_pos++;
        if (NULL != start_pos)
          start_pos[idx_num] = str_pos;
        if (idx_num >= max_size)
          return idx_num;

        node_this = spl_trie_->root_;
        last_is_splitter = true;
        continue;
      } else {
        if (last_is_splitter) {
          str_pos++;
          if (NULL != start_pos)
            start_pos[idx_num] = str_pos;
          continue;
        } else {
          return idx_num;
        }
      }
    }

    last_is_splitter = false;

    SpellingNode *found_son = NULL;

    if (0 == str_pos) {
      if (char_this >= 'a')
        found_son = spl_trie_->level1_sons_[char_this - 'a'];
      else
        found_son = spl_trie_->level1_sons_[char_this - 'A'];
    } else {
      SpellingNode *first_son = node_this->first_son;
      // Because for Zh/Ch/Sh nodes, they are the last in the buffer and
      // frequently used, so we scan from the end.
      for (int i = 0; i < node_this->num_of_son; i++) {
        SpellingNode *this_son = first_son + i;
        if (SpellingTrie::is_same_spl_char(
            this_son->char_this_node, char_this)) {
          found_son = this_son;
          break;
        }
      }
    }

    // found, just move the current node pointer to the the son
    if (NULL != found_son) {
      node_this = found_son;
    } else {
      // not found, test if it is endable
      uint16 id_this = node_this->spelling_idx;
      if (spl_trie_->if_valid_id_update(&id_this)) {
        // endable, remember the index
        spl_idx[idx_num] = id_this;

        idx_num++;
        if (NULL != start_pos)
          start_pos[idx_num] = str_pos;
        if (idx_num >= max_size)
          return idx_num;
        node_this = spl_trie_->root_;
        continue;
      } else {
        return idx_num;
      }
    }

    str_pos++;
  }

  uint16 id_this = node_this->spelling_idx;
  if (spl_trie_->if_valid_id_update(&id_this)) {
    // endable, remember the index
    spl_idx[idx_num] = id_this;

    idx_num++;
    if (NULL != start_pos)
      start_pos[idx_num] = str_pos;
  }

  last_is_pre = !last_is_splitter;

  return idx_num;
}

uint16 SpellingParser::splstr16_to_idxs_f(const char16 *splstr, uint16 str_len,
                                          uint16 spl_idx[], uint16 start_pos[],
                                          uint16 max_size, bool &last_is_pre) {
  uint16 idx_num = splstr16_to_idxs(splstr, str_len, spl_idx, start_pos,
                                    max_size, last_is_pre);
  for (uint16 pos = 0; pos < idx_num; pos++) {
    if (spl_trie_->is_half_id_yunmu(spl_idx[pos])) {
      spl_trie_->half_to_full(spl_idx[pos], spl_idx + pos);
      if (pos == idx_num - 1) {
        last_is_pre = false;
      }
    }
  }
  return idx_num;
}

uint16 SpellingParser::get_splid_by_str(const char *splstr, uint16 str_len,
                                        bool *is_pre) {
  if (NULL == is_pre)
    return 0;

  uint16 spl_idx[2];
  uint16 start_pos[3];

  if (splstr_to_idxs(splstr, str_len, spl_idx, start_pos, 2, *is_pre) != 1)
    return 0;

  if (start_pos[1] != str_len)
    return 0;
  return spl_idx[0];
}

uint16 SpellingParser::get_splid_by_str_f(const char *splstr, uint16 str_len,
                                          bool *is_pre) {
  if (NULL == is_pre)
    return 0;

  uint16 spl_idx[2];
  uint16 start_pos[3];

  if (splstr_to_idxs(splstr, str_len, spl_idx, start_pos, 2, *is_pre) != 1)
    return 0;

  if (start_pos[1] != str_len)
    return 0;
  if (spl_trie_->is_half_id_yunmu(spl_idx[0])) {
    spl_trie_->half_to_full(spl_idx[0], spl_idx);
    *is_pre = false;
  }

  return spl_idx[0];
}

uint16 SpellingParser::get_splids_parallel(const char *splstr, uint16 str_len,
    uint16 splidx[], uint16 max_size,
    uint16 &full_id_num, bool &is_pre) {
  full_id_num = 0;
  is_pre = false;

  if (NULL == splstr || max_size <= 0 || 0 == str_len ||
      !is_valid_to_parse(splstr[0]))
    return 0;

  uint16 num = 0;
  bool base_pre = false;
  uint16 base_id = get_splid_by_str(splstr, str_len, &base_pre);
  if (base_pre)
    is_pre = true;
  if (0 != base_id) {
    splidx[num++] = base_id;
    if (base_id >= kFullSplIdStart)
      full_id_num++;
  }

  if (0 == fuzzy_mask_ || str_len > kMaxFuzzySplLen)
    return num;

  // Build the typed spelling and the variants enabled by the fuzzy mask.
  char base[kMaxFuzzySplLen + 1];
  for (uint16 i = 0; i < str_len; i++) {
    char c = splstr[i];
    if (c >= 'A' && c <= 'Z')
      c = static_cast<char>(c - 'A' + 'a');
    base[i] = c;
  }
  base[str_len] = '\0';

  char variants[kMaxFuzzyVariants][kMaxFuzzySplLen + 1];
  int variant_num = 0;
  AddVariant(variants, variant_num, base, str_len);
  if (fuzzy_mask_ & kFuzzyTypoTolerance) {
    AddTypoVariants(base, str_len, variants, variant_num);
  }
  AddInitialVariants(base, str_len, fuzzy_mask_ & ~kFuzzyTypoTolerance,
                     variants, variant_num);

  // Finals are changed on every variant produced so far, so an initial and a
  // final change can be combined in one variant.
  int variants_before_final = variant_num;
  for (int i = 0; i < variants_before_final; i++) {
    AddFinalVariants(variants[i], static_cast<int>(strlen(variants[i])),
                     fuzzy_mask_ & ~kFuzzyTypoTolerance, variants, variant_num);
  }

  for (int i = 0; i < variant_num; i++) {
    int variant_len = static_cast<int>(strlen(variants[i]));
    bool variant_pre = false;
    uint16 variant_id = get_splid_by_str(variants[i],
        static_cast<uint16>(variant_len), &variant_pre);
    if (variant_pre)
      is_pre = true;
    if (0 == variant_id)
      continue;

    bool duplicated = false;
    for (uint16 j = 0; j < num; j++) {
      if (splidx[j] == variant_id) {
        duplicated = true;
        break;
      }
    }
    if (duplicated)
      continue;
    if (num >= max_size)
      break;

    splidx[num++] = variant_id;
    if (variant_id >= kFullSplIdStart)
      full_id_num++;
  }

  return num;
}

}  // namespace ime_pinyin
