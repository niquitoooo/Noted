package com.noted.app.ui

/** Las vistas de las listas de notas, en el orden en que las recorre el botón. */
enum class NotesView {
    Grid, Cards, Compact;

    val next: NotesView get() = entries[(ordinal + 1) % entries.size]

    companion object {
        /** La guardada; si no hay, la de la 1.4.0, que solo guardaba si era cuadrícula. */
        fun from(saved: String?, wasGrid: Boolean): NotesView =
            entries.firstOrNull { it.name == saved } ?: if (wasGrid) Grid else Cards
    }
}
