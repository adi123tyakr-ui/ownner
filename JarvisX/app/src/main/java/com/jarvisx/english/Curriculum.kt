package com.jarvisx.english

/** Exercise types of the lesson player. All content is original and stored offline in the app. */
sealed interface Ex {
    val prompt: String
    val explain: String
    /** Choose one option (also used for "complete the conversation" and "correct the mistake"). */
    data class Choice(override val prompt: String, val options: List<String>, val answer: Int, override val explain: String) : Ex
    /** Type the missing word(s); [accepted] answers are compared leniently. */
    data class Fill(override val prompt: String, val accepted: List<String>, override val explain: String) : Ex
    /** Translate Hindi/Hinglish to English. */
    data class Translate(override val prompt: String, val accepted: List<String>, override val explain: String) : Ex
    /** Put the shuffled words in order. */
    data class Arrange(override val prompt: String, val sentence: String, override val explain: String) : Ex
    /** Hear a sentence (TTS) and choose what was said or answer a question about it. */
    data class Listen(override val prompt: String, val audio: String, val options: List<String>, val answer: Int, override val explain: String) : Ex
    /** Say the sentence; checked with speech recognition word matching (not a pronunciation score). */
    data class Speak(override val prompt: String, val sentence: String, override val explain: String) : Ex
    /** Match each word with its meaning. */
    data class Match(override val prompt: String, val pairs: List<Pair<String, String>>, override val explain: String) : Ex
    /** Rewrite the sentence correctly. */
    data class Fix(override val prompt: String, val wrong: String, val accepted: List<String>, override val explain: String) : Ex
}

enum class Level(val title: String, val about: String) {
    Beginner("Beginner", "Greetings, daily words, simple sentences and questions"),
    Elementary("Elementary", "Present, past and future, daily conversations, sentence building"),
    Intermediate("Intermediate", "Longer conversations, storytelling, real-life situations"),
    Advanced("Advanced", "Professional English, interviews, presentations, natural expressions");
    companion object { fun of(s: String) = entries.firstOrNull { it.title.equals(s, true) } ?: Beginner }
}

data class PathLesson(val id: String, val level: Level, val title: String, val objective: String, val exercises: List<Ex>)

data class GrammarTopic(val id: String, val title: String, val explanation: String, val hindi: String, val examples: List<String>, val practice: List<Ex>)

data class ListeningItem(val id: String, val level: Level, val title: String, val transcript: String, val question: String, val options: List<String>, val answer: Int, val words: List<Pair<String, String>>)

data class WritingTask(val id: String, val type: String, val prompt: String, val hint: String, val minWords: Int)

data class Roleplay(val id: String, val title: String, val character: String, val opener: String, val phrases: List<String>)

private fun ch(p: String, o: List<String>, a: Int, e: String) = Ex.Choice(p, o, a, e)
private fun fill(p: String, a: String, e: String) = Ex.Fill(p, a.split("|"), e)
private fun tr(p: String, a: String, e: String) = Ex.Translate(p, a.split("|"), e)
private fun ar(s: String, e: String) = Ex.Arrange("Put the words in the right order", s, e)
private fun ls(a: String, o: List<String>, ans: Int, e: String, p: String = "Listen and choose what you heard") = Ex.Listen(p, a, o, ans, e)
private fun sp(s: String) = Ex.Speak("Say this sentence", s, "Speak clearly at a normal speed.")
private fun mt(vararg p: Pair<String, String>) = Ex.Match("Match each word with its meaning", p.toList(), "Learn these words as a group.")
private fun fx(w: String, a: String, e: String) = Ex.Fix("Rewrite the sentence correctly", w, a.split("|"), e)

object Curriculum {
    val path: List<PathLesson> = listOf(
        // ---------------- Beginner ----------------
        PathLesson("b1", Level.Beginner, "Hello and goodbye", "Greet people and say goodbye politely", listOf(
            ch("Choose the best reply: \"Good morning!\"", listOf("Good night!", "Good morning!", "Goodbye!"), 1, "Reply to a greeting with the same greeting."),
            mt("Hello" to "a friendly greeting", "Goodbye" to "said when leaving", "Thank you" to "said to show thanks", "Please" to "polite word for asking"),
            fill("Nice to ___ you.", "meet", "\"Nice to meet you\" is said when you meet someone for the first time."),
            ls("See you tomorrow.", listOf("See you tomorrow.", "See you to borrow.", "Sea you tomorrow."), 0, "\"See you tomorrow\" means we will meet again tomorrow."),
            tr("Aap kaise hain?", "How are you", "\"Aap kaise hain?\" = \"How are you?\""),
            sp("Good morning, nice to meet you."),
        )),
        PathLesson("b2", Level.Beginner, "Introduce yourself", "Say your name, city and job", listOf(
            fill("My name ___ Riya.", "is", "Use \"is\" with \"my name\": My name is …"),
            ar("I am from Delhi", "Subject + verb + rest: I am from Delhi."),
            ch("Which is correct?", listOf("I am student.", "I am a student.", "I student."), 1, "Use \"a\" before a singular job or role: a student, a teacher."),
            tr("Main ek teacher hoon.", "I am a teacher", "Main = I, hoon = am, ek = a."),
            fx("i am 20 year old.", "I am 20 years old", "Use \"years\" (plural) and a capital I."),
            sp("Hi, my name is Arjun and I live in Mumbai."),
        )),
        PathLesson("b3", Level.Beginner, "Everyday words", "Name common things at home", listOf(
            mt("Kitchen" to "room where food is cooked", "Bed" to "you sleep on it", "Window" to "you look outside through it", "Chair" to "you sit on it"),
            ch("Where do you cook?", listOf("In the bathroom", "In the kitchen", "In the garden"), 1, "Food is cooked in the kitchen."),
            fill("I drink ___ in the morning. (chai)", "tea", "Chai = tea."),
            ls("Please open the window.", listOf("Please open the window.", "Please close the window.", "Please open the door."), 0, "Open = make it not closed."),
            ar("The book is on the table", "Place words: on the table."),
            sp("The keys are on the table."),
        )),
        PathLesson("b4", Level.Beginner, "Simple questions", "Ask and answer basic questions", listOf(
            ch("___ is your name?", listOf("Where", "What", "When"), 1, "Ask about a name with \"What\"."),
            ch("___ do you live?", listOf("Where", "Who", "Why"), 0, "Ask about a place with \"Where\"."),
            fill("___ old are you?", "how", "Ask about age with \"How old\"."),
            ar("Do you like coffee", "Yes/no questions start with Do/Does."),
            tr("Tum kahan rehte ho?", "Where do you live", "kahan = where, rehte ho = live."),
            sp("Where do you work?"),
        )),
        PathLesson("b5", Level.Beginner, "Numbers and time", "Talk about time and numbers", listOf(
            ch("What time is 7:30?", listOf("Seven thirty", "Seven thirteen", "Three seventy"), 0, "7:30 = seven thirty or half past seven."),
            fill("There are seven days in a ___.", "week", "A week has seven days."),
            ls("My class starts at nine o'clock.", listOf("at nine o'clock", "at nineteen", "at five o'clock"), 0, "o'clock is used for exact hours.", "Listen: when does the class start?"),
            mt("Monday" to "first working day", "Sunday" to "a weekend day", "Morning" to "early part of the day", "Night" to "time to sleep"),
            fx("I wake up in 6 o'clock.", "I wake up at 6 o'clock", "Use \"at\" with clock times."),
            sp("I usually wake up at six o'clock."),
        )),
        // ---------------- Elementary ----------------
        PathLesson("e1", Level.Elementary, "Present simple", "Talk about habits and routines", listOf(
            ch("She ___ to work by bus.", listOf("go", "goes", "going"), 1, "He/she/it + verb + s: she goes."),
            fill("They ___ (play) cricket every Sunday.", "play", "They + base verb: they play."),
            fx("He don't like milk.", "He doesn't like milk|He does not like milk", "He/she/it uses doesn't, not don't."),
            ar("My father reads the newspaper every morning", "Subject + verb-s + object + time."),
            tr("Woh roz school jaati hai.", "She goes to school every day|She goes to school daily", "roz = every day; she → goes."),
            sp("My brother works in a bank."),
        )),
        PathLesson("e2", Level.Elementary, "Past simple", "Talk about yesterday and last week", listOf(
            ch("Yesterday I ___ to college.", listOf("go", "went", "gone"), 1, "Yesterday = past, so use the past form \"went\"."),
            fill("We ___ (watch) a movie last night.", "watched", "Regular verbs add -ed in the past."),
            fx("I am go to college yesterday.", "I went to college yesterday", "Past time (yesterday) needs the past form: went."),
            ch("Did you ___ the email?", listOf("sent", "send", "sending"), 1, "After \"did\" use the base form."),
            tr("Maine kal ek kitaab padhi.", "I read a book yesterday", "padhi = read (past, spelled the same)."),
            sp("Last weekend I visited my grandparents."),
        )),
        PathLesson("e3", Level.Elementary, "Future plans", "Talk about plans with will and going to", listOf(
            ch("I ___ call you tomorrow.", listOf("will", "am", "did"), 0, "will + base verb for a future promise or decision."),
            fill("We are going ___ travel to Goa.", "to", "be going to + base verb for plans."),
            ar("She is going to start a new job", "be going to + verb."),
            fx("I will to finish it soon.", "I will finish it soon", "No \"to\" after will."),
            tr("Main kal market jaunga.", "I will go to the market tomorrow|I am going to go to the market tomorrow", "jaunga = will go."),
            sp("Next month I am going to learn to drive."),
        )),
        PathLesson("e4", Level.Elementary, "At the shop", "Buy things and ask prices", listOf(
            ch("Shopkeeper: \"Can I help you?\" You:", listOf("Yes, I'm looking for a shirt.", "Yes, I looking shirt.", "Help me shirt."), 0, "\"I'm looking for …\" is the natural phrase."),
            fill("How ___ is this bag?", "much", "Ask a price with \"How much\"."),
            ls("Do you have this in a bigger size?", listOf("a bigger size", "a better price", "a bigger bag"), 0, "Ask for size like this.", "Listen: what does the customer want?"),
            mt("Cheap" to "low price", "Expensive" to "high price", "Discount" to "money off the price", "Receipt" to "paper proof of payment"),
            ar("Can I pay by card", "Can I + verb …?"),
            sp("How much does this cost?"),
        )),
        PathLesson("e5", Level.Elementary, "Making sentences", "Build longer sentences with and, but, because", listOf(
            ch("I was tired, ___ I finished my work.", listOf("because", "but", "so"), 1, "\"but\" joins two contrasting ideas."),
            ch("I stayed home ___ it was raining.", listOf("because", "but", "and"), 0, "\"because\" gives a reason."),
            fill("I like tea ___ coffee.", "and", "\"and\" adds things together."),
            fx("Because I was late.", "I was late|I was late, so I ran|I ran because I was late", "\"Because …\" alone is not a full sentence; join it to a main clause."),
            ar("She studied hard so she passed the exam", "so = result."),
            sp("I want to learn English because it helps in my career."),
        )),
        // ---------------- Intermediate ----------------
        PathLesson("i1", Level.Intermediate, "Present perfect", "Talk about experiences and recent news", listOf(
            ch("I ___ never been to Kerala.", listOf("have", "has", "am"), 0, "I/you/we/they + have + past participle."),
            fill("She has ___ (finish) her project.", "finished", "has + past participle."),
            fx("I have seen him yesterday.", "I saw him yesterday", "With a finished time (yesterday) use the past simple."),
            ch("___ you ever eaten sushi?", listOf("Did", "Have", "Are"), 1, "Have you ever … ? asks about life experience."),
            tr("Maine abhi abhi khana khaya hai.", "I have just eaten|I have just had food|I have just eaten food", "abhi abhi = just."),
            sp("I have lived in this city for five years."),
        )),
        PathLesson("i2", Level.Intermediate, "Telling a story", "Use past continuous and sequence words", listOf(
            ch("I ___ dinner when the lights went out.", listOf("was having", "had", "have"), 0, "Past continuous for the longer action that was interrupted."),
            ch("___, we reached the station. Then the train arrived.", listOf("First", "Last", "Never"), 0, "First, then, after that, finally show order."),
            fill("While I ___ (walk) home, it started to rain.", "was walking", "while + past continuous."),
            ar("After that we went to a small cafe", "Sequence word + sentence."),
            ls("Finally, after two hours, we found the hotel.", listOf("After two hours", "After two minutes", "Before lunch"), 0, "\"Finally\" introduces the end of a story.", "Listen: when did they find the hotel?"),
            sp("While we were waiting for the bus, it started to rain."),
        )),
        PathLesson("i3", Level.Intermediate, "Giving opinions", "Agree, disagree and give reasons", listOf(
            ch("Which phrase gives an opinion?", listOf("In my opinion, …", "At the moment, …", "In the morning, …"), 0, "In my opinion / I think / I believe …"),
            ch("Polite disagreement:", listOf("You are wrong.", "I see your point, but I think …", "No."), 1, "Acknowledge first, then disagree."),
            fill("I completely ___ with you.", "agree", "agree with someone."),
            fx("I am agree with you.", "I agree with you", "\"agree\" is a verb; don't add \"am\"."),
            ar("I think online classes are useful", "I think + full sentence."),
            sp("In my opinion, reading every day improves your vocabulary."),
        )),
        PathLesson("i4", Level.Intermediate, "Real-life problems", "Complain and ask for help politely", listOf(
            ch("Hotel: your room is too noisy. You say:", listOf("Change room now!", "Excuse me, could I possibly change rooms? Mine is quite noisy.", "Room bad."), 1, "Could I possibly … ? is very polite."),
            fill("I'm afraid there's a problem ___ my order.", "with", "a problem with something."),
            ls("I'm sorry to hear that. Let me see what I can do.", listOf("The staff will try to help", "The staff refuses", "The staff is angry"), 0, "\"Let me see what I can do\" = I will try to help.", "Listen: how does the staff member respond?"),
            mt("Refund" to "money given back", "Complaint" to "saying something is wrong", "Replace" to "give a new one instead", "Apologise" to "say sorry"),
            fx("Please do the needful.", "Please do what is necessary|Please take the necessary action|Please help", "\"Do the needful\" is outdated; say what you need clearly."),
            sp("Could you please help me with this problem?"),
        )),
        PathLesson("i5", Level.Intermediate, "Conditionals", "Talk about possible and imaginary situations", listOf(
            ch("If it rains, we ___ at home.", listOf("will stay", "stayed", "would stayed"), 0, "First conditional: if + present, will + verb."),
            ch("If I ___ rich, I would travel the world.", listOf("am", "were", "will be"), 1, "Second conditional: if + past (were), would + verb."),
            fill("If you heat ice, it ___. (melt)", "melts", "Zero conditional for facts: if + present, present."),
            fx("If I will see him, I will tell him.", "If I see him, I will tell him", "No \"will\" in the if-part."),
            ar("If I had time I would learn the guitar", "Second conditional order."),
            sp("If I get the job, I will move to Bangalore."),
        )),
        // ---------------- Advanced ----------------
        PathLesson("a1", Level.Advanced, "Job interviews", "Answer interview questions professionally", listOf(
            ch("\"Tell me about yourself.\" Best start:", listOf("I was born in 1999 and …", "I'm a computer science graduate with two internships in web development …", "What do you want to know?"), 1, "Start with your professional summary."),
            ch("\"What is your weakness?\" Best answer:", listOf("I have no weaknesses.", "I used to take on too much, so I now plan with priorities.", "I'm lazy."), 1, "Show a real weakness and how you are improving."),
            fill("I'm particularly interested ___ this role because …", "in", "interested in."),
            fx("I am having 3 years experience.", "I have 3 years of experience|I have three years of experience", "\"have\" (not having) for possession; \"years of experience\"."),
            tr("Main team ke saath achha kaam karta hoon.", "I work well with a team|I work well in a team|I work well with my team", "achha kaam karna = to work well."),
            sp("I believe my skills in data analysis make me a strong fit for this role."),
        )),
        PathLesson("a2", Level.Advanced, "Business emails", "Write clear, polite professional emails", listOf(
            ch("Best opening for a formal email:", listOf("Hey dude,", "Dear Ms Sharma,", "Hi bro,"), 1, "Use Dear + title + surname in formal emails."),
            ch("Polite request:", listOf("Send the file.", "Could you please send the file by Friday?", "File needed fast."), 1, "Could you please … by … ? is clear and polite."),
            fill("I look forward to ___ from you.", "hearing", "look forward to + -ing."),
            fx("Kindly revert back at the earliest.", "Please reply as soon as possible|Please reply at your earliest convenience", "\"revert back\" is redundant; \"reply\" is clearer."),
            ar("Please find the report attached", "Common formal phrase."),
            sp("Thank you for your quick response."),
        )),
        PathLesson("a3", Level.Advanced, "Presentations", "Structure and signpost a short talk", listOf(
            ch("Signpost to move to the next point:", listOf("Moving on to …", "Anyway whatever …", "So yeah …"), 0, "Moving on to / Let's now look at …"),
            ch("Ending a presentation:", listOf("That's it.", "To sum up, … Thank you. I'm happy to take questions.", "Bye."), 1, "Summarise and invite questions."),
            fill("Let me ___ you through the results.", "walk|take", "walk someone through = explain step by step."),
            ls("As you can see from this chart, sales rose by twenty percent.", listOf("Sales went up 20%", "Sales fell 20%", "Sales stayed the same"), 0, "rose = went up.", "Listen: what happened to sales?"),
            ar("I would like to start with a short overview", "Opening phrase."),
            sp("To sum up, our new plan saves time and money."),
        )),
        PathLesson("a4", Level.Advanced, "Debate and persuasion", "Argue a point and respond to counter-arguments", listOf(
            ch("Introduce a counter-argument:", listOf("Some people argue that … However, …", "Everyone knows …", "Obviously …"), 0, "Show the other side, then answer it."),
            fill("___ the other hand, online learning lacks personal contact.", "on", "On the other hand = from another point of view."),
            fx("Despite of the rain, we went out.", "Despite the rain, we went out|In spite of the rain, we went out", "\"despite\" has no \"of\"; \"in spite of\" does."),
            ch("Strongest evidence phrase:", listOf("I feel like …", "Research shows that …", "Maybe …"), 1, "Support claims with evidence."),
            ar("Not only is it cheaper but it is also faster", "Not only … but also … (inversion)."),
            sp("While this idea has some benefits, the risks are much greater."),
        )),
        PathLesson("a5", Level.Advanced, "Natural expressions", "Use idioms and phrasal verbs naturally", listOf(
            mt("Break the ice" to "start a conversation in a new group", "Call it a day" to "stop working", "On the same page" to "agreeing / understanding together", "Hit the ground running" to "start quickly and well"),
            ch("\"Let's call it a day.\" means:", listOf("Let's start", "Let's stop working for today", "Let's phone someone"), 1, "call it a day = stop for today."),
            fill("Can you look ___ the report before the meeting? (check)", "over|through|at", "look over/through = check quickly."),
            fx("Please discuss about the issue.", "Please discuss the issue", "discuss has no \"about\"."),
            tr("Chalo, aaj ke liye bas karte hain.", "Let's call it a day|Let's stop for today", "Natural English: let's call it a day."),
            sp("Let's touch base next week and see how it's going."),
        )),
    )

    fun lessons(level: Level) = path.filter { it.level == level }
    fun lesson(id: String) = path.firstOrNull { it.id == id }

    /** A lesson unlocks when the previous lesson in the path is completed (the first lesson of each level is always open). */
    fun unlocked(id: String, completed: Set<String>): Boolean {
        val idx = path.indexOfFirst { it.id == id }; if (idx <= 0) return idx == 0
        val l = path[idx]; val prev = path[idx - 1]
        return prev.level != l.level || prev.id in completed
    }

    val grammar: List<GrammarTopic> = listOf(
        GrammarTopic("nouns", "Nouns", "A noun names a person, place, thing or idea: teacher, Delhi, phone, happiness. Countable nouns have plurals (books); uncountable nouns don't (water, advice).",
            "Noun kisi vyakti, jagah, cheez ya vichaar ka naam hota hai. Countable nouns gine ja sakte hain (books), uncountable nahi (water, advice).",
            listOf("The students are in the library.", "I need some advice.", "Honesty is important."), listOf(
                ch("Which is uncountable?", listOf("chair", "information", "pen"), 1, "information has no plural."),
                fx("Can you give me some advices?", "Can you give me some advice", "advice is uncountable."),
                fill("I bought two ___ (box).", "boxes", "Add -es after x, s, ch, sh."))),
        GrammarTopic("pronouns", "Pronouns", "Pronouns replace nouns: I, you, he, she, it, we, they (subject); me, him, her, us, them (object); my, your, his, her (possessive).",
            "Pronoun noun ki jagah aata hai. Subject: I/he/she, object: me/him/her, possessive: my/his/her.",
            listOf("She called me yesterday.", "This is their house.", "Give it to them."), listOf(
                ch("___ is my best friend.", listOf("Him", "He", "His"), 1, "Subject position needs He."),
                fx("Me and him went to the market.", "He and I went to the market", "Subjects: He and I."),
                fill("This bag is ___ (belongs to me).", "mine", "mine = belongs to me."))),
        GrammarTopic("verbs", "Verbs", "Verbs show actions or states: run, eat, be, have, know. Main verbs can take helping verbs (is, do, have, will, can).",
            "Verb kaam ya avastha batata hai: run, eat, be. Helping verbs (is, do, have, will) main verb ke saath aate hain.",
            listOf("She can swim.", "They are playing.", "I know the answer."), listOf(
                ch("Find the verb: \"Birds fly south in winter.\"", listOf("Birds", "fly", "winter"), 1, "fly is the action."),
                fx("I am knowing the answer.", "I know the answer", "know is a state verb; don't use -ing."),
                fill("He ___ (be) a doctor.", "is", "he + is."))),
        GrammarTopic("adjectives", "Adjectives", "Adjectives describe nouns: a tall man, a beautiful city. Comparatives: taller, more beautiful. Superlatives: the tallest, the most beautiful.",
            "Adjective noun ki visheshta batata hai. Tulna: taller / more beautiful; sabse: the tallest.",
            listOf("This is a difficult question.", "Mumbai is bigger than Pune.", "It's the best day of my life."), listOf(
                ch("Delhi is ___ than Shimla in summer.", listOf("hot", "hotter", "more hotter"), 1, "short adjective + er."),
                fx("She is more smarter than me.", "She is smarter than me|She is smarter than I am", "Don't use more with -er."),
                fill("This is the ___ (good) pizza in town.", "best", "good → better → best."))),
        GrammarTopic("adverbs", "Adverbs", "Adverbs describe verbs, adjectives or other adverbs: She speaks slowly. It's very cold. They often travel.",
            "Adverb verb/adjective ke baare me batata hai: slowly, very, often.",
            listOf("He drives carefully.", "I am really tired.", "We usually eat at eight."), listOf(
                ch("She sings ___.", listOf("beautiful", "beautifully", "beauty"), 1, "verb + adverb (-ly)."),
                fx("He speaks English very good.", "He speaks English very well", "good is an adjective; well is the adverb."),
                fill("Put the adverb \"always\" in the right place: I ___ drink tea in the morning.", "always", "Frequency adverbs go before the main verb."))),
        GrammarTopic("articles", "Articles", "Use a/an with a singular countable noun mentioned for the first time (a book, an apple). Use the for something specific or already known (the sun, the book I gave you).",
            "a/an: pehli baar ya koi bhi ek cheez (a book, an apple). the: khaas ya pehle se pata cheez (the sun).",
            listOf("I saw a dog. The dog was very friendly.", "She is an engineer.", "The moon is bright tonight."), listOf(
                ch("He is ___ honest man.", listOf("a", "an", "the"), 1, "honest starts with a vowel sound."),
                fx("I am going to the market to buy a apple.", "I am going to the market to buy an apple", "an before a vowel sound."),
                fill("___ Earth goes around the Sun.", "the", "Unique things take the."))),
        GrammarTopic("prepositions", "Prepositions", "Prepositions show place, time and direction: in the room, on the table, at 5 pm, on Monday, in June, to school.",
            "Preposition jagah, samay, disha batata hai: at 5 pm, on Monday, in June.",
            listOf("The meeting is at 10 am on Friday.", "She lives in Pune.", "Put it on the shelf."), listOf(
                ch("My birthday is ___ March.", listOf("on", "in", "at"), 1, "in + month."),
                fx("I will meet you on 6 pm.", "I will meet you at 6 pm", "at + clock time."),
                fill("He is good ___ maths.", "at", "good at something."))),
        GrammarTopic("conjunctions", "Conjunctions", "Conjunctions join words or clauses: and, but, or, so, because, although, when, if.",
            "Conjunction do hisson ko jodta hai: and, but, because, although.",
            listOf("I was hungry, so I made a sandwich.", "Although it was late, he kept working.", "Call me if you need help."), listOf(
                ch("___ she was ill, she came to work.", listOf("Because", "Although", "So"), 1, "Although = in spite of the fact."),
                fx("Although it rained, but we played.", "Although it rained, we played|It rained, but we played", "Use although or but, not both."),
                fill("Do you want tea ___ coffee?", "or", "or = choice."))),
        GrammarTopic("tenses", "Tenses", "Present simple (habits), present continuous (now), past simple (finished), present perfect (experience/result), future with will / going to. Time words help you choose.",
            "Tense samay batata hai: roz → present simple, abhi → continuous, kal → past simple, kabhi (experience) → present perfect, aage → will / going to.",
            listOf("I work every day.", "I am working now.", "I worked yesterday.", "I have worked here since 2020.", "I will work tomorrow."), listOf(
                ch("Look! It ___.", listOf("rains", "is raining", "rained"), 1, "Look! = now → present continuous."),
                fx("I am living here since 2019.", "I have been living here since 2019|I have lived here since 2019", "since + start point → present perfect."),
                fill("We ___ (meet) last Monday.", "met", "last Monday = past simple."))),
        GrammarTopic("sva", "Subject-verb agreement", "Singular subjects take singular verbs (He works), plural subjects take plural verbs (They work). Each, everyone, nobody are singular.",
            "Ek vachan subject ke saath singular verb (He works), bahuvachan ke saath plural (They work). Everyone/each singular hote hain.",
            listOf("Everyone is here.", "The list of items is long.", "My friends are coming."), listOf(
                ch("Each of the students ___ a book.", listOf("have", "has"), 1, "each = singular."),
                fx("She don't know the answer.", "She doesn't know the answer|She does not know the answer", "she + doesn't."),
                fill("The children ___ (be) playing outside.", "are", "children is plural."))),
        GrammarTopic("structure", "Sentence structure", "Basic English order is Subject + Verb + Object (+ place + time): I bought vegetables at the market yesterday. Questions invert: Did you buy …?",
            "English me kram: Subject + Verb + Object + jagah + samay. Hindi ki tarah verb aakhir me nahi aata.",
            listOf("She reads books at night.", "Did you finish the work?", "We play football in the park on Sundays."), listOf(
                ar("I met my friend at the station yesterday", "S + V + O + place + time."),
                fx("Yesterday market I went.", "I went to the market yesterday|Yesterday I went to the market", "Put the verb after the subject."),
                ch("Correct question:", listOf("Where you are going?", "Where are you going?"), 1, "Question: wh-word + helping verb + subject."))),
        GrammarTopic("voice", "Active and passive voice", "Active: the doer is the subject (The chef cooked the meal). Passive: be + past participle, the receiver is the subject (The meal was cooked by the chef). Use passive when the doer is unknown or unimportant.",
            "Active me karne wala subject hota hai. Passive: be + V3 (was cooked). Jab karne wala zaroori na ho tab passive.",
            listOf("The bridge was built in 1990.", "English is spoken worldwide.", "My phone was stolen."), listOf(
                ch("Passive of \"They clean the room daily\":", listOf("The room is cleaned daily.", "The room cleaned daily.", "The room is clean daily."), 0, "is + past participle."),
                fill("The letter ___ written by Ravi. (past)", "was", "past passive: was/were + V3."),
                fx("The window was broke.", "The window was broken", "Passive needs the past participle: broken."))),
        GrammarTopic("speech", "Direct and indirect speech", "Direct: She said, \"I am tired.\" Reported: She said (that) she was tired. Tenses usually move one step back; pronouns and time words change.",
            "Direct me shabd jaise ke taise. Indirect me tense ek kadam peeche (am → was) aur pronoun badalte hain.",
            listOf("He said that he would come.", "She told me she had finished.", "They asked where I lived."), listOf(
                ch("He said, \"I like tea.\" → He said that he ___ tea.", listOf("likes", "liked", "like"), 1, "present → past."),
                fx("She asked me where was I going.", "She asked me where I was going", "Reported questions use statement order."),
                fill("\"I will help,\" she said. → She said she ___ help.", "would", "will → would."))),
        GrammarTopic("common", "Common Indian-English mistakes", "Avoid: \"I am having a car\" (I have a car), \"discuss about\" (discuss), \"return back\" (return), \"cousin brother\" (cousin), \"since 2 years\" (for 2 years), \"what is your good name\" (what is your name).",
            "Aam galtiyan: I am having a car ✗ → I have a car ✓; since 2 years ✗ → for 2 years ✓; return back ✗ → return ✓.",
            listOf("I have two brothers.", "We discussed the plan.", "I have known him for 5 years."), listOf(
                fx("I am knowing him since 5 years.", "I have known him for 5 years|I have known him for five years", "Use have known + for with a period."),
                fx("Please return back the book.", "Please return the book", "return already means go/give back."),
                ch("Correct:", listOf("He is my cousin brother.", "He is my cousin."), 1, "cousin is enough in English."))),
    )

    val listening: List<ListeningItem> = listOf(
        ListeningItem("l1", Level.Beginner, "At the bus stop", "A: Excuse me, does this bus go to the railway station? B: Yes, it does. It comes every ten minutes.", "How often does the bus come?", listOf("Every ten minutes", "Every hour", "Every two minutes"), 0, listOf("railway station" to "train station", "every" to "each time")),
        ListeningItem("l2", Level.Beginner, "Ordering tea", "A: Can I have a cup of tea, please? B: Sure. With sugar? A: No sugar, thank you.", "How does the customer want the tea?", listOf("With sugar", "Without sugar", "With milk only"), 1, listOf("sure" to "yes, of course")),
        ListeningItem("l3", Level.Beginner, "Meeting a classmate", "Hi, I'm Neha. I'm in your English class. I sit next to the window.", "Where does Neha sit?", listOf("Next to the door", "Next to the window", "At the back"), 1, listOf("next to" to "beside")),
        ListeningItem("l4", Level.Elementary, "Weekend plans", "This Saturday I'm going to visit my aunt in Jaipur. On Sunday I'll stay home and rest.", "What will the speaker do on Sunday?", listOf("Visit Jaipur", "Stay home and rest", "Go shopping"), 1, listOf("rest" to "relax, not work")),
        ListeningItem("l5", Level.Elementary, "At the doctor", "Doctor: What seems to be the problem? Patient: I've had a headache and fever since yesterday.", "Since when has the patient been ill?", listOf("Since last week", "Since yesterday", "Since this morning"), 1, listOf("fever" to "high body temperature")),
        ListeningItem("l6", Level.Elementary, "Asking directions", "Go straight, take the second left, and the bank is opposite the post office.", "Where is the bank?", listOf("Next to the post office", "Opposite the post office", "Behind the post office"), 1, listOf("opposite" to "on the other side, facing")),
        ListeningItem("l7", Level.Intermediate, "A short story", "When Ravi got to the airport, he realised he had left his passport at home. Luckily, his sister drove it over and he caught the flight just in time.", "How did Ravi get his passport?", listOf("He went back home", "His sister brought it", "He didn't need it"), 1, listOf("realised" to "suddenly understood", "just in time" to "with almost no time left")),
        ListeningItem("l8", Level.Intermediate, "Office call", "Hi, it's Priya from accounts. The invoice you sent is missing the tax number. Could you resend it by Thursday?", "What does Priya ask for?", listOf("A new meeting", "A corrected invoice by Thursday", "Payment today"), 1, listOf("invoice" to "bill for work or goods", "resend" to "send again")),
        ListeningItem("l9", Level.Intermediate, "Restaurant complaint", "Excuse me, I ordered the vegetable curry, but this one has chicken in it. Could you change it, please?", "What is the problem?", listOf("The food is cold", "The wrong dish came", "The bill is wrong"), 1, listOf("order" to "ask for food")),
        ListeningItem("l10", Level.Advanced, "Team meeting", "To recap: marketing will finalise the campaign by Friday, and we'll review the numbers in Monday's meeting before we launch.", "When will they review the numbers?", listOf("On Friday", "On Monday", "After the launch"), 1, listOf("recap" to "short summary", "finalise" to "complete")),
        ListeningItem("l11", Level.Advanced, "Interview answer", "In my last role, I reduced the report turnaround time by forty percent by automating the data collection.", "What did the speaker achieve?", listOf("Hired more staff", "Made reports 40% faster", "Cut the budget by 40%"), 1, listOf("turnaround time" to "time needed to finish a task", "automate" to "make a machine do it")),
        ListeningItem("l12", Level.Advanced, "Persuasive talk", "While remote work saves commuting time, many teams find that occasional in-person meetings build stronger trust.", "What does the speaker suggest?", listOf("Only remote work", "Some in-person meetings help", "No meetings at all"), 1, listOf("commuting" to "travelling to work", "occasional" to "sometimes")),
    )

    val writing: List<WritingTask> = listOf(
        WritingTask("w1", "Sentence", "Write three sentences about your daily routine.", "Use the present simple: I wake up…, I go…", 15),
        WritingTask("w2", "Sentence", "Write about what you did last weekend.", "Use the past simple: I visited…, I watched…", 20),
        WritingTask("w3", "Paragraph", "Describe your favourite place.", "Where is it? What does it look like? Why do you like it?", 50),
        WritingTask("w4", "Journal", "Daily journal: how was your day today?", "Write freely. Mention one thing you learned.", 40),
        WritingTask("w5", "Email", "Write an email to your manager asking for one day of leave next Monday.", "Dear …, I would like to request…, Thank you, …", 50),
        WritingTask("w6", "Email", "Write a polite email to a shop about a damaged product you received.", "Explain the problem, say what you want (refund/replacement).", 60),
        WritingTask("w7", "Story", "Write a short story that starts with: \"The phone rang at midnight…\"", "Use past tenses and sequence words: first, then, finally.", 80),
        WritingTask("w8", "Reply", "Your friend writes: \"Want to come to the movies on Saturday?\" Reply.", "Accept or refuse politely and give a reason.", 20),
        WritingTask("w9", "Paragraph", "Do you think students should learn coding at school? Give your opinion.", "In my opinion…, because…, On the other hand…, To sum up…", 80),
    )

    val roleplays: List<Roleplay> = listOf(
        Roleplay("rp_friend", "Talking with a friend", "a close friend catching up after a few weeks", "Hey! It's been ages. What have you been up to lately?", listOf("It's been ages!", "What have you been up to?", "Let's catch up soon.")),
        Roleplay("rp_college", "College conversation", "a classmate before a lecture", "Hi! Did you understand yesterday's lecture on economics?", listOf("Could you explain…?", "I didn't quite get…", "Shall we study together?")),
        Roleplay("rp_shop", "Shopping", "a helpful shop assistant in a clothes store", "Hello! Welcome in. Are you looking for anything in particular?", listOf("I'm looking for…", "Do you have this in…?", "Can I try it on?")),
        Roleplay("rp_food", "Ordering food", "a waiter at a restaurant", "Good evening! Here's the menu. Would you like something to drink first?", listOf("Could I have…?", "What do you recommend?", "Could we have the bill, please?")),
        Roleplay("rp_directions", "Asking for directions", "a local person on the street", "Hi, you look a bit lost. Can I help you find something?", listOf("Excuse me, how do I get to…?", "Is it far from here?", "Could you show me on the map?")),
        Roleplay("rp_phone", "Talking on the phone", "a receptionist at a dental clinic", "Good morning, Smile Dental Clinic. How can I help you?", listOf("I'd like to book an appointment.", "Is … available?", "Could you repeat that, please?")),
        Roleplay("rp_meet", "Meeting new people", "a friendly stranger at a wedding party", "Hi! I don't think we've met. How do you know the couple?", listOf("Nice to meet you.", "What do you do?", "How about you?")),
        Roleplay("rp_hotel", "Hotel", "a hotel receptionist at check-in", "Good afternoon, welcome to the Lakeview Hotel. Do you have a reservation?", listOf("I have a booking under…", "What time is breakfast?", "Could I get a late checkout?")),
        Roleplay("rp_airport", "Airport", "an airline check-in agent", "Good morning. May I see your passport and ticket, please?", listOf("Here you are.", "Can I have a window seat?", "How many bags can I check in?")),
        Roleplay("rp_interview", "Job interview", "an interviewer for a junior software role; ask one question at a time", "Thanks for coming in today. Could you start by telling me a bit about yourself?", listOf("I have experience in…", "One of my strengths is…", "Could you tell me more about the team?")),
        Roleplay("rp_office", "Office conversation", "a team lead asking about project progress", "Morning! How's the report coming along?", listOf("I'm almost done with…", "I need a bit more time for…", "Could we discuss … later today?")),
        Roleplay("rp_support", "Customer support", "a customer support agent for an internet provider", "Thank you for calling. My name is Sam. How can I help you today?", listOf("My internet isn't working.", "I've already tried…", "When will it be fixed?")),
    )

    /** Placement test: questions from easy to hard; the score suggests a starting level. */
    val placement: List<Ex.Choice> = listOf(
        ch("She ___ a teacher.", listOf("am", "is", "are"), 1, "she is"),
        ch("I ___ breakfast at 8 every day.", listOf("have", "has", "having"), 0, "I have"),
        ch("___ you like music?", listOf("Does", "Do", "Are"), 1, "Do you …?"),
        ch("Yesterday we ___ a film.", listOf("watch", "watched", "watching"), 1, "past simple"),
        ch("There isn't ___ milk left.", listOf("some", "any", "many"), 1, "any in negatives"),
        ch("I ___ to Goa next month.", listOf("go", "am going", "went"), 1, "future plan"),
        ch("She has lived here ___ 2015.", listOf("for", "since", "from"), 1, "since + point in time"),
        ch("If I ___ more time, I would read more.", listOf("have", "had", "will have"), 1, "second conditional"),
        ch("The report ___ by the team last week.", listOf("prepared", "was prepared", "has prepared"), 1, "past passive"),
        ch("He asked me where I ___.", listOf("live", "lived", "do live"), 1, "reported question"),
        ch("Hardly ___ the meeting started when the power went out.", listOf("had", "has", "did"), 0, "inversion with hardly"),
        ch("Choose the most natural: \"Let's ___ base next week.\"", listOf("touch", "hit", "make"), 0, "touch base = contact again"),
    )
    fun placementLevel(correct: Int) = when { correct >= 10 -> Level.Advanced; correct >= 7 -> Level.Intermediate; correct >= 4 -> Level.Elementary; else -> Level.Beginner }

    /** Speaking practice sentences by level. */
    val speaking: Map<Level, List<String>> = mapOf(
        Level.Beginner to listOf("Hello, how are you?", "My name is Aman.", "I like to drink tea.", "Where is the bus stop?", "Thank you very much."),
        Level.Elementary to listOf("I went to the market yesterday.", "She works in a hospital.", "We are going to visit our grandparents.", "Could you speak a little slower?", "I usually take the metro to work."),
        Level.Intermediate to listOf("I have been learning English for two years.", "If it rains tomorrow, we will stay at home.", "While I was cooking, my friend called me.", "In my opinion, practice is more important than talent.", "Could you tell me how to get to the station?"),
        Level.Advanced to listOf("I would appreciate it if you could send the details by Friday.", "To sum up, the new process saves both time and money.", "Not only is it cheaper, but it is also more reliable.", "I'd like to touch base next week to review our progress.", "Despite the challenges, the team delivered the project on time."),
    )
}

/** Resolves a chat mode id: free-conversation modes plus roleplay scenarios. */
object Modes {
    fun of(id: String): ConversationMode {
        EnglishContent.modes.firstOrNull { it.id == id }?.let { return it }
        Curriculum.roleplays.firstOrNull { it.id == id }?.let { r ->
            return ConversationMode(r.id, r.title, "roleplay: you are ${r.character}. Useful phrases for the learner: ${r.phrases.joinToString("; ")}", r.opener)
        }
        return EnglishContent.modes.first()
    }
    fun isRoleplay(id: String) = Curriculum.roleplays.any { it.id == id }
}

/** A short mixed quiz that is the same for the whole day and changes the next day. No microphone needed. */
object DailyChallenge {
    fun forDay(epochDay: Long, level: Level): List<Ex> {
        val pool = Curriculum.lessons(level).flatMap { it.exercises } + Curriculum.grammar.flatMap { it.practice }
        return pool.filter { it !is Ex.Speak }.shuffled(kotlin.random.Random(epochDay * 31 + level.ordinal)).take(8)
    }
}
