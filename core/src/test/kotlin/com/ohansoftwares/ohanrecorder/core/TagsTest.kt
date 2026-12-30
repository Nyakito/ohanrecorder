package com.ohansoftwares.ohanrecorder.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TagsTest {
    @Test fun metaRoundTrip() {
        val m = Meta(true, listOf("Work", "Lecture #3"))
        assertEquals(m, Meta.decode(m.encode()))
        assertEquals(Meta(), Meta.decode(null))
        assertEquals(Meta(false, listOf("ideas")), Meta.decode(Meta(false, listOf("ideas")).encode()))
    }

    @Test fun typedTagsAreTidied() {
        assertEquals(listOf("work", "Lecture #3"), Tags.typed(" #work ,, Lecture   #3, WORK "))
        assertEquals(listOf("a", "b"), Tags.add(listOf("a"), "b, A"))
        assertEquals(listOf("b"), Tags.remove(listOf("a", "b"), "A"))
    }

    @Test fun searchUsesTitleTagsAndAccents() {
        assertTrue(Tags.matches("reunion", "Réunion du lundi", emptyList()))
        assertTrue(Tags.matches("#work lundi", "Réunion du lundi", listOf("Work")))
        assertFalse(Tags.matches("home", "Réunion du lundi", listOf("Work")))
        assertTrue(Tags.matches("  ", "x", emptyList()))
        assertTrue(Tags.matches("december", "Recording", emptyList(), extra = "30 December 2026"))
    }

    @Test fun mostUsedFirst() {
        assertEquals(listOf("Home", "work", "ideas"), Tags.all(listOf(Meta(tags = listOf("work", "ideas")), Meta(tags = listOf("Work", "Home")), Meta(tags = listOf("home")))))
    }
}
