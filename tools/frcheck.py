#!/usr/bin/env python3
"""Fails the build on French text that would reach the screen untranslated.

A string literal that reads as French must sit in L.t(...), or already be a msgid of lang/en.po (a table that L.t
reads later). What only matches other apps' words (notification buttons, typed commands) says so on its line with
`// fr: matched`, and is left alone.
"""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(__file__))
from po2java import entries

FRENCH = re.compile(r"[àâçéèêëîïôûùüœ]|\b(de|du|des|le|la|les|et|un|une|sur|pour|avec|sans|jour|jours|heure|aujourd|demain|hier|"
                    r"ouvrir|fermer|aucun|aucune|rien|pas|en|au|aux|il|elle|ou)\b", re.I)
UNITS = re.compile(r"\b(Ko|Mo|Go)\b")  # French sizes: KB, MB, GB in English
LITERAL = re.compile(r'"((?:[^"\\\n]|\\.)*)"')
# Not shown: prefs and intents, logs, comparisons, regexes, shell lines.
QUIET = re.compile(r"(Log\.\w+\(|getString|putString|getBoolean|putBoolean|getInt|putInt|getLong|putLong|remove\(|equals|"
                   r"startsWith|endsWith|contains|matches|Pattern|compile|split\(|replace\w*\()\(?\s*$")


def code_of(line):
    """The line without its // comment (a // inside a string stays)."""
    out, quoted, i = "", False, 0
    while i < len(line):
        c = line[i]
        if c == "\\" and quoted:
            out += line[i:i + 2]
            i += 2
            continue
        if c == '"':
            quoted = not quoted
        if not quoted and line.startswith("//", i):
            break
        out += c
        i += 1
    return out


def wrapped(before):
    """Inside L.t( ... ), even past a ternary: L.t(n > 1 ? "jours" : "jour")."""
    depth = 0
    for j in range(len(before) - 1, -1, -1):
        c = before[j]
        if c == ")":
            depth += 1
        elif c == "(":
            if depth == 0:
                return before[:j].endswith("L.t")
            depth -= 1
        elif c in ";{" and depth == 0:
            return False
    return False


def find(text, known):
    """(line number, literal) for each French literal of a Java source that nothing translates."""
    text = re.sub(r"/\*.*?\*/", lambda m: "\n" * m.group(0).count("\n"), text, flags=re.S)
    bad = []
    for n, line in enumerate(text.split("\n"), 1):
        if "// fr: matched" in line or line.lstrip().startswith("case "):
            continue
        code = code_of(line)
        for m in LITERAL.finditer(code):
            s = m.group(1)
            if s in known:
                continue
            before = code[:m.start()]
            if wrapped(before):
                if re.search(r"[A-Za-zÀ-ÿ]", s):
                    bad.append((n, s))  # translated, but with no English yet (Check sees L.t("..."), not the branches of a ?:)
                continue
            if not (FRENCH.search(s) or UNITS.search(s)) or re.search(r"[|\\^$]|\(\?", s) or QUIET.search(before):
                continue
            bad.append((n, s))
    return bad


def check():
    known = {"Annuler"}
    src = '\n'.join([
        'a = L.t("Annuler");',
        'b = "Annuler";',
        'c = L.t(n > 1 ? "deux jours" : "Annuler");',
        'd = "Une pause";',
        'h = n + " Mo";',
        'e = action(t, "arrêt", "stop"); // fr: matched',
        'f = prefs.getString("mot de passe", "");',
        '/* "dans un commentaire" */ g = "(?i)^(alarme|réveil)";',
    ])
    assert find(src, known) == [(3, "deux jours"), (4, "Une pause"), (5, " Mo")], find(src, known)


if __name__ == "__main__":
    check()
    root = sys.argv[1]
    known = {k for k, _ in entries(os.path.join(root, "lang", "en.po"))}
    bad = []
    for folder in ("src",):  # personal/: the owner's phone only, in French, kept out of the public lang/en.po
        for dirpath, _, files in os.walk(os.path.join(root, folder)):
            for name in sorted(files):
                if name.endswith(".java"):
                    path = os.path.join(dirpath, name)
                    bad += [(os.path.relpath(path, root), n, s) for n, s in find(open(path, encoding="utf-8").read(), known)]
    for path, n, s in bad:
        print(f"{path}:{n}: \"{s}\" has no English: wrap it in L.t() if needed and add it to lang/en.po", file=sys.stderr)
    sys.exit(1 if bad else 0)
