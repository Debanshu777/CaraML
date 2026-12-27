package com.debanshu777.caraml.benchmark

/** Fixed public prompts. Answers and images are always produced by the local engines. */
internal data class GraphQuestion(
    val topic: String,
    val title: String,
    val question: String,
    val image: Boolean = false,
    val expected: List<String> = emptyList(),
) {
    val id get() = "graph-review-v1-" + title.lowercase().replace(' ', '-')
    val followUp get() = expected.isNotEmpty()
}

internal val graphQuestions = buildList {
    fun topic(
        name: String, source: Pair<String, String>, follow: Pair<String, String>, facts: List<String>,
        first: Pair<String, String>, second: Pair<String, String>, picture: Pair<String, String>,
    ) {
        for ((title, question) in listOf(source, first, second)) add(GraphQuestion(name, title, question))
        add(GraphQuestion(name, picture.first, picture.second, image = true))
        add(GraphQuestion(name, follow.first, follow.second, expected = facts))
    }
    topic(
        "travel",
        "Juniper trip" to "For our Juniper field trip, the meeting point is Cedar Pier and the departure time is 07:40. Suggest one thing to pack.",
        "Juniper meetup" to "Where and when do we meet for our Juniper field trip?", listOf("Cedar Pier", "07:40"),
        "Night trains" to "How would you plan a quiet overnight journey by train?",
        "Packing light" to "What is a good way to pack a single backpack for a rainy weekend?",
        "Alpine express" to "Small red train crossing an alpine viaduct above a misty valley, travel poster",
    )
    topic(
        "books",
        "Kestrel club" to "Our Kestrel reading club chose The Secret Garden for April. Suggest one question for the group.",
        "April reading" to "Which book did our Kestrel reading club choose for April?", listOf("Secret Garden"),
        "Reading habits" to "How can I make a daily habit of reading before bed?",
        "Short fiction" to "What makes a short story ending feel earned?",
        "Reading nook" to "A worn leather armchair by a rain streaked window, stacks of books, warm lamplight",
    )
    topic(
        "botany",
        "Willow garden" to "The Willow garden has 18 lavender plants in raised beds. Suggest a companion herb.",
        "Lavender count" to "How many lavender plants are in the Willow garden?", listOf("18"),
        "Fern care" to "Why do the tips of fern leaves sometimes turn brown?",
        "Pollinators" to "Which flowers attract bumblebees to a small balcony?",
        "Wildflowers" to "Delicate blue cornflowers and yellow wildflowers in a meadow, botanical watercolor",
    )
    topic(
        "photography",
        "Orion shoot" to "Our Orion photo shoot uses a 35 mm lens at sunrise. Suggest a composition for a landscape.",
        "Lens choice" to "Which lens did we choose for the Orion photo shoot?", listOf("35"),
        "Film grain" to "Why does film grain look different from digital noise?",
        "Long exposure" to "How do I make flowing water look silky in a photograph?",
        "Blue hour" to "Long exposure photograph of a stone pier over a still lake at blue hour, pastel sky",
    )
    topic(
        "design",
        "Mango identity" to "The Mango studio logo uses indigo ink on ivory paper. Suggest a simple geometric mark.",
        "Ink color" to "What ink color does the Mango studio logo use?", listOf("indigo"),
        "Grid systems" to "How can I choose a column grid for a pocket field guide?",
        "Typography" to "What makes a typeface comfortable to read in a long essay?",
        "Paper studies" to "Layered cut paper circles and arches in blue and ivory, soft shadows, minimal composition",
    )
    topic(
        "astronomy",
        "Lyra telescope" to "The Lyra telescope has an aperture of 130 mm. What is a good target for its first night?",
        "Aperture size" to "What is the aperture of the Lyra telescope?", listOf("130"),
        "Solar flares" to "How do solar flares affect the northern lights?",
        "Lunar phases" to "Why do we always see the same side of the moon?",
        "Observatory" to "A white observatory dome on a mountain ridge under a star filled indigo sky, night photograph",
    )
    topic(
        "cooking",
        "Maple bakery" to "The Maple bakery sourdough recipe uses 420 grams of flour. Suggest one way to get a crisp crust.",
        "Flour weight" to "How much flour does the Maple bakery sourdough recipe use?", listOf("420"),
        "Ripe pears" to "What is a simple way to use ripe pears for dessert?",
        "Fresh herbs" to "When should I add fresh basil to tomato sauce?",
        "Morning bread" to "Round sourdough loaf with a golden crust on a rustic wooden board, bakery still life",
    )
    topic(
        "architecture",
        "Birch pavilion" to "The Birch pavilion roof is made of copper. What will happen to the surface as it ages?",
        "Roof material" to "What material did we choose for the Birch pavilion roof?", listOf("copper"),
        "Courtyards" to "How do courtyards help cool buildings in warm climates?",
        "Clerestory" to "How does a clerestory bring light into a deep room?",
        "Courtyard light" to "Sunlit stone courtyard with white arches, a small olive tree, architectural photography",
    )
    topic(
        "ocean",
        "Atlas survey" to "Our Atlas reef survey recorded 27 sea turtles. What else should the divers note?",
        "Turtle count" to "How many sea turtles did the Atlas reef survey record?", listOf("27"),
        "Kelp forests" to "How do kelp forests support young fish?",
        "Tide pools" to "Why can some tide pools stay warm after sunset?",
        "Coral garden" to "Small yellow reef fish among delicate red coral in clear turquoise water, underwater photograph",
    )
    topic(
        "technology",
        "Beacon lab" to "The Beacon weather station sends readings every 45 seconds. Suggest a compact way to store the readings.",
        "Sensor timing" to "How often does the Beacon weather station send readings?", listOf("45"),
        "Local search" to "How is vector search different from a keyword search?",
        "Offline sync" to "How can a notes app handle edits from two offline devices?",
        "Weather sensor" to "Small solar powered weather sensor on a white post in a grassy field, clear daylight",
    )
}
