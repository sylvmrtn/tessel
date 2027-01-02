package app.tessel;

/** Pure-Java checks of Tessel's parsers, run by build.sh on the computer (no phone): a failure stops the build. */
final class Check {
    private static int failed;

    private static void eq(Object got, Object want, String what) {
        if (!java.util.Objects.equals(got, want)) { failed++; System.err.println("FAIL " + what + ": got " + got + ", want " + want); }
    }

    public static void main(String[] a) {
        // The bar's calculator: French decimals, null for anything that is not a calculation.
        eq(Calc.eval("12*7"), "84", "12*7");
        eq(Calc.eval("2+3*4"), "14", "calc: 2+3*4");
        eq(Calc.eval("(1+2)x3"), "9", "calc: (1+2)x3");
        eq(Calc.eval("10 / 4"), "2,5", "calc: 10 / 4");
        eq(Calc.eval("1,5×2"), "3", "calc: 1,5×2");
        eq(Calc.eval("-3+1"), "-2", "calc: -3+1");
        eq(Calc.eval("200*15%"), "30", "calc: 200*15%");
        eq(Calc.eval("0.1+0.2"), "0,3", "calc: 0.1+0.2");
        eq(Calc.eval("12"), null, "calc: 12");
        eq(Calc.eval("06 12 34 56"), null, "calc: 06 12 34 56");
        eq(Calc.eval("(3"), null, "calc: (3");
        eq(Calc.eval("abc"), null, "calc: abc");
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("EEE d HH:mm", java.util.Locale.ROOT);
        java.util.Calendar w = java.util.Calendar.getInstance();
        w.set(2026, java.util.Calendar.DECEMBER, 28, 13, 30, 0); // a Monday
        long mon = w.getTimeInMillis();
        java.util.function.Function<String, String> when = s -> {
            When.Parsed p = When.parse(s, mon);
            return p == null ? null : p.title + " | " + fmt.format(new java.util.Date(p.due)) + " | " + (p.rem == 0 ? "-" : fmt.format(new java.util.Date(p.rem)));
        };
        eq(when.apply("appeler le garage demain 9h"), "appeler le garage | Tue 29 00:00 | Tue 29 09:00", "when: demain 9h");
        eq(when.apply("pain :18h"), "pain | Mon 28 00:00 | Mon 28 18:00", "when: :18h today");
        eq(when.apply("réunion 10:15"), "réunion | Tue 29 00:00 | Tue 29 10:15", "when: past hour, tomorrow");
        eq(when.apply("dentiste lundi à 14h30"), "dentiste | Mon 4 00:00 | Mon 4 14:30", "when: lundi is next week's");
        eq(when.apply("courses samedi"), "courses | Sat 2 00:00 | -", "when: a day, no hour");
        eq(when.apply("poubelle ce soir"), "poubelle | Mon 28 00:00 | Mon 28 19:00", "when: ce soir");
        eq(when.apply("acheter 2 baguettes"), null, "when: a number is not an hour");
        eq(When.asked("rappelle-moi d'appeler Léa demain 9h"), "appeler Léa demain 9h", "when: rappelle-moi");
        // The same in English.
        eq(when.apply("call the garage tomorrow at 9am"), "call the garage | Tue 29 00:00 | Tue 29 09:00", "when: tomorrow at 9am");
        eq(when.apply("dentist monday 2:30pm"), "dentist | Mon 4 00:00 | Mon 4 14:30", "when: monday 2:30pm");
        eq(when.apply("bins tonight"), "bins | Mon 28 00:00 | Mon 28 19:00", "when: tonight");
        eq(when.apply("lunch 12pm"), "lunch | Tue 29 00:00 | Tue 29 12:00", "when: 12pm is noon");
        eq(when.apply("buy 2 baguettes"), null, "when: english number is not an hour");
        eq(When.asked("remind me to call Lea tomorrow 9am"), "call Lea tomorrow 9am", "when: remind me");
        // A date, day first: "0401" typed on Dec 28 is Monday January 4th.
        eq(when.apply("Zahnarzt 0401 9:00"), "Zahnarzt | Mon 4 00:00 | Mon 4 09:00", "when: 0401 9:00");
        eq(when.apply("dentiste 04.01"), "dentiste | Mon 4 00:00 | -", "when: 04.01, no hour");
        eq(when.apply("rdv le 30.12 à 14h"), "rdv | Wed 30 00:00 | Wed 30 14:00", "when: le 30.12 à 14h");
        eq(when.apply("bilan 27.12"), "bilan | Mon 27 00:00 | -", "when: a past date is next year's");
        eq(when.apply("code 3102"), null, "when: 31.02 is no date");
        eq(when.apply("acheter 2024 cartes"), null, "when: a year inside the text is not a date");
        eq(String.valueOf(Calc.seconds("5 minutes")), "300", "timer: 5 minutes");
        // A backup restored: what the file has and the phone lacks goes on top, in the file's order; nothing is lost or doubled.
        java.util.List<String> kept = new java.util.ArrayList<>(java.util.List.of("pain", "lait"));
        eq(Backup.merge(java.util.Arrays.asList("œufs", "lait", "", null, "café"), kept), 2, "backup: two added");
        eq(kept.toString(), "[œufs, café, pain, lait]", "backup: file's order on top, phone's kept");
        // The updater: a release is newer number by number, never the same one again.
        eq(Updater.newer("v0.6", "0.5"), true, "update: 0.6 over 0.5");
        eq(Updater.newer("v0.5", "0.5"), false, "update: same");
        eq(Updater.newer("v0.4.9", "0.5"), false, "update: older");
        eq(Updater.newer("v1.0", "0.9.9"), true, "update: 1.0 over 0.9.9");
        eq(Updater.newer("v0.5.1", "0.5"), true, "update: 0.5.1 over 0.5");
        // Santé: the step sensor's readings folded by day; a restart; the night's screen-off spans.
        eq(java.util.Arrays.toString(Body.fold(10, 500, 1000, 10, 1200)), "[10, 700, 1200, -1, 0]", "steps: same day");
        eq(java.util.Arrays.toString(Body.fold(10, 700, 1200, 11, 1250)), "[11, 50, 1250, 10, 700]", "steps: next day closes the last");
        eq(java.util.Arrays.toString(Body.fold(11, 50, 1250, 11, 30)), "[11, 80, 30, -1, 0]", "steps: after a restart");
        eq(Body.csv("20000:1000", 20001, 400, 0, 70, null), "date,steps,distance_m,steps_kcal\n2024-10-04,1000,750,26.3\n2024-10-05,400,300,10.5\n", "health csv: steps");
        eq(Body.csv("", -1, 0, 0, 70, java.util.Map.of(20001L, new double[]{20, 5.44})), "date,steps,distance_m,steps_kcal,pushups,pushups_kcal\n2024-10-05,0,0,0.0,20,5.4\n", "health csv: push-ups");
        eq(Math.round(Body.stride(180) * 100), 75, "stride: 180 cm walks 75 cm");
        eq(Math.round(Body.walkKcal(10000, 180, 80)), 298L, "walk kcal: 10 000 steps, 180 cm, 80 kg");
        eq(java.util.Arrays.toString(Body.fold(-1, 0, -1, 11, 9000)), "[11, 0, 9000, -1, 0]", "steps: first reading counts nothing");
        eq(Body.keep("1:5,2:6", 3, 7, 0), "1:5,2:6,3:7", "steps: history");
        { String h = ""; for (int d = 1; d <= 400; d++) h = Body.keep(h, d, d, 0); eq(h.split(",").length, 400, "steps: nothing dropped"); }
        { long t = Body.day(); String h = ""; for (long d = t - 99; d < t; d++) h = Body.keep(h, d, 1, 30);
          eq(h.split(",").length, 29, "steps: 30 days, today's still to come"); eq(Body.keep(h, -1, 0, 0), h, "steps: all keeps"); }
        long hr = 3_600_000L;
        eq(java.util.Arrays.toString(Body.longest(java.util.List.of(new long[]{0, 3 * hr}, new long[]{3 * hr + 300_000, 8 * hr}), 600_000, 3 * hr)),
                "[0, " + 8 * hr + "]", "night: a short wake joined");
        eq(Body.longest(java.util.List.of(new long[]{0, hr}), 600_000, 3 * hr) == null, true, "night: too short");
        eq(java.util.Arrays.toString(Body.average("93:6000,94:8000", 100, 900, 100)), "[7000, 2]", "steps mean: whole days only, today out");
        eq(java.util.Arrays.toString(Body.average("92:4000", 99, 2000, 100)), "[2000, 1]", "steps mean: older than 7 days out, yesterday not closed yet in");

        eq(Updater.lines("- One **bold** [link](http://x)\n\nSigning certificate SHA-256: `ab`\n* Two").toString(), "[One bold link, Two]", "update: notes");
        // The AI's conversation, as each model family reads it.
        java.util.List<String[]> chat = java.util.Arrays.asList(new String[]{"user", "Salut"}, new String[]{"assistant", "Bonjour"}, new String[]{"user", "Ça va ?"});
        eq(Llm.prompt(5, "S", chat), "[SYSTEM_PROMPT]S[/SYSTEM_PROMPT][INST]Salut[/INST]Bonjour</s>[INST]Ça va ?[/INST]", "prompt: mistral");
        eq(Llm.prompt(4, "S", chat).endsWith("<|im_start|>user\nÇa va ?<|im_end|>\n<|im_start|>assistant\n"), true, "prompt: chatml, no thinking tags");
        eq(Llm.prompt(0, "S", chat).endsWith("<think>\n\n</think>\n\n"), true, "prompt: qwen skips thinking");
        eq(String.valueOf(Calc.seconds("1 hour 30")), "5400", "timer: 1 hour 30");
        eq(String.valueOf(Calc.seconds("90 seconds")), "90", "timer: 90 seconds");
        java.util.Calendar d = java.util.Calendar.getInstance();
        d.set(java.util.Calendar.MILLISECOND, 0);
        d.set(2026, java.util.Calendar.DECEMBER, 28, 13, 30, 0);
        long t = d.getTimeInMillis();
        int[] noonEve = {12, 18};
        eq(String.valueOf((Digest.next(noonEve, t) - t) / 60_000), "270", "digest: next at 18 h");
        eq(String.valueOf((t - Digest.last(noonEve, t)) / 60_000), "90", "digest: last at 12 h");
        d.set(2026, java.util.Calendar.DECEMBER, 28, 9, 0, 0);
        t = d.getTimeInMillis();
        eq(String.valueOf((t - Digest.last(noonEve, t)) / 60_000), "900", "digest: before noon, yesterday's 18 h");
        eq(String.valueOf((Digest.next(new int[]{18}, t + 12 * 3_600_000L) - t) / 60_000), String.valueOf((24 + 9) * 60), "digest: after the last, tomorrow's");
        eq(Calc.eval("1,5 + 1,25"), "2,75", "decimal comma");
        eq(Calc.eval("10/4"), "2,5", "division");
        eq(Calc.eval("(2+3)×4"), "20", "brackets and ×");
        eq(Calc.eval("2+"), null, "unfinished");
        eq(Calc.eval("1/0"), null, "division by zero");
        eq(Calc.eval("si"), null, "a word");
        eq(Calc.eval("42"), null, "a number alone");
        eq(Calc.eval("06 12 34 56 78"), null, "a phone number");

        // Conversions, percentages and dates in the same "= …" row.
        eq(Calc.answer("12*7"), "84", "answer keeps calculations");
        eq(Calc.answer("10 km en mi"), "6,21371 mi", "km to miles");
        eq(Calc.answer("20°C en F"), "68 °F", "celsius to fahrenheit");
        eq(Calc.answer("1 lb en g"), "453,592 g", "pounds to grams");
        eq(Calc.answer("10 km en kg"), null, "two dimensions");
        eq(Calc.answer("15% de 80"), "12", "percentage");
        eq(Calc.answer("dans 3 jours"), java.time.LocalDate.now().plusDays(3)
                .format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", L.locale())), "in three days");
        eq(Calc.answer("in 2 weeks"), java.time.LocalDate.now().plusWeeks(2)
                .format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", L.locale())), "in two weeks");
        eq(Calc.answer("6 feet to cm"), "182,88 cm", "feet to cm");
        eq(Calc.answer("10 km"), null, "no target unit");
        eq(Calc.answer("acheter du pain"), null, "a sentence");
        // The search past exact letters.
        eq(Calc.initials("google maps"), "gm", "initials");
        eq(Calc.near(Calc.words("signal"), "sinal"), true, "one letter missing");
        eq(Calc.near(Calc.words("signal"), "sihnal"), true, "one letter wrong");
        eq(Calc.near(Calc.words("maps"), "mail"), false, "two letters off");
        eq(Calc.near(Calc.words("signal"), "sig"), false, "too short to guess");

        // "+" timers.
        eq(Calc.seconds("5"), 300, "+5 is minutes");
        eq(Calc.seconds("90s"), 90, "+90s");
        eq(Calc.seconds("1h30"), 5400, "+1h30");
        eq(Calc.seconds("2:30"), 150, "+2:30");
        eq(Calc.seconds("25h"), 0, "over a day");
        eq(Calc.seconds("pain"), 0, "not a timer");
        eq(Calc.duration(5400), "1 h 30 min", "duration h min");
        eq(Calc.duration(45), "45 s", "duration s");

        // dumpsys sensor_privacy: camera is sensor 2, the microphone 1; state_type 1 = blocked.
        String dump = "sensor=1\n  toggle_type=1\n  state_type=2\nsensor=2\n  toggle_type=1\n  state_type=1\n";
        eq(Shade.sensor(dump, 2), true, "camera blocked");
        eq(Shade.sensor(dump, 1), false, "mic allowed");
        eq(Shade.sensor("", 2), false, "never switched");

        // One-time codes in notifications: digits only, null when nothing says it is a code.
        eq(Ask.clean("<think>hmm</think>\n\nBonjour."), "Bonjour.", "thinking removed");
        eq(Ask.clean("<think>encore en cours"), "", "unfinished thinking hidden");
        eq(Ask.clean("  Paris.  "), "Paris.", "answer trimmed");
        java.util.List<int[]> bold = new java.util.ArrayList<>();
        eq(Ask.plain("Voici :\n*   **Calme** : musique\n- lit", bold), "Voici :\n• Calme : musique\n• lit", "markdown list and bold");
        eq(bold.size() == 1 && bold.get(0)[0] == 10 && bold.get(0)[1] == 15, true, "bold range");
        eq(Ask.plain("## Titre\nun **gras pas fini", new java.util.ArrayList<>()), "Titre\nun ", "title, unclosed bold hidden");
        eq(Notebook.parseDay("31/02/2030"), 0L, "no 31 February");
        eq(Notebook.parseDay("bonjour"), 0L, "a date or nothing");
        java.util.Calendar xmas = java.util.Calendar.getInstance();
        xmas.setTimeInMillis(Notebook.parseDay("25/12/2030"));
        eq(xmas.get(java.util.Calendar.DAY_OF_MONTH) * 100 + xmas.get(java.util.Calendar.MONTH) + 1, 2512, "25/12 read as day/month");
        eq(Notebook.parseDay("1/1") > System.currentTimeMillis() - 86_400_000L, true, "a day without a year is never past");
        eq(Notebook.next(Notebook.day(Notebook.parseDay("25/12/2030"))), Notebook.parseDay("26/12/2030"), "the next day");
        // A note's formatting, as a card reads it: the marks go, the words stay.
        eq(Marks.plain("# Courses du **samedi**"), "Courses du samedi", "heading and bold");
        eq(Marks.plain("un *mot* et ~~deux~~"), "un mot et deux", "italic and struck");
        eq(Marks.plain("2 * 3 = 6, a*b"), "2 * 3 = 6, a*b", "a lone star stays");
        eq(Marks.plain("**gras** puis *penché*"), "gras puis penché", "bold next to italic");
        eq(Calc.code("Votre code de vérification est 482913"), "482913", "plain code");
        eq(Calc.code("Code : 482 913. Ne le partagez pas."), "482913", "split by a space");
        eq(Calc.code("G-123456 is your Google verification code."), "123456", "Google's G- prefix");
        eq(Calc.code("Use 8842 to sign in"), "8842", "four digits");
        eq(Calc.code("Paiement de 45,90 € confirmé, code 7731"), "7731", "an amount is skipped");
        eq(Calc.code("Rendez-vous à 14:30, code porte 2580"), "2580", "a time is skipped");
        eq(Calc.code("Votre code 2024 : 551203"), "551203", "a year is skipped when another number is there");
        eq(Calc.grouped("482913"), "482\u2009913", "six digits in threes");
        eq(Calc.grouped("12345678"), "1234\u20095678", "eight digits in fours");
        eq(Calc.grouped("8842"), "8842", "four digits stay whole");
        eq(Calc.grouped("AB12CD"), "AB12CD", "letters stay as they are");
        eq(Calc.actionIcon("Arrêter"), "stop", "stop the ringing");
        eq(Calc.actionIcon("Répéter"), "moon", "snooze");
        eq(Calc.actionIcon("Interrompre"), "pause", "pause a timer");
        eq(Calc.actionIcon("Reprendre"), "play", "resume");
        eq(Calc.actionIcon("+ 1 min"), "plus", "add a minute");
        eq(Calc.actionIcon("Réinitialiser"), "rotate", "reset");
        eq(Calc.actionIcon("Ouvrir"), null, "words without an icon stay words");
        eq(Calc.code("Une nouvelle connexion à ton compte"), null, "no digits");
        eq(Calc.code("On se voit à 18h ? Appelle le 0612345678"), null, "no word for a code");
        eq(Calc.code("Code de connexion : 06 12 34 56 78"), null, "a phone number is not a code");
        eq(Calc.code(null), null, "nothing");

        // A colour of one's own: HEX in its usual spellings, and one too dark for black lifted.
        eq(Tile.hex("#3A7BFF"), 0xFF3A7BFF, "hex #3A7BFF");
        eq(Tile.hex("3a7bff"), 0xFF3A7BFF, "hex without #");
        eq(Tile.hex(" #abc "), 0xFFAABBCC, "hex short");
        eq(Tile.hex("#12345"), 0, "hex too short");
        eq(Tile.hex("rouge"), 0, "hex not one");
        eq(Tile.visible(0xFF2F6BFF), 0xFF2F6BFF, "a blue stays");
        eq(Tile.contrast(Tile.visible(0xFF000000), 0xFF000000) >= 1.6, true, "black lifted");
        try { Backup.selfCheck(); } catch (AssertionError e) { failed++; System.err.println("FAIL backup: " + e.getMessage()); }
        try { Seal.selfCheck(); } catch (AssertionError e) { failed++; System.err.println("FAIL seal: " + e.getMessage()); }
        try { Commands.selfCheck(); } catch (AssertionError e) { failed++; System.err.println("FAIL commands: " + e.getMessage()); }
        try { Keep.selfCheck(); } catch (AssertionError e) { failed++; System.err.println("FAIL keep: " + e.getMessage()); }
        if (failed > 0) { System.err.println(failed + " check(s) failed"); System.exit(1); }
        eq(String.join("|", Activities.episode("Loups garous - S3 • E5")), "Loups garous|S03E05", "Trakt episode");
        eq(Activities.episode("Un film"), null, "no episode");
        try { // the owner's build's own checks (personal/), when it has them
            Class.forName("app.tessel.Mine").getDeclaredMethod("check").invoke(null);
        } catch (ClassNotFoundException e) {
            // a public build
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e.getCause());
        }
        // Every text shown through L.t has its English in lang/en.po, or an English phone would show it in French.
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("L\\.t\\(\"((?:[^\"\\\\]|\\\\.)*)\"").matcher("");
            for (java.io.File f : new java.io.File("src/app/tessel").listFiles()) {
                if (f.getName().equals("L.java")) continue;
                m.reset(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
                while (m.find()) {
                    String fr = m.group(1).replace("\\n", "\n").replace("\\\"", "\"").replace("\\u2212", "\u2212");
                    if (!L.words("en").containsKey(fr)) throw new AssertionError("no English for \"" + fr + "\" in " + f.getName() + ": add it to lang/en.po");
                }
            }
        } catch (java.io.IOException e) { throw new AssertionError(e); }
        // How far each other language has come, and what it still holds that Tessel no longer shows: a note, no failure.
        java.util.Map<String, String> en = L.words("en");
        for (String code : Words.LANGS) {
            if (code.equals("en")) continue;
            int have = 0, gone = 0;
            for (String k : L.words(code).keySet()) if (en.containsKey(k)) have++; else gone++;
            System.out.println("lang/" + code + ".po: " + have + " of " + en.size() + " texts" + (gone > 0 ? ", " + gone + " no longer in Tessel" : ""));
        }
        java.util.Locale was = java.util.Locale.getDefault();
        java.util.Locale.setDefault(java.util.Locale.GERMAN); // a language with no file: English
        eq(L.t("Annuler"), "Cancel", "no file, English");
        java.util.Locale.setDefault(java.util.Locale.ENGLISH);
        eq(L.t("Annuler"), "Cancel", "English");
        eq(L.t("un texte inconnu"), "un texte inconnu", "unknown text stays");
        java.util.Locale.setDefault(java.util.Locale.FRENCH);
        eq(L.t("Annuler"), "Annuler", "French");
        java.util.Locale.setDefault(was);
        if (failed > 0) { System.err.println(failed + " check(s) failed"); System.exit(1); }
        System.out.println("Checks OK");
    }
}
