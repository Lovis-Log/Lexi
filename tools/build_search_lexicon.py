"""Build Lexi's English and Chinese input-suggestion lexicons from the MIT-licensed ECDICT CSV."""

import argparse
import csv
from pathlib import Path
import re


WORD = re.compile(r"[a-z][a-z' -]*")
HAN = re.compile(r"[\u3400-\u9fff]")
POS = re.compile(r"^(?:\[?\w{1,8}\]?\.\s*)+")
TAG = re.compile(r"zk|gk|cet4|cet6|ky|toefl|ielts|gre")
LINE_BREAK = re.compile(r"\\r\\n|\\n|\\r|[\r\n]")
ZH_SPLIT = re.compile(r"[；;，,、\n]|\\n|\\r")
BRACKET_LINE = re.compile(r"^\s*\[[^\]]{1,12}\]")
NAME_MARKERS = re.compile(r"男子名|女子名|人名|地名|姓氏|名字")
PURE_HAN = re.compile(r"^[\u4e00-\u9fff]{2,6}$")
NONSTANDARD = {"alot", "buckleup", "infront"}

SINGLE_LIMIT = 60_000
PHRASE_LIMIT = 8_000
COMMON_RANK = 3_000
CHINESE_MINE_LIMIT = 16_000
CHINESE_MINE_OFFSET = 2_000
ENGLISH_GLOSS_LENGTH = 36
CHINESE_GLOSS_LENGTH = 42

COMMON_PHRASES = {
    "a lot": "很多；经常",
    "about to": "即将；正要",
    "according to": "根据；按照",
    "account for": "解释；占（比例）",
    "add up": "加起来；合乎情理",
    "after all": "毕竟；终究",
    "agree with": "同意；适合",
    "ahead of": "在……之前；领先",
    "all of a sudden": "突然",
    "as a result": "因此；结果",
    "as far as": "就……而言；远至",
    "as if": "好像",
    "as well": "也；同样",
    "at first": "起初",
    "at least": "至少",
    "at once": "立刻；同时",
    "at the end of the day": "归根结底",
    "back up": "支持；备份；倒车",
    "be aware of": "意识到；知道",
    "be in charge of": "负责；主管",
    "be interested in": "对……感兴趣",
    "be used to": "习惯于",
    "bear in mind": "记住；牢记",
    "beat around the bush": "拐弯抹角",
    "because of": "因为；由于",
    "believe it or not": "信不信由你",
    "blow up": "爆炸；发火；放大",
    "break down": "出故障；分解；崩溃",
    "break out": "爆发；逃脱",
    "break up": "分手；解散；破裂",
    "bring about": "导致；引起",
    "bring down": "降低；打倒",
    "bring in": "引入；赚取",
    "bring out": "使显现；推出",
    "bring up": "提出；抚养；呕吐",
    "buck up": "振作起来",
    "buckle up": "系好安全带；做好准备",
    "build up": "建立；增强；积累",
    "burn the midnight oil": "开夜车；挑灯夜战",
    "by accident": "偶然；意外地",
    "by chance": "偶然；碰巧",
    "by heart": "凭记忆；熟记",
    "by no means": "绝不；决不",
    "call back": "回电话",
    "call for": "需要；呼吁；去接",
    "call off": "取消",
    "call on": "拜访；号召",
    "calm down": "冷静下来",
    "care about": "关心；在意",
    "carry on": "继续",
    "carry out": "执行；实施",
    "carry over": "延续；结转",
    "catch up": "赶上；补上",
    "catch up with": "赶上；追上",
    "check in": "办理登记",
    "check out": "查阅；退房；结账",
    "cheer up": "振作起来；高兴起来",
    "clear up": "澄清；放晴；清理",
    "come across": "偶然遇到；给人印象",
    "come along": "一起来；进展",
    "come back": "回来；恢复",
    "come down": "下来；下降；决定",
    "come from": "来自；出身于",
    "come in": "进来；到达",
    "come out": "出来；出版；结果是",
    "come over": "过来；顺便拜访",
    "come true": "实现；成真",
    "come up": "出现；被提及",
    "come up with": "想出；提出",
    "count on": "依靠；指望",
    "cut corners": "偷工减料；走捷径",
    "cut down": "削减；砍倒",
    "cut off": "切断；中断",
    "deal with": "处理；应对",
    "depend on": "依靠；取决于",
    "die down": "逐渐平息；减弱",
    "drop by": "顺便拜访",
    "drop out": "退学；退出",
    "due to": "由于；因为",
    "each other": "互相；彼此",
    "either way": "不管怎样；两者都",
    "end up": "最终成为；结果是",
    "even though": "尽管；即使",
    "face up to": "勇敢面对",
    "fall apart": "崩溃；解体",
    "fall behind": "落后；拖欠",
    "fall down": "跌倒；倒塌",
    "fall in love": "坠入爱河；爱上",
    "fall through": "落空；失败",
    "far from": "远非；一点也不",
    "figure out": "想明白；弄清楚",
    "fill in": "填写；临时替代",
    "fill out": "填写",
    "find out": "弄清；查明",
    "fit in": "融入；适应",
    "focus on": "专注于；聚焦",
    "follow through": "坚持到底；落实",
    "follow up": "跟进；追查",
    "for good": "永久地；一劳永逸",
    "for instance": "例如；比如",
    "for now": "目前；暂时",
    "for sure": "肯定；毫无疑问",
    "for the time being": "暂时；眼下",
    "freak out": "吓坏；慌张",
    "get across": "讲清楚；使被理解",
    "get along": "相处",
    "get along with": "与……相处",
    "get away": "离开；逃脱",
    "get back to": "稍后回复",
    "get by": "勉强应付；过活",
    "get down": "下来；蹲下；使沮丧",
    "get in": "进入；到达；插话",
    "get into": "进入；陷入；对……产生兴趣",
    "get off": "下车；离开；下班",
    "get on": "上车；相处；继续",
    "get out": "出去；泄露；摆脱",
    "get out of hand": "失控；难以收拾",
    "get over": "克服；恢复；忘怀",
    "get rid of": "摆脱；除掉",
    "get through": "通过；接通；度过",
    "get together": "聚会；相聚",
    "get up": "起床；起身",
    "give away": "赠送；泄露",
    "give back": "归还；恢复",
    "give in": "屈服；让步",
    "give out": "分发；耗尽；公布",
    "give up": "放弃",
    "go after": "追求；追赶",
    "go ahead": "继续；请吧",
    "go back": "回去；追溯",
    "go by": "经过；遵循；时间流逝",
    "go down": "下降；下沉；被接受",
    "go off": "爆炸；响起；变质",
    "go on": "继续",
    "go out": "出去；熄灭；外出",
    "go over": "复习；检查；重温",
    "go through": "经历；仔细检查",
    "go up": "上升；增长",
    "go wrong": "出错；走错路",
    "grow up": "长大；成熟",
    "hand in": "上交；提交",
    "hand out": "分发；施舍",
    "hang in there": "坚持下去；别放弃",
    "hang on": "稍等；紧紧抓住",
    "hang out": "一起消磨时间",
    "hang up": "挂断电话；挂起",
    "happen to": "发生在……身上；碰巧",
    "have a good time": "玩得开心",
    "have fun": "玩得开心",
    "have to": "不得不；必须",
    "hear from": "收到……的来信",
    "help out": "帮忙；帮助摆脱困境",
    "hit the nail on the head": "一针见血；说中要害",
    "hold back": "抑制；隐瞒；退缩",
    "hold on": "稍等；坚持；抓住",
    "hold up": "举起；支撑；耽搁",
    "how come": "为什么；怎么会",
    "hurry up": "赶快；抓紧",
    "in addition": "此外；另外",
    "in advance": "提前；预先",
    "in case": "以防；万一",
    "in charge of": "负责；掌管",
    "in common": "共同；共有",
    "in fact": "事实上；其实",
    "in front": "在前面",
    "in front of": "在……前面",
    "in general": "总的来说；通常",
    "in the end": "最后；最终",
    "in the long run": "从长远来看",
    "in the meantime": "与此同时；在此期间",
    "in order to": "为了；以便",
    "in other words": "换句话说",
    "in particular": "尤其；特别",
    "in person": "亲自；当面",
    "in place of": "代替；取代",
    "in public": "公开地；当众",
    "in short": "简而言之；总之",
    "in spite of": "尽管；不顾",
    "in terms of": "就……而言；在……方面",
    "in time": "及时；迟早",
    "in touch": "保持联系；有联系",
    "in trouble": "陷入麻烦；有困难",
    "instead of": "代替；而不是",
    "just in case": "以防万一",
    "keep in mind": "记住；牢记",
    "keep on": "继续；反复做",
    "keep up": "跟上；保持；继续",
    "keep up with": "跟上；了解……的最新情况",
    "kick off": "开始；开球",
    "kind of": "有点儿；某种",
    "knock down": "撞倒；拆除；降价",
    "knock out": "击倒；淘汰；使震惊",
    "lay off": "解雇；停止；休息",
    "leave behind": "留下；落下；抛弃",
    "leave out": "遗漏；省略；排除",
    "let down": "使失望；放下",
    "let go": "放手；释怀",
    "let go of": "放开；放弃；释怀",
    "let in": "让……进来；放行",
    "let out": "放出；泄露；发出",
    "line up": "排队；安排",
    "live up to": "不负；达到（期望）",
    "look after": "照顾",
    "look ahead": "展望未来；向前看",
    "look back": "回顾；回头看",
    "look down on": "轻视；瞧不起",
    "look for": "寻找",
    "look forward to": "期待；盼望",
    "look into": "调查；研究",
    "look out": "当心；留意",
    "look through": "浏览；翻阅；看穿",
    "look up": "查找；抬头看",
    "look up to": "尊敬；仰慕",
    "lose track of": "失去……的线索；忘记",
    "make a decision": "做决定",
    "make a difference": "产生影响；起作用",
    "make a living": "谋生；糊口",
    "make a mistake": "犯错",
    "make friends": "交朋友",
    "make fun of": "取笑；嘲弄",
    "make it": "成功；及时赶到",
    "make out": "理解；辨认出；亲热",
    "make sense": "有道理；讲得通",
    "make sure": "确保；查明",
    "make up": "编造；和好；弥补；化妆",
    "make up for": "弥补；补偿",
    "make up one's mind": "下定决心",
    "make use of": "利用",
    "meddle in": "插手；干预",
    "mix up": "混淆；弄混",
    "more or less": "或多或少；差不多",
    "move on": "继续前进；翻篇",
    "no doubt": "毫无疑问",
    "no longer": "不再",
    "no wonder": "难怪；怪不得",
    "not at all": "一点也不；别客气",
    "not only": "不仅",
    "now and then": "偶尔；不时",
    "of course": "当然",
    "off duty": "下班；不当班",
    "on board": "在船上；在车上；已加入",
    "on business": "出差；因公",
    "on foot": "步行",
    "on purpose": "故意地",
    "on sale": "出售；打折",
    "on the contrary": "相反",
    "on the other hand": "另一方面",
    "on the same page": "达成共识；想法一致",
    "on the way": "在路上；即将到来",
    "on time": "准时",
    "on top of": "在……之上；除此之外",
    "once again": "再一次",
    "once in a while": "偶尔；有时",
    "one by one": "一个接一个地",
    "or so": "大约；左右",
    "out of date": "过时的；陈旧的",
    "out of order": "出故障；次序混乱",
    "out of work": "失业；没工作",
    "over and over": "反复地；一遍又一遍",
    "pay attention to": "注意",
    "pay back": "偿还；报复",
    "pay off": "还清；取得成功",
    "pick up": "捡起；接人；学会",
    "piece of cake": "小菜一碟；轻而易举",
    "point out": "指出；指明",
    "poke one's nose into": "多管闲事；插手",
    "prefer to": "更喜欢；宁愿",
    "pull off": "成功完成；驶离",
    "pull over": "靠边停车",
    "pull together": "齐心协力；团结起来",
    "put away": "收拾；放好；存钱",
    "put down": "放下；记下；贬低",
    "put forward": "提出；提议",
    "put off": "推迟",
    "put on": "穿上；上演；增加（体重）",
    "put out": "扑灭；熄灭；出版",
    "put together": "拼凑；组装；整理",
    "put up": "搭建；张贴；提供住宿",
    "put up with": "忍受",
    "quite a few": "相当多",
    "reach out": "联系；伸出援手",
    "right away": "立刻；马上",
    "right now": "现在；立刻",
    "ring up": "打电话；打给",
    "rule of thumb": "经验法则；粗略估计",
    "run away": "逃跑；离开",
    "run into": "偶遇；撞上；陷入",
    "run out": "用完；耗尽；到期",
    "run out of": "用完",
    "run over": "碾过；撞倒；快速过一遍",
    "save up": "攒钱；储蓄",
    "see off": "送行；送别",
    "set aside": "留出；搁置；驳回",
    "set down": "放下；记下；制定",
    "set off": "出发；引发；引爆",
    "set out": "出发；开始；陈述",
    "set up": "建立；设置",
    "settle down": "安定下来；定居",
    "show off": "炫耀；卖弄",
    "show up": "出现；露面；揭穿",
    "shut down": "关闭；停工；关机",
    "shut up": "闭嘴；关起来",
    "side by side": "肩并肩；并排",
    "sign up": "报名；注册",
    "silver lining": "一线希望；不幸中的万幸",
    "sit down": "坐下",
    "sleep on it": "回去想想；睡一觉再决定",
    "slow down": "减速；放慢",
    "so far": "到目前为止",
    "sooner or later": "迟早；早晚",
    "sort out": "解决；整理；分清",
    "speak up": "大声说；直言不讳",
    "speed up": "加速；加快",
    "stand by": "支持；待命；旁观",
    "stand for": "代表；主张；容忍",
    "stand out": "突出；显眼；脱颖而出",
    "stand up": "站起来；站得住脚",
    "stare at": "盯着看；凝视",
    "stay up": "熬夜；不睡",
    "step down": "辞职；下台；降低",
    "stick to": "坚持；遵守；粘在",
    "take advantage of": "利用；占……便宜",
    "take after": "长得像；效仿",
    "take apart": "拆开；剖析",
    "take away": "拿走；带走；外卖",
    "take care of": "照顾；处理",
    "take down": "记下；拆除；拿下",
    "take for granted": "认为理所当然；想当然",
    "take in": "吸收；理解；收留；欺骗",
    "take off": "起飞；脱下；请假",
    "take on": "承担；呈现；雇用",
    "take out": "取出；带……出去；外卖",
    "take over": "接管",
    "take part in": "参加；参与",
    "take place": "发生；举行",
    "take pride in": "为……感到自豪",
    "take turns": "轮流；依次",
    "take up": "开始从事；占用；拿起",
    "talk about": "谈论；谈到",
    "talk over": "商量；讨论",
    "tear down": "拆毁；推翻",
    "tell apart": "区分；分辨",
    "thanks to": "多亏；由于",
    "that is": "也就是说；即",
    "think about": "考虑；想起",
    "think of": "想到；想起；考虑",
    "think over": "仔细考虑；深思",
    "throw away": "扔掉；浪费",
    "to be honest": "老实说；说实话",
    "try on": "试穿；试戴",
    "try out": "试用；试验；参加选拔",
    "turn around": "转身；扭转；好转",
    "turn down": "拒绝；调低",
    "turn into": "变成；转化为",
    "turn off": "关闭",
    "turn on": "打开",
    "turn out": "结果是；证明是；生产",
    "turn up": "出现；调高；被发现",
    "under control": "处于控制之下",
    "up to": "多达；取决于；胜任",
    "used to": "过去常常；习惯于",
    "wait for": "等待",
    "wake up": "醒来；叫醒；醒悟",
    "warm up": "热身；变暖；预热",
    "watch out": "当心；小心",
    "wear out": "磨损；耗尽；使疲乏",
    "what about": "……怎么样；那……呢",
    "work on": "从事；致力于；说服",
    "work out": "锻炼；解决；奏效",
    "worry about": "担心；忧虑",
    "wrap up": "结束；总结；包起来",
    "write down": "写下；记下",
}


def number(row, key):
    value = (row.get(key) or "").strip()
    return int(value) if value.isdecimal() else 0


def english_rank(row):
    """Priority rank (lower is better) blending frequency, Oxford, Collins and exam tags."""
    frequency = [n for n in (number(row, "frq"), number(row, "bnc")) if n > 0]
    rank = min(frequency, default=100_000)
    collins = number(row, "collins")
    oxford = bool(number(row, "oxford"))
    tag_count = len(TAG.findall(row.get("tag") or ""))
    if oxford:
        rank = min(rank, 5_000)
    if collins:
        rank = min(rank, 3_000 + collins * 1_200)
    if tag_count:
        rank = min(rank, 10_000)
    return rank, collins, oxford, tag_count


def clean_english_gloss(part):
    text = POS.sub("", part.strip()).replace("\\", " ")
    text = re.sub(r"^(?:\[[^\]]{1,8}\]\s*)+", "", text)
    return " ".join(text.split())


def gloss(translation):
    for part in LINE_BREAK.split(translation):
        if not HAN.search(part):
            continue
        cleaned = clean_english_gloss(part)
        if cleaned:
            return cleaned[:ENGLISH_GLOSS_LENGTH].rstrip()
    return ""


def build_english(source):
    singles = {}
    phrases = {}
    with source.open(encoding="utf-8-sig", newline="") as file:
        for row in csv.DictReader(file):
            raw = row["word"] or ""
            text = " ".join(raw.lower().split())
            if text in NONSTANDARD or not WORD.fullmatch(text) or len(text) > 48:
                continue
            is_phrase = " " in text
            rank, collins, oxford, tag_count = english_rank(row)
            # Single words only earn a slot with a real frequency/exam signal.
            if not is_phrase and rank >= 100_000:
                continue
            meaning = gloss(row["translation"] or "")
            if not meaning:
                continue
            priority = (rank, -collins, -oxford, -tag_count, raw != text, text)
            target = phrases if is_phrase else singles
            if text not in target or priority < target[text][0]:
                target[text] = (priority, meaning)

    words = sorted(singles, key=lambda word: singles[word][0])[:SINGLE_LIMIT]
    selection = {word: (singles[word][0][0], singles[word][1]) for word in words}

    def phrase_priority(phrase):
        rank = phrases[phrase][0][0]
        terms = phrase.split()
        component_rank = max((selection.get(term, (80_000, ""))[0] for term in terms), default=80_000)
        return rank, len(terms) > 3, component_rank, len(phrase), phrase

    for phrase in sorted(phrases, key=phrase_priority)[:PHRASE_LIMIT]:
        rank, meaning = phrases[phrase][0][0], phrases[phrase][1]
        selection[phrase] = (rank, meaning)
    for phrase, meaning in COMMON_PHRASES.items():
        selection[phrase] = (min(selection.get(phrase, (100_000, ""))[0], COMMON_RANK), meaning)
    return selection


def clean_chinese_segment(segment):
    text = POS.sub("", segment.strip())
    text = re.sub(r"^\[[^\]]{1,12}\]", "", text)
    text = re.sub(r"[（(][^）)]*[）)]", "", text)
    text = text.strip(" \t\"'“”‘’·•*")
    if text.startswith("的") and text not in KEEP_HAN and len(text) > 2:
        text = text[1:]
    if text.endswith("的") and text not in KEEP_HAN and len(text) > 2:
        text = text[:-1]
    return text.strip()


def normalize_chinese_term(term):
    if term in KEEP_HAN:
        return term
    if "的" in term:
        return None
    if any(bad in term for bad in BAD_SUBSTRINGS):
        return None
    last = term[-1]
    if last in "之地得":
        allowed = {"地": KEEP_DI, "得": KEEP_DE, "之": KEEP_ZHI}[last]
        if term in allowed:
            return term
        if last in "地得" and len(term) >= 3:
            term = term[:-1]
            if "的" in term:
                return None
        else:
            return None
    if last in "者了":
        allowed = KEEP_ZHE if last == "者" else KEEP_LE
        if term not in allowed:
            return None
    if last == "似" and len(term) >= 3:
        return None
    if last == "们" and term not in KEEP_MEN:
        return None
    if term.startswith(("使", "被")) and len(term) >= 3:
        return None
    if term in BLOCKED_TERMS or not PURE_HAN.fullmatch(term):
        return None
    return term


def build_chinese(source):
    seeds = {}
    with source.open(encoding="utf-8-sig", newline="") as file:
        for row in csv.DictReader(file):
            raw = row["word"] or ""
            text = " ".join(raw.lower().split())
            if not WORD.fullmatch(text) or len(text) > 24 or text in STOPWORDS:
                continue
            if raw[:1].isupper():
                continue
            translation = row["translation"] or ""
            if not HAN.search(translation):
                continue
            rank = english_rank(row)[0]
            if rank >= 50_000:
                continue
            base = rank + (600 if " " in text else 0)
            index = 0
            for line in LINE_BREAK.split(translation):
                stripped = line.strip()
                if not stripped or BRACKET_LINE.match(stripped) or NAME_MARKERS.search(stripped):
                    continue
                for segment in ZH_SPLIT.split(stripped):
                    term = clean_chinese_segment(segment)
                    term = normalize_chinese_term(term) if term else None
                    if not term:
                        index += 1
                        continue
                    score = base * (1.0 + 0.75 * index)
                    seeds.setdefault(term, []).append((score, rank, text))
                    index += 1

    def ordered_glosses(items):
        best = {}
        for score, rank, word in items:
            if word not in best or score < best[word][0]:
                best[word] = (score, rank)
        return [word for word, _ in sorted(best.items(), key=lambda item: (item[1][0], item[1][1], item[0]))]

    curated = {}
    for position, (term, meaning) in enumerate(ZH_CURATED):
        if term in curated:
            continue
        curated[term] = (100 + min(position, 474) * 4, meaning)

    ranked = sorted(seeds.items(), key=lambda item: (min(entry[0] for entry in item[1]), item[0]))
    entries = dict(curated)
    mined = 0
    for term, items in ranked:
        if mined >= CHINESE_MINE_LIMIT:
            break
        if term in curated:
            continue
        words = ordered_glosses(items)
        chosen = []
        for word in words:
            if len(chosen) >= 3:
                break
            candidate = "; ".join(chosen + [word])
            if len(candidate) > CHINESE_GLOSS_LENGTH:
                continue
            chosen.append(word)
        if not chosen:
            continue
        best_score = min(entry[0] for entry in items)
        entries[term] = (CHINESE_MINE_OFFSET + int(round(best_score)), "; ".join(chosen))
        mined += 1
    return entries


def write_english(entries, output):
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open("w", encoding="utf-8", newline="\n") as file:
        for term, (rank, meaning) in sorted(entries.items()):
            file.write(f"{int(rank)}\t{term}\t{meaning}\n")
    print(f"{len(entries):,} English suggestions written to {output}")


def write_chinese(entries, output):
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open("w", encoding="utf-8", newline="\n") as file:
        for term, (rank, meaning) in sorted(entries.items(), key=lambda item: (item[1][0], item[0])):
            file.write(f"{int(rank)}\t{term}\t{meaning}\n")
    print(f"{len(entries):,} Chinese suggestions written to {output}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv", type=Path)
    parser.add_argument("output", type=Path, help="English lexicon output path")
    parser.add_argument("--zh-output", type=Path, default=None, help="Chinese lexicon output path")
    args = parser.parse_args()
    zh_output = args.zh_output or args.output.with_name("search-lexicon-zh.tsv")
    english = build_english(args.csv)
    if not 60_000 <= len(english) <= 85_000:
        parser.error(f"Expected 60,000–85,000 English entries from the complete CSV, got {len(english):,}")
    chinese = build_chinese(args.csv)
    if not 15_000 <= len(chinese) <= 25_000:
        parser.error(f"Expected 15,000–25,000 Chinese entries from the complete CSV, got {len(chinese):,}")
    write_english(english, args.output)
    write_chinese(chinese, zh_output)


STOPWORDS = frozenset({
    "a", "an", "the", "be", "am", "is", "are", "was", "were", "been", "being",
    "do", "does", "did", "done", "have", "has", "had", "in", "on", "at", "to", "of",
    "for", "with", "by", "from", "as", "it", "i", "this", "that", "these", "those",
    "will", "would", "shall", "should", "can", "could", "may", "might", "must",
    "not", "no", "and", "or", "but", "if", "so", "than", "then", "there", "here",
    "some", "any", "all", "more", "most", "very", "too", "just", "also", "only",
})

KEEP_HAN = {"目的", "的确", "有的", "别的", "似的", "的话", "众矢之的", "有的放矢", "无的放矢", "一语中的", "的士"}
KEEP_DI = {
    "土地", "场地", "基地", "当地", "各地", "本地", "外地", "内地", "异地", "原地", "实地", "大地",
    "阵地", "高地", "营地", "目的地", "天地", "境地", "心地", "要地", "重地", "产地", "墓地", "圣地",
    "湿地", "耕地", "林地", "草地", "雪地", "沙地", "平地", "山地", "盆地", "洼地", "工地", "空地",
    "满地", "遍地", "倒地", "落地", "就地", "随地", "特地", "余地", "质地", "险地", "绝地", "腹地",
    "领地", "属地", "殖民地", "发源地", "出生地", "居住地", "所在地",
}
KEEP_DE = {
    "觉得", "获得", "取得", "值得", "记得", "使得", "难得", "舍得", "显得", "懂得", "心得", "不得",
    "赢得", "博得", "省得", "认不得", "恨不得", "巴不得", "怪不得", "求之不得", "哭笑不得", "一举两得",
    "志在必得", "唾手可得", "洋洋自得", "自得其乐", "如鱼得水", "心安理得",
}
KEEP_LE = {
    "除了", "为了", "罢了", "算了", "得了", "明了", "了了", "不了", "受不了", "免不了", "少不了",
    "忘不了", "了不起", "不得了", "大不了",
}
KEEP_ZHI = {"总之", "反之", "加之", "换言之", "久而久之"}
KEEP_ZHE = {
    "作者", "记者", "读者", "学者", "患者", "消费者", "工作者", "志愿者", "劳动者", "创作者", "初学者",
    "领导者", "创造者", "竞争者", "胜利者", "失败者", "爱好者", "参与者", "组织者", "投资者", "创业者",
    "开发者", "使用者", "所有者", "幸存者", "目击者", "旁观者", "候选人", "申请者", "捐赠者", "长者",
    "强者", "弱者", "使者", "智者", "笔者", "译者", "编者", "侍者", "行者", "忍者", "王者", "霸者",
    "殖民者", "侵略者", "探索者", "演奏者", "演讲者", "获胜者", "经营者", "管理者", "生产者", "销售者",
    "服务者", "教育者", "研究者",
}
KEEP_MEN = {"我们", "你们", "他们", "她们", "它们", "人们", "咱们", "哥们", "孩子们"}
BAD_SUBSTRINGS = ("东西", "某人", "某事", "……", "…", "之类")
BLOCKED_TERMS = {"时侯", "二个", "哪么", "那末"}


ZH_CURATED = [
    ("多管闲事", "meddle; poke one's nose into"),
    ("性价比", "cost-effectiveness; value for money"),
    ("心照不宣", "tacitly understood; unspoken agreement"),
    ("敷衍", "go through the motions; perfunctory"),
    ("半途而废", "give up halfway; quit halfway"),
    ("画蛇添足", "gild the lily; overdo it"),
    ("实事求是", "seek truth from facts; be realistic"),
    ("雪中送炭", "help in times of need; timely help"),
    ("未雨绸缪", "plan ahead; prepare for a rainy day"),
    ("脱颖而出", "stand out; rise above the crowd"),
    ("游刃有余", "do sth with ease; handle effortlessly"),
    ("事半功倍", "get twice the result with half the effort"),
    ("潜移默化", "influence imperceptibly; subtle influence"),
    ("卷土重来", "make a comeback; stage a comeback"),
    ("不以为然", "disapprove; object; take exception to"),
    ("耳濡目染", "be influenced by constant exposure"),
    ("自圆其说", "justify oneself; make a coherent case"),
    ("急功近利", "eager for quick success; short-sighted"),
    ("一举两得", "kill two birds with one stone"),
    ("名副其实", "live up to one's name; well-deserved"),
    ("迫不及待", "can't wait; eager; impatient"),
    ("顺其自然", "let things take their course"),
    ("适可而止", "know when to stop; stop in time"),
    ("因地制宜", "adapt to local conditions"),
    ("一视同仁", "treat everyone equally; treat alike"),
    ("将就", "make do with; settle for"),
    ("纠结", "torn; conflicted; tangled up"),
    ("靠谱", "reliable; trustworthy; dependable"),
    ("内卷", "involution; rat race; intense competition"),
    ("内耗", "internal friction; mental drain"),
    ("松弛感", "sense of ease; relaxed vibe"),
    ("情绪价值", "emotional value; emotional support"),
    ("避坑", "avoid pitfalls; steer clear of traps"),
    ("复盘", "review; debrief; post-mortem"),
    ("落地", "implement; put into practice"),
    ("对齐", "align; sync up; get on the same page"),
    ("尴尬", "awkward; embarrassed"),
    ("委屈", "feel wronged; grievance"),
    ("体面", "decent; respectable; dignity"),
    ("克制", "restrain oneself; restraint"),
    ("分寸", "sense of propriety; tact"),
    ("格局", "vision; breadth of mind; outlook"),
    ("套路", "trick; routine; playbook"),
    ("折腾", "fuss over; toss about; keep changing"),
    ("凑合", "make do; get by; passable"),
    ("熬夜", "stay up late; pull an all-nighter"),
    ("加班", "work overtime"),
    ("摸鱼", "slack off at work; goof off"),
    ("吐槽", "vent; complain; roast"),
    ("种草", "recommend; plant a buying urge"),
    ("拔草", "give in and buy; cross off a wish list"),
    ("破防", "be emotionally overwhelmed; lose composure"),
    ("上头", "get hooked; go to one's head; lose reason"),
    ("摆烂", "let things rot; give up trying"),
    ("社恐", "social anxiety; socially awkward"),
    ("显眼包", "attention-seeker; show-off; standout"),
    ("断舍离", "declutter; let go of excess"),
    ("仪式感", "sense of ritual; sense of occasion"),
    ("同理心", "empathy"),
    ("潜台词", "subtext; unspoken implication"),
    ("得体", "tactful; appropriate; decent"),
    ("通透", "clear-minded; perceptive; sensible"),
    ("执着", "persistent; dedicated; attached"),
    ("佛系", "laid-back; Zen-like; take-it-easy"),
    ("躺平", "lie flat; opt out; give up striving"),
    ("卷王", "hyper-competitive striver; grind king"),
    ("职场", "workplace; career"),
    ("面试", "job interview"),
    ("汇报", "report; give a briefing"),
    ("跳槽", "change jobs; job-hop"),
    ("裁员", "layoff; staff cuts"),
    ("年终奖", "year-end bonus"),
    ("出差", "business trip"),
    ("远程办公", "remote work; work from home"),
    ("效率", "efficiency; productivity"),
    ("瓶颈", "bottleneck"),
    ("突破", "breakthrough; make a breakthrough"),
    ("方案", "plan; proposal; solution"),
    ("预算", "budget"),
    ("截止日期", "deadline"),
    ("优先级", "priority"),
    ("头脑风暴", "brainstorm; brainstorming"),
    ("打卡", "clock in; check in"),
    ("台账", "ledger; records"),
    ("流程", "process; workflow"),
    ("闭环", "closed loop; complete cycle"),
    ("抓手", "lever; key point; handle"),
    ("赋能", "empower; enable"),
    ("对标", "benchmark; align with"),
    ("迭代", "iterate; iteration"),
    ("痛点", "pain point"),
    ("需求", "requirement; demand"),
    ("资源", "resource"),
    ("成本", "cost"),
    ("风险", "risk"),
    ("目标", "goal; target"),
    ("计划", "plan"),
    ("执行", "execute; execution"),
    ("协调", "coordinate"),
    ("沟通", "communicate; communication"),
    ("反馈", "feedback"),
    ("优化", "optimize; improve"),
    ("升级", "upgrade"),
    ("上线", "launch; go live"),
    ("运营", "operations; operate"),
    ("转化", "conversion; convert"),
    ("提案", "proposal; pitch"),
    ("述职", "work report; performance review"),
    ("绩效", "performance; KPI"),
    ("晋升", "promotion; get promoted"),
    ("试用期", "probation period"),
    ("实习", "internship; intern"),
    ("转正", "become a regular employee"),
    ("入职", "onboard; join a company"),
    ("离职", "resign; leave a job"),
    ("简历", "resume; CV"),
    ("招聘", "recruit; hiring"),
    ("猎头", "headhunter"),
    ("薪酬", "compensation; salary"),
    ("福利", "benefits; welfare"),
    ("团建", "team-building activity"),
    ("工位", "workstation; desk"),
    ("通勤", "commute"),
    ("弹性工作", "flexible working hours"),
    ("自由职业", "freelance; self-employed"),
    ("副业", "side hustle; side job"),
    ("创业", "start a business; entrepreneurship"),
    ("融资", "financing; raise capital"),
    ("估值", "valuation"),
    ("赛道", "track; sector; niche"),
    ("风口", "trend; hot opportunity; industry wave"),
    ("红利", "dividend; bonus; upside"),
    ("流量", "traffic; views"),
    ("用户", "user"),
    ("产品", "product"),
    ("体验", "experience"),
    ("打磨", "polish; refine"),
    ("交付", "deliver; delivery"),
    ("跟进", "follow up"),
    ("同步", "sync; keep in step; update"),
    ("拉通", "align across teams; connect"),
    ("颗粒度", "granularity; level of detail"),
    ("组合拳", "combined measures; combo move"),
    ("护城河", "moat; competitive barrier"),
    ("壁垒", "barrier; wall"),
    ("差异化", "differentiation; differentiated"),
    ("核心竞争力", "core competitiveness"),
    ("晋升通道", "career ladder; promotion path"),
    ("里程碑", "milestone"),
    ("时间线", "timeline"),
    ("待办事项", "to-do list; action items"),
    ("优先级排序", "prioritize; rank by priority"),
    ("跨部门", "cross-department; cross-functional"),
    ("同事", "colleague; coworker"),
    ("上司", "boss; supervisor"),
    ("下属", "subordinate; report"),
    ("客户", "client; customer"),
    ("甲方", "client; Party A"),
    ("乙方", "contractor; Party B"),
    ("合同", "contract"),
    ("协议", "agreement; protocol"),
    ("条款", "clause; term"),
    ("发票", "invoice; receipt"),
    ("报销", "reimburse; expense claim"),
    ("审批", "approve; approval"),
    ("请假", "take leave; ask for time off"),
    ("调休", "compensatory leave; time off in lieu"),
    ("年假", "annual leave"),
    ("产假", "maternity leave"),
    ("退休", "retire; retirement"),
    ("兼职", "part-time job; part-time"),
    ("全职", "full-time"),
    ("资格", "qualification; eligibility"),
    ("经验", "experience"),
    ("技能", "skill"),
    ("潜力", "potential"),
    ("优势", "advantage; edge"),
    ("劣势", "disadvantage; weakness"),
    ("短板", "weak spot; shortcoming"),
    ("长处", "strength; forte"),
    ("机会", "opportunity; chance"),
    ("挑战", "challenge"),
    ("压力", "pressure; stress"),
    ("动力", "motivation; drive"),
    ("状态", "state; condition; form"),
    ("节奏", "rhythm; pace"),
    ("氛围", "atmosphere; vibe"),
    ("边界感", "sense of boundaries"),
    ("安全感", "sense of security"),
    ("归属感", "sense of belonging"),
    ("认同感", "sense of identity; recognition"),
    ("存在感", "sense of presence; visibility"),
    ("成就感", "sense of achievement"),
    ("幸福感", "sense of happiness; well-being"),
    ("获得感", "sense of gain; fulfillment"),
    ("共情", "empathize; empathy"),
    ("边界", "boundary; border"),
    ("内驱力", "inner drive; intrinsic motivation"),
    ("自驱力", "self-motivation; drive"),
    ("自律", "self-discipline; self-disciplined"),
    ("拖延症", "procrastination"),
    ("完美主义", "perfectionism"),
    ("焦虑", "anxiety; anxious"),
    ("抑郁", "depression; depressed"),
    ("崩溃", "break down; collapse"),
    ("治愈", "heal; healing; soothing"),
    ("释怀", "let go; move on; find peace"),
    ("和解", "reconcile; make peace"),
    ("包容", "tolerant; inclusive; accept"),
    ("理解", "understand; understanding"),
    ("尊重", "respect; value"),
    ("信任", "trust; confidence"),
    ("真诚", "sincere; genuine"),
    ("坦率", "frank; candid"),
    ("委婉", "tactful; indirect; euphemistic"),
    ("直白", "blunt; straightforward"),
    ("含蓄", "implicit; reserved; subtle"),
    ("幽默", "humorous; humor"),
    ("风趣", "witty; humorous"),
    ("温柔", "gentle; tender"),
    ("体贴", "considerate; thoughtful"),
    ("细心", "careful; attentive"),
    ("粗心", "careless; sloppy"),
    ("耐心", "patience; patient"),
    ("毅力", "perseverance; willpower"),
    ("拖延", "procrastinate; delay"),
    ("懒惰", "lazy; laziness"),
    ("勤奋", "diligent; hardworking"),
    ("踏实", "down-to-earth; steady; reliable"),
    ("浮躁", "impetuous; restless; flighty"),
    ("谦虚", "modest; humble"),
    ("骄傲", "proud; arrogant; pride"),
    ("自信", "confident; self-confidence"),
    ("自卑", "inferiority; self-abasing"),
    ("内向", "introverted; reserved"),
    ("外向", "extroverted; outgoing"),
    ("开朗", "cheerful; optimistic"),
    ("乐观", "optimistic; hopeful"),
    ("悲观", "pessimistic; gloomy"),
    ("消极", "passive; negative"),
    ("积极", "active; positive; proactive"),
    ("主动", "proactive; take the initiative"),
    ("被动", "passive; be forced into"),
    ("果断", "decisive; resolute"),
    ("犹豫", "hesitate; hesitant"),
    ("冲动", "impulsive; impulse"),
    ("冷静", "calm; cool-headed"),
    ("理智", "rational; reasonable"),
    ("感性", "emotional; intuitive; sensitive"),
    ("理性", "rational; reason"),
    ("成熟", "mature; maturity"),
    ("幼稚", "childish; naive"),
    ("天真", "naive; innocent"),
    ("单纯", "simple; pure; naive"),
    ("复杂", "complex; complicated"),
    ("简单", "simple; easy"),
    ("麻烦", "trouble; hassle; bother"),
    ("轻松", "relaxed; easy; effortless"),
    ("辛苦", "hard work; toilsome; tough"),
    ("劳累", "tired; exhausted; fatigue"),
    ("疲惫", "exhausted; weary"),
    ("放松", "relax; unwind"),
    ("解压", "relieve stress; decompress"),
    ("治愈系", "healing; soothing style"),
    ("小确幸", "small but certain happiness"),
    ("烟火气", "down-to-earth warmth; everyday bustle"),
    ("人情味", "human touch; warmth"),
    ("分寸感", "sense of tact; sense of propriety"),
    ("高级感", "sense of sophistication; classy feel"),
    ("氛围感", "ambience; atmosphere; vibe"),
    ("少年感", "youthful vibe; boyish charm"),
    ("少女感", "girlish charm; youthful vibe"),
    ("路人缘", "public likability; appeal to passersby"),
    ("观众缘", "audience appeal; likability"),
    ("情商", "emotional intelligence; EQ"),
    ("智商", "intelligence quotient; IQ"),
    ("逆商", "adversity quotient; resilience"),
    ("财商", "financial literacy; financial IQ"),
    ("认知", "cognition; awareness; understanding"),
    ("思维", "thinking; mindset"),
    ("格局打开", "broaden your horizons; think bigger"),
    ("信息差", "information gap; information asymmetry"),
    ("认知差", "knowledge gap; difference in understanding"),
    ("舒适区", "comfort zone"),
    ("挑战区", "stretch zone; challenge zone"),
    ("成长", "grow; growth"),
    ("蜕变", "transform; transformation"),
    ("沉淀", "accumulate; settle; refine"),
    ("积累", "accumulate; build up"),
    ("复盘总结", "review and summarize"),
    ("总结经验", "sum up experience; draw lessons"),
    ("吸取教训", "learn a lesson; draw a lesson"),
    ("吃一堑长一智", "learn from one's mistakes"),
    ("前车之鉴", "lessons from the past; warning example"),
    ("前功尽弃", "waste all previous efforts"),
    ("功亏一篑", "fail on the final step; fall short"),
    ("善始善终", "carry through to the end; finish well"),
    ("有始有终", "finish what one starts; see sth through"),
    ("虎头蛇尾", "start strong but end weakly"),
    ("三分钟热度", "short-lived enthusiasm; flash in the pan"),
    ("全神贯注", "fully absorbed; concentrate"),
    ("专心致志", "devote oneself wholeheartedly"),
    ("心无旁骛", "with single-minded focus"),
    ("聚精会神", "with rapt attention; concentrate"),
    ("漫不经心", "careless; casual; absent-minded"),
    ("心不在焉", "absent-minded; distracted"),
    ("三心二意", "half-hearted; indecisive"),
    ("朝三暮四", "fickle; change one's mind constantly"),
    ("见异思迁", "fickle; change one's mind at every turn"),
    ("优柔寡断", "indecisive; hesitant"),
    ("犹豫不决", "hesitant; unable to decide"),
    ("当机立断", "make a prompt decision; decide on the spot"),
    ("雷厉风行", "prompt and decisive; vigorous"),
    ("拖泥带水", "sloppy; drag one's feet; wordy"),
    ("干净利落", "neat and tidy; clean and brisk"),
    ("循序渐进", "step by step; proceed in order"),
    ("持之以恒", "persevere; stick with it"),
    ("坚持不懈", "keep at it; persist"),
    ("全力以赴", "go all out; give it one's all"),
    ("竭尽全力", "try one's utmost; do one's best"),
    ("不遗余力", "spare no effort; do everything possible"),
    ("力不从心", "beyond one's power; not up to it"),
    ("无能为力", "powerless; unable to help"),
    ("无可奈何", "have no way out; helpless"),
    ("不知所措", "at a loss; not know what to do"),
    ("手忙脚乱", "in a flurry; flustered"),
    ("井井有条", "in perfect order; methodical"),
    ("有条不紊", "orderly; methodical"),
    ("按部就班", "follow the routine; step by step"),
    ("循规蹈矩", "follow the rules; conformist"),
    ("墨守成规", "stick to conventions; hidebound"),
    ("推陈出新", "weed out the old and bring forth the new"),
    ("与时俱进", "keep up with the times"),
    ("集思广益", "pool everyone's ideas; brainstorm"),
    ("取长补短", "complement each other's strengths"),
    ("扬长避短", "play to one's strengths; avoid weaknesses"),
    ("相辅相成", "complement each other; go hand in hand"),
    ("相得益彰", "bring out the best in each other"),
    ("息息相关", "closely related; closely linked"),
    ("密不可分", "inseparable; tightly linked"),
    ("举足轻重", "play a decisive role; carry weight"),
    ("至关重要", "crucial; vital; of great importance"),
    ("不可或缺", "indispensable; essential"),
    ("必不可少", "essential; indispensable"),
    ("理所当然", "take for granted; as a matter of course"),
    ("毋庸置疑", "undoubtedly; beyond doubt"),
    ("显而易见", "obvious; evident; it goes without saying"),
    ("不言而喻", "go without saying; self-evident"),
    ("归根结底", "in the final analysis; at bottom"),
    ("总而言之", "in short; all in all"),
    ("换句话说", "in other words; put another way"),
    ("简而言之", "in brief; to put it simply"),
    ("与此同时", "at the same time; meanwhile"),
    ("除此之外", "apart from that; besides"),
    ("无论如何", "in any case; no matter what"),
    ("顺理成章", "follow logically; come naturally"),
    ("水到渠成", "when conditions are ripe, success follows"),
    ("急于求成", "eager for quick results; rush for success"),
    ("欲速则不达", "haste makes waste; more haste, less speed"),
    ("拔苗助长", "spoil things by rushing"),
    ("舍本逐末", "attend to trifles; miss the essential"),
    ("本末倒置", "put the cart before the horse"),
    ("因小失大", "lose the big for the small"),
    ("得不偿失", "the gain is not worth the loss"),
    ("亡羊补牢", "better late than never; mend in time"),
    ("居安思危", "be prepared for danger in times of peace"),
    ("有备无患", "preparedness averts peril"),
    ("防患未然", "prevent trouble before it happens"),
    ("防微杜渐", "nip problems in the bud"),
    ("临阵磨枪", "cram at the last minute; rush preparation"),
    ("临时抱佛脚", "cram at the last minute"),
    ("夜以继日", "day and night; round the clock"),
    ("废寝忘食", "forget food and sleep; work tirelessly"),
    ("争分夺秒", "race against time; every second counts"),
    ("精益求精", "keep improving; strive for perfection"),
    ("尽善尽美", "perfect in every way"),
    ("十全十美", "flawless; perfect in every way"),
    ("美中不足", "a fly in the ointment; slight flaw"),
    ("瑕不掩瑜", "flaws do not hide the merits"),
    ("锦上添花", "icing on the cake; add brilliance"),
    ("雪上加霜", "make matters worse; add insult to injury"),
    ("火上浇油", "add fuel to the flames"),
    ("落井下石", "kick someone when they are down"),
    ("助人为乐", "take pleasure in helping others"),
    ("乐于助人", "be glad to help others; helpful"),
    ("见义勇为", "act courageously for a just cause"),
    ("挺身而出", "step forward; come to the rescue"),
    ("义不容辞", "duty-bound; cannot shirk responsibility"),
    ("责无旁贷", "inescapable duty; no one else can shirk it"),
    ("当仁不让", "take on the task without hesitation"),
    ("舍己为人", "sacrifice oneself for others"),
    ("自私自利", "selfish; self-serving"),
    ("损人利己", "benefit oneself at others' expense"),
    ("唯利是图", "seek only profit; money-grubbing"),
    ("见利忘义", "forget honor in the face of profit"),
    ("忘恩负义", "ungrateful; bite the hand that feeds you"),
    ("知恩图报", "be grateful and return the favor"),
    ("以德报怨", "repay evil with kindness"),
    ("宽宏大量", "magnanimous; generous"),
    ("斤斤计较", "haggle over trifles; petty"),
    ("小肚鸡肠", "petty; narrow-minded"),
    ("豁达大度", "open-minded and generous"),
    ("得过且过", "muddle along; get by"),
    ("浑水摸鱼", "fish in troubled waters"),
    ("偷工减料", "cut corners; do shoddy work"),
    ("敷衍了事", "do sth perfunctorily; go through motions"),
    ("兢兢业业", "conscientious and diligent"),
    ("任劳任怨", "work hard without complaint"),
    ("埋头苦干", "work doggedly; toil away"),
    ("脚踏实地", "down-to-earth; grounded"),
    ("好高骛远", "aim too high; be overly ambitious"),
    ("眼高手低", "high aspirations but low ability"),
    ("妄自菲薄", "undervalue oneself; belittle oneself"),
    ("自暴自弃", "give up on oneself; abandon hope"),
    ("自强不息", "strive unceasingly; keep improving"),
    ("自力更生", "rely on oneself; self-reliance"),
    ("艰苦奋斗", "work hard; struggle through hardships"),
    ("吃苦耐劳", "bear hardships and work hard"),
    ("勤能补拙", "diligence makes up for lack of talent"),
    ("笨鸟先飞", "early bird catches the worm"),
    ("学无止境", "learning never ends; no end to learning"),
    ("活到老学到老", "never too old to learn; live and learn"),
    ("温故知新", "review the old to learn the new"),
    ("举一反三", "draw inferences; learn by analogy"),
    ("触类旁通", "grasp one thing and apply it to others"),
    ("融会贯通", "master thoroughly; integrate knowledge"),
    ("学以致用", "apply what you learn"),
    ("纸上谈兵", "armchair strategy; all talk and no action"),
    ("夸夸其谈", "talk big; boast endlessly"),
    ("言简意赅", "concise and to the point"),
    ("简明扼要", "brief and to the point"),
    ("头头是道", "speak clearly and logically"),
    ("有理有据", "well-grounded; evidence-based"),
    ("自相矛盾", "self-contradictory; contradict oneself"),
    ("漏洞百出", "full of holes; riddled with flaws"),
    ("无懈可击", "impeccable; watertight; flawless"),
    ("天衣无缝", "flawless; seamless"),
    ("恰到好处", "just right; to perfection"),
    ("恰如其分", "appropriate; apt; well-judged"),
    ("过犹不及", "too much is as bad as too little"),
    ("矫枉过正", "overcorrect; go too far in correcting"),
    ("适得其反", "backfire; produce the opposite effect"),
    ("事与愿违", "go against one's wishes"),
    ("如愿以偿", "get one's wish; have one's wish fulfilled"),
    ("心想事成", "may all your wishes come true"),
    ("万事如意", "all the best; may everything go well"),
    ("一帆风顺", "smooth sailing; go smoothly"),
    ("一路顺风", "have a safe trip; bon voyage"),
    ("马到成功", "achieve immediate success"),
    ("旗开得胜", "get off to a winning start"),
    ("大功告成", "mission accomplished; all done"),
    ("坚持到底", "hold on to the end; see it through"),
    ("万事开头难", "the first step is always the hardest"),
    ("熟能生巧", "practice makes perfect"),
    ("入乡随俗", "when in Rome, do as the Romans do"),
    ("倾盆大雨", "pouring rain; downpour"),
    ("人山人海", "huge crowds; packed with people"),
    ("络绎不绝", "an endless stream of visitors"),
    ("琳琅满目", "a dazzling array of goods"),
    ("物美价廉", "good quality at a low price"),
    ("货比三家", "shop around; compare prices"),
    ("一分钱一分货", "you get what you pay for"),
    ("冲动消费", "impulse buying; impulse purchase"),
    ("月光族", "paycheck-to-paycheck spender; spendthrift"),
    ("精打细算", "budget carefully; pinch pennies"),
]


if __name__ == "__main__":
    main()
