package app.helio.data

import androidx.room.Entity

/** Separate from daily_metrics so imports can replace the whole day without losing a user edit.
 * Units match the raw reader: steps and millimetres. A correction is a total, never a delta. */
@Entity(tableName = "movement_corrections", primaryKeys = ["day", "metric"])
data class MovementCorrection(val day: String, val metric: String, val units: Long)
