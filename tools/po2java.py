#!/usr/bin/env python3
"""lang/*.po -> build/gen/app/tessel/Words.java: each language's French -> translation pairs, for L.t.

A .po file comes from anyone's pull request and its strings land in Java source, so only the escapes
\\" \\\\ \\n \\t pass: anything else (a \\u escape would end the Java string) stops the build.
Fuzzy entries and empty translations are left out: L.t then falls back to English, then French.
"""
import glob, os, re, sys

LINE = re.compile(r'"((?:[^"\\]|\\["\\nt])*)"\s*$')


def entries(path, lines=None):
    """(msgid, msgstr) pairs, still escaped, the header and fuzzy ones dropped."""
    out, key, val, field, fuzzy, next_fuzzy = [], None, None, None, False, False
    def done():
        if key and val and not fuzzy:
            out.append((key, val))
    for n, raw in enumerate(lines if lines is not None else open(path, encoding="utf-8"), 1):
        line = raw.strip()
        if not line:
            continue
        if line.startswith("#"):
            next_fuzzy |= line.startswith("#,") and "fuzzy" in line  # it marks the entry that follows
            continue
        word, _, rest = line.partition(" ")
        if word == "msgid":
            done()
            key, val, field, fuzzy, next_fuzzy = "", None, "msgid", next_fuzzy, False
            line = rest
        elif word == "msgstr" and field == "msgid":
            val, field = "", "msgstr"
            line = rest
        elif word.startswith("msg"):
            sys.exit(f"{path}:{n}: only msgid then msgstr are read here")
        m = LINE.match(line)
        if not m or field is None:
            sys.exit(f"{path}:{n}: not a quoted string, or an escape other than \\\" \\\\ \\n \\t")
        if field == "msgid": key += m.group(1)
        else: val += m.group(1)
    done()
    return out


def main(root, gen):
    langs = {}
    for path in sorted(glob.glob(os.path.join(root, "lang", "*.po"))):
        code = os.path.basename(path)[:-3]
        if not re.fullmatch(r"[a-z]{2,3}", code):
            sys.exit(f"{path}: name it by its language's code, as de.po or pt.po")
        langs[code] = entries(path)
    if "en" not in langs:
        sys.exit("lang/en.po is missing: it is the fallback for every other language")
    src = ["package app.tessel;", "", "/** Made by tools/po2java.py from lang/*.po: do not edit. */",
           "final class Words {", "    private Words() {}", "",
           "    /** The languages with a file in lang/. */",
           "    static final String[] LANGS = {" + ", ".join(f'"{c}"' for c in langs) + "};", "",
           "    /** A language's French and its translation, one after the other; null for one without a file. */",
           "    static String[] pairs(String lang) {", "        switch (lang) {"]
    for code in langs:
        src.append(f'            case "{code}": return {code.capitalize()}.P;')
    src += ["            default: return null;", "        }", "    }"]
    for code, pairs in langs.items():
        # Its own class: one array literal per language keeps each static initialiser under Java's 64 KB.
        src += ["", f"    private static final class {code.capitalize()} {{", "        static final String[] P = {"]
        src += [f'                "{k}", "{v}",' for k, v in pairs]
        src += ["        };", "    }"]
    src.append("}")
    os.makedirs(os.path.join(gen, "app", "tessel"), exist_ok=True)
    open(os.path.join(gen, "app", "tessel", "Words.java"), "w", encoding="utf-8").write("\n".join(src) + "\n")


def check():
    """The reader on a small file as editors write it: a header, a wrapped msgstr, a fuzzy and an empty one."""
    po = ['msgid ""', 'msgstr ""', '"Language: de\\n"', '', 'msgid "Annuler"', 'msgstr "Abbrechen"', '',
          '#, fuzzy', 'msgid "Fermer"', 'msgstr "Zu"', '', 'msgid "Plus tard"', 'msgstr ""', '',
          '#: Setup.java', 'msgid "Une longue "', '"phrase"', 'msgstr ""', '"Ein langer "', '"Satz \\"x\\""']
    got = entries("check", po)
    assert got == [("Annuler", "Abbrechen"), ("Une longue phrase", 'Ein langer Satz \\"x\\"')], got


if __name__ == "__main__":
    check()
    main(sys.argv[1], sys.argv[2])
