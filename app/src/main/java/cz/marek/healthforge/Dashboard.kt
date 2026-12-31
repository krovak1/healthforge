package cz.marek.healthforge

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

object Dashboard {
    val tiles = listOf("hr", "sleep", "water", "screen", "ox", "weight")
    val layouts = mapOf(
        "home" to (listOf("rings") + tiles + listOf("habits", "week", "workout", "medals")),
        "health" to listOf("hr", "sleep", "ox", "steps", "water", "weight", "bp", "hrv", "other"),
        "well" to listOf("summary", "hours", "apps", "week", "focus", "bed", "breaks", "breath")
    )
    fun label(tab: String, id: String) = when (id) {
        "rings" -> "Kruhy dne"
        "habits" -> "Návyky dne"
        "week" -> if (tab == "home") "Kroky za týden" else "Displej za týden"
        "workout" -> "Poslední cvičení"
        "medals" -> "Nejlepší za měsíc"
        "other" -> "Další měření"
        "summary" -> "Displej a odemčení"
        "hours" -> "Během dne"
        "apps" -> "Aplikace dnes"
        "focus" -> "Soustředění"
        "bed" -> "Večerka"
        "breaks" -> "Přestávky"
        "breath" -> "Klidný dech"
        else -> WidgetContent.names.getValue(id)
    }
    // Záporná předpona zachovává polohu skryté karty.
    fun decode(tab: String, raw: String): List<String> {
        val defaults = layouts.getValue(tab)
        val seen = mutableSetOf<String>()
        val ordered = raw.split(',').filter {
            val id = it.removePrefix("-")
            id in defaults && seen.add(id)
        } + defaults.filterNot { it in seen }
        return ordered.takeUnless { rows -> rows.all { it.startsWith("-") } } ?: defaults
    }
    fun visible(tab: String) = decode(tab, Opt.str("cards:$tab")).filterNot { it.startsWith("-") }
}

@Composable
fun EditDashboard(tab: String) {
    if (tab !in Dashboard.layouts) return
    var editing by rememberSaveable(tab) { mutableStateOf(false) }
    IconButton(onClick = { editing = true }) { Icon(Icons.Default.Tune, "Upravit karty", tint = Dim) }
    if (!editing) return
    var draft by rememberSaveable(tab) { mutableStateOf(Opt.str("cards:$tab")) }
    val rows = Dashboard.decode(tab, draft)
    val count = rows.count { !it.startsWith("-") }
    fun move(i: Int, to: Int) {
        draft = rows.toMutableList().apply { add(to, removeAt(i)) }.joinToString(",")
    }
    AlertDialog(
        onDismissRequest = { editing = false },
        title = { Text("Upravit karty · " + Nav.TABS.first { it.first == tab }.second) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Note("Zaškrtnuté karty se zobrazí. Šipkami změníte pořadí.")
                if (tab == "well") Note("Skrytí karty nevypne běžící funkce.")
                rows.forEachIndexed { index, entry ->
                    val id = entry.removePrefix("-")
                    val name = Dashboard.label(tab, id)
                    val shown = id == entry
                    key(id) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = shown, enabled = !shown || count > 1, onCheckedChange = { on ->
                                draft = rows.toMutableList().apply { set(index, if (on) id else "-$id") }.joinToString(",")
                            })
                            Text(name, Modifier.weight(1f))
                            IconButton(enabled = index > 0, onClick = { move(index, index - 1) }) {
                                Icon(Icons.Default.KeyboardArrowUp, "$name nahoru")
                            }
                            IconButton(enabled = index < rows.lastIndex, onClick = { move(index, index + 1) }) {
                                Icon(Icons.Default.KeyboardArrowDown, "$name dolů")
                            }
                        }
                    }
                }
                TextButton(onClick = { draft = "" }) { Text("Obnovit výchozí rozložení") }
            }
        },
        confirmButton = { Button(onClick = { Opt.put("cards:$tab", draft); editing = false }) { Text("Uložit") } },
        dismissButton = { TextButton(onClick = { editing = false }) { Text("Zrušit") } }
    )
}
