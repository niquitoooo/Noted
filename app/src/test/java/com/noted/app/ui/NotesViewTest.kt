package com.noted.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class NotesViewTest {

    @Test
    fun buttonGoesThroughTheThreeViews() {
        assertEquals(NotesView.Cards, NotesView.Grid.next)
        assertEquals(NotesView.Compact, NotesView.Cards.next)
        assertEquals(NotesView.Grid, NotesView.Compact.next)
    }

    @Test
    fun keepsTheViewChosenInTheOldVersion() {
        assertEquals(NotesView.Grid, NotesView.from(null, wasGrid = true))
        assertEquals(NotesView.Cards, NotesView.from(null, wasGrid = false))
        assertEquals(NotesView.Compact, NotesView.from("Compact", wasGrid = true))
        assertEquals(NotesView.Grid, NotesView.from("otra", wasGrid = true))
    }
}
