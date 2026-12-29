# Splitting a large class, provably

Moves a class's members, word for word, into a chain of abstract layers by subject (`XBase`, then each layer, then
`X`), then proves from the bytecode that nothing but the split changed.

1. `tools/split/baseline.sh /tmp/split` builds the last commit apart and dumps its classes.
2. Write a spec, e.g. `/tmp/split/x.json`:
   `{"base": "XBase", "ctor": ["Context c", "c"], "base_picks": ["Building blocks", "@px"], "layers": [["XPart", ["A section", "@aMember"]]]}`
   Sections are the `// ---------- Name ----------` comments; `@name` picks one member and `~regex` the members whose
   name matches, and both win over a section.
   `ctor` is needed when the class has no no-argument super constructor (views). Layers are listed bottom to top.
3. `cd src/app/tessel && python3 ../../../tools/split/split.py X.java X /tmp/split/x.json --plan` shows the sizes and
   the abstract declarations; try orders and keep the one with the fewest. Without `--plan` it writes the files.
4. `./build.sh 2>&1 | python3 tools/split/fix.py XBase,XPart,X`, repeated until the build passes, drops `private` from
   members another layer uses and `final` from fields X's constructor sets. What is left is by hand: a `this` passed
   where an `X` is expected takes `(X) this`.
5. `python3 tools/split/tidy.py docs.json` (in src/app/tessel) adds each layer's doc line and drops unused imports.
6. `tools/split/dump.sh /tmp/split/after && python3 tools/split/prove.py /tmp/split/before /tmp/split/after 'X=XBase,XPart'`
   must end with `OTHER DIFFERENCES: 0 gone, 0 new` and, for each class, no code in two layers and no lower constructor
   reading or calling. The changes it allows are listed at its top. Several splits: `'X=…;Y=…'`.

`move.py Outer Name` moves one static nested class to its own file (`Ui.Glyph` → `Glyph.java`), for the same proof.
