package app.helio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One page per metric, opened from the small i beside a value.
 *
 * The rule these pages follow: a range appears only when a published source states one, and the
 * source is named on the page so it can be checked. Where the literature has no established normal,
 * the page says so in words instead of inventing a band, and that includes Aeon's own scores, which
 * are compared with the wearer's own baseline and are not clinical measurements.
 */
data class MetricInfo(
    val title: String,
    val what: String,
    /** The published band, phrased with its source inline. Null when no band exists. */
    val range: String? = null,
    val sourceName: String? = null,
    val sourceUrl: String? = null,
    /** True when the honest answer is that no normal range exists. */
    val noEstablishedNormal: Boolean = false,
    val note: String? = null,
)

object Info {
    const val AHA = "American Heart Association, All About Heart Rate"

    val pages: Map<String, MetricInfo> = mapOf(
        "sleep" to MetricInfo(
            title = "Sleep duration",
            what = "Time asleep in the main sleep session your strap recorded, as written to Health Connect.",
            range = "7 or more hours per night on a regular basis for adults aged 18 to 64 " +
                "(American Academy of Sleep Medicine and Sleep Research Society, consensus statement, 2015).",
            sourceName = "AASM and SRS, Recommended Amount of Sleep for a Healthy Adult, 2015",
            sourceUrl = "https://www.aasm.org/resources/pdf/adultsleepdurationconsensus.pdf",
            note = "The same statement says it is uncertain whether sleeping more than 9 hours is a health risk, so the band is a floor, not a window to hit.",
        ),
        "readiness" to MetricInfo(
            title = "Readiness",
            what = "Aeon's own score: how your overnight signals (HRV, resting heart rate, breathing rate and sleep) compare with your own recent baseline.",
            noEstablishedNormal = true,
            note = "No clinical normal exists for a score like this. A high number means you look recovered against your own last few weeks, not that you are healthy, and a low one is not a diagnosis.",
        ),
        "strain" to MetricInfo(
            title = "Strain",
            what = "Aeon's own estimate of how hard your heart worked across the day, built from the heart rate you wore a strap for.",
            noEstablishedNormal = true,
            note = "No published normal exists. Zero means the day had little heart rate above your resting rate, which can also mean the strap was not worn, so read it beside the heart rate coverage for the day.",
        ),
        "steps" to MetricInfo(
            title = "Steps",
            what = "Steps recorded by whichever device wrote them to Health Connect.",
            noEstablishedNormal = true,
            note = "There is no clinical threshold for a healthy daily step count. Published studies report lower risk at higher step counts, but none defines a normal, so Aeon shows your own average and sets no target band.",
        ),
        "rhr" to MetricInfo(
            title = "Resting heart rate",
            what = "The resting heart rate your strap recorded, one value per day.",
            range = "60 to 100 beats per minute is typical for adults at rest (American Heart Association).",
            sourceName = AHA,
            sourceUrl = "https://www.heart.org/en/health-topics/arrhythmia/about-arrhythmia/tachycardia--fast-heart-rate",
            note = "Trained people are often lower. One reading is not a diagnosis; a change from your own baseline says more than the band does.",
        ),
        "hrv" to MetricInfo(
            title = "Heart rate variability",
            what = "The average beat-to-beat variation (RMSSD) from your overnight readings. Values depend on age, sex and how long the recording was, so they are compared with your own history rather than with a threshold.",
            noEstablishedNormal = true,
            sourceName = "Nunan, Sandercock and Brodie, Pacing and Clinical Electrophysiology, 2010",
            sourceUrl = "https://onlinelibrary.wiley.com/doi/10.1111/j.1540-8159.2010.02841.x",
            note = "A systematic review of short-term HRV in healthy adults found no normative data exist and reported means that vary widely between studies. No band is shown here because any band would be invented.",
        ),
        "spo2" to MetricInfo(
            title = "Oxygen saturation",
            what = "Blood oxygen saturation from your overnight readings, as your strap wrote them.",
            range = "95% to 100% is a normal oxygen saturation level (MedlinePlus, US National Library of Medicine).",
            sourceName = "MedlinePlus, Pulse Oximetry",
            sourceUrl = "https://medlineplus.gov/lab-tests/pulse-oximetry/",
            note = "Levels can read lower at high altitude or with some lung conditions. A wrist sensor is less accurate than a fingertip device.",
        ),
        "breathing" to MetricInfo(
            title = "Breathing rate",
            what = "Breaths per minute, averaged from your overnight readings.",
            range = "12 to 20 breaths per minute is normal for an adult at rest (MedlinePlus).",
            sourceName = "MedlinePlus Medical Encyclopedia",
            sourceUrl = "https://medlineplus.gov/ency/article/007198.htm",
        ),
        "skin_temp" to MetricInfo(
            title = "Skin temperature",
            what = "Skin temperature change from your own baseline. Health Connect stores the difference from a baseline rather than an absolute temperature.",
            noEstablishedNormal = true,
            note = "There is no established normal for a skin temperature change. Wrist skin temperature moves with room temperature, bedding and where the strap sits, so Aeon shows the change and does not judge it.",
        ),
        "heart_rate" to MetricInfo(
            title = "Heart rate",
            what = "Beats per minute, from the strap's live Bluetooth link and from the samples written to Health Connect.",
            range = "Resting heart rate has a published band: 60 to 100 beats per minute is typical for adults (American Heart Association).",
            sourceName = AHA,
            sourceUrl = "https://www.heart.org/en/health-topics/arrhythmia/about-arrhythmia/tachycardia--fast-heart-rate",
            noEstablishedNormal = true,
            note = "Heart rate while you are active has no normal range, because it depends on what you are doing and on your fitness. Only the resting value has a published band.",
        ),
        "body_age" to MetricInfo(
            title = "Body age (estimate)",
            what = "Aeon's own estimate from your resting heart rate and the other signals it reads, compared with your own baseline.",
            noEstablishedNormal = true,
            note = "This is not a measured biological age and there is no clinical normal for it. It is a rough estimate, and the screen labels it as one.",
        ),
        "distance" to MetricInfo(
            title = "Distance",
            what = "Distance covered in the sessions your strap recorded, as written to Health Connect.",
            noEstablishedNormal = true,
            note = "There is no clinical threshold for a daily distance. It depends on how you move and how far you go, so Aeon shows what was recorded and sets no target. It also only counts what Zepp wrote, so a walk it did not track will not appear.",
        ),
        "workout" to MetricInfo(
            title = "Workouts",
            what = "Exercise sessions written to Health Connect, with the time the recording app gives them.",
            noEstablishedNormal = true,
            note = "There is no normal number of workouts or normal session length. A session appears here because another app recorded it, and Aeon does not score it.",
        ),
        "battery" to MetricInfo(
            title = "Strap battery",
            what = "The battery level the strap last reported, read from the standard Battery Service (0x180F, level 0x2A19) over the same connection as heart rate. The time under the value is when that reading was taken.",
            noEstablishedNormal = true,
            note = "This is the strap's own battery, not a health measurement, so there is no normal range. A reading stays on screen after the strap disconnects and is replaced the next time a session reads it, which is why the time matters: an old number is labelled as old rather than shown as current.",
        ),
        "zones" to MetricInfo(
            title = "Heart rate zones",
            what = "Time spent in each zone today, computed by Aeon from your one-minute heart rate as a share of your maximum heart rate.",
            noEstablishedNormal = true,
            note = "The strap has no zone setting: its profile payload has no zone field, which is why zones you set in Zepp " +
                "never change what the strap does. So these bands are Aeon's own arithmetic, not a strap reading. " +
                "The five bands run from 50 to 100 percent of your maximum heart rate in ten percent steps. " +
                "Your maximum is the figure you entered if you set one, and the Tanaka estimate (208 minus 0.7 times your age) " +
                "otherwise. Time below the first band is not counted in any zone.",
        ),
        "energy" to MetricInfo(
            title = "Energy burned",
            what = "Active calories burned, as the app that wrote them to Health Connect reported them, and a total only when that same app wrote one.",
            noEstablishedNormal = true,
            note = "There is no normal daily calorie figure; it depends on your body and on what you did. Aeon sets no target. " +
                "A total has to include the active figure, so Aeon shows a total only when one app wrote both and the total is at least the active number. " +
                "When the app that wrote active energy wrote no total, the total reads not provided: a total from a different app would be counting different activity, and a total below active cannot be true.",
        ),
    )

    fun get(key: String): MetricInfo? = pages[key]
}

/** The small i beside a value. Deliberately an i in a circle, the usual mark for an explanation. */
@Composable
fun InfoDot(key: String, onOpen: (String) -> Unit, tint: Color = C.Dim) {
    Box(
        Modifier
            .size(16.dp)
            .border(1.dp, tint.copy(alpha = 0.65f), CircleShape)
            .clickable { onOpen(key) },
        contentAlignment = Alignment.Center,
    ) {
        Text("i", style = T.caption, color = tint, fontSize = 10.sp)
    }
}

/** Full screen page for one metric. Closes back to the screen it was opened from. */
@Composable
fun InfoPage(key: String, onClose: () -> Unit) {
    val p = Info.get(key)
    // Back closes the page, the way back closes any pushed screen. Without this the system back
    // gesture fell through to the tab handler behind it, so a page with no visible close had no
    // way out in either direction.
    BackHandler { onClose() }
    Column(Modifier.fillMaxSize().background(C.Bg).statusBarsPadding()) {
        // The way out sits in a pinned bar at the top right, inside the status bar inset. It used to
        // be a "Close" word at the top left of the scrolling column, which drew underneath the status
        // bar: the page had no visible control at all. The bar is pinned so it is still there after
        // scrolling to the end of a long page, and the touch target is 48dp with a 36dp disc drawn
        // inside it, so it is easy to hit. Every info page is this one composable, so all of them get it.
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "Close" }
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(32.dp).background(C.Card, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(13.dp)) {
                        val w = 2.dp.toPx()
                        drawLine(C.Text, Offset(0f, 0f), Offset(size.width, size.height), w, StrokeCap.Round)
                        drawLine(C.Text, Offset(size.width, 0f), Offset(0f, size.height), w, StrokeCap.Round)
                    }
                }
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp),
        ) {
        if (p == null) {
            Text("No page for this metric yet.", style = T.body, color = C.Dim)
            return@Column
        }
        Text(p.title.uppercase(), style = T.label, color = C.Dim)
        Spacer(Modifier.height(8.dp))
        Text(p.title, style = T.title, color = C.Text)
        Spacer(Modifier.height(18.dp))
        Text("WHAT IT IS", style = T.label, color = C.Dim)
        Spacer(Modifier.height(6.dp))
        Text(p.what, style = T.body, color = C.TextSoft)
        Spacer(Modifier.height(18.dp))
        Text("NORMAL RANGE", style = T.label, color = C.Dim)
        Spacer(Modifier.height(6.dp))
        if (p.range != null) {
            Text(p.range, style = T.body, color = C.Text)
        } else if (p.noEstablishedNormal) {
            Text("No established normal range. There is no published figure to measure this against, so the page does not show one.", style = T.body, color = C.Text)
        }
        if (p.note != null) {
            Spacer(Modifier.height(10.dp))
            Text(p.note, style = T.body, color = C.TextSoft)
        }
        if (p.sourceName != null) {
            Spacer(Modifier.height(18.dp))
            Text("SOURCE", style = T.label, color = C.Dim)
            Spacer(Modifier.height(6.dp))
            Text(p.sourceName, style = T.bodyStrong, color = C.TextSoft)
            if (p.sourceUrl != null) {
                Spacer(Modifier.height(4.dp))
                Text(p.sourceUrl, style = T.caption, color = C.Teal)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .background(C.Card, RoundedCornerShape(14.dp))
                .padding(14.dp),
            horizontalArrangement = Arrangement.Start,
        ) {
            Text("Aeon shows these numbers. It does not diagnose anything. If a reading worries you, take it to a doctor.", style = T.caption, color = C.Dim)
        }
            // Clear the floating bar and the system navigation inset, like every other scrolling page.
            Spacer(Modifier.height(96.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()))
        }
    }
}
