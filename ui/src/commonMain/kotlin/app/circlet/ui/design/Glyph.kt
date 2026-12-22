package app.circlet.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val RING = "M12,20.75 A8.75,8.75 0 1 0 12,3.25 A8.75,8.75 0 0 0 12,20.75 Z"

/**
 * Precision geometric icons drawn on a 24-unit optical grid with compensated stroke weights.
 * [path] is the outline stroke path; [fillPath] draws solid dots/accents that always fill;
 * [activeFill] draws the solid silhouette when rendered with `filled = true` (e.g. active tabs).
 */
enum class Glyph(
    val path: String,
    val fillPath: String = "",
    val activeFill: String = "",
) {
    ChevronLeft("M14.75,6 L8.75,12 L14.75,18"),
    ChevronRight("M9.25,6 L15.25,12 L9.25,18"),
    ChevronDown("M6,9.25 L12,15.25 L18,9.25"),
    Close("M6.5,6.5 L17.5,17.5 M17.5,6.5 L6.5,17.5"),
    Check("M5,12.5 L9.8,17.2 L19,7.2"),
    Plus("M12,5.25 V18.75 M5.25,12 H18.75"),
    More(
        path = "",
        fillPath = "M6.5,12 A1.5,1.5 0 1 0 3.5,12 A1.5,1.5 0 1 0 6.5,12 Z M13.5,12 A1.5,1.5 0 1 0 10.5,12 A1.5,1.5 0 1 0 13.5,12 Z M20.5,12 A1.5,1.5 0 1 0 17.5,12 A1.5,1.5 0 1 0 20.5,12 Z",
    ),
    Edit("M4.2,19.8 L5.4,15.2 L15.6,5 A2.1,2.1 0 0 1 18.6,8 L8.4,18.2 Z M14,6.6 L17,9.6"),
    Trash("M4.5,6.8 H19.5 M9.5,6.8 V4.8 A1.3,1.3 0 0 1 10.8,3.5 H13.2 A1.3,1.3 0 0 1 14.5,4.8 V6.8 M6.8,6.8 L7.6,18.8 A1.6,1.6 0 0 0 9.2,20.3 H14.8 A1.6,1.6 0 0 0 16.4,18.8 L17.2,6.8 M10.2,10.8 V16.4 M13.8,10.8 V16.4"),
    Search("M10.75,17.25 A6.5,6.5 0 1 0 10.75,4.25 A6.5,6.5 0 0 0 10.75,17.25 Z M15.6,15.6 L20.2,20.2"),
    Info(
        path = "$RING M12,11.2 V16.2",
        fillPath = "M13.05,8.2 A1.05,1.05 0 1 0 10.95,8.2 A1.05,1.05 0 1 0 13.05,8.2 Z",
    ),
    Warning(
        path = "M10.55,4.55 C11.2,3.45 12.8,3.45 13.45,4.55 L20.4,16.85 C21.05,18 20.22,19.4 18.95,19.4 H5.05 C3.78,19.4 2.95,18 3.6,16.85 Z M12,9.4 V13.6",
        fillPath = "M13.05,16.5 A1.05,1.05 0 1 0 10.95,16.5 A1.05,1.05 0 1 0 13.05,16.5 Z",
    ),

    // Bottom navigation & core pillars — crisp outline + solid active states
    Home(
        path = "M4,10.6 L11.1,4.6 C11.62,4.16 12.38,4.16 12.9,4.6 L20,10.6 V18.5 A1.75,1.75 0 0 1 18.25,20.25 H14.6 V14.6 A1.2,1.2 0 0 0 13.4,13.4 H10.6 A1.2,1.2 0 0 0 9.4,14.6 V20.25 H5.75 A1.75,1.75 0 0 1 4,18.5 Z",
        activeFill = "M3.2,10.2 L10.9,3.9 C11.55,3.38 12.45,3.38 13.1,3.9 L20.8,10.2 C21.18,10.52 21.3,10.95 21.3,11.45 V18.75 A2.25,2.25 0 0 1 19.05,21 H14.5 A0.8,0.8 0 0 1 13.7,20.2 V14.9 A1.1,1.1 0 0 0 12.6,13.8 H11.4 A1.1,1.1 0 0 0 10.3,14.9 V20.2 A0.8,0.8 0 0 1 9.5,21 H4.95 A2.25,2.25 0 0 1 2.7,18.75 V11.45 C2.7,10.95 2.82,10.52 3.2,10.2 Z",
    ),
    Menu(
        path = "M4.5,6.8 H19.5 M4.5,12 H16.2 M4.5,17.2 H13",
        activeFill = "M4.5,5.6 H19.5 A1.2,1.2 0 0 1 19.5,8 H4.5 A1.2,1.2 0 0 1 4.5,5.6 Z M4.5,10.8 H17.2 A1.2,1.2 0 0 1 17.2,13.2 H4.5 A1.2,1.2 0 0 1 4.5,10.8 Z M4.5,16 H14 A1.2,1.2 0 0 1 14,18.4 H4.5 A1.2,1.2 0 0 1 4.5,16 Z",
    ),
    Trophy("M7.5,4.2 H16.5 V9.2 C16.5,11.9 14.5,13.8 12,13.8 C9.5,13.8 7.5,11.9 7.5,9.2 Z M7.5,6.2 H4.8 A2.8,2.8 0 0 0 7.6,10.8 M16.5,6.2 H19.2 A2.8,2.8 0 0 1 16.4,10.8 M12,13.8 V17.4 M8.8,20 H15.2 M9.8,17.4 H14.2 L15,20 H9 Z"),
    Thermometer(
        path = "M9.8,13.8 V5.4 A2.2,2.2 0 0 1 14.2,5.4 V13.8 A3.8,3.8 0 1 1 9.8,13.8 Z M12,9.5 V15.2 M17,6.5 H19 M17,9.5 H18.5",
        fillPath = "M13.5,16.5 A1.5,1.5 0 1 0 10.5,16.5 A1.5,1.5 0 1 0 13.5,16.5 Z",
    ),
    Sun(
        path = "M12,16.2 A4.2,4.2 0 1 0 12,7.8 A4.2,4.2 0 0 0 12,16.2 Z M12,2.8 V4.8 M12,19.2 V21.2 M2.8,12 H4.8 M19.2,12 H21.2 M5.5,5.5 L6.9,6.9 M17.1,17.1 L18.5,18.5 M5.5,18.5 L6.9,17.1 M17.1,6.9 L18.5,5.5",
        activeFill = "M12,15.8 A3.8,3.8 0 1 0 12,8.2 A3.8,3.8 0 0 0 12,15.8 Z",
    ),
    Sunset("M3.2,16.8 H20.8 M6.8,16.8 A5.2,5.2 0 0 1 17.2,16.8 M12,5.2 V8.2 M5.2,9.6 L6.8,11.2 M18.8,9.6 L17.2,11.2 M7.5,20 H16.5"),
    Expand("M14.5,4.2 H19.8 V9.5 M19.6,4.4 L13.8,10.2 M9.5,19.8 H4.2 V14.5 M4.4,19.6 L10.2,13.8"),
    Bulb("M9.4,17.6 H14.6 M10.2,20.4 H13.8 M12,3.2 A5.8,5.8 0 0 0 7.9,13.1 C8.7,13.9 9.1,14.7 9.2,15.6 H14.8 C14.9,14.7 15.3,13.9 16.1,13.1 A5.8,5.8 0 0 0 12,3.2 Z"),
    Lungs("M12,3.8 V10.8 M12,9.4 L8.8,11.8 M12,9.4 L15.2,11.8 M9.2,7.2 C6.2,7.6 4,11.4 4,15.6 C4,18.4 5.7,19.8 7.8,19.3 C9.2,18.9 10,17.7 10,16.1 V9.4 C10,8.2 9.8,7.1 9.2,7.2 Z M14.8,7.2 C17.8,7.6 20,11.4 20,15.6 C20,18.4 18.3,19.8 16.2,19.3 C14.8,18.9 14,17.7 14,16.1 V9.4 C14,8.2 14.2,7.1 14.8,7.2 Z"),
    Moon(
        path = "M19.8,14.4 A8,8 0 1 1 9.6,4.2 A6.3,6.3 0 0 0 19.8,14.4 Z",
        activeFill = "M20.2,14.5 A8.2,8.2 0 1 1 9.5,3.8 A6.4,6.4 0 0 0 20.2,14.5 Z",
    ),
    Pulse("M2.5,12 H6.6 L8.9,6.2 L12.2,18.2 L15,9.6 L16.8,12 H21.5"),
    Bolt(
        path = "M13.2,2.8 L5,13.3 H11.4 L10.3,21.2 L19,10.6 H12.6 Z",
        activeFill = "M13.3,2.5 L4.6,13.5 H11.3 L10.1,21.5 L19.4,10.4 H12.7 Z",
    ),
    Heart(
        path = "M12,20 C12,20 4,15 4,9.4 C4,6.55 6.25,4.4 9,4.4 C10.6,4.4 11.55,5.15 12,6.15 C12.45,5.15 13.4,4.4 15,4.4 C17.75,4.4 20,6.55 20,9.4 C20,15 12,20 12,20 Z",
        activeFill = "M12,20.8 C12,20.8 3.2,15.5 3.2,9.3 C3.2,6.05 5.75,3.6 8.9,3.6 C10.65,3.6 11.55,4.5 12,5.45 C12.45,4.5 13.35,3.6 15.1,3.6 C18.25,3.6 20.8,6.05 20.8,9.3 C20.8,15.5 12,20.8 12,20.8 Z",
    ),
    Flame(
        path = "M12.3,2.8 C12.3,2.8 18.2,7.5 18.2,13.5 C18.2,17.2 15.5,20.4 12,20.4 C8.5,20.4 5.8,17.2 5.8,13.5 C5.8,11.2 7.1,8.9 8.6,7.4 C8.6,9.2 9.6,10.2 10.4,10.2 C10.2,7.6 11.2,4.8 12.3,2.8 Z",
        activeFill = "M12.3,2.4 C12.3,2.4 18.6,7.3 18.6,13.5 C18.6,17.5 15.7,20.8 12,20.8 C8.3,20.8 5.4,17.5 5.4,13.5 C5.4,11 6.9,8.6 8.5,7 C8.5,9 9.5,10 10.4,10 C10.1,7.3 11.1,4.5 12.3,2.4 Z",
    ),
    Target(
        path = "$RING M12,16 A4,4 0 1 0 12,8 A4,4 0 0 0 12,16 Z",
        fillPath = "M13.2,12 A1.2,1.2 0 1 0 10.8,12 A1.2,1.2 0 1 0 13.2,12 Z",
    ),
    Steps(
        "M8.4,3.6 C10.4,3.6 11.4,5.6 11.2,8.2 C11,10.1 10.4,11 10.1,12.2 H6.6 C6.3,11 5.6,10.1 5.5,8.2 C5.4,5.6 6.4,3.6 8.4,3.6 Z " +
            "M6.8,14.6 H10 V15.2 A1.6,1.6 0 0 1 6.8,15.2 Z " +
            "M15.6,7.6 C17.6,7.6 18.6,9.6 18.4,12.2 C18.2,14.1 17.6,15 17.3,16.2 H13.8 C13.5,15 12.8,14.1 12.7,12.2 C12.6,9.6 13.6,7.6 15.6,7.6 Z " +
            "M14,18.6 H17.2 V19.2 A1.6,1.6 0 0 1 14,19.2 Z",
    ),
    Stress("M3,9.2 C5.5,6 8.2,6 10.6,9.2 S15.7,12.4 21,9.2 M3,14.8 C5.5,11.6 8.2,11.6 10.6,14.8 S15.7,18 21,14.8"),
    Breathing("M3.2,9 H13.2 A2.3,2.3 0 1 0 11,6.7 M3.2,12.8 H17.8 A2.3,2.3 0 1 1 15.6,15.1 M3.2,16.6 H10.6 A1.9,1.9 0 1 1 8.8,18.5"),

    Alarm("M12,20.5 A7.3,7.3 0 1 0 12,5.9 A7.3,7.3 0 0 0 12,20.5 Z M12,9.2 V13.2 L14.6,14.8 M4.2,6.4 L7,4 M19.8,6.4 L17,4"),
    Clock("$RING M12,7.2 V12 L15.2,14"),
    Journal("M6.2,3.6 H16.8 A1.7,1.7 0 0 1 18.5,5.3 V18.7 A1.7,1.7 0 0 1 16.8,20.4 H6.2 A1,1 0 0 1 5.2,19.4 V4.6 A1,1 0 0 1 6.2,3.6 Z M8.5,3.6 V20.4 M11.2,8.5 H15.5 M11.2,12 H15.5 M11.2,15.5 H13.8"),
    Trends(
        path = "M4.5,19.5 V13.5 A1,1 0 0 1 5.5,12.5 H7.5 A1,1 0 0 1 8.5,13.5 V19.5 Z M10,19.5 V9.5 A1,1 0 0 1 11,8.5 H13 A1,1 0 0 1 14,9.5 V19.5 Z M15.5,19.5 V5.5 A1,1 0 0 1 16.5,4.5 H18.5 A1,1 0 0 1 19.5,5.5 V19.5 Z",
        activeFill = "M4,13.4 A1.4,1.4 0 0 1 5.4,12 H7.6 A1.4,1.4 0 0 1 9,13.4 V19 A1.4,1.4 0 0 1 7.6,20.4 H5.4 A1.4,1.4 0 0 1 4,19 Z M9.5,9.4 A1.4,1.4 0 0 1 10.9,8 H13.1 A1.4,1.4 0 0 1 14.5,9.4 V19 A1.4,1.4 0 0 1 13.1,20.4 H10.9 A1.4,1.4 0 0 1 9.5,19 Z M15,5.4 A1.4,1.4 0 0 1 16.4,4 H18.6 A1.4,1.4 0 0 1 20,5.4 V19 A1.4,1.4 0 0 1 18.6,20.4 H16.4 A1.4,1.4 0 0 1 15,19 Z",
    ),
    Calendar("M5.2,5.5 H18.8 A1.7,1.7 0 0 1 20.5,7.2 V18.8 A1.7,1.7 0 0 1 18.8,20.5 H5.2 A1.7,1.7 0 0 1 3.5,18.8 V7.2 A1.7,1.7 0 0 1 5.2,5.5 Z M3.5,10 H20.5 M8,3.2 V6.8 M16,3.2 V6.8"),
    Export("M12,14.8 V4.2 M8.2,8 L12,4.2 L15.8,8 M4.8,14 V18.2 A1.8,1.8 0 0 0 6.6,20 H17.4 A1.8,1.8 0 0 0 19.2,18.2 V14"),
    Import("M12,4.2 V14.8 M8.2,11 L12,14.8 L15.8,11 M4.8,14 V18.2 A1.8,1.8 0 0 0 6.6,20 H17.4 A1.8,1.8 0 0 0 19.2,18.2 V14"),
    Settings(
        path = "M4,7 H10.5 M15.5,7 H20 M4,12 H7.5 M12.5,12 H20 M4,17 H13.5 M18.5,17 H20",
        fillPath = "M15,7 A2,2 0 1 0 11,7 A2,2 0 1 0 15,7 Z M12,12 A2,2 0 1 0 8,12 A2,2 0 1 0 12,12 Z M18,17 A2,2 0 1 0 14,17 A2,2 0 1 0 18,17 Z",
    ),
    Ruler("M4.2,8 H19.8 A1.2,1.2 0 0 1 21,9.2 V14.8 A1.2,1.2 0 0 1 19.8,16 H4.2 A1.2,1.2 0 0 1 3,14.8 V9.2 A1.2,1.2 0 0 1 4.2,8 Z M7.5,8 V11.2 M11.5,8 V12.6 M15.5,8 V11.2"),
    Document("M7.2,3.6 H13.8 L18.5,8.3 V18.8 A1.7,1.7 0 0 1 16.8,20.5 H7.2 A1.7,1.7 0 0 1 5.5,18.8 V5.3 A1.7,1.7 0 0 1 7.2,3.6 Z M13.8,3.6 V8.3 H18.5 M9,12.8 H15 M9,16.2 H13.2"),
    Grid("M5.5,4.2 H9.3 A1.3,1.3 0 0 1 10.6,5.5 V9.3 A1.3,1.3 0 0 1 9.3,10.6 H5.5 A1.3,1.3 0 0 1 4.2,9.3 V5.5 A1.3,1.3 0 0 1 5.5,4.2 Z M14.7,4.2 H18.5 A1.3,1.3 0 0 1 19.8,5.5 V9.3 A1.3,1.3 0 0 1 18.5,10.6 H14.7 A1.3,1.3 0 0 1 13.4,9.3 V5.5 A1.3,1.3 0 0 1 14.7,4.2 Z M5.5,13.4 H9.3 A1.3,1.3 0 0 1 10.6,14.7 V18.5 A1.3,1.3 0 0 1 9.3,19.8 H5.5 A1.3,1.3 0 0 1 4.2,18.5 V14.7 A1.3,1.3 0 0 1 5.5,13.4 Z M14.7,13.4 H18.5 A1.3,1.3 0 0 1 19.8,14.7 V18.5 A1.3,1.3 0 0 1 18.5,19.8 H14.7 A1.3,1.3 0 0 1 13.4,18.5 V14.7 A1.3,1.3 0 0 1 14.7,13.4 Z"),
    Lock("M7,10.8 H17 A1.7,1.7 0 0 1 18.7,12.5 V18.8 A1.7,1.7 0 0 1 17,20.5 H7 A1.7,1.7 0 0 1 5.3,18.8 V12.5 A1.7,1.7 0 0 1 7,10.8 Z M8.5,10.8 V7.8 A3.5,3.5 0 0 1 15.5,7.8 V10.8"),
    Shield("M12,3.2 L19,6 V11.4 C19,16 16,19.3 12,20.8 C8,19.3 5,16 5,11.4 V6 Z"),
    Person("M12,11.2 A3.6,3.6 0 1 0 12,4 A3.6,3.6 0 0 0 12,11.2 Z M4.8,20 C5.6,16.5 8.5,14.8 12,14.8 C15.5,14.8 18.4,16.5 19.2,20"),

    // Hardware & connectivity — sleek WHOOP-like strap clasp
    Strap("M8.8,2.6 H15.2 V6.2 M8.8,21.4 H15.2 V17.8 M8.2,6.2 H15.8 A2.2,2.2 0 0 1 18,8.4 V15.6 A2.2,2.2 0 0 1 15.8,17.8 H8.2 A2.2,2.2 0 0 1 6,15.6 V8.4 A2.2,2.2 0 0 1 8.2,6.2 Z M9.6,12 H14.4"),
    Bluetooth("M7.2,7.6 L16.8,16.4 L12,20.6 V3.4 L16.8,7.6 L7.2,16.4"),
    Bell("M6.2,16.4 V10.8 A5.8,5.8 0 0 1 17.8,10.8 V16.4 L19.4,18.4 H4.6 Z M10.2,20.8 A2,2 0 0 0 13.8,20.8"),
    Power("M4.2,7.8 H16.8 A1.8,1.8 0 0 1 18.6,9.6 V14.4 A1.8,1.8 0 0 1 16.8,16.2 H4.2 A1.8,1.8 0 0 1 2.4,14.4 V9.6 A1.8,1.8 0 0 1 4.2,7.8 Z M21.2,10.6 V13.4 M10.8,9.6 L8.6,12.2 H11.2 L9.8,14.5"),
    Sync("M19.4,12 A7.4,7.4 0 0 1 6.2,16.4 M4.6,12 A7.4,7.4 0 0 1 17.8,7.6 M17.8,4 V7.6 H14.2 M6.2,20 V16.4 H9.8"),
    Vibrate("M9.2,4.8 H14.8 A1.6,1.6 0 0 1 16.4,6.4 V17.6 A1.6,1.6 0 0 1 14.8,19.2 H9.2 A1.6,1.6 0 0 1 7.6,17.6 V6.4 A1.6,1.6 0 0 1 9.2,4.8 Z M4,9 V15 M20,9 V15"),
    Broadcast(
        path = "M8.2,15.8 A5.4,5.4 0 0 1 8.2,8.2 M15.8,8.2 A5.4,5.4 0 0 1 15.8,15.8 M5.4,18.6 A9.3,9.3 0 0 1 5.4,5.4 M18.6,5.4 A9.3,9.3 0 0 1 18.6,18.6",
        fillPath = "M13.6,12 A1.6,1.6 0 1 0 10.4,12 A1.6,1.6 0 1 0 13.6,12 Z",
    ),

    // Athletic sports — balanced, crisp geometric silhouettes
    Run(
        path = "M6.8,10.8 L10.2,8.4 L13.8,9.2 L15.8,12.2 H19.2 M13.4,9.4 L11.4,13.8 L14.6,16.4 V20.8 M11.4,13.8 L8.8,17.2 H5.2",
        fillPath = "M16.2,4.4 A1.7,1.7 0 1 0 12.8,4.4 A1.7,1.7 0 1 0 16.2,4.4 Z",
    ),
    Walk(
        path = "M12,8.6 L10.6,14.2 L13.8,17.2 V21 M10.6,14.2 L8.2,21 M12,8.8 L8.6,11.2 V14.2 M12,8.8 L14.8,12 L17.4,13",
        fillPath = "M14.2,4.4 A1.7,1.7 0 1 0 10.8,4.4 A1.7,1.7 0 1 0 14.2,4.4 Z",
    ),
    Cycle("M6.2,19.8 A3.4,3.4 0 1 0 6.2,13 A3.4,3.4 0 0 0 6.2,19.8 Z M17.8,19.8 A3.4,3.4 0 1 0 17.8,13 A3.4,3.4 0 0 0 17.8,19.8 Z M6.2,16.4 L10,9.8 H14.8 L17.8,16.4 M10,9.8 L12.8,16.4 H6.2 M8.4,7 H11 M13.8,6.6 H16.2 L14.8,9.8"),
    Swim(
        path = "M3,18.2 C5.2,16.4 7.2,16.4 9.2,18.2 S13.2,20 15.2,18.2 S19.2,16.4 21,18.2 M6.2,13.8 L10.8,9.4 L14.6,12.8 M10.8,9.4 L14.8,7.2",
        fillPath = "M19.5,9 A1.6,1.6 0 1 0 16.3,9 A1.6,1.6 0 1 0 19.5,9 Z",
    ),
    Strength("M8.2,12 H15.8 M5.6,8.2 V15.8 M8.2,6.4 V17.6 M15.8,6.4 V17.6 M18.4,8.2 V15.8 M3.2,10.6 V13.4 M20.8,10.6 V13.4"),
    Yoga(
        path = "M12,8.4 V13.8 M5.2,10.8 L12,9.2 L18.8,10.8 M12,13.8 L6.8,16.8 L10.2,19.6 H13.8 L17.2,16.8 Z",
        fillPath = "M13.7,4.7 A1.7,1.7 0 1 0 10.3,4.7 A1.7,1.7 0 1 0 13.7,4.7 Z",
    ),
    Ball("$RING M3.3,12 H20.7 M12,3.3 V20.7 M6.2,6.2 C8.8,8.8 8.8,15.2 6.2,17.8 M17.8,6.2 C15.2,8.8 15.2,15.2 17.8,17.8"),
    ChevronUp("M6,14.5 L12,8.5 L18,14.5"),
    Minus("M5.5,12 H18.5"),
    Star("M12,3.8 L14.5,9 L20.2,9.7 L16,13.6 L17.1,19.3 L12,16.5 L6.9,19.3 L8,13.6 L3.8,9.7 L9.5,9 Z", activeFill = "M12,3.2 L14.7,8.7 L20.8,9.4 L16.3,13.6 L17.5,19.7 L12,16.7 L6.5,19.7 L7.7,13.6 L3.2,9.4 L9.3,8.7 Z"),
    Share("M8.3,10.8 L15.7,6.8 M8.3,13.2 L15.7,17.2 M6.2,14.2 A2.2,2.2 0 1 0 6.2,9.8 A2.2,2.2 0 0 0 6.2,14.2 Z M17.8,8 A2.2,2.2 0 1 0 17.8,3.6 A2.2,2.2 0 0 0 17.8,8 Z M17.8,20.4 A2.2,2.2 0 1 0 17.8,16 A2.2,2.2 0 0 0 17.8,20.4 Z"),
    Mountain("M2.8,19.2 L9.2,7.2 L13,13.8 L15.6,10.4 L21.2,19.2 Z M7.5,10.8 L9.2,12.2 L10.8,10.8"),
}

@Composable
fun Icon(
    glyph: Glyph,
    tint: Color = Palette.White,
    size: Dp = 24.dp,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
) {
    val strokePath = remember(glyph) {
        if (glyph.path.isEmpty()) null else PathParser().parsePathString(glyph.path).toPath()
    }
    val solidPath = remember(glyph, filled) {
        val raw = if (filled && glyph.activeFill.isNotEmpty()) glyph.activeFill else glyph.fillPath
        if (raw.isEmpty()) null else PathParser().parsePathString(raw).toPath()
    }
    val useActiveOnly = filled && glyph.activeFill.isNotEmpty()
    Canvas(modifier.size(size)) {
        val scaleFactor = this.size.width / 24f
        // Optically compensate stroke width so small chevrons stay crisp and large icons stay sleek.
        val strokePx = (1.68f + (size.value - 24f) * 0.016f).coerceIn(1.38f, 2.25f).dp.toPx()
        val gridStroke = if (scaleFactor > 0f) strokePx / scaleFactor else 1.7f
        scale(scaleFactor, pivot = Offset.Zero) {
            if (useActiveOnly && solidPath != null) {
                drawPath(solidPath, tint, style = Fill)
            } else {
                if (strokePath != null) {
                    drawPath(
                        strokePath,
                        tint,
                        style = Stroke(gridStroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                if (solidPath != null) {
                    drawPath(solidPath, tint, style = Fill)
                }
            }
        }
    }
}

@Composable
fun IconButton(
    glyph: Glyph,
    description: String,
    tint: Color = Palette.White,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(Space.touch)
            .clip(Shapes.pill)
            .pressable(enabled = enabled, pressedScale = 0.88f, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Icon(glyph, if (enabled) tint else Palette.Ghost, filled = filled) }
}
