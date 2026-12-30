package com.antigravity.note.document.model

enum class PaperTemplate(val displayName: String) {
    BLANK("Blank"),
    RULED("Ruled / Lined"),
    GRID("Math Grid"),
    DOT("Dot Grid"),
    CORNELL("Cornell Note"),
    HEX("Hexagonal Grid"),
    COORDINATE_GRAPH("Coordinate Graph (X–Y)"),
    ISOMETRIC("Isometric Grid"),
    ENGINEERING_GRID("Engineering Graph"),
    POLAR_GRAPH("Polar Grid (r, θ)"),
    WIDE_RULED("Wide Ruled"),
    LEGAL_PAD("Legal Margin"),
    MUSIC_STAFF("Music Staff"),
    TWO_COLUMN("Two-Column Notes"),
    SEYES("French Seyès Grid");

    /** Coordinate Graph (X–Y) pages stay locked once chosen so math axes & plotted work keep their meaning. */
    val isLockedGraphTemplate: Boolean
        get() = this == COORDINATE_GRAPH

    fun canChangeTo(target: PaperTemplate): Boolean =
        this == target || !isLockedGraphTemplate

    companion object {
        fun fromOrdinal(ordinal: Int): PaperTemplate {
            return entries.getOrElse(ordinal) { GRID }
        }
    }
}
