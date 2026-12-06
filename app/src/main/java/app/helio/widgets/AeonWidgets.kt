package app.helio.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.appwidget.*
import androidx.glance.layout.*
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.compose.ui.graphics.Color
import app.helio.data.AppDb
import app.helio.domain.*
import kotlinx.coroutines.flow.first

/** Reads Room only. Shows "not enough data" instead of numbers when nothing real is stored. */
class BodyAgeWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val out = BodyAge.estimate(AppDb.get(context).dao().recent(200).first(), app.helio.data.ProfileStore(context).load())
        val big = (out as? BodyAge.Out.Ok)?.r?.years?.toString() ?: "—"
        val small = when (out) { is BodyAge.Out.Ok -> "Likely ${out.r.low} to ${out.r.high}"; is BodyAge.Out.Withheld -> "Not enough data yet" }
        provideContent {
            Column(GlanceModifier.fillMaxSize().background(ColorProvider(Color(0xFF131A25))).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Text("BODY AGE (EST.)", style = TextStyle(color = ColorProvider(Color(0xFF8A93A3)), fontSize = 11.sp))
                Text(big, style = TextStyle(color = ColorProvider(Color(0xFF4DF0B0)), fontSize = 34.sp, fontWeight = FontWeight.Bold))
                Text(small, style = TextStyle(color = ColorProvider(Color(0xFF8A93A3)), fontSize = 11.sp))
            }
        }
    }
}

class HealthCheckWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val n = Illness.evaluate(AppDb.get(context).dao().recent(200).first().reversed()).lastOrNull()
        val (t, c) = when {
            n == null || !n.hasData -> "No data" to 0xFF8A93A3
            n.state == IllnessState.Learning -> "Learning baseline" to 0xFF8A93A3
            n.state == IllnessState.Normal -> "Normal" to 0xFF4DF0B0
            n.state == IllnessState.Recovering -> "Recovering" to 0xFF5AA7FF
            n.state == IllnessState.Watch -> "Watch" to 0xFFF7B63E
            else -> "Alert" to 0xFFF26A6A
        }
        provideContent {
            Column(GlanceModifier.fillMaxSize().background(ColorProvider(Color(0xFF131A25))).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Text("HEALTH CHECK", style = TextStyle(color = ColorProvider(Color(0xFF8A93A3)), fontSize = 11.sp))
                Text(t, style = TextStyle(color = ColorProvider(Color(c)), fontSize = 18.sp, fontWeight = FontWeight.Bold))
                Text("Not a diagnosis", style = TextStyle(color = ColorProvider(Color(0xFF8A93A3)), fontSize = 10.sp))
            }
        }
    }
}

class BodyAgeReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = BodyAgeWidget() }
class HealthCheckReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = HealthCheckWidget() }

private val Dim = Color(0xFF8A93A3)
private val CardBg = Color(0xFF131A25)

/** Wide: Sleep, Readiness and Strain rings. Reads Room only. */
class RingsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val days = AppDb.get(context).dao().recent(200).first()
        val t = days.firstOrNull()
        val r = ReadinessModel.compute(days, app.helio.data.ProfileStore(context).load()) as? Readiness.Scored
        val items = listOf(
            Triple("Sleep", t?.sleepMinutes?.let { (it / 480f).coerceAtMost(1f) } to (t?.sleepMinutes?.let { "${it / 60}h${it % 60}" } ?: "—"), 0xFF5AA7FF.toInt()),
            Triple("Readiness", r?.score?.div(100f) to (r?.let { "${it.score}%" } ?: "—"), 0xFF4DF0B0.toInt()),
            Triple("Strain", t?.strain?.let { (it / 21.0).toFloat() } to (t?.strain?.let { "%.1f".format(it) } ?: "—"), 0xFFF7B63E.toInt()),
        )
        val bitmaps = items.map { RingBitmap.render(160, it.second.first, it.third) }
        provideContent {
            Row(GlanceModifier.fillMaxSize().background(ColorProvider(CardBg)).padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                items.forEachIndexed { i, it ->
                    Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(ImageProvider(bitmaps[i]), it.first, GlanceModifier.size(64.dp))
                            Text(it.second.second, style = TextStyle(color = ColorProvider(Color.White), fontSize = 13.sp, fontWeight = FontWeight.Bold))
                        }
                        Text(it.first, style = TextStyle(color = ColorProvider(Dim), fontSize = 11.sp))
                    }
                }
            }
        }
    }
}

/** Wide: illness detail with a coloured edge. Wording: signs of strain, not a diagnosis. */
class IllnessDetailWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val n = Illness.evaluate(AppDb.get(context).dao().recent(200).first().reversed()).lastOrNull()
        val (title, col) = when {
            n == null || !n.hasData -> "No data last night" to 0xFF8A93A3
            n.state == IllnessState.Learning -> "Learning your baseline" to 0xFF8A93A3
            n.state == IllnessState.Normal -> "Normal" to 0xFF4DF0B0
            n.state == IllnessState.Recovering -> "Recovering" to 0xFF5AA7FF
            n.state == IllnessState.Watch -> "Signs of strain" to 0xFFF7B63E
            else -> "Strong signs of strain" to 0xFFF26A6A
        }
        val detail = n?.flags?.takeIf { it.isNotEmpty() }?.joinToString(" · ") ?: "All signals in your range"
        provideContent {
            Row(GlanceModifier.fillMaxSize().background(ColorProvider(CardBg))) {
                Box(GlanceModifier.width(6.dp).fillMaxHeight().background(ColorProvider(Color(col)))) {}
                Column(GlanceModifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = TextStyle(color = ColorProvider(Color.White), fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    Text(detail, style = TextStyle(color = ColorProvider(Dim), fontSize = 13.sp))
                    Text("Not a diagnosis", style = TextStyle(color = ColorProvider(Dim), fontSize = 11.sp))
                }
            }
        }
    }
}
class RingsReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = RingsWidget() }
class IllnessDetailReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = IllnessDetailWidget() }
