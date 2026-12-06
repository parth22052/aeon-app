package app.helio.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.appwidget.*
import androidx.glance.appwidget.provider.*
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
        val days = AppDb.get(context).dao().recent(30).first()
        val (age, why) = BodyAge.estimate(days, 24.0)
        provideContent {
            Column(GlanceModifier.fillMaxSize().background(ColorProvider(Color(0xFF131A25))).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Text("BODY AGE", style = TextStyle(color = ColorProvider(Color(0xFF8A93A3)), fontSize = 11.sp))
                Text(age?.let { "%.1f".format(it.years) } ?: "—", style = TextStyle(color = ColorProvider(Color(0xFF4DF0B0)), fontSize = 34.sp, fontWeight = FontWeight.Bold))
                Text(age?.let { "%.1f yrs %s".format(Math.abs(it.yearsDiff), if (it.yearsDiff <= 0) "younger" else "older") } ?: (why ?: "Not enough data"),
                    style = TextStyle(color = ColorProvider(Color(0xFF8A93A3)), fontSize = 11.sp))
            }
        }
    }
}

class HealthCheckWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val ill = Scores.illnessSignals(AppDb.get(context).dao().recent(30).first())
        val (t, c) = when { ill == null -> "Not enough data" to 0xFF8A93A3; ill.first == 0 -> "All normal" to 0xFF4DF0B0; ill.first == 1 -> "Signs of strain" to 0xFFF7B63E; else -> "Strong signs of strain" to 0xFFF26A6A }
        provideContent {
            Column(GlanceModifier.fillMaxSize().background(ColorProvider(Color(0xFF131A25))).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Text("HEALTH CHECK", style = TextStyle(color = ColorProvider(Color(0xFF8A93A3)), fontSize = 11.sp))
                Text(t, style = TextStyle(color = ColorProvider(Color(c)), fontSize = 16.sp, fontWeight = FontWeight.Bold))
                Text("Not a diagnosis", style = TextStyle(color = ColorProvider(Color(0xFF8A93A3)), fontSize = 10.sp))
            }
        }
    }
}

class BodyAgeReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = BodyAgeWidget() }
class HealthCheckReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = HealthCheckWidget() }
