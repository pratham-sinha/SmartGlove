package com.smartglove.app

object SentenceBuilder {

    private val phraseTemplates = mapOf(
        // ── I WANT + NOUN ──
        listOf("i", "want") to "I want.",
        listOf("i", "want", "water") to "I want water.",
        listOf("i", "want", "food") to "I want food.",
        listOf("i", "want", "medicine") to "I want medicine.",
        listOf("i", "want", "money") to "I want money.",
        listOf("i", "want", "bottle") to "I want a bottle.",
        listOf("i", "want", "vehicle") to "I want a vehicle.",
        listOf("i", "want", "help") to "I want help.",
        listOf("i", "want", "go") to "I want to go.",
        listOf("i", "want", "go", "home") to "I want to go home.",
        listOf("i", "want", "go", "college") to "I want to go to college.",
        listOf("i", "want", "come") to "I want to come.",
        listOf("i", "want", "come", "home") to "I want to come home.",

        // ── I GO / COME ──
        listOf("i", "go") to "I am going.",
        listOf("i", "go", "home") to "I am going home.",
        listOf("i", "go", "college") to "I am going to college.",
        listOf("i", "come") to "I am coming.",
        listOf("i", "come", "home") to "I am coming home.",
        listOf("i", "come", "college") to "I am coming to college.",

        // ── I THINK ──
        listOf("i", "think") to "I think so.",
        listOf("i", "think", "yes") to "I think yes.",
        listOf("i", "think", "no") to "I think no.",

        // ── I CALL / HELP / TAKE ──
        listOf("i", "call") to "I will call.",
        listOf("i", "call", "you") to "I will call you.",
        listOf("i", "call", "help") to "I will call for help.",
        listOf("i", "help") to "I will help.",
        listOf("i", "help", "you") to "I will help you.",
        listOf("i", "take") to "I will take it.",
        listOf("i", "take", "water") to "I will take water.",
        listOf("i", "take", "food") to "I will take food.",
        listOf("i", "take", "medicine") to "I will take medicine.",
        listOf("i", "take", "money") to "I will take the money.",
        listOf("i", "take", "bottle") to "I will take the bottle.",
        listOf("i", "take", "vehicle") to "I will take the vehicle.",

        // ── I NO (negation) ──
        listOf("i", "no", "want") to "I don't want.",
        listOf("i", "no", "want", "water") to "I don't want water.",
        listOf("i", "no", "want", "food") to "I don't want food.",
        listOf("i", "no", "want", "medicine") to "I don't want medicine.",
        listOf("i", "no", "want", "money") to "I don't want money.",
        listOf("i", "no", "want", "help") to "I don't want help.",
        listOf("i", "no", "want", "go") to "I don't want to go.",
        listOf("i", "no", "go") to "I am not going.",
        listOf("i", "no", "go", "home") to "I am not going home.",
        listOf("i", "no", "go", "college") to "I am not going to college.",
        listOf("i", "no", "come") to "I am not coming.",
        listOf("i", "no", "think") to "I don't think so.",

        // ── GIVE ME ──
        listOf("give", "water") to "Give me water.",
        listOf("give", "food") to "Give me food.",
        listOf("give", "medicine") to "Give me medicine.",
        listOf("give", "money") to "Give me money.",
        listOf("give", "bottle") to "Give me a bottle.",
        listOf("give", "help") to "Give me help.",

        // ── TAKE YOUR ──
        listOf("take", "water") to "Take your water.",
        listOf("take", "food") to "Take your food.",
        listOf("take", "medicine") to "Take your medicine.",
        listOf("take", "money") to "Take your money.",
        listOf("take", "bottle") to "Take your bottle.",
        listOf("take", "vehicle") to "Take your vehicle.",

        // ── HELP ──
        listOf("help", "i") to "Help me.",
        listOf("call", "help") to "Call for help!",
        listOf("call", "vehicle") to "Call a vehicle.",
        listOf("call", "you") to "I will call you.",

        // ── YOU + VERB ──
        listOf("you", "come") to "You come.",
        listOf("you", "come", "home") to "You come home.",
        listOf("you", "come", "college") to "You come to college.",
        listOf("you", "go") to "You go.",
        listOf("you", "go", "home") to "You go home.",
        listOf("you", "go", "college") to "You go to college.",
        listOf("you", "take") to "You take it.",
        listOf("you", "take", "medicine") to "You take your medicine.",
        listOf("you", "help") to "You help.",
        listOf("you", "help", "i") to "You help me.",
        listOf("you", "call") to "You call.",
        listOf("you", "call", "i") to "You call me.",
        listOf("you", "think") to "You think.",

        // ── DO YOU WANT ──
        listOf("you", "want") to "Do you want?",
        listOf("you", "want", "water") to "Do you want water?",
        listOf("you", "want", "food") to "Do you want food?",
        listOf("you", "want", "medicine") to "Do you want medicine?",
        listOf("you", "want", "money") to "Do you want money?",
        listOf("you", "want", "bottle") to "Do you want a bottle?",
        listOf("you", "want", "help") to "Do you want help?",
        listOf("you", "want", "go") to "Do you want to go?",
        listOf("you", "want", "go", "home") to "Do you want to go home?",
        listOf("you", "want", "come") to "Do you want to come?",
        listOf("you", "want", "vehicle") to "Do you want a vehicle?",

        // ── WHAT QUESTIONS ──
        listOf("what", "you", "name") to "What is your name?",
        listOf("what", "you", "want") to "What do you want?",
        listOf("what", "you", "think") to "What do you think?",
        listOf("what", "you", "call") to "What do you call it?",
        listOf("what", "you", "take") to "What do you take?",

        // ── WHERE QUESTIONS ──
        listOf("where", "you", "go") to "Where are you going?",
        listOf("where", "you", "come") to "Where do you come from?",
        listOf("where", "you", "home") to "Where is your home?",
        listOf("where", "you", "college") to "Where is your college?",
        listOf("where", "you", "vehicle") to "Where is your vehicle?",
        listOf("where", "you", "money") to "Where is your money?",
        listOf("where", "you", "water") to "Where is your water?",
        listOf("where", "you", "food") to "Where is your food?",
        listOf("where", "you", "bottle") to "Where is your bottle?",
        listOf("where", "you", "medicine") to "Where is your medicine?",
        listOf("where", "i", "go") to "Where do I go?",

        // ── WHEN QUESTIONS ──
        listOf("when", "you", "come") to "When will you come?",
        listOf("when", "you", "go") to "When will you go?",
        listOf("when", "you", "go", "home") to "When will you go home?",
        listOf("when", "you", "go", "college") to "When will you go to college?",
        listOf("when", "you", "come", "home") to "When will you come home?",
        listOf("when", "you", "call") to "When will you call?",
        listOf("when", "you", "take", "medicine") to "When will you take medicine?",
        listOf("when", "i", "go") to "When do I go?",
        listOf("when", "i", "go", "home") to "When do I go home?",

        // ── WHY QUESTIONS ──
        listOf("why", "you", "go") to "Why are you going?",
        listOf("why", "you", "come") to "Why are you coming?",
        listOf("why", "you", "no", "come") to "Why are you not coming?",
        listOf("why", "you", "no", "go") to "Why are you not going?",
        listOf("why", "you", "no", "help") to "Why are you not helping?",
        listOf("why", "you", "no", "want") to "Why don't you want?",
        listOf("why", "you", "want", "go") to "Why do you want to go?",
        listOf("why", "you", "want", "come") to "Why do you want to come?",
        listOf("why", "you", "call") to "Why are you calling?",
        listOf("why", "you", "think", "no") to "Why do you think no?",
        listOf("why", "no") to "Why not?",

        // ── MISC COMBOS ──
        listOf("come", "home") to "Come home.",
        listOf("come", "college") to "Come to college.",
        listOf("go", "home") to "Go home.",
        listOf("go", "college") to "Go to college.",
        listOf("no", "water") to "No water.",
        listOf("no", "food") to "No food.",
        listOf("no", "money") to "No money.",
        listOf("no", "help") to "No help.",
        listOf("yes", "i", "want") to "Yes, I want.",
        listOf("yes", "i", "go") to "Yes, I will go.",
        listOf("yes", "i", "come") to "Yes, I will come.",
        listOf("no", "i", "no", "want") to "No, I don't want.",
        listOf("no", "i", "no", "go") to "No, I am not going.",
        listOf("hello", "i", "want", "help") to "Hello, I want help.",
        listOf("hello", "i", "want", "water") to "Hello, I want water.",
        listOf("hello", "i", "want", "food") to "Hello, I want food.",
    )

    private val nouns = setOf("name", "home", "college", "money", "food", "water", "medicine", "bottle", "vehicle")
    private val questionWords = setOf("what", "where", "when", "why")
    private val verbsBeforeMe = setOf("give", "help", "call", "take")

    fun build(words: List<String>): String {
        if (words.isEmpty()) return ""

        // Stage 1: exact template match
        phraseTemplates[words]?.let { return it }

        // Stage 2: grammar rules fallback
        val processed = mutableListOf<String>()
        for (i in words.indices) {
            val w = words[i]
            val next = words.getOrNull(i + 1)
            val prev = words.getOrNull(i - 1)

            when {
                w == "you" && next != null && next in nouns -> processed.add("your")
                w == "i" && prev != null && prev in verbsBeforeMe -> processed.add("me")
                w == "i" -> processed.add("I")
                else -> processed.add(w)
            }
        }

        var sentence = processed.joinToString(" ").replaceFirstChar { it.uppercase() }

        if (!sentence.endsWith(".") && !sentence.endsWith("!") && !sentence.endsWith("?")) {
            sentence += if (words.firstOrNull() in questionWords) "?" else "."
        }
        return sentence
    }
}
