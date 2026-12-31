package cz.marek.healthforge

/** Stable keys are stored per appWidgetId. Labels are only used by the editor. */
object WidgetContent {
    data class Slot(val label: String, val initial: String, val choices: List<String>)
    val names = mapOf(
        "plain" to "Bez kruhů", "ringsOn" to "Zobrazit tři kruhy",
        "steps" to "Kroky", "active" to "Minuty pohybu", "stand" to "Aktivní hodiny",
        "water" to "Voda", "sleep" to "Spánek", "hr" to "Tep", "ox" to "Kyslík v krvi",
        "weight" to "Váha", "kcal" to "Kalorie pohybem", "km" to "Vzdálenost",
        "floors" to "Patra", "rest" to "Klidový tep", "hrv" to "Variabilita tepu",
        "bp" to "Krevní tlak", "temp" to "Teplota", "bmi" to "BMI",
        "screen" to "Čas u displeje", "unlocks" to "Odemčení", "app" to "Nejpoužívanější aplikace",
        "score" to "Hodnocení spánku", "first" to "První odemčení", "avg" to "Průměr",
        "max" to "Maximum", "today" to "Dnes", "ago" to "Stáří měření",
        "change" to "Změna váhy", "range" to "Minimum a maximum", "goal" to "Cíl",
        "left" to "Zbývá do cíle", "percent" to "Procento cíle", "duration" to "Délka",
        "pace" to "Tempo", "up" to "Stoupání", "opens" to "Počet otevření",
        "time" to "Čas používání", "status" to "Doba nebo konec", "clock" to "Čas obnovení",
        "auto" to "Včerejšek nebo cíl", "hide" to "Nezobrazovat", "interval" to "Čas od–do", "label" to "Nápis displej"
    )
    private val metrics = listOf("steps", "active", "stand", "water", "sleep", "hr", "ox", "weight",
        "kcal", "km", "floors", "rest", "hrv", "bp", "temp", "bmi", "screen", "unlocks", "app", "score", "first")
    private val goals = listOf("steps", "active", "stand", "water", "sleep")
    private fun group(labels: List<String>, defaults: List<String>, choices: List<String>) =
        defaults.mapIndexed { i, key -> Slot(labels[i], key, choices) }
    private fun single(label: String, vararg keys: String) = listOf(Slot(label, keys.first(), keys.toList()))
    private fun cells(vararg keys: String) = group(keys.indices.map { "Pole ${it + 1}" }, keys.toList(), metrics)
    private val rings = group(listOf("Vnější kruh", "Prostřední kruh", "Vnitřní kruh"), goals.take(3), goals)
    private val layouts = mapOf(
        "z_kruhy" to rings, "z_prehled" to rings,
        "z_mini" to listOf(Slot("Údaj a průběh cíle", "steps", goals)),
        "z_radek" to cells("steps", "hr", "sleep", "water"),
        "d_radek" to cells("screen", "unlocks", "app"),
        "m_zdravi" to rings + cells("hr", "ox", "sleep", "weight", "water", "kcal"),
        "o_vse" to rings + cells("hr", "sleep", "screen", "unlocks"),
        "n_navyky" to group((1..5).map { "Návyk $it" }, listOf("steps","active","water","sleep","screen"), goals + "screen"),
        "z_kroky" to single("Pod cílem", "km", "kcal", "active", "floors", "left", "hide"),
        "z_graf" to single("V záhlaví", "km", "kcal", "active", "floors", "hide"),
        "d_hodiny" to single("V záhlaví", "unlocks", "first", "hide"),
        "d_cas" to single("Pod cílem", "label", "unlocks", "first", "hide"),
        "d_odemceni" to single("Pod počtem odemčení", "auto", "goal", "screen", "hide"),
        "d_aplikace" to single("Řadit a zobrazit podle", "time", "opens"),
        "d_fokus" to single("Pod stavem soustředění", "status", "clock", "hide"),
        "p_voda" to single("Pod vypitým množstvím", "goal", "left", "percent", "hide"),
        "v_vaha" to single("Pod váhou", "change", "bmi", "ago", "hide"),
        "t_tep" to single("Pod tepem", "ago", "range", "hide") + single("Dole", "rest", "hide"),
        "k_kyslik" to single("Pod saturací", "ago", "range", "hide"),
        "t_graf" to single("V záhlaví", "range", "avg", "hide") + single("Vedle tepu", "rest", "hide"),
        "s_spanek" to single("Pod délkou spánku", "score", "percent", "left", "hide") + single("Čas spánku", "interval", "hide"),
        "s_faze" to single("Vedle délky spánku", "score", "percent", "left", "hide") + single("Čas spánku", "interval", "hide"),
        "c_cviceni" to group((1..4).map { "Pole $it" }, listOf("duration","km","pace","kcal"), listOf("duration","km","pace","kcal","up","hide"))
    ) + listOf("z_tyden","d_tyden","s_tyden").associateWith { single("V záhlaví", "avg", "max", "today", "hide") }

    private val optional = setOf("z_radek", "d_radek", "z_graf", "d_hodiny")
    private val extra = single("Denní cíle", "plain", "ringsOn") + rings
    fun slots(id: String) = layouts[id].orEmpty() + if (id in optional) extra else emptyList()
    fun mainFields(id: String, keys: List<String>) = if (id in optional) keys.dropLast(extra.size) else keys
    fun ringFields(id: String, keys: List<String>) =
        if (id in optional && keys.getOrNull(keys.size - extra.size) == "ringsOn") keys.takeLast(3) else emptyList()
    fun showSlot(id: String, keys: List<String>, index: Int) =
        id !in optional || index < keys.size - 3 || ringFields(id, keys).isNotEmpty()
    fun defaults(id: String) = slots(id).map { it.initial }
    fun decode(id: String, raw: String): List<String> {
        val fields = slots(id)
        val stored = raw.split(',')
        // Verze 1.1 ukládala jen hodnoty bez volitelných kruhů.
        val keys = if (id in optional && stored.size == fields.size - extra.size)
            stored + extra.map { it.initial } else stored
        if (fields.size != keys.size || fields.indices.any { keys[it] !in fields[it].choices }) return defaults(id)
        val used = mutableSetOf<Pair<List<String>, String>>()
        for (i in fields.indices) if (keys[i] != "hide" && !used.add(fields[i].choices to keys[i])) return defaults(id)
        return keys
    }

    /** Selecting an occupied position swaps the two, including in the three rings. */
    fun choose(id: String, keys: List<String>, index: Int, key: String): List<String> {
        val fields = slots(id)
        require(key in fields[index].choices)
        return keys.toMutableList().apply {
            if (key != "hide") for (i in indices) {
                if (fields[i].choices == fields[index].choices && this[i] == key) this[i] = keys[index]
            }
            this[index] = key
        }
    }
}
