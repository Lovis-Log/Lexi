"""Build Lexi's input suggestion data from the MIT-licensed ECDICT CSV."""

import argparse
import csv
from pathlib import Path
import re


WORD = re.compile(r"[a-z][a-z' -]*")
HAN = re.compile(r"[\u3400-\u9fff]")
POS = re.compile(r"^(?:\[?\w{1,8}\]?\.\s*)+")
NONSTANDARD = {"alot", "buckleup", "infront"}
COMMON_PHRASES = {
    "a lot": "很多；经常",
    "as if": "好像",
    "at least": "至少",
    "break down": "出故障；分解",
    "buck up": "振作起来",
    "buckle up": "系好安全带；做好准备",
    "call back": "回电话",
    "carry on": "继续",
    "carry over": "延续；结转",
    "check in": "办理登记",
    "check out": "查阅；退房",
    "come up": "出现；被提及",
    "find out": "弄清",
    "figure out": "想明白",
    "fill out": "填写",
    "freak out": "吓坏；慌张",
    "get along": "相处",
    "get back to": "稍后回复",
    "get up": "起床；起身",
    "give up": "放弃",
    "go ahead": "继续；请吧",
    "go on": "继续",
    "hang out": "一起消磨时间",
    "in front": "在前面",
    "in front of": "在……前面",
    "look after": "照顾",
    "look for": "寻找",
    "look up": "查找；抬头看",
    "make up": "编造；和好",
    "on time": "准时",
    "pay attention to": "注意",
    "pick up": "捡起；接人",
    "put off": "推迟",
    "put up with": "忍受",
    "run out of": "用完",
    "set up": "建立；设置",
    "take off": "起飞；脱下",
    "take over": "接管",
    "turn down": "拒绝；调低",
    "turn off": "关闭",
    "turn on": "打开",
    "work out": "锻炼；解决",
}


def number(row, key):
    value = (row.get(key) or "").strip()
    return int(value) if value.isdecimal() else 0


def gloss(translation):
    parts = re.split(r"\\n|[\r\n]", translation)
    first = next((part for part in parts if HAN.search(part)), "")
    return " ".join(POS.sub("", first.strip()).split())[:36].rstrip()


def build(source):
    singles = {}
    phrases = {}
    with source.open(encoding="utf-8-sig", newline="") as file:
        for row in csv.DictReader(file):
            raw = row["word"]
            text = " ".join(raw.lower().split())
            if text in NONSTANDARD or not WORD.fullmatch(text) or len(text) > 48:
                continue
            meaning = gloss(row["translation"] or "")
            if not meaning:
                continue
            frequency = [n for n in (number(row, "frq"), number(row, "bnc")) if n > 0]
            rank = min(frequency, default=100_000)
            if number(row, "oxford"):
                rank = min(rank, 8_000)
            priority = (rank, -number(row, "collins"), raw != text, text)
            target = phrases if " " in text else singles
            if text not in target or priority < target[text][0]:
                target[text] = (priority, meaning)

    words = sorted(singles, key=lambda word: singles[word][0])[:30_000]
    selection = {word: (singles[word][0][0], singles[word][1]) for word in words}

    def phrase_priority(phrase):
        rank = phrases[phrase][0][0]
        terms = phrase.split()
        component_rank = max((selection.get(term, (80_000, ""))[0] for term in terms))
        return rank, len(terms) > 3, component_rank, len(phrase), phrase

    for phrase in sorted(phrases, key=phrase_priority)[:3_000]:
        rank, meaning = phrases[phrase][0][0], phrases[phrase][1]
        selection[phrase] = (rank, meaning)
    for phrase, meaning in COMMON_PHRASES.items():
        selection[phrase] = (min(selection.get(phrase, (100_000, ""))[0], 3_000), meaning)
    return selection


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    entries = build(args.csv)
    if not 20_000 <= len(entries) <= 50_000:
        parser.error(f"Expected 20,000–50,000 entries from the complete CSV, got {len(entries):,}")
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with args.output.open("w", encoding="utf-8", newline="\n") as file:
        for term, (rank, meaning) in sorted(entries.items()):
            file.write(f"{rank}\t{term}\t{meaning}\n")
    print(f"{len(entries):,} suggestions written to {args.output}")


if __name__ == "__main__":
    main()
