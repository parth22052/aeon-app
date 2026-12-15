package app.helio.ui

import android.content.Intent
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.helio.AppLog
import app.helio.data.ProfilePictures
import java.time.LocalDate

/**
 * Settings: profile and the local error log. Share is a user action through the system share
 * sheet; the app never uploads anything.
 */
internal enum class SettingsPanel { Account, App }

@Composable
internal fun SettingsScreen(birthYear: Int, profile: app.helio.domain.Profile, onSave: (Int, Boolean, Int?, Int) -> Unit,
                   days: List<app.helio.data.DailyMetrics> = emptyList(),
                   panel: SettingsPanel, pictures: ProfilePictures, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val account = panel == SettingsPanel.Account
    // One counter for this screen's cards. Without a provider here every card read the default
    // RevealState, which is a new instance per read, so all of them thought they were card zero and
    // arrived together instead of in order.
    val reveal = remember { RevealState() }
    CompositionLocalProvider(LocalReveal provides reveal) {
    Column(
        Modifier
            .fillMaxSize()
            // Solid, not 4% off solid: a pushed screen that lets a moving backdrop show through by
            // four percent reads as a dirty screen, not as depth.
            .background(C.Bg)
            .statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        // Same header order as a tab: the title owns its line, the context sits under it. Settings had
        // a tracked uppercase eyebrow above the title, which no other screen does now.
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (account) "Account" else "Settings", style = T.display.copy(fontFamily = FontFamily.Serif), color = C.Text, maxLines = 1)
                Spacer(Modifier.height(Space.xs))
                Text(if (account) "Your profile on this device" else "App settings", style = T.caption, color = C.Dim)
            }
            GlassButton("Back", onBack, primary = false)
        }

        if (account) {
            PicturePicker(pictures)
            Spacer(Modifier.height(Space.m))
            var by by remember { mutableStateOf(birthYear.toString()) }
            var male by remember { mutableStateOf(profile.male) }
            var hr by remember { mutableStateOf(profile.maxHr?.toString() ?: "") }
            var sleepH by remember { mutableStateOf(profile.sleepNeedMin / 60f) }
            var err by remember { mutableStateOf<String?>(null) }
            var saved by remember { mutableStateOf(false) }

            JournalPanel(app.helio.R.drawable.journal_you, PeachPaper, "Your sleep goal",
                "%.1f hours".format(sleepH), "Per night") {
                Text("Choose the sleep target Aeon uses for your daily score and weekly sleep debt.",
                    style = T.body, color = PaperInk)
            }
            Spacer(Modifier.height(Space.m))
            AeonCard(tint = C.Teal) {
                Label("Profile")
                Spacer(Modifier.height(Space.xs))
                Text("Used only on this phone to scale strain, body age and sleep debt.", style = T.caption, color = C.Dim)
                Spacer(Modifier.height(Space.m))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        by, { by = it; saved = false },
                        label = { Text("Birth year") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        hr, { hr = it; saved = false },
                        label = { Text("Max HR") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(Space.m))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(male, { male = true; saved = false }, { Text("Male") })
                    FilterChip(!male, { male = false; saved = false }, { Text("Female") })
                }
                Spacer(Modifier.height(Space.m))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Sleep need", style = T.body, color = C.TextSoft)
                    Spacer(Modifier.weight(1f))
                    Text("%.1f h".format(sleepH), style = T.value, color = C.Text)
                }
                // A tick each time the value lands on a step, not on every pixel of travel.
                Slider(sleepH, { v ->
                    val snapped = Math.round(v * 2) / 2f
                    if (snapped != sleepH) view.hapticStep()
                    sleepH = snapped; saved = false
                }, valueRange = 6f..10f, steps = 7)
                if (err != null) {
                    Text(err!!, style = T.caption, color = C.Amber)
                    Spacer(Modifier.height(Space.s))
                }
                GlassButton(if (saved) "Saved, syncing" else "Save profile", {
                    val mins = (sleepH * 60).toInt()
                    err = app.helio.domain.ProfileInput.validate(by, hr, mins, LocalDate.now().year)
                    if (err == null) {
                        // Compose 1.7.2's HapticFeedbackType has only LongPress and TextHandleMove, so the
                        // confirm pattern comes from the platform constant. CONFIRM is API 30 and minSdk
                        // is 28, where a soft-key tick is the closest thing available. See
                        // docs/APPLE_DESIGN_SPEC.md section 6.
                        view.hapticConfirm()
                        onSave(by.toInt(), male, hr.toIntOrNull(), mins)
                        saved = true
                    }
                }, Modifier.fillMaxWidth())
            }

            Spacer(Modifier.height(Space.m))
        } else {
            var log by remember { mutableStateOf(AppLog.read()) }
            StepDiagnosticsCard(days)
            Spacer(Modifier.height(Space.m))
            // Version and build live here, not on the front of the app: they are for a bug report, not
            // for someone opening Aeon to see their day.
            AeonCard(tint = C.Teal) {
                Label("About")
                Spacer(Modifier.height(Space.s))
                Row2("Version", app.helio.BuildConfig.VERSION_NAME.substringBefore('+'))
                Hairline()
                Row2("Build", "#${app.helio.BuildConfig.VERSION_CODE} ${app.helio.BuildConfig.COMMIT}")
            }

            Spacer(Modifier.height(Space.m))
            AeonCard(tint = C.Amber) {
                Label("Error log")
                Spacer(Modifier.height(Space.xs))
                Text(
                    "Stored only on this phone. Errors and stack traces only, with numbers and addresses removed, never health values. " +
                        "Nothing is sent automatically: Send log opens the share sheet so you choose where it goes.",
                    style = T.caption, color = C.Dim,
                )
                Spacer(Modifier.height(Space.m))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("Send log", {
                        val i = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Aeon error log")
                            putExtra(Intent.EXTRA_TEXT, log.ifEmpty { "(log is empty)" })
                        }
                        ctx.startActivity(Intent.createChooser(i, "Send log"))
                    })
                    GlassButton("Refresh", { log = AppLog.read() }, primary = false)
                    GlassButton("Clear", { AppLog.clear(); log = "" }, primary = false)
                }
                Spacer(Modifier.height(Space.m))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 240.dp)
                        // A solid fill with a hairline, not a third glass layer: a light translucent
                        // surface stacked inside a translucent screen is the case that collapses into haze.
                        .clip(SmoothCornerShape(18.dp))
                        .background(C.Card)
                        .border(1.dp, C.Hairline, SmoothCornerShape(18.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        log.ifEmpty { "No errors logged." },
                        style = T.caption,
                        color = C.TextSoft,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
        Spacer(Modifier.height(Space.section))
    }
    }
}
