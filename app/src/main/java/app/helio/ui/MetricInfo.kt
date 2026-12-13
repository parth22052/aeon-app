package app.helio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.helio.data.DailyMetrics
import app.helio.data.Origins
import app.helio.domain.BodyAge
import app.helio.domain.Profile
import app.helio.domain.Zones

/**
 * One page per metric, opened from the small i beside a value.
 *
 * These are read on a phone, next to the number they explain, so each page answers three questions in
 * the order they get asked: what the number is, what a normal one looks like, and what it means if
 * yours is not normal. The published band is the headline, the source is a link rather than pasted
 * text, and everything else is one line. Where the literature has no established normal, the page
 * says that instead of inventing a band, and Aeon's own scores say they are Aeon's own.
 */
data class MetricInfo(
    val title: String,
    /** One short line naming what the number is. */
    val what: String,
    /** The published band, as a figure, shown large. Null when no band exists. */
    val band: String? = null,
    /** One line saying what the band or the absence of one means in practice. */
    val means: String,
    /** The citation, shown as the link's own text. */
    val sourceName: String? = null,
    val sourceUrl: String? = null,
    /** True for a page whose subject is Aeon's own bands, so the page can draw them. */
    val zoneBands: Boolean = false,
    /**
     * The Health Connect permissions this value needs, in their short names. Used to say, on the
     * page, that a dash is a permission this phone never gave rather than an empty dataset. The
     * card itself cannot carry that distinction any more: it shows a dash and nothing else.
     */
    val perms: List<String> = emptyList(),
    /**
     * What a dash means for this metric, in one sentence. Read on the page, so the card can show a
     * dash alone without leaving the user to guess.
     */
    val whenEmpty: String? = null,
)

object Info {
    private const val AHA = "American Heart Association"
    private const val AHA_URL = "https://www.heart.org/en/health-topics/arrhythmia/about-arrhythmia/tachycardia--fast-heart-rate"
    private const val MEDLINEPLUS_SPO2 = "MedlinePlus, Pulse Oximetry"
    private const val MEDLINEPLUS_SPO2_URL = "https://medlineplus.gov/lab-tests/pulse-oximetry/"
    private const val MEDLINEPLUS_RESP = "MedlinePlus, Vital signs"
    private const val MEDLINEPLUS_RESP_URL = "https://medlineplus.gov/ency/article/007198.htm"
    private const val AASM = "AASM and SRS, sleep duration consensus, 2015"
    private const val AASM_URL = "https://www.aasm.org/resources/pdf/adultsleepdurationconsensus.pdf"
    private const val NUNAN = "Nunan et al., HRV in healthy adults, 2010"
    private const val NUNAN_URL = "https://onlinelibrary.wiley.com/doi/10.1111/j.1540-8159.2010.02841.x"

    val pages: Map<String, MetricInfo> = mapOf(
        "sleep" to MetricInfo(
            title = "Sleep duration",
            what = "Time asleep in your main sleep session.",
            band = "7 hours or more",
            means = "A floor for adults, not a window to hit. More than 9 hours is not proven harmful or helpful.",
            sourceName = AASM, sourceUrl = AASM_URL,
            perms = listOf("sleep"),
            whenEmpty = "No main sleep session was recorded for today.",
        ),
        "readiness" to MetricInfo(
            title = "Readiness",
            what = "Aeon's score from your overnight HRV, resting heart rate, breathing and sleep.",
            means = "Measured against your own last few weeks. There is no clinical scale for a score " +
                "like this. It needs overnight HRV and a resting heart rate: without them the ring " +
                "stays blank rather than showing a number built on a guess. Each bar on the card is " +
                "that input against your own usual: 50 is normal, above it is better than usual.",
            perms = listOf("heart_rate_variability", "resting_heart_rate", "sleep"),
            whenEmpty = "It needs overnight HRV and a resting heart rate, and one of them is missing for today.",
        ),
        "strain" to MetricInfo(
            title = "Strain",
            what = "Aeon's estimate of how hard your heart worked today.",
            means = "Aeon's own number, with no published scale to compare it to. Zero means little " +
                "heart rate above your resting rate, which can also mean the strap was off.",
            perms = listOf("heart_rate"),
            whenEmpty = "No heart rate was recorded for today.",
        ),
        "steps" to MetricInfo(
            title = "Steps",
            what = "The daily step count shared through Health Connect.",
            means = "Aeon uses one app per day, preferring the strap. If Zepp shows a different total, " +
                "sync the strap in Zepp, then sync Aeon. Steps that Zepp has not shared will not appear here. " +
                "Days without a reading stay blank.",
            perms = listOf("steps"),
            whenEmpty = "No step count was written for today.",
        ),
        "rhr" to MetricInfo(
            title = "Resting heart rate",
            what = "Your strap's resting heart rate for the day.",
            band = "60 to 100 bpm",
            means = "Typical for an adult at rest. Trained people are often lower.",
            sourceName = AHA, sourceUrl = AHA_URL,
            perms = listOf("resting_heart_rate"),
            whenEmpty = "The strap reported no resting heart rate for today.",
        ),
        "hrv" to MetricInfo(
            title = "Heart rate variability",
            what = "Beat-to-beat variation (RMSSD) from your overnight readings.",
            means = "Compared with your own history. A review of healthy adults found no normative values exist.",
            sourceName = NUNAN, sourceUrl = NUNAN_URL,
            perms = listOf("heart_rate_variability"),
            whenEmpty = "No overnight heart rate variability was recorded for today.",
        ),
        "spo2" to MetricInfo(
            title = "Oxygen saturation",
            what = "Average blood oxygen from the readings shared for this day.",
            band = "95 to 100%",
            means = "Below that is worth a doctor's look if it repeats. A wrist sensor is less accurate than a fingertip one.",
            sourceName = MEDLINEPLUS_SPO2, sourceUrl = MEDLINEPLUS_SPO2_URL,
            perms = listOf("oxygen_saturation"),
            whenEmpty = "No blood oxygen reading has been shared for today.",
        ),
        "breathing" to MetricInfo(
            title = "Breathing rate",
            what = "Breaths per minute, averaged across the readings shared for this day.",
            band = "12 to 20 per minute",
            means = "Normal for an adult at rest. It is higher when you are awake and active.",
            sourceName = MEDLINEPLUS_RESP, sourceUrl = MEDLINEPLUS_RESP_URL,
            perms = listOf("respiratory_rate"),
            whenEmpty = "No breathing rate has been shared for today.",
        ),
        "skin_temp" to MetricInfo(
            title = "Skin temperature",
            what = "Change from your own baseline, which is what Health Connect stores.",
            means = "No normal exists for a change. Wrist temperature moves with the room, bedding and how the strap sits.",
            perms = listOf("skin_temperature"),
            whenEmpty = "No overnight skin temperature was recorded.",
        ),
        "heart_rate" to MetricInfo(
            title = "Heart rate",
            what = "Beats per minute, live from the strap and from Health Connect samples.",
            band = "60 to 100 bpm at rest",
            means = "Only the resting value has a published band. Heart rate while active has none, because it depends on what you are doing.",
            sourceName = AHA, sourceUrl = AHA_URL,
        ),
        "body_age" to MetricInfo(
            title = "Body age",
            what = "Aeon's estimate from your resting heart rate and habits.",
            means = "Not a measured age and not a clinical figure. The screen labels it an estimate. " +
                "It needs about 30 days of resting heart rate and sleep HRV for a first number, and " +
                "about 90 for a firm one.",
            whenEmpty = "It needs about 30 days of resting heart rate and sleep HRV for a first number.",
        ),
        "distance" to MetricInfo(
            title = "Distance",
            what = "Distance in the sessions that reached Health Connect.",
            means = "No daily target exists. A walk no app recorded will not appear here. Distance " +
                "can come from your phone: the strap has no GPS, so a day of walking around indoors " +
                "can carry a distance with no steps from the strap behind it.",
            perms = listOf("distance"),
            whenEmpty = "No distance was recorded for today.",
        ),
        "workout" to MetricInfo(
            title = "Workouts",
            what = "Exercise sessions recorded in Health Connect.",
            means = "There is no normal number or length. Aeon does not score them.",
            perms = listOf("exercise"),
        ),
        "battery" to MetricInfo(
            title = "Strap battery",
            what = "The strap's own battery, over the standard Bluetooth Battery Service.",
            means = "The time under the value is when it was read. An old reading stays on screen, labelled as old. " +
                "With no reading yet the value is a dash, and connecting to the strap fills it in.",
        ),
        "energy" to MetricInfo(
            title = "Energy burned",
            what = "Active calories, plus a total only when the same app wrote both.",
            means = "A total has to include active energy, so a total from a different app, or one " +
                "below active, is not shown. Total reads a dash when the app that wrote active " +
                "energy wrote no total that day, which is the common case rather than an error.",
            perms = listOf("active_calories_burned", "total_calories_burned"),
            whenEmpty = "No energy was recorded for today.",
        ),
        "zones" to MetricInfo(
            title = "Heart rate zones",
            what = "Zones are bands of heart rate, each one a share of your maximum.",
            means = "Aeon computes them from heart rate it already has. The strap has no zone setting, " +
                "so nothing here is measured by the strap.",
            zoneBands = true,
        ),
    )

    fun get(key: String): MetricInfo? = pages[key]
}

/** The small i beside a value. Deliberately an i in a circle, the usual mark for an explanation. */
@Composable
fun InfoDot(key: String, onOpen: (String) -> Unit, tint: Color = C.Dim) {
    // Named for a screen reader, which otherwise announces a bare "i". It is also what makes the
    // page reachable by name: the mark is a glyph, and a glyph is not a label.
    val name = Info.get(key)?.title ?: key
    Box(
        Modifier
            .size(16.dp)
            .semantics { contentDescription = "About $name" }
            .border(1.dp, tint.copy(alpha = 0.65f), CircleShape)
            .clickable { onOpen(key) },
        contentAlignment = Alignment.Center,
    ) {
        Text("i", style = T.caption, color = tint, fontSize = 10.sp)
    }
}

/** The one colour used for a citation link, so a link is recognisable as a link. */
private val LinkBlue = Color(0xFF6FB6FF)

/**
 * Whether today has a value for one metric, and which app wrote it.
 *
 * [known] is false for a page whose subject is not a single number on Today (battery, zones,
 * workouts, body age), so the page never claims a source it cannot see.
 */
private data class TodayState(
    val known: Boolean,
    val present: Boolean,
    val src: String?,
    /** True when the value is a measurement that the strap itself can be credited with. */
    val strap: Boolean = true,
)

private fun readingState(key: String, days: List<DailyMetrics>, profile: Profile, date: java.time.LocalDate): TodayState {
    val day = days.firstOrNull { it.day == date.toString() }
    return when (key) {
    "steps" -> TodayState(true, day?.steps != null, day?.stepsSrc)
    "distance" -> TodayState(true, day?.distanceM != null, day?.distanceOrigin)
    "energy" -> TodayState(true, day?.activeKcal != null, day?.activeKcalSrc)
    "rhr" -> TodayState(true, day?.restingHr != null, day?.restingHrSrc)
    "hrv" -> TodayState(true, day?.hrvMs != null, day?.hrvSrc)
    "spo2" -> TodayState(true, day?.spo2Pct != null, day?.spo2Src)
    "breathing" -> TodayState(true, day?.respRate != null, day?.respSrc)
    "skin_temp" -> TodayState(true, day?.skinTempDeltaC != null, day?.skinTempSrc)
    "sleep" -> TodayState(true, day?.sleepMinutes != null, day?.sleepSrc)
    "readiness" -> {
        val inputs = listOf(day?.hrvSrc, day?.restingHrSrc, day?.respSrc, day?.sleepSrc)
        TodayState(
            known = true,
            present = day != null && app.helio.domain.ReadinessModel.compute(days, profile) is app.helio.domain.Readiness.Scored,
            src = inputs.firstOrNull { Origins.isMarked(it) },
            strap = false,
        )
    }
    // Aeon's own estimate, so the page never credits the strap with it.
    "strain" -> TodayState(true, day?.strain != null, day?.strainSrc, strap = false)
    "body_age" -> TodayState(
        known = true,
        present = BodyAge.estimate(days, profile) is BodyAge.Out.Ok,
        src = null,
        strap = false,
    )
    else -> TodayState(false, false, null)
    }
}

/**
 * One metric's explanation, as a sheet over the screen it was opened from.
 *
 * It used to be a full screen page inside a Dialog, which read as being thrown somewhere else: the
 * bar disappeared, the page behind lost its place, and dismissing it was a second navigation rather
 * than a return. A sheet keeps the screen exactly where it was, dismisses back to that spot, and puts
 * the explanation where the finger already is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoPage(
    key: String,
    days: List<DailyMetrics> = emptyList(),
    missing: Set<String> = emptySet(),
    date: java.time.LocalDate = java.time.LocalDate.now(),
    onClose: () -> Unit,
) {
    val p = Info.get(key)
    val uri = LocalUriHandler.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheet,
        containerColor = C.Bg,
        contentColor = C.Text,
        scrimColor = Color.Black.copy(alpha = 0.52f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.width(38.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(C.Dim.copy(alpha = 0.5f)))
            }
        },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        ) {
            Text(p?.title ?: "Info", style = T.title, color = C.Text, maxLines = 2)
            Spacer(Modifier.height(Space.m))
            if (p == null) {
                Text("No page for this metric yet.", style = T.body, color = C.Dim)
            } else {
                // Where today's number came from, or why there is a dash where a number should be.
                // The card used to carry this as a line under the value, which made the note about a
                // number as loud as the number. Here it is the answer to the only question a dash or
                // a foreign number raises, and it costs one tap.
                val day = days.firstOrNull { it.day == date.toString() }
                val history = remember(days, date) { days.filter { it.day <= date.toString() } }
                val state = readingState(key, history, LocalProfile.current, date)
                val refused = p.perms.any { perm -> missing.any { it.replace("_", "") == perm.replace("_", "") } }
                val note = when {
                    refused && !state.present -> "Review access for this metric in Health Connect, then sync."
                    key == "readiness" && !state.present && day?.hrvMs != null && day.restingHr != null ->
                        "Aeon needs about seven prior nights of resting heart rate and HRV to establish your baseline."
                    !state.known -> null
                    !state.present -> if (date == java.time.LocalDate.now()) p.whenEmpty else "No reading for this date."
                    Origins.marker(state.src) != null -> "This value came ${Origins.marker(state.src)}."
                    state.strap -> "This value came from the strap."
                    else -> null
                }
                if (note != null) {
                    Text(note, style = T.body, color = C.Dim)
                    Spacer(Modifier.height(Space.m))
                }
                // A page with a published band leads with the band: it is the one figure the reader
                // came for. A page without one leads with what the thing is, because the biggest text
                // on a page must not be a non-answer.
                if (p.band != null) {
                    Text(p.what, style = T.body, color = C.Dim)
                    Spacer(Modifier.height(Space.l))
                    Text(p.band, style = T.display, color = C.Teal)
                    Spacer(Modifier.height(Space.m))
                    Text(p.means, style = T.body, color = C.TextSoft)
                } else {
                    Text(p.what, style = T.bodyStrong, color = C.Text)
                    Spacer(Modifier.height(Space.s))
                    Text(p.means, style = T.body, color = C.TextSoft)
                }
                if (p.zoneBands) {
                    val profile = LocalProfile.current
                    val maxHr = Zones.maxHr(profile)
                    Spacer(Modifier.height(Space.l))
                    Row2(
                        "Maximum heart rate",
                        "%.0f bpm".format(maxHr),
                        sub = Zones.maxHrSource(profile).replaceFirstChar { it.uppercase() },
                    )
                    Zones.bands.forEach { b ->
                        Hairline()
                        Row2(
                            b.first,
                            "%.0f to %.0f bpm".format(maxHr * b.second / 100.0, maxHr * (b.third - 1) / 100.0),
                            sub = "${b.second} to ${b.third - 1}% of maximum",
                        )
                    }
                    Spacer(Modifier.height(Space.xs))
                    Text(
                        "Below 50% of maximum is not a band. Aeon has no zone setting to copy from the " +
                            "strap, so these are the only bands it has.",
                        style = T.caption, color = C.Dim,
                    )
                }
                if (p.sourceName != null && p.sourceUrl != null) {
                    Spacer(Modifier.height(Space.l))
                    Text("Source", style = T.label, color = C.Dim)
                    Spacer(Modifier.height(Space.s))
                    // The citation is the link: the label says where the number came from and tapping
                    // it opens that page, rather than printing a URL to copy by hand.
                    Text(
                        p.sourceName,
                        style = T.bodyStrong,
                        color = LinkBlue,
                        modifier = Modifier.clickable {
                            runCatching { uri.openUri(p.sourceUrl) }
                        },
                    )
                }
                Spacer(Modifier.height(Space.l))
                Text(
                    "Aeon reports numbers. It does not diagnose. If a reading worries you, take it to a doctor.",
                    style = T.caption, color = C.Dim,
                )
            }
        }
    }
}
