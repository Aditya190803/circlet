"""Changes the demo data in a throwaway checkout so the check-in is asked and the activity list has variety."""
import sys

root, theme = sys.argv[1], sys.argv[2]


def edit(path, *pairs):
    text = open(f"{root}/{path}").read()
    for old, new in pairs:
        assert text.count(old) == 1, (path, old)
        text = text.replace(old, new)
    open(f"{root}/{path}", "w").write(text)


edit(
    "core/src/commonMain/kotlin/app/circlet/core/fake/FakeDays.kt",
    ("""    return when (index % 4) {
        1 -> emptyList()
""", """    return when (index % 7) {
        1 -> emptyList()
        3 -> listOf(planned(date, zone, Sport.CYCLING, 7, 10, 82, (rest + 95).coerceAtMost(170)))
        4 -> listOf(planned(date, zone, Sport.STRENGTH, 19, 5, 45, (rest + 70).coerceAtMost(150)))
        5 -> listOf(
            planned(date, zone, Sport.WALKING, 17, 10, 22, (rest + 50).coerceAtMost(130)),
            planned(date, zone, Sport.WALKING, 17, 38, 24, (rest + 50).coerceAtMost(130)),
        )
"""),
    ("""        if (index % 2 == 0) tags += "caffeine"
""", """        if (index == 12) return@forEachIndexed
        if (index % 2 == 0 || index == 11) tags += "caffeine"
"""),
)
if theme == "light":
    edit("core/src/commonMain/kotlin/app/circlet/core/Settings.kt", ("val theme: ThemeStyle = ThemeStyle.DARK", "val theme: ThemeStyle = ThemeStyle.LIGHT"))
