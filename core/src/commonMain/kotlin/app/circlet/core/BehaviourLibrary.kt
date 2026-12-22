package app.circlet.core

/** Behaviours to add to the journal, by the part of the day or life they belong to. */
val BEHAVIOUR_LIBRARY: Map<String, List<String>> = linkedMapOf(
    "Evening" to listOf("Ate close to bedtime", "Screen before bed", "Read before bed", "Hot shower or bath", "Shared a bed", "Slept away from home", "Blue light glasses", "Late workout", "Worked late", "Eye mask", "Ear plugs", "Cool bedroom", "Pet in the bedroom"),
    "Food and drink" to listOf("Protein", "Sugary food", "Processed food", "Fruit and vegetables", "Fasted", "Skipped a meal", "Dairy", "Spicy food", "Coffee after noon", "Energy drink", "Electrolytes", "Ate out", "Vegetarian day"),
    "Supplements" to listOf("Magnesium", "Melatonin", "Creatine", "Vitamin D", "Omega-3", "Ashwagandha", "Multivitamin", "Zinc", "Probiotics", "Iron"),
    "Recovery" to listOf("Stretching", "Massage", "Sauna", "Ice bath", "Cold shower", "Foam rolling", "Yoga", "Breathwork", "Meditation", "Nap", "Rest day", "Compression"),
    "Mind" to listOf("Anxious", "Low mood", "Good mood", "Grateful", "Time with friends", "Time outdoors", "Morning sunlight", "Argument", "Big deadline", "Busy day", "Time to relax", "Therapy"),
    "Body" to listOf("Headache", "Sore muscles", "Injury", "Allergies", "Digestive trouble", "Bloated", "Congested", "Back pain", "Took painkillers", "Took antibiotics", "Vaccinated", "Sex", "Nicotine", "Cannabis"),
)

/** The tag id of a library behaviour. It comes from the name, so adding one twice is the same tag. */
fun behaviourId(name: String): String = "lib-" + name.lowercase().map { if (it.isLetterOrDigit()) it else '-' }.joinToString("")
