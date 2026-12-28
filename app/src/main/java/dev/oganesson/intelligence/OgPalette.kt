package dev.oganesson.intelligence

import androidx.compose.ui.graphics.Color

/** Android design equivalents of iOS dark-mode semantic roles, not private Apple assets.
 * Black base, brighter elevated surfaces, monochrome labels, restrained state colors. */
object OgPalette {
    val Base=Color(0xFF000000)
    val Elevated=Color(0xFF1C1C1E)
    val Tertiary=Color(0xFF2C2C2E)
    val Label=Color(0xFFFFFFFF)
    val Secondary=Color(0xFFAEAEB2)
    val Separator=Color(0xFF38383A)
    val Gray=Color(0xFF8E8E93)
    val Success=Color(0xFF34C759)
}
