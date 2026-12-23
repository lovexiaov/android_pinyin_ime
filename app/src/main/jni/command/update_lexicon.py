#!/usr/bin/env python3
"""Merge the incremental lexicon and rebuild dict_pinyin.dat.

The source raw dictionary stays untouched.  Entries from extra_dict.txt are
merged by (word, pinyin); an extra entry replaces an existing entry only when
its frequency is higher.  The merged UTF-16LE file is written under
app/build/lexicon (not tracked), then the host dictionary builder generates
app/src/main/res/raw/dict_pinyin.dat.
"""

from pathlib import Path
import subprocess
import sys

JNI_DIR = Path(__file__).resolve().parents[1]
APP_DIR = JNI_DIR.parents[2]
RAW_DICT = JNI_DIR / "data" / "rawdict_utf16_65105_freq.txt"
EXTRA_DICT = JNI_DIR / "data" / "extra_dict.txt"
VALID_HANZI = JNI_DIR / "data" / "valid_utf16.txt"
BUILD_DIR = APP_DIR / "build" / "lexicon"
MERGED_DICT = BUILD_DIR / "merged_dict_utf16.txt"
BUILDER = BUILD_DIR / "pinyinime_dictbuilder"
OUTPUT_DICT = APP_DIR / "src" / "main" / "res" / "raw" / "dict_pinyin.dat"

BUILDER_SOURCES = [
    "command/pinyinime_dictbuilder.cpp",
    "share/dictbuilder.cpp",
    "share/dictlist.cpp",
    "share/dicttrie.cpp",
    "share/lpicache.cpp",
    "share/mystdlib.cpp",
    "share/ngram.cpp",
    "share/searchutility.cpp",
    "share/spellingtable.cpp",
    "share/spellingtrie.cpp",
    "share/splparser.cpp",
    "share/utf16char.cpp",
    "share/utf16reader.cpp",
]

MAX_LEMMA_LEN = 8


def parse_entry(line):
    parts = line.split()
    if len(parts) < 4:
        raise ValueError("invalid raw entry: %r" % line)
    word = parts[0]
    freq = float(parts[1])
    gbk_flag = int(parts[2])
    pinyin = [token.lower() for token in parts[3:]]
    if len(word) != len(pinyin):
        raise ValueError("pinyin length mismatch: %r" % line)
    if len(word) > MAX_LEMMA_LEN:
        raise ValueError("word is longer than %d: %r" % (MAX_LEMMA_LEN, word))
    return word, freq, gbk_flag, pinyin


def entry_key(word, pinyin):
    return word, tuple(pinyin)


def format_entry(word, freq, gbk_flag, pinyin):
    # Keep enough precision for the builder without noisy trailing zeros.
    freq_text = ("%.10f" % freq).rstrip("0").rstrip(".")
    if not freq_text:
        freq_text = "0"
    return " ".join([word, freq_text, str(gbk_flag)] + pinyin)


def load_raw():
    text = RAW_DICT.read_bytes().decode("utf-16")
    return [line for line in text.splitlines() if line.strip()]


def load_extra():
    text = EXTRA_DICT.read_text(encoding="utf-8-sig")
    entries = []
    for number, raw_line in enumerate(text.splitlines(), 1):
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        try:
            entries.append(parse_entry(line))
        except ValueError as exc:
            raise SystemExit("%s:%d: %s" % (EXTRA_DICT, number, exc))
    return entries


def merge_entries(raw_lines, extra_entries):
    merged = list(raw_lines)
    by_key = {}
    for index, line in enumerate(merged):
        try:
            word, _freq, _gbk, pinyin = parse_entry(line)
        except ValueError:
            # The first BOM line or malformed legacy rows are still passed
            # through so the existing build filters can decide what to do.
            continue
        by_key[entry_key(word, pinyin)] = index

    replaced = 0
    appended = 0
    for word, freq, gbk_flag, pinyin in extra_entries:
        key = entry_key(word, pinyin)
        line = format_entry(word, freq, gbk_flag, pinyin)
        existing = by_key.get(key)
        if existing is not None:
            _w, old_freq, _g, _p = parse_entry(merged[existing])
            if freq > old_freq:
                merged[existing] = line
                replaced += 1
        else:
            by_key[key] = len(merged)
            merged.append(line)
            appended += 1
    return merged, replaced, appended


def compile_builder():
    BUILD_DIR.mkdir(parents=True, exist_ok=True)
    compiler = "g++"
    command = [
        compiler,
        "-O2",
        "-std=c++11",
        "-D___BUILD_MODEL___",
        "-I", str(JNI_DIR / "include"),
        "-o", str(BUILDER),
    ]
    command.extend(str(JNI_DIR / source) for source in BUILDER_SOURCES)
    subprocess.run(command, check=True)


def main():
    validate_extra_chars()
    raw_lines = load_raw()
    extra_entries = load_extra()
    merged, replaced, appended = merge_entries(raw_lines, extra_entries)

    BUILD_DIR.mkdir(parents=True, exist_ok=True)
    with MERGED_DICT.open("w", encoding="utf-16", newline="\n") as fp:
        for line in merged:
            fp.write(line + "\n")

    compile_builder()
    subprocess.run(
        [str(BUILDER), str(MERGED_DICT), str(VALID_HANZI), str(OUTPUT_DICT)],
        check=True,
    )
    print(
        "Merged %d extra entries (%d replaced, %d appended); wrote %s"
        % (len(extra_entries), replaced, appended, OUTPUT_DICT)
    )


def validate_extra_chars():
    valid = VALID_HANZI.read_bytes().decode("utf-16")
    valid_set = set(valid)
    for word, _freq, _gbk, _pinyin in load_extra():
        missing = [ch for ch in word if ch not in valid_set]
        if missing:
            raise SystemExit(
                "extra glossary word %r contains characters missing from "
                "valid_utf16.txt: %s"
                % (word, " ".join("U+%04X" % ord(ch) for ch in missing))
            )


if __name__ == "__main__":
    sys.exit(main())
