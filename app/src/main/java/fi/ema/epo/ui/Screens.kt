package fi.ema.epo.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
import android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
import android.provider.Settings.EXTRA_APP_PACKAGE
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fi.ema.epo.BuildConfig
import fi.ema.epo.Protocol
import fi.ema.epo.data.CsvExport
import fi.ema.epo.data.EmaDb
import fi.ema.epo.data.Kind
import fi.ema.epo.data.Prompt
import fi.ema.epo.data.Settings
import fi.ema.epo.data.Status
import fi.ema.epo.schedule.EmaEngine
import fi.ema.epo.schedule.Notifier
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---------- helpers ----------

fun hhmm(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
fun clock(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(timeFmt)

private fun ignoresBatteryOpt(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)
        .isIgnoringBatteryOptimizations(context.packageName)

@SuppressLint("BatteryLife")
private fun askBatteryExemption(context: Context) {
    context.startActivity(
        Intent(ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
    )
}

private fun openNotificationSettings(context: Context) {
    context.startActivity(
        Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE, context.packageName)
    )
}

/** Response rate among scheduled prompts whose answer window has ended. */
data class Compliance(val answered: Int, val missed: Int) {
    val rate: Int? get() = (answered + missed).takeIf { it > 0 }?.let { answered * 100 / it }
}

fun compliance(prompts: List<Prompt>, sinceDay: LocalDate? = null): Compliance {
    val relevant = prompts.filter {
        it.kind == Kind.SCHEDULED && (sinceDay == null || LocalDate.parse(it.day) >= sinceDay)
    }
    return Compliance(
        relevant.count { it.status == Status.ANSWERED },
        relevant.count { it.status == Status.MISSED }
    )
}

@Composable
private fun PermissionCards(refreshKey: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        onChanged()
    }
    val canNotify = remember(refreshKey) { Notifier.canNotify(context) }
    val batteryOk = remember(refreshKey) { ignoresBatteryOpt(context) }
    if (!canNotify) InfoCard("Ilmoitukset eivät ole sallittuja", highlight = true) {
        Text("Ilman ilmoituksia et saa kyselyitä. Salli ilmoitukset.")
        Button(onClick = {
            if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else openNotificationSettings(context)
        }) { Text("Salli ilmoitukset") }
        TextButton2("Avaa ilmoitusasetukset") { openNotificationSettings(context) }
    }
    if (!batteryOk) InfoCard("Virransäästö voi viivästyttää kyselyitä", highlight = true) {
        Text(
            "Jotta kyselyt tulevat ajallaan, salli sovelluksen ohittaa akun optimointi. " +
                "Jotkin puhelimet (esim. Samsung, Xiaomi, Huawei) vaativat lisäksi, että " +
                "sovellus merkitään 'ei koskaan lepotilaan'."
        )
        OutlinedButton(onClick = { askBatteryExemption(context) }) { Text("Salli") }
    }
}

@Composable
private fun TextButton2(text: String, onClick: () -> Unit) =
    androidx.compose.material3.TextButton(onClick = onClick) { Text(text) }

// ---------- onboarding ----------

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    var refresh by remember { mutableIntStateOf(0) }
    ScreenScaffold("Tervetuloa", onBack = null) {
        Text(
            "Tämä sovellus kysyy hyvinvointiasi (EPO-1) viisi kertaa päivässä satunnaisina " +
                "aikoina valveillaoloaikanasi. Jokaiseen kyselyyn on aikaa ${Protocol.ANSWER_WINDOW_MINUTES} " +
                "minuuttia; jos et ole vastannut ${Protocol.REMINDER_AFTER_MINUTES} minuutissa, saat yhden muistutuksen.",
        )
        Text("Kaikki vastaukset tallentuvat vain tähän puhelimeen.")
        WakeHoursCard(settings, onChanged = { refresh++ }, reschedule = false)
        PermissionCards(refresh) { refresh++ }
        Button(
            onClick = {
                settings.onboardingDone = true
                EmaDb.get(context).logEvent(
                    "started",
                    "wake=${hhmm(settings.wakeStartMin)}-${hhmm(settings.wakeEndMin)}; protocol=${Protocol.VERSION}"
                )
                EmaEngine.sync(context)
                onDone()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Aloita mittaus") }
    }
}

// ---------- home ----------

@Composable
fun HomeScreen(refreshKey: Int, message: String?, go: (Screen) -> Unit, clearMessage: () -> Unit) {
    val context = LocalContext.current
    val db = remember { EmaDb.get(context) }
    val settings = remember { Settings(context) }
    var localRefresh by remember { mutableIntStateOf(0) }
    val key = refreshKey * 1000 + localRefresh
    val all = remember(key) { db.allPrompts() }
    val today = LocalDate.now()
    val todays = all.filter { it.day == today.toString() && it.kind == Kind.SCHEDULED }
    val open = remember(key) {
        db.promptsWithStatus(Status.OPEN).lastOrNull {
            System.currentTimeMillis() < it.scheduledAt + Protocol.ANSWER_WINDOW_MINUTES * 60_000L
        }
    }

    ScreenScaffold("Hyvinvointiseuranta", onBack = null) {
        if (message != null) InfoCard(highlight = true) {
            Text(message)
            TextButton2("OK") { clearMessage() }
        }
        if (open != null) InfoCard("Kysely on avoinna", highlight = true) {
            Text("Vastausaikaa klo ${clock(open.scheduledAt + Protocol.ANSWER_WINDOW_MINUTES * 60_000L)} asti.")
            Button(onClick = { go(Screen.Answer(open.id)) }, Modifier.fillMaxWidth()) {
                Text("Vastaa nyt")
            }
        }
        if (settings.paused) InfoCard("Mittaus on tauolla", highlight = true) {
            Text("Kyselyitä ei lähetetä. Voit jatkaa asetuksista.")
        }
        PermissionCards(key) { localRefresh++ }

        InfoCard("Tänään") {
            val answered = todays.count { it.status == Status.ANSWERED }
            val missed = todays.count { it.status == Status.MISSED }
            val upcoming = todays.count { it.status == Status.SCHEDULED }
            Text("Vastattu $answered · Ohitettu $missed · Tulossa $upcoming")
            Text(
                "Kyselyt tulevat satunnaisesti klo ${hhmm(settings.wakeStartMin)}–${hhmm(settings.wakeEndMin)}.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        InfoCard("Vastausprosentti") {
            val week = compliance(all, today.minusDays(6))
            val total = compliance(all)
            Text("7 päivää: ${week.rate?.let { "$it %" } ?: "–"} (${week.answered}/${week.answered + week.missed})")
            Text("Koko ajalta: ${total.rate?.let { "$it %" } ?: "–"} (${total.answered}/${total.answered + total.missed})")
            Text("Tavoite: vähintään 75 %.", style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { go(Screen.Chart) }, Modifier.weight(1f)) { Text("Kuvaaja") }
            OutlinedButton(onClick = { go(Screen.Settings) }, Modifier.weight(1f)) { Text("Asetukset") }
            OutlinedButton(onClick = { go(Screen.Info) }, Modifier.weight(1f)) { Text("Ohjeet") }
        }
    }
}

// ---------- answer ----------

@Composable
fun AnswerScreen(promptId: Long, onDone: (String) -> Unit) {
    val context = LocalContext.current
    val db = remember { EmaDb.get(context) }
    val settings = remember { Settings(context) }
    val windowMs = Protocol.ANSWER_WINDOW_MINUTES * 60_000L
    val prompt = remember(promptId) { db.prompt(promptId) }
    val now = System.currentTimeMillis()
    val isOpen = prompt != null && prompt.status == Status.OPEN && now < prompt.scheduledAt + windowMs

    LaunchedEffect(promptId) { if (isOpen) db.markOpenedIfFirst(promptId, System.currentTimeMillis()) }

    var vas by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf("") }

    ScreenScaffold("Kysely", onBack = { onDone("Kysely jäi vastaamatta. Voit palata siihen vastausajan sisällä.") }) {
        if (!isOpen || prompt == null) {
            Text(
                when (prompt?.status) {
                    Status.ANSWERED -> "Olet jo vastannut tähän kyselyyn."
                    else -> "Tämän kyselyn vastausaika on päättynyt."
                }
            )
            Button(onClick = { onDone("") }) { Text("Etusivulle") }
            return@ScreenScaffold
        }
        if (prompt.kind == Kind.TEST) {
            Text("Testikysely – ei mukana tuloksissa.", color = MaterialTheme.colorScheme.primary)
        }
        Text(
            Protocol.QUESTION,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium
        )
        Text(
            "Merkitse janalle kohta, joka kuvaa tilannettasi parhaiten.",
            style = MaterialTheme.typography.bodySmall
        )
        VisualAnalogueScale(
            value = vas,
            onValueChange = { vas = it },
            lowLabel = Protocol.ANCHOR_LOW,
            highLabel = Protocol.ANCHOR_HIGH,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        if (settings.noteEnabled) {
            OutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= Protocol.NOTE_MAX_CHARS) note = it },
                label = { Text("Lyhyt muistiinpano (vapaaehtoinen)") },
                supportingText = { Text("${note.length}/${Protocol.NOTE_MAX_CHARS}") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 3,
            )
        }
        Button(
            enabled = vas != null,
            onClick = {
                val t = System.currentTimeMillis()
                val p = db.prompt(promptId)
                // Accept if the screen was opened within the window (small grace for typing).
                val ok = p != null && p.status != Status.ANSWERED &&
                    (t < p.scheduledAt + windowMs ||
                        (p.openedAt != null && p.openedAt < p.scheduledAt + windowMs &&
                            t < p.scheduledAt + windowMs + 10 * 60_000L))
                if (ok) {
                    db.saveAnswer(promptId, vas!!, if (settings.noteEnabled) note else null, t)
                    Notifier.cancel(context, promptId)
                    onDone("Kiitos! Vastaus tallennettu.")
                } else {
                    onDone("Vastausaika ehti päättyä, vastausta ei tallennettu.")
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (vas == null) "Merkitse ensin janalle" else "Tallenna") }
    }
}

// ---------- settings ----------

@Composable
private fun WakeHoursCard(settings: Settings, onChanged: () -> Unit, reschedule: Boolean) {
    val context = LocalContext.current
    var start by remember { mutableIntStateOf(settings.wakeStartMin) }
    var end by remember { mutableIntStateOf(settings.wakeEndMin) }

    fun pick(initial: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(context, { _, h, m -> onPicked(h * 60 + m) }, initial / 60, initial % 60, true).show()
    }
    fun apply(newStart: Int, newEnd: Int) {
        if (newEnd - newStart < Protocol.MIN_WAKING_WINDOW_MINUTES) {
            Toast.makeText(
                context,
                "Ajan pitää olla vähintään ${Protocol.MIN_WAKING_WINDOW_MINUTES / 60} tuntia (sama päivä).",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        start = newStart; end = newEnd
        settings.wakeStartMin = newStart; settings.wakeEndMin = newEnd
        val detail = "wake=${hhmm(newStart)}-${hhmm(newEnd)}"
        if (reschedule) EmaEngine.reschedule(context, detail)
        else EmaDb.get(context).logEvent("settings", detail)
        onChanged()
    }

    InfoCard("Valveillaoloaika") {
        Text("Kyselyt tulevat vain tänä aikana. Koskee myös tämän päivän jäljellä olevia kyselyitä.",
            style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { pick(start) { apply(it, end) } }) { Text("Alkaa ${hhmm(start)}") }
            Text("–")
            OutlinedButton(onClick = { pick(end) { apply(start, it) } }) { Text("Päättyy ${hhmm(end)}") }
        }
    }
}

@Composable
private fun SwitchRow(label: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(label)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun SettingsScreen(refreshKey: Int, onBack: () -> Unit, requestRefresh: () -> Unit) {
    val context = LocalContext.current
    val db = remember { EmaDb.get(context) }
    val settings = remember { Settings(context) }
    var paused by remember { mutableStateOf(settings.paused) }
    var noteOn by remember { mutableStateOf(settings.noteEnabled) }
    val stamp = LocalDate.now().toString()

    val exportAnswers = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { CsvExport.writePrompts(db, it) }
            db.logEvent("export", "answers")
            Toast.makeText(context, "Vastaukset viety.", Toast.LENGTH_SHORT).show()
        }
    }
    val exportEvents = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { CsvExport.writeEvents(db, it) }
            Toast.makeText(context, "Tapahtumaloki viety.", Toast.LENGTH_SHORT).show()
        }
    }

    ScreenScaffold("Asetukset", onBack) {
        WakeHoursCard(settings, onChanged = requestRefresh, reschedule = true)

        InfoCard("Mittaus") {
            SwitchRow("Tauko", "Ei kyselyitä (esim. loma, sairaus)", paused) {
                paused = it; settings.paused = it
                db.logEvent("paused", it.toString())
                EmaEngine.sync(context)
                requestRefresh()
            }
            HorizontalDivider()
            SwitchRow("Muistiinpanokenttä", "Lyhyt vapaa teksti janan alla", noteOn) {
                noteOn = it; settings.noteEnabled = it
                db.logEvent("note_enabled", it.toString())
            }
            HorizontalDivider()
            OutlinedButton(onClick = {
                if (!Notifier.canNotify(context)) {
                    Toast.makeText(context, "Salli ensin ilmoitukset.", Toast.LENGTH_LONG).show()
                } else {
                    EmaEngine.startTestPrompt(context)
                    Toast.makeText(context, "Testi-ilmoitus lähetetty.", Toast.LENGTH_SHORT).show()
                }
            }) { Text("Lähetä testi-ilmoitus") }
        }

        PermissionCards(refreshKey) { requestRefresh() }

        InfoCard("Tietojen vienti (CSV)") {
            Text(
                "Vie tiedot säännöllisesti ja aina ennen sovelluksen päivitystä – se on " +
                    "vastaustesi varmuuskopio.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = { exportAnswers.launch("ema_vastaukset_$stamp.csv") }) {
                Text("Vie vastaukset")
            }
            OutlinedButton(onClick = { exportEvents.launch("ema_tapahtumat_$stamp.csv") }) {
                Text("Vie tapahtumaloki")
            }
        }

        InfoCard("Tietoja") {
            Text("Versio ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            Text("Protokollaversio ${Protocol.VERSION}")
            Text(
                "${Protocol.PROMPTS_PER_DAY} kyselyä/päivä, vähintään ${Protocol.MIN_GAP_MINUTES} min välein, " +
                    "vastausaika ${Protocol.ANSWER_WINDOW_MINUTES} min, muistutus ${Protocol.REMINDER_AFTER_MINUTES} min kohdalla.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------- info ----------

@Composable
fun InfoScreen(onBack: () -> Unit) {
    ScreenScaffold("Ohjeet", onBack) {
        InfoCard("Miten mittaus toimii") {
            Text(
                "Päivä (valveillaoloaika) jaetaan viiteen yhtä pitkään jaksoon, ja jokaisessa jaksossa " +
                    "tulee yksi kysely satunnaiseen aikaan. Kyselyiden välissä on vähintään tunti. " +
                    "Satunnaisuus estää sen, että vastaukset kertoisivat vain tietyistä tilanteista " +
                    "(esim. aina ruokatauolla)."
            )
        }
        InfoCard("Vastaaminen") {
            Text(
                "Vastaa heti kun voit. Kyselyyn on aikaa ${Protocol.ANSWER_WINDOW_MINUTES} min, ja " +
                    "${Protocol.REMINDER_AFTER_MINUTES} min kohdalla tulee yksi muistutus. " +
                    "Ajattele hetkeä juuri nyt, älä koko päivää. Jos et ehdi, se on ok – " +
                    "ohitettu kysely tallentuu sellaisenaan."
            )
            Text(
                "Jana: merkitse kohta, joka kuvaa oloasi. Numeroa ei näytetä tarkoituksella, " +
                    "jotta et vertaisi aiempiin vastauksiin."
            )
        }
        InfoCard("Suositus") {
            Text(
                "Tehokkaimmin mittaus toimii 2–4 viikon jaksoissa. Tavoitteena on vastata " +
                    "vähintään 75 %:iin kyselyistä. Pidä tauko (Asetukset → Tauko) esimerkiksi " +
                    "lomalla tai sairaana, niin ohitukset eivät vääristä tuloksia."
            )
        }
        InfoCard("Tärkeää") {
            Text(
                "Sovellus on henkilökohtaiseen seurantaan, ei hoidon tai diagnoosin väline. " +
                    "Jos vointisi on huono tai huolestuttava, ota yhteyttä terveydenhuoltoon. " +
                    "Kiireellisessä tilanteessa soita 112."
            )
        }
    }
}
