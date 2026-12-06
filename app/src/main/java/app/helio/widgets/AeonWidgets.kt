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
import androidx.compose.ui.graphics.Color
import app.helio.data.AppDb
import app.helio.domain.*
import kotlinx.coroutines.flow.first

/** Reads Room only. Shows "not enough data" instead of numbers when nothing real is stored. */
class BodyAgeWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val out = BodyAge.estimate(AppDb.get(context).dao().recent(200).first())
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
