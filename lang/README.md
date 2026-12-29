# Translating Tessel

Tessel is written in French. Each language is one file here, named by its two-letter code: `en.po` for English,
`de.po` for German, `es.po` for Spanish. On a phone set to a language that has a file, Tessel speaks it. A text the
file doesn't have yet shows in English, so a language that is only half done still works.

## Start a language

1. Copy `en.po` to your language's code, for example `de.po`.
2. Change `Language: en` in its header to your code.
3. Replace each `msgstr` with your translation. The `msgid` above it is the French, and the English you are
   replacing is there to help if you don't read French.
4. Open a pull request with the file. A partial file is welcome: send what you have, and leave the rest in English or
   remove it.

Any `.po` editor works, such as [Poedit](https://poedit.net), or a plain text editor.

## Keep in mind

- Keep the spaces at the start and end of a text, as in `" apps"` or `"Soutenir, dès "`. These pieces are glued
  to a number or a name, like "3 apps", so the French word order stays. If your language needs another order, say
  so in the pull request, and I will make that text a whole sentence.
- Keep `\n` (a new line) and `\"` (a quote) as they are. Other backslash escapes are refused when the app is built.
- Mark a translation you are unsure of with a `#, fuzzy` line above it. Tessel leaves it out until the mark is
  removed.
- Tessel uses "tu" in French, short sentences and no exclamation marks. Pick the friendly, plain register of your
  language.

## When Tessel changes

New texts are added to `en.po` first. To bring them into your file, run `msgmerge --update de.po en.po` (from
[gettext](https://www.gnu.org/software/gettext/)), or copy the new entries by hand. When the app is built, it lists
how far each language has come and the texts it has that Tessel no longer shows.
