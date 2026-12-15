package com.jarvisx.english

data class ConversationMode(val id: String, val title: String, val scenario: String, val opener: String)
data class Word(val word: String, val meaning: String, val hindi: String, val synonyms: String, val antonyms: String, val example: String, val level: String)
data class Idiom(val phrase: String, val meaning: String, val example: String)
data class QuizItem(val sentence: String, val options: List<String>, val answer: Int, val why: String, val level: String)
data class Lesson(val level: String, val title: String, val body: String, val examples: List<String>)

object EnglishContent {
    val modes = listOf(
        ConversationMode("daily", "Daily English", "everyday small talk about the user's day", "Hi! How has your day been so far?"),
        ConversationMode("friends", "With friends", "a relaxed chat between close friends", "Hey! Long time no see. What have you been up to?"),
        ConversationMode("college", "College", "a conversation with a classmate at college", "Hi! Did you finish the assignment for tomorrow?"),
        ConversationMode("family", "Family", "a friendly talk with a family member at home", "What would you like to cook for dinner tonight?"),
        ConversationMode("shopping", "Shopping", "the AI is a shop assistant in a clothes store", "Good afternoon! Are you looking for anything in particular today?"),
        ConversationMode("restaurant", "Restaurant", "the AI is a waiter; the user orders food", "Good evening, welcome! Here is the menu. Can I get you something to drink first?"),
        ConversationMode("travel", "Travelling", "the AI is a hotel receptionist or fellow traveller", "Welcome to the hotel! Do you have a reservation with us?"),
        ConversationMode("phone", "Phone call", "a polite phone call to book an appointment", "Hello, City Clinic. How may I help you?"),
        ConversationMode("interview", "Job interview", "the AI is an interviewer for an entry-level job; ask one question at a time and give brief feedback", "Thank you for coming in. Could you start by telling me a little about yourself?"),
        ConversationMode("professional", "Professional English", "workplace conversation, emails and meetings", "Good morning. Could you give me a quick update on your project?"),
        ConversationMode("public", "Public speaking", "the user practises a short speech; the AI gives feedback on structure and clarity", "Choose a topic you like and give a one-minute talk. I'll listen and give tips."),
        ConversationMode("group", "Group discussion", "the AI plays two other participants in a group discussion and keeps turns fair", "Today's topic: should mobile phones be allowed in classrooms? Who would like to start?"),
        ConversationMode("international", "International", "chatting with someone from another country about culture", "Hi! I'm from Canada. What is a festival in your country that you love?"),
        ConversationMode("story", "Storytelling", "build a story together, one or two sentences each", "Let's make a story together. Once upon a time, in a small village by the river…"),
        ConversationMode("news", "News discussion", "discuss a general current-affairs topic in simple words (the AI has no live news offline)", "What kind of news do you usually follow: sports, technology or something else?"),
        ConversationMode("casual", "Casual chat", "relaxed, fun conversation", "If you could travel anywhere tomorrow, where would you go?"),
        ConversationMode("formal", "Formal English", "formal register, polite requests", "Good morning. How may I assist you today?"),
        ConversationMode("english_only", "English-only challenge", "the user must not use Hindi words; gently point out any Hindi", "Challenge on! For the next 10 minutes, English only. Tell me about your favourite movie."),
        ConversationMode("hindi_to_english", "Hindi → English", "the user writes a sentence in Hindi or Hinglish and the AI gives the natural English version with explanation", "Write any sentence in Hindi or Hinglish and I'll show you how to say it naturally in English."),
        ConversationMode("think", "Think in English", "short prompts that make the user describe things directly in English", "Look around you. Describe three things you can see, in English, without translating."),
    )

    val words = listOf(
        Word("abundant", "existing in large quantities", "प्रचुर", "plentiful, ample", "scarce, rare", "Water is abundant in this region.", "Intermediate"),
        Word("accomplish", "to succeed in doing something", "पूरा करना", "achieve, complete", "fail, abandon", "She accomplished her goal in one year.", "Intermediate"),
        Word("brief", "short in time or length", "संक्षिप्त", "short, concise", "long, lengthy", "Please give a brief answer.", "Beginner"),
        Word("cautious", "careful to avoid danger", "सावधान", "careful, wary", "careless, reckless", "Be cautious while crossing the road.", "Beginner"),
        Word("confident", "sure of yourself", "आत्मविश्वासी", "self-assured, certain", "shy, unsure", "He felt confident before the interview.", "Beginner"),
        Word("curious", "wanting to know or learn", "जिज्ञासु", "inquisitive, interested", "indifferent", "Children are curious about everything.", "Beginner"),
        Word("diligent", "hard-working and careful", "मेहनती", "industrious, hard-working", "lazy, careless", "A diligent student revises every day.", "Intermediate"),
        Word("eager", "wanting very much to do something", "उत्सुक", "keen, enthusiastic", "reluctant", "I am eager to start my new job.", "Beginner"),
        Word("essential", "absolutely necessary", "आवश्यक", "vital, crucial", "optional, unnecessary", "Sleep is essential for good health.", "Intermediate"),
        Word("evident", "clear and obvious", "स्पष्ट", "obvious, apparent", "hidden, unclear", "It was evident that she was tired.", "Advanced"),
        Word("flexible", "able to change easily", "लचीला", "adaptable", "rigid, fixed", "My working hours are flexible.", "Intermediate"),
        Word("generous", "happy to give", "उदार", "kind, giving", "selfish, mean", "Thank you for your generous help.", "Beginner"),
        Word("hesitate", "to pause before doing something", "हिचकिचाना", "pause, waver", "proceed", "Don't hesitate to ask questions.", "Intermediate"),
        Word("improve", "to become better", "सुधारना", "enhance, upgrade", "worsen", "Practice will improve your English.", "Beginner"),
        Word("inevitable", "certain to happen", "अपरिहार्य", "unavoidable, certain", "avoidable", "Change is inevitable.", "Advanced"),
        Word("meticulous", "very careful about details", "बारीकी से काम करने वाला", "thorough, precise", "careless, sloppy", "She keeps meticulous notes.", "Advanced"),
        Word("negotiate", "to discuss to reach an agreement", "मोलभाव करना", "bargain, discuss", "", "We negotiated a better price.", "Intermediate"),
        Word("obvious", "easy to see or understand", "ज़ाहिर", "clear, plain", "unclear, obscure", "The answer was obvious.", "Beginner"),
        Word("persuade", "to make someone agree", "मनाना", "convince, influence", "discourage", "He persuaded me to join the club.", "Intermediate"),
        Word("punctual", "on time", "समय का पाबंद", "on time, prompt", "late", "Please be punctual for the meeting.", "Beginner"),
        Word("reluctant", "not wanting to do something", "अनिच्छुक", "unwilling, hesitant", "eager, willing", "She was reluctant to speak in public.", "Intermediate"),
        Word("resilient", "able to recover quickly", "लचीला / मज़बूत", "tough, strong", "fragile", "Kids are often very resilient.", "Advanced"),
        Word("significant", "important or large", "महत्वपूर्ण", "important, notable", "minor, trivial", "There was a significant improvement.", "Intermediate"),
        Word("sincere", "honest and genuine", "सच्चा", "genuine, honest", "fake, insincere", "Please accept my sincere apologies.", "Intermediate"),
        Word("thrilled", "very happy and excited", "रोमांचित", "delighted, excited", "disappointed", "I'm thrilled with my results.", "Beginner"),
        Word("ubiquitous", "found everywhere", "सर्वव्यापी", "everywhere, pervasive", "rare", "Smartphones are ubiquitous today.", "Advanced"),
        Word("versatile", "able to do many things", "बहुमुखी", "adaptable, all-round", "limited", "He is a versatile player.", "Advanced"),
        Word("vivid", "very clear and bright", "जीवंत", "bright, clear", "dull, vague", "I have vivid memories of that trip.", "Intermediate"),
        Word("wary", "careful because of possible danger", "चौकन्ना", "cautious, suspicious", "trusting", "Be wary of messages asking for your OTP.", "Advanced"),
        Word("worthwhile", "worth the time or effort", "सार्थक", "valuable, useful", "pointless", "Learning English is worthwhile.", "Intermediate"),
    )

    val idioms = listOf(
        Idiom("break the ice", "start a conversation in an awkward situation", "He told a joke to break the ice."),
        Idiom("a piece of cake", "very easy", "The test was a piece of cake."),
        Idiom("hit the books", "start studying hard", "Exams are next week, so I need to hit the books."),
        Idiom("under the weather", "feeling a little ill", "I'm feeling under the weather today."),
        Idiom("once in a blue moon", "very rarely", "I eat fast food once in a blue moon."),
        Idiom("cost an arm and a leg", "very expensive", "This phone cost an arm and a leg."),
        Idiom("call it a day", "stop working for today", "We've done enough; let's call it a day."),
        Idiom("on the same page", "agreeing / understanding the same way", "Let's make sure we're on the same page."),
        Idiom("get the hang of it", "learn how to do something", "Driving is hard at first, but you'll get the hang of it."),
        Idiom("keep in touch", "continue to contact someone", "Let's keep in touch after college."),
        Idiom("the ball is in your court", "it's your decision now", "I've made my offer; the ball is in your court."),
        Idiom("think outside the box", "think creatively", "We need to think outside the box to solve this."),
    )

    val quiz = listOf(
        QuizItem("I ___ to college yesterday.", listOf("go", "went", "am go", "gone"), 1, "\"Yesterday\" → past simple: went.", "Beginner"),
        QuizItem("She ___ coffee every morning.", listOf("drink", "drinks", "drinking", "is drink"), 1, "Habit + she → present simple with -s.", "Beginner"),
        QuizItem("I saw ___ elephant at the zoo.", listOf("a", "an", "the a", "—"), 1, "\"Elephant\" starts with a vowel sound → an.", "Beginner"),
        QuizItem("He ___ like spicy food.", listOf("don't", "doesn't", "not", "isn't"), 1, "He/she/it → doesn't + base verb.", "Beginner"),
        QuizItem("Where ___ you going?", listOf("is", "are", "do", "does"), 1, "You → are; helping verb before subject in questions.", "Beginner"),
        QuizItem("I have lived here ___ 2019.", listOf("for", "since", "from", "at"), 1, "A starting point → since.", "Intermediate"),
        QuizItem("I have lived here ___ five years.", listOf("since", "for", "from", "by"), 1, "A length of time → for.", "Intermediate"),
        QuizItem("By the time we arrived, the film ___.", listOf("started", "has started", "had started", "starts"), 2, "An action before another past action → past perfect.", "Intermediate"),
        QuizItem("If I ___ rich, I would travel the world.", listOf("am", "was", "were", "will be"), 2, "Second conditional uses \"were\" for all subjects (formal).", "Intermediate"),
        QuizItem("She is good ___ maths.", listOf("in", "at", "on", "with"), 1, "Good at something.", "Beginner"),
        QuizItem("The letter ___ by my sister yesterday.", listOf("wrote", "was written", "is written", "has wrote"), 1, "Passive past: was + past participle.", "Intermediate"),
        QuizItem("He said that he ___ tired.", listOf("is", "was", "be", "will"), 1, "Reported speech moves present to past.", "Intermediate"),
        QuizItem("I ___ English for three years now.", listOf("learn", "am learning", "have been learning", "learned"), 2, "Started in the past and still continuing → present perfect continuous.", "Advanced"),
        QuizItem("Hardly ___ the station when the train left.", listOf("I had reached", "had I reached", "I reached", "did I reached"), 1, "Inversion after \"Hardly\".", "Advanced"),
        QuizItem("This road is ___ than that one.", listOf("more better", "gooder", "better", "more good"), 2, "Good → better; never \"more better\".", "Beginner"),
        QuizItem("Did you ___ the email?", listOf("sent", "send", "sending", "sends"), 1, "After did → base verb.", "Beginner"),
        QuizItem("We ___ dinner when the lights went out.", listOf("had", "were having", "have", "are having"), 1, "Action in progress interrupted in the past → past continuous.", "Intermediate"),
        QuizItem("I wish I ___ more time.", listOf("have", "had", "will have", "having"), 1, "Wish about the present → past form.", "Advanced"),
        QuizItem("Neither of my friends ___ coming.", listOf("are", "is", "were", "be"), 1, "\"Neither of\" takes a singular verb in formal English.", "Advanced"),
        QuizItem("Can you ___ me the salt, please?", listOf("pass", "to pass", "passing", "passed"), 0, "After can → base verb.", "Beginner"),
    )

    val lessons = listOf(
        Lesson("Beginner", "Simple present", "Use it for habits and facts. Add -s/-es with he, she, it.", listOf("I walk to school.", "She walks to school.", "Water boils at 100°C.")),
        Lesson("Beginner", "Simple past", "Finished actions in the past. Regular verbs add -ed; irregular verbs change (go → went).", listOf("I visited Delhi last year.", "We went to the market yesterday.")),
        Lesson("Beginner", "Simple future", "will + base verb for decisions and predictions; going to for plans.", listOf("I will call you tonight.", "I'm going to study tomorrow.")),
        Lesson("Beginner", "a / an / the", "a before consonant sounds, an before vowel sounds, the for something specific.", listOf("a book, an apple, an hour, a university", "The book on the table is mine.")),
        Lesson("Intermediate", "Present continuous", "am/is/are + verb-ing for actions happening now.", listOf("I am reading a book.", "They are playing outside.")),
        Lesson("Intermediate", "Present perfect", "have/has + past participle: past action connected to now.", listOf("I have finished my work.", "She has never seen snow.")),
        Lesson("Intermediate", "Present perfect continuous", "have/has been + verb-ing: started in the past and still going.", listOf("I have been waiting for an hour.")),
        Lesson("Intermediate", "Past continuous", "was/were + verb-ing for an action in progress in the past.", listOf("I was sleeping when you called.")),
        Lesson("Intermediate", "Past perfect", "had + past participle for the earlier of two past actions.", listOf("The train had left before we arrived.")),
        Lesson("Intermediate", "Past perfect continuous", "had been + verb-ing for a long action before another past moment.", listOf("She had been working there for years before she moved.")),
        Lesson("Intermediate", "Future continuous", "will be + verb-ing for an action in progress at a future time.", listOf("This time tomorrow I will be travelling.")),
        Lesson("Intermediate", "Future perfect", "will have + past participle: finished before a future time.", listOf("I will have finished by 6 pm.")),
        Lesson("Intermediate", "Future perfect continuous", "will have been + verb-ing: duration up to a future time.", listOf("By June, I will have been working here for two years.")),
        Lesson("Intermediate", "Active and passive voice", "Passive: be + past participle. Use it when the doer is unknown or less important.", listOf("Active: Ravi wrote the letter.", "Passive: The letter was written by Ravi.")),
        Lesson("Intermediate", "Direct and indirect speech", "In reported speech, tenses usually move one step back and pronouns change.", listOf("Direct: She said, \"I am tired.\"", "Indirect: She said that she was tired.")),
        Lesson("Intermediate", "Making questions", "Helping verb + subject + main verb. Use do/does/did in the simple tenses.", listOf("Where are you going?", "What do you want?", "Did she call?")),
        Lesson("Advanced", "Conditionals", "Zero: facts. First: real future. Second: unreal present. Third: unreal past.", listOf("If you heat ice, it melts.", "If it rains, I'll stay home.", "If I were you, I'd apologise.", "If I had known, I would have come.")),
        Lesson("Advanced", "Natural expressions", "Native speakers prefer short, natural phrases over literal translations.", listOf("\"Do the needful\" → \"Please take care of it\"", "\"Revert back\" → \"Reply\"", "\"Today morning\" → \"This morning\"")),
        Lesson("Advanced", "Professional English", "Be clear, polite and concise. Use softeners: Could you…, Would it be possible…", listOf("Could you share the report by Friday?", "I'd like to follow up on our last meeting.")),
        Lesson("Advanced", "Interview answers (STAR)", "Situation, Task, Action, Result: tell a short story with a clear result.", listOf("In my final-year project (S), I had to… (T). I organised… (A). As a result, we… (R).")),
    )

    fun wordOfTheDay(dayIndex: Long): Word = words[(dayIndex % words.size).toInt()]
}
