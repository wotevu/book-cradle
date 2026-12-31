#!/usr/bin/env python3
"""Makes the dictionaries that the app offers for download, one zip file for each.

  python3 tools/dictionaries.py OUT wiktionary=FILE wordnet=FILE websters=FILE

  wiktionary  English Wiktionary as read by Wiktextract: https://kaikki.org/dictionary/English/ (.jsonl.gz)
  wordnet     JSON edition of the Open English WordNet: https://github.com/globalwordnet/english-wordnet/releases
  websters    Webster's Unabridged Dictionary of 1913 as text: https://www.gutenberg.org/ebooks/29765

A zip holds LICENSE.txt and many text files, each with the words that begin with the same three letters, so that a
look-up reads only one or two. Their lines:
  =word <tab> pronunciation
  part of speech <tab> meaning <tab> example <tab> words with the same meaning
  >form <tab> word it belongs to <tab> part of speech      (irregular forms, such as "went")
It prints what core/Dictionaries.kt has to know about each file.
"""
import collections
import gzip
import hashlib
import json
import os
import re
import sys
import unicodedata
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
LICENSES = os.path.join(HERE, "../shared/src/commonMain/composeResources/files/dictionaries")

PARTS = {
    "noun": "n", "verb": "v", "adj": "a", "adv": "r", "pron": "p", "prep": "e", "postp": "e", "conj": "c",
    "intj": "i", "det": "d", "article": "d", "num": "m", "phrase": "h", "proverb": "h", "prep_phrase": "h",
}
# Not words a reader looks up: names, parts of words, letters.
NOT_WORDS = {"name", "suffix", "prefix", "infix", "interfix", "circumfix", "character", "symbol", "punct"}
# What is said in front of a meaning; those of the second list come after the living ones.
SAID = ["slang", "informal", "colloquial", "vulgar", "derogatory", "offensive", "figuratively", "humorous", "literary",
        "poetic", "historical", "rare", "dated"]
GONE = ["archaic", "obsolete"]
SPELLING = re.compile(r"(?:[\w ,'-]+ )?(?:spelling|form) of ([\w'-]+)\.?")
SHORT = {"abbreviation", "initialism", "acronym", "contraction", "clipping", "ellipsis"}


def plain(s):
    """Lower case without accents, as words are looked up."""
    s = unicodedata.normalize("NFD", s.lower().replace("’", "'"))
    return "".join(c for c in s if not unicodedata.combining(c))


def bucket(word):
    """The file a word is in: its first three letters; anything else than a to z counts as "_"."""
    return "".join(c if "a" <= c <= "z" else "_" for c in (plain(word) + "___")[:3])


def clean(s):
    return re.sub(r"\s+", " ", s).strip()


def regular(form, word):
    """Whether the rules in Dictionary.kt lead from the form to the word."""
    form, word = form.lower(), word.lower()
    ends = ["s", "es", "ed", "ing", "er", "est"]
    if any(form == word + e or form == word + word[-1] + e for e in ends):
        return True
    if word.endswith("e") and any(form == word[:-1] + e for e in ["ed", "ing", "er", "est"]):
        return True
    return word.endswith("y") and any(form == word[:-1] + e for e in ["ies", "ied", "ier", "iest"])


def line(kind, text, example="", same=()):
    return "\t".join([kind, clean(text), clean(example), ", ".join(same)]).rstrip()


class Words:
    """Entries and forms of one dictionary, by file. An entry is written at once, so large inputs fit in memory."""

    def __init__(self):
        self.files = collections.defaultdict(list)
        self.known = set()
        self.entries = self.meanings = 0
        self.forms = collections.defaultdict(set)

    def add(self, word, said, lines):
        self.known.add(word)
        self.entries += 1
        self.meanings += len(lines)
        self.files[bucket(word)].append((plain(word), word, "\n".join([f"={word}\t{said}".rstrip(), *lines])))

    def save(self, out, name):
        for form, l in sorted(self.forms.items()):
            for word, kind in sorted(l):
                if word in self.known and form != word and not regular(form, word):
                    self.files[bucket(form)].append(("~" + plain(form), form, f">{form}\t{word}\t{kind}"))
        path = os.path.join(out, name + ".zip")
        with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
            def put(file, text):
                z.writestr(zipfile.ZipInfo(file, (2026, 12, 31, 0, 0, 0)), text.encode(), zipfile.ZIP_DEFLATED, 9)
            put("LICENSE.txt", open(os.path.join(LICENSES, name + ".txt"), encoding="utf-8").read())
            for b in sorted(self.files):
                # Stable: several entries of one word stay in their order.
                put(b + ".txt", "\n".join(x[2] for x in sorted(self.files[b], key=lambda x: x[:2])) + "\n")
        data = open(path, "rb").read()
        most = max(sum(len(x[2]) for x in l) for l in self.files.values())
        print(f"{name}: {len(data)} bytes, {self.entries} entries, {len(self.known)} words, {self.meanings} meanings, "
              f"{len(self.files)} files, largest {most >> 10} KB\n  sha256 {hashlib.sha256(data).hexdigest()}", flush=True)


def wiktionary(path):
    w = Words()
    # Several entries of a word in a row, by origin, are one entry here.
    now, said, lines = None, "", []

    def done():
        if now and lines:
            w.add(now, said, lines)

    with gzip.open(path, "rt", encoding="utf-8") as f:
        for l in f:
            o = json.loads(l)
            word, pos = o.get("word", ""), o.get("pos", "")
            if pos in NOT_WORDS or not word or len(word) > 60 or "\t" in word:
                continue
            kind = PARTS.get(pos, "-")
            if word != now:
                done()
                now, said, lines = word, "", []
            sounds = [x for x in o.get("sounds", []) if x.get("ipa")]
            if sounds and not said:
                us = [x for x in sounds if {"US", "General-American"} & set(x.get("tags", []))]
                said = (us or sounds)[0]["ipa"].strip("/[]")
            living, gone, told = [], [], set()
            for s in o.get("senses", []):
                tags = set(s.get("tags", []))
                bases = s.get("form_of", []) + ([] if tags & SHORT else s.get("alt_of", []))
                texts = [clean(x) for x in s.get("glosses", [])]
                # Not all of them are marked: "Standard spelling of harbor."
                m = SPELLING.fullmatch(texts[-1]) if texts and not bases else None
                if m:
                    bases = [{"word": m[1]}]
                for b in bases:
                    if b.get("word"):
                        w.forms[word].add((b["word"], kind))
                if not texts or bases:
                    continue
                # What several meanings have in common is a meaning too, and is said once.
                for t in texts[:-1]:
                    if t not in told:
                        told.add(t)
                        living.append(line(kind, t))
                if texts[-1] in told:
                    continue
                told.add(texts[-1])
                l = [(x.get("type") != "example", len(x["text"]), x["text"]) for x in s.get("examples", []) if x.get("text")]
                l = sorted(x for x in l if x[1] <= 160)
                same = [x["word"] for x in s.get("synonyms", []) if ":" not in x["word"]][:6]
                label = [t for t in GONE + SAID if t in tags][:3]
                text = (f"({', '.join(label)}) " if label else "") + texts[-1]
                (gone if tags & set(GONE) else living).append(line(kind, text, l[0][2] if l else "", same))
            lines += living + gone
    done()
    return w


def wordnet(path):
    z = zipfile.ZipFile(path)
    entries, meanings = {}, {}
    for n in z.namelist():
        name = n.rsplit("/", 1)[-1]
        if name.startswith("entries-"):
            entries.update(json.loads(z.read(n)))
        elif re.match(r"(noun|verb|adj|adv)\.", name):
            meanings.update(json.loads(z.read(n)))
    w = Words()
    for word, l in entries.items():
        said, lines = "", []
        for part, e in l.items():
            if "pronunciation" in e and not said:
                p = e["pronunciation"]
                said = next((x["value"] for x in p if x.get("variety") == "US"), p[0]["value"])
            kind = "a" if part[0] == "s" else part[0]
            for f in e.get("form", []):
                w.forms[f].add((word, kind))
            for s in e["sense"]:
                m = meanings[s["synset"]]
                example = next((x if isinstance(x, str) else x.get("text", "") for x in m.get("example", [])), "")
                lines.append(line(kind, m["definition"][0], example, [x for x in m.get("members", []) if x != word][:6]))
        w.add(word, said, lines)
    return w


# "n.", "v. t. & i.", "a.", "adv.", "prep.", "conj.", "interj.", "p. p.", "imp." after the word.
KIND = [(r"\bn\. ?pl\.|\bn\.", "n"), (r"\bv\. ?[ti]\.|\bv\.", "v"), (r"\badv\.", "r"), (r"\bprep\.", "e"),
        (r"\bconj\.", "c"), (r"\binterj\.", "i"), (r"\bpron\.", "p"), (r"\bp\. ?p\.|\bimp\.", "v"), (r"\ba\.|\badj\.", "a")]


def websters(path, forms):
    text = open(path, encoding="utf-8-sig").read().replace("\r\n", "\n")
    text = text[text.index("*** START OF"):text.index("*** END OF")]
    # An entry begins with its word in capitals on a line of its own.
    starts = list(re.finditer(r"\n\n([A-Z][A-Z0-9 ;'\-.]*)\n(?=\S)", text))
    w = Words()
    by_word = collections.OrderedDict()
    for i, m in enumerate(starts):
        body = text[m.end():starts[i + 1].start() if i + 1 < len(starts) else len(text)]
        head, _, rest = body.partition("\n\n")
        head = clean(head)
        front = re.split(r"Etym:|\[", head)[0]
        said = re.split(r"[,(]", front)[0].strip().replace('"', "′").replace("`", "″").replace("*", "·")
        kinds = [k for r, k in KIND if re.search(r, front[len(said):])]
        kind = kinds[0] if kinds else "-"
        out = []
        number, label = False, ""
        for p in rest.split("\n\n"):
            p = p.strip("\n")
            if not p.strip():
                continue
            if re.match(r"\s*(Note:|--|Syn\.)", p):
                # "Syn.\n -- Refuge; asylum; port." belongs to the word as a whole.
                s = re.match(r"\s*Syn\.\s*--\s*([^.]*)\.", p.replace("\n", " "))
                if s and out and not out[0][2]:
                    same = [clean(x) for x in re.split(r"[;,]", s[1])]
                    out[0][2] = [x.lower() for x in same if x and len(x) < 25][:6]
                continue
            n = re.match(r"(\d+|\([a-z]\))\.?\s+(.*)", p, re.S)
            if n:
                number, p = True, n[2]
            elif p.startswith("Defn:"):
                p = p[5:]
            elif out or not label:
                continue
            p = p.strip()
            if p.startswith("Defn:"):
                p = p[5:].strip()
            if re.fullmatch(r"\([^()]*\)|\[[^\[\]]*\]", clean(p)):
                label = clean(p)
                continue
            what, example = split(p)
            if what:
                out.append([f"{label} {what}".strip(), example, []])
                label = ""
        if not out:
            continue
        for word in [clean(x).lower() for x in m[1].split(";")]:
            if word:
                was = by_word.setdefault(word, [said, []])
                was[1] += [line(kind, t, e, s) for t, e, s in out]
        for x in re.findall(r"Written also ([^\]]*)\]", head):
            for f in re.split(r",|\band\b|\bor\b", x):
                f = clean(f).strip(".").lower()
                if re.fullmatch(r"[a-z][a-z'-]+", f):
                    w.forms[f].add((clean(m[1].split(";")[0]).lower(), kind))
    for word, (said, lines) in by_word.items():
        w.add(word, said, lines)
    # Which word an irregular form belongs to is not in the text; WordNet knows it.
    for f, l in forms.items():
        w.forms[f] |= l
    return w


def split(p):
    """A meaning and its first example. The text is set in lines of up to 70 letters, a quotation begins a new one."""
    lines = [x.strip() for x in p.split("\n")]
    n = len(lines)
    for i in range(len(lines) - 1):
        if re.search(r"[.!?\])]$", lines[i]) and re.match(r"[\"“\[A-Z]", lines[i + 1]) and len(lines[i] + " " + lines[i + 1].split(" ")[0]) < 71:
            n = i + 1
            break
        if re.search(r"[.!?\]]$", lines[i]) and re.match(r"[\"“\[A-Z]", lines[i + 1]):
            n = i + 1
            break
    what = clean(" ".join(lines[:n]))
    # What follows after a dash is about other words: " -- Harbor seal (Zool.), the common seal."
    what = re.split(r"(?<=[.\])]) -- ", what)[0]
    quote = ""
    for l in lines[n:]:
        if l.startswith("--"):
            break
        quote = clean(quote + " " + l)
        if re.search(r"[.!?]$", l):
            break
    return what, quote if len(quote) <= 160 and re.search(r"[.!?]$", quote) else ""


def main():
    out, given = sys.argv[1], dict(a.split("=", 1) for a in sys.argv[2:])
    os.makedirs(out, exist_ok=True)
    net = wordnet(given["wordnet"]) if "wordnet" in given else None
    if "websters" in given:
        websters(given["websters"], net.forms).save(out, "websters-1913")
    if net:
        net.save(out, "wordnet")
    if "wiktionary" in given:
        wiktionary(given["wiktionary"]).save(out, "wiktionary")


if __name__ == "__main__":
    main()
