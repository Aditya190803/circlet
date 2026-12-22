package app.circlet.core

/** Strength exercises by the muscles that do most of the work. */
val EXERCISE_LIBRARY: Map<String, List<String>> = linkedMapOf(
    "Chest" to listOf("Bench press", "Incline bench press", "Decline bench press", "Dumbbell bench press", "Incline dumbbell press", "Chest press machine", "Chest fly", "Cable crossover", "Pec deck", "Push-up", "Dip"),
    "Back" to listOf("Deadlift", "Row", "Bent-over row", "Dumbbell row", "Seated cable row", "T-bar row", "Pull-up", "Chin-up", "Lat pulldown", "Straight-arm pulldown", "Face pull", "Back extension", "Shrug"),
    "Legs" to listOf("Squat", "Front squat", "Goblet squat", "Hack squat", "Leg press", "Lunge", "Bulgarian split squat", "Step-up", "Romanian deadlift", "Leg extension", "Leg curl", "Hip thrust", "Glute bridge", "Calf raise", "Hip abduction"),
    "Shoulders" to listOf("Overhead press", "Dumbbell shoulder press", "Arnold press", "Push press", "Lateral raise", "Front raise", "Rear delt fly", "Upright row"),
    "Arms" to listOf("Biceps curl", "Hammer curl", "Preacher curl", "Cable curl", "Concentration curl", "Triceps pushdown", "Skull crusher", "Overhead triceps extension", "Close-grip bench press", "Wrist curl"),
    "Core" to listOf("Crunch", "Cable crunch", "Hanging leg raise", "Russian twist", "Sit-up", "Ab wheel rollout", "Woodchop", "Side bend"),
    "Full body" to listOf("Power clean", "Clean and jerk", "Snatch", "Kettlebell swing", "Thruster", "Farmer's carry", "Turkish get-up", "Burpee", "Sumo deadlift"),
)
