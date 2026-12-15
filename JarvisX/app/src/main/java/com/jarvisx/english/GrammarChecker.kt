package com.jarvisx.english

data class GrammarIssue(val category: String, val wrong: String, val right: String, val explanation: String)
data class GrammarResult(val original: String, val corrected: String, val issues: List<GrammarIssue>, val alternatives: List<String>) {
    val hasErrors get() = issues.isNotEmpty()
}

/**
 * Offline rule-based English checker for common learner mistakes (especially Hindi-speaker patterns).
 * It is deliberately conservative: it only flags patterns it is sure about. The AI model, when installed,
 * adds wider explanations and natural alternatives on top of this.
 */
object GrammarChecker {
    private val irregular = mapOf(
        "go" to "went", "come" to "came", "eat" to "ate", "see" to "saw", "buy" to "bought", "do" to "did", "have" to "had", "take" to "took",
        "make" to "made", "write" to "wrote", "give" to "gave", "get" to "got", "run" to "ran", "meet" to "met", "speak" to "spoke", "read" to "read",
        "tell" to "told", "think" to "thought", "teach" to "taught", "leave" to "left", "sleep" to "slept", "drink" to "drank", "sing" to "sang",
        "sit" to "sat", "stand" to "stood", "find" to "found", "bring" to "brought", "begin" to "began", "swim" to "swam", "drive" to "drove",
        "ride" to "rode", "fly" to "flew", "know" to "knew", "grow" to "grew", "wear" to "wore", "win" to "won", "lose" to "lost", "send" to "sent",
        "spend" to "spent", "build" to "built", "feel" to "felt", "keep" to "kept", "pay" to "paid", "say" to "said", "hear" to "heard",
        "understand" to "understood", "forget" to "forgot", "break" to "broke", "choose" to "chose", "fall" to "fell", "catch" to "caught",
        "sell" to "sold", "put" to "put", "cut" to "cut", "let" to "let", "hit" to "hit", "cost" to "cost", "lend" to "lent", "wake" to "woke",
        "draw" to "drew", "throw" to "threw", "forgive" to "forgave", "hide" to "hid", "shake" to "shook", "steal" to "stole",
    )
    private val pastToBase = irregular.entries.filter { it.key != it.value }.associate { it.value to it.key }
    private val regularVerbs = setOf(
        "play", "study", "work", "watch", "visit", "call", "walk", "talk", "cook", "clean", "help", "live", "like", "love", "want", "need",
        "start", "finish", "open", "close", "learn", "listen", "travel", "wait", "ask", "answer", "stop", "try", "plan", "move", "use", "enjoy",
        "attend", "complete", "practice", "practise", "dance", "jump", "join", "check", "miss", "reach", "return", "arrive", "decide", "explain",
    )
    private val baseVerbs get() = irregular.keys + regularVerbs
    private val pastMarkers = Regex("\\b(yesterday|last (night|week|month|year|monday|tuesday|wednesday|thursday|friday|saturday|sunday|time)|\\d+ (days?|weeks?|months?|years?|hours?|minutes?) ago|ago|in (19|20)\\d\\d)\\b", RegexOption.IGNORE_CASE)

    fun pastOf(v: String): String {
        irregular[v]?.let { return it }
        return when {
            v.endsWith("e") -> v + "d"
            v.endsWith("y") && v.length > 2 && v[v.length - 2] !in "aeiou" -> v.dropLast(1) + "ied"
            v in setOf("stop", "plan", "drop", "shop", "chat", "jog", "rob", "beg") -> v + v.last() + "ed"
            else -> v + "ed"
        }
    }

    fun thirdPerson(v: String): String = when {
        v == "have" -> "has"; v == "do" -> "does"; v == "go" -> "goes"
        v.endsWith("y") && v.length > 2 && v[v.length - 2] !in "aeiou" -> v.dropLast(1) + "ies"
        v.endsWith("s") || v.endsWith("sh") || v.endsWith("ch") || v.endsWith("x") || v.endsWith("o") -> v + "es"
        else -> v + "s"
    }

    private fun ing(v: String): String = when {
        v.endsWith("ie") -> v.dropLast(2) + "ying"
        v.endsWith("e") && v != "be" && !v.endsWith("ee") -> v.dropLast(1) + "ing"
        v in setOf("run", "swim", "sit", "stop", "plan", "get", "put", "cut", "begin", "shop", "jog", "win", "hit") -> v + v.last() + "ing"
        else -> v + "ing"
    }

    private val spelling = mapOf(
        "recieve" to "receive", "definately" to "definitely", "seperate" to "separate", "untill" to "until", "tommorow" to "tomorrow",
        "tomorow" to "tomorrow", "beleive" to "believe", "occured" to "occurred", "wich" to "which", "becuase" to "because", "becoz" to "because",
        "freind" to "friend", "goverment" to "government", "enviroment" to "environment", "accomodation" to "accommodation", "adress" to "address",
        "begining" to "beginning", "calender" to "calendar", "wierd" to "weird", "truely" to "truly", "noticable" to "noticeable", "alot" to "a lot",
        "thier" to "their", "teh" to "the", "realy" to "really", "finaly" to "finally", "successfull" to "successful", "intrested" to "interested",
        "knowlege" to "knowledge", "langauge" to "language", "neccessary" to "necessary", "occassion" to "occasion", "probaly" to "probably",
        "sentance" to "sentence", "tution" to "tuition", "wanna" to "want to", "gonna" to "going to", "pls" to "please", "plz" to "please", "u" to "you", "ur" to "your",
    )

    private data class Rule(val category: String, val regex: Regex, val explain: String, val fix: (MatchResult) -> String?)

    private fun keepCase(orig: String, repl: String) = if (orig.firstOrNull()?.isUpperCase() == true) repl.replaceFirstChar { it.uppercase() } else repl

    private val subj3 = "he|she|it|my (?:mother|father|brother|sister|friend|teacher)"
    private val rules: List<Rule> by lazy {
        val verbs = baseVerbs.joinToString("|")
        listOf(
            Rule("Indian English", Regex("\\bmyself ([A-Z][a-z]+)\\b"), "\"Myself Aditya\" is not standard. Introduce yourself with \"My name is …\" or \"I am …\".") { "My name is ${it.groupValues[1]}" },
            Rule("Indian English", Regex("\\b(what is your) good name\\b", RegexOption.IGNORE_CASE), "\"Good name\" is a translation from Hindi; native speakers just say \"your name\".") { "${it.groupValues[1]} name" },
            Rule("Word choice", Regex("\\btoday morning\\b", RegexOption.IGNORE_CASE), "Say \"this morning\" for the morning of today.") { keepCase(it.value, "this morning") },
            Rule("Word choice", Regex("\\byesterday night\\b", RegexOption.IGNORE_CASE), "Say \"last night\" for the night before today.") { keepCase(it.value, "last night") },
            Rule("Redundancy", Regex("\\b(return|revert|repeat) back\\b", RegexOption.IGNORE_CASE), "\"Back\" is already in the meaning of the verb.") { it.groupValues[1] },
            Rule("Preposition", Regex("\\bdiscuss about\\b", RegexOption.IGNORE_CASE), "\"Discuss\" takes a direct object: discuss the plan (not discuss about).") { keepCase(it.value, "discuss") },
            Rule("Preposition", Regex("\\bmarried with\\b", RegexOption.IGNORE_CASE), "We say \"married to\" someone.") { keepCase(it.value, "married to") },
            Rule("Preposition", Regex("\\breach(ed|es)? to\\b", RegexOption.IGNORE_CASE), "\"Reach\" takes a direct object: reach home, reach the station.") { "reach${it.groupValues[1]}" },
            Rule("Preposition", Regex("\\bgood in\\b", RegexOption.IGNORE_CASE), "We are good at something.") { keepCase(it.value, "good at") },
            Rule("Preposition", Regex("\\bdepends? of\\b", RegexOption.IGNORE_CASE), "\"Depend\" goes with \"on\".") { it.value.replace(Regex("of$"), "on") },
            Rule("Preposition", Regex("\\bon the (morning|evening|afternoon)\\b", RegexOption.IGNORE_CASE), "Use \"in the\" with parts of the day.") { "in the ${it.groupValues[1]}" },
            Rule("Preposition", Regex("\\bin (monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b", RegexOption.IGNORE_CASE), "Use \"on\" with days.") { "on ${it.groupValues[1].replaceFirstChar { c -> c.uppercase() }}" },
            Rule("Preposition", Regex("\\bsince (\\d+|two|three|four|five|six|ten|many|several) (hours?|days?|weeks?|months?|years?)\\b", RegexOption.IGNORE_CASE), "Use \"for\" with a length of time, \"since\" with a starting point (since 2020, since Monday).") { "for ${it.groupValues[1]} ${it.groupValues[2]}" },
            Rule("Comparatives", Regex("\\bmore (better|worse|easier|bigger|smaller|faster|happier|older|younger|taller)\\b", RegexOption.IGNORE_CASE), "The -er form is already comparative; don't add \"more\".") { it.groupValues[1] },
            Rule("Stative verb", Regex("\\b(I am|I'm|we are|they are) having (a|an|two|three|many) (car|bike|house|phone|laptop|brother|sister|brothers|sisters|dog|cat)\\b", RegexOption.IGNORE_CASE), "\"Have\" for possession is not used in the continuous form.") { "${it.groupValues[1].split(" ").first().let { s -> if (s.startsWith("I", true)) "I" else s }} have ${it.groupValues[2]} ${it.groupValues[3]}" },
            Rule("Modal verbs", Regex("\\b(can|could|should|must|will|would|may|might) to ($verbs)\\b", RegexOption.IGNORE_CASE), "After a modal verb use the base verb without \"to\".") { "${it.groupValues[1]} ${it.groupValues[2]}" },
            Rule("Modal verbs", Regex("\\b(can|could|should|must|will|would|may|might) (goes|does|has|comes|eats|plays|works|wants|likes|went|did|had|came|ate|played|worked)\\b", RegexOption.IGNORE_CASE), "After a modal verb use the base form of the verb.") {
                val v = it.groupValues[2].lowercase(); "${it.groupValues[1]} ${pastToBase[v] ?: baseFrom3rd(v)}"
            },
            Rule("Tense", Regex("\\b(did|didn't|did not) (\\w+ )?(${pastToBase.keys.joinToString("|")}|\\w+ed)\\b", RegexOption.IGNORE_CASE), "After \"did / didn't\" use the base form of the verb.") {
                val v = it.groupValues[3].lowercase()
                val base = pastToBase[v] ?: if (v.endsWith("ied")) v.dropLast(3) + "y" else if (v.endsWith("ed") && v.dropLast(2) in regularVerbs) v.dropLast(2) else if (v.endsWith("ed") && v.dropLast(1) in regularVerbs) v.dropLast(1) else null
                base?.let { b -> "${it.groupValues[1]} ${it.groupValues[2]}$b" }
            },
            Rule("Subject-verb agreement", Regex("\\b(he|she|it) (don't|do not)\\b", RegexOption.IGNORE_CASE), "With he / she / it, use \"doesn't\".") { "${it.groupValues[1]} ${if (it.groupValues[2].contains("'")) "doesn't" else "does not"}" },
            Rule("Subject-verb agreement", Regex("\\b(I) (is|are|was not|were)\\b(?! you)"), "With \"I\" use \"am\" (present) or \"was\" (past).") { val v = it.groupValues[2]; "I ${if (v == "is" || v == "are") "am" else "was"}" },
            Rule("Subject-verb agreement", Regex("\\b(I) (has)\\b"), "With \"I\" use \"have\".") { "I have" },
            Rule("Subject-verb agreement", Regex("\\b(we|they|you) (is|was)\\b", RegexOption.IGNORE_CASE), "With we / you / they use \"are\" or \"were\".") { "${it.groupValues[1]} ${if (it.groupValues[2].lowercase() == "is") "are" else "were"}" },
            Rule("Subject-verb agreement", Regex("\\b(he|she|it) (are)\\b", RegexOption.IGNORE_CASE), "With he / she / it use \"is\".") { "${it.groupValues[1]} is" },
            Rule("Subject-verb agreement", Regex("\\b(he|she|it) (have)\\b(?! to)", RegexOption.IGNORE_CASE), "With he / she / it use \"has\".") { "${it.groupValues[1]} has" },
        )
    }

    private fun baseFrom3rd(v: String) = when {
        v == "has" -> "have"; v == "does" -> "do"; v == "goes" -> "go"
        v.endsWith("ies") -> v.dropLast(3) + "y"; v.endsWith("es") && v.dropLast(2).let { it.endsWith("sh") || it.endsWith("ch") || it.endsWith("x") || it.endsWith("s") } -> v.dropLast(2)
        v.endsWith("s") -> v.dropLast(1); else -> v
    }

    fun check(input: String): GrammarResult {
        val issues = mutableListOf<GrammarIssue>()
        var s = input.trim().replace(Regex("\\s+"), " ")
        if (s.isEmpty()) return GrammarResult(input, input, emptyList(), emptyList())

        // spelling (word level)
        s = Regex("\\b[A-Za-z]+\\b").replace(s) { m ->
            val fix = spelling[m.value.lowercase()]
            if (fix != null) { issues += GrammarIssue("Spelling", m.value, fix, "Correct spelling is \"$fix\"."); keepCase(m.value, fix) } else m.value
        }
        // standalone i -> I
        if (Regex("(^|\\s)i(\\s|'|$)").containsMatchIn(s)) {
            s = s.replace(Regex("(^|\\s)i(?=\\s|'|$)"), "$1I"); issues += GrammarIssue("Capitalisation", "i", "I", "The pronoun \"I\" is always a capital letter.")
        }

        for (r in rules) {
            s = r.regex.replace(s) { m ->
                val fix = r.fix(m)
                if (fix != null && fix != m.value) { issues += GrammarIssue(r.category, m.value, fix, r.explain); fix } else m.value
            }
        }

        val verbs = baseVerbs.joinToString("|")
        val hasPast = pastMarkers.containsMatchIn(s)
        // "I am go ..." / "I am go ... yesterday"
        s = Regex("\\b(I|you|we|they|he|she|it) (am|is|are|was|were) ($verbs)\\b(?!ing)", RegexOption.IGNORE_CASE).replace(s) { m ->
            val v = m.groupValues[3].lowercase()
            val fix = if (hasPast) "${m.groupValues[1]} ${pastOf(v)}" else "${m.groupValues[1]} ${m.groupValues[2]} ${ing(v)}"
            issues += if (hasPast) GrammarIssue("Tense", m.value, fix, "The time word shows the past, so use the past simple \"${pastOf(v)}\" without am/is/are.")
            else GrammarIssue("Tense", m.value, fix, "After am / is / are use the -ing form for an action happening now (or drop am/is/are for a habit: \"${m.groupValues[1]} $v\").")
            fix
        }
        if (hasPast) {
            // "I go to college yesterday" -> "I went ..."
            s = Regex("\\b(I|you|we|they|he|she|it|my \\w+) ($verbs|goes|comes|eats|plays|watches|studies|works)\\b", RegexOption.IGNORE_CASE).replace(s) { m ->
                val v = m.groupValues[2].lowercase().let { baseFrom3rd(it).takeIf { b -> b in baseVerbs } ?: it }
                val fix = "${m.groupValues[1]} ${pastOf(v)}"
                issues += GrammarIssue("Tense", m.value, fix, "Words like \"yesterday\" or \"ago\" refer to the past, so we use the past form \"${pastOf(v)}\".")
                fix
            }
        } else {
            // "He go" -> "He goes" (present simple, third person)
            s = Regex("\\b($subj3) ($verbs)\\b", RegexOption.IGNORE_CASE).replace(s) { m ->
                val v = m.groupValues[2].lowercase()
                val fix = "${m.groupValues[1]} ${thirdPerson(v)}"
                issues += GrammarIssue("Subject-verb agreement", m.value, fix, "In the present simple, he / she / it takes the -s form: \"${thirdPerson(v)}\".")
                fix
            }
        }

        // Questions: "Where you are going" -> "Where are you going"
        s = Regex("^(what|where|when|why|how|who) (I|you|we|they|he|she|it) (am|is|are|was|were|can|will|should) ", RegexOption.IGNORE_CASE).replace(s) { m ->
            val fix = "${m.groupValues[1]} ${m.groupValues[3]} ${m.groupValues[2]} "
            issues += GrammarIssue("Question formation", m.value.trim(), fix.trim(), "In wh-questions the helping verb comes before the subject.")
            fix
        }
        s = Regex("^(what|where|when|why|how) (you|we|they|I) ($verbs)\\b", RegexOption.IGNORE_CASE).replace(s) { m ->
            val fix = "${m.groupValues[1]} do ${m.groupValues[2]} ${m.groupValues[3]}"
            issues += GrammarIssue("Question formation", m.value, fix, "Present-simple questions need \"do\": What do you want?")
            fix
        }
        s = Regex("^(what|where|when|why|how) (he|she) ($verbs|goes|wants|likes|does)\\b", RegexOption.IGNORE_CASE).replace(s) { m ->
            val v = baseFrom3rd(m.groupValues[3].lowercase())
            val fix = "${m.groupValues[1]} does ${m.groupValues[2]} $v"
            issues += GrammarIssue("Question formation", m.value, fix, "Present-simple questions with he / she need \"does\" + base verb.")
            fix
        }

        // Articles
        s = Regex("\\b(a|an) ([A-Za-z]+)").replace(s) { m ->
            val art = m.groupValues[1]; val w = m.groupValues[2].lowercase()
            val vowelSound = (w[0] in "aeio" || (w[0] == 'u' && !w.startsWith("uni") && !w.startsWith("use") && !w.startsWith("usu") && !w.startsWith("uti"))) && !w.startsWith("one") && !w.startsWith("eu") ||
                w.startsWith("hour") || w.startsWith("honest") || w.startsWith("honou") || w.startsWith("honor") || w.startsWith("heir")
            val want = if (vowelSound) "an" else "a"
            if (art.lowercase() != want) {
                val fix = keepCase(art, want) + " " + m.groupValues[2]
                issues += GrammarIssue("Articles", m.value, fix, if (want == "an") "Use \"an\" before a vowel sound." else "Use \"a\" before a consonant sound.")
                fix
            } else m.value
        }

        // Capital first letter and end punctuation
        if (s[0].isLowerCase()) { s = s.replaceFirstChar { it.uppercase() }; issues += GrammarIssue("Capitalisation", input.trim().take(12), s.take(12), "Start a sentence with a capital letter.") }
        val isQuestion = Regex("^(what|where|when|why|how|who|which|is|are|am|do|does|did|can|could|will|would|should|have|has|may)\\b", RegexOption.IGNORE_CASE).containsMatchIn(s)
        if (s.last() !in ".?!") {
            s += if (isQuestion) "?" else "."
            issues += GrammarIssue("Punctuation", "", if (isQuestion) "?" else ".", if (isQuestion) "A question ends with a question mark." else "A sentence ends with a full stop.")
        } else if (isQuestion && s.last() == '.') { s = s.dropLast(1) + "?"; issues += GrammarIssue("Punctuation", ".", "?", "A question ends with a question mark.") }

        val alts = mutableListOf<String>()
        if (Regex("\\bwent to college\\b", RegexOption.IGNORE_CASE).containsMatchIn(s)) alts += s.replace(Regex("went to college", RegexOption.IGNORE_CASE), "attended college")
        if (Regex("^My name is ", RegexOption.IGNORE_CASE).containsMatchIn(s)) alts += s.replace(Regex("^My name is ", RegexOption.IGNORE_CASE), "I'm ")
        if (Regex("\\bvery good\\b", RegexOption.IGNORE_CASE).containsMatchIn(s)) alts += s.replace(Regex("very good", RegexOption.IGNORE_CASE), "excellent")
        if (Regex("\\bvery happy\\b", RegexOption.IGNORE_CASE).containsMatchIn(s)) alts += s.replace(Regex("very happy", RegexOption.IGNORE_CASE), "delighted")

        // Only punctuation/capitalisation is noise when the sentence came from speech recognition: callers may filter by category.
        return GrammarResult(input, s, issues, alts.distinct())
    }

    /** Formal <-> informal conversion for common phrases. */
    fun toFormal(s: String): String {
        var r = s
        mapOf("wanna" to "want to", "gonna" to "going to", "gotta" to "have to", "can't" to "cannot", "won't" to "will not", "don't" to "do not", "doesn't" to "does not",
            "isn't" to "is not", "aren't" to "are not", "I'm" to "I am", "it's" to "it is", "thanks" to "thank you", "hi" to "hello", "yeah" to "yes", "ok" to "certainly",
            "a lot of" to "many", "get" to "obtain", "need" to "require", "help" to "assist", "ask" to "enquire", "buy" to "purchase", "kids" to "children").forEach { (a, b) ->
            r = Regex("\\b${Regex.escape(a)}\\b", RegexOption.IGNORE_CASE).replace(r) { keepCase(it.value, b) }
        }
        return r
    }

    fun toInformal(s: String): String {
        var r = s
        mapOf("do not" to "don't", "does not" to "doesn't", "cannot" to "can't", "will not" to "won't", "I am" to "I'm", "it is" to "it's", "is not" to "isn't",
            "are not" to "aren't", "purchase" to "buy", "assist" to "help", "require" to "need", "enquire" to "ask", "obtain" to "get", "children" to "kids").forEach { (a, b) ->
            r = Regex("\\b${Regex.escape(a)}\\b", RegexOption.IGNORE_CASE).replace(r) { keepCase(it.value, b) }
        }
        return r
    }
}
