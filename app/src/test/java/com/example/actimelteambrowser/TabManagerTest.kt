package com.example.actimelteambrowser

import org.junit.Assert.*
import org.junit.Test

// Presun karet a slozek do slozky a poradi skupin (karty jsou tu jen cisla)
class TabManagerTest {
    private val m = TabManager()
    private val id: (Long) -> Long = { it }

    private fun group(vararg ids: Long) = m.newGroup(ids.toMutableList())

    @Test
    fun tabsAndFolderIntoFolder() {
        val a = group(1, 2).apply { name = "A"; color = 7 }
        val b = group(3, 4)
        assertTrue(m.moveToGroup(listOf(5, -b.id), -a.id))
        assertEquals(listOf<Long>(1, 2, 5, 3, 4), a.members)
        assertEquals(listOf(a), m.groups)
        assertEquals("A", a.name)
        assertEquals(7, a.color)
        assertFalse(a.keep)
    }

    @Test
    fun keepAndEmptySourceFolderDisappears() {
        val a = group(1, 2)
        val full = group(3).apply { keep = true }
        val empty = group().apply { keep = true }
        assertTrue(m.moveToGroup(listOf(-full.id, -empty.id), -a.id))
        assertEquals(listOf(a), m.groups)
        assertEquals(listOf<Long>(1, 2, 3), a.members)
    }

    @Test
    fun targetAmongSelectedIsIgnoredAndNoDuplicates() {
        val a = group(1, 2)
        assertFalse(m.moveToGroup(listOf(-a.id), -a.id))
        assertFalse(m.moveToGroup(listOf(2), -a.id))
        assertTrue(m.moveToGroup(listOf(-a.id, 3, 3, 1), -a.id))
        assertEquals(listOf<Long>(1, 2, 3), a.members)
    }

    @Test
    fun missingTarget() {
        assertFalse(m.moveToGroup(listOf(1), -99))
    }

    @Test
    fun newFolderFromMixedSelectionKeepsOrder() {
        val a = group(1, 2)
        val b = group(3, 4, 5)
        val g = m.moveToNewGroup(listOf(6, -a.id, 4))!!
        assertEquals(listOf<Long>(6, 1, 2, 4), g.members)
        assertFalse(g.keep)
        assertEquals(listOf<Long>(3, 5), b.members)
        assertEquals(listOf(g, b), m.groups)
    }

    @Test
    fun newFolderWithOneTabSurvivesPrune() {
        val g = m.moveToNewGroup(listOf(1))!!
        assertTrue(g.keep)
        m.prune(setOf(1L))
        assertEquals(listOf(g), m.groups)
    }

    @Test
    fun emptyIncognitoFolderDisappears() {
        val g = m.moveToNewGroup(listOf(1), incognito = true)!!
        m.prune(setOf(1L))
        assertEquals(listOf(g), m.groups)
        m.prune(emptySet())
        assertTrue(m.groups.isEmpty())
    }

    @Test
    fun selectionWithoutTabsMakesNoFolder() {
        val empty = group().apply { keep = true }
        assertNull(m.moveToNewGroup(listOf(-empty.id)))
        assertEquals(listOf(empty), m.groups)
    }

    @Test
    fun movedTabsFollowTarget() {
        val tabs = listOf<Long>(1, 2, 3, 4, 5)
        assertEquals(listOf<Long>(2, 3, 5, 1, 4), m.placedTogether(tabs, id, listOf(5, 1), listOf(2, 3)))
    }

    @Test
    fun newFolderIsAtFirstSelected() {
        val tabs = listOf<Long>(1, 2, 3, 4, 5)
        assertEquals(listOf<Long>(1, 2, 4, 3, 5), m.placedTogether(tabs, id, listOf(2, 4), emptyList()))
    }

    @Test
    fun reorderGroupsWithEmptyOne() {
        val a = group(1, 2)
        val b = group(4, 5)
        val e = group().apply { keep = true }
        assertTrue(m.moveGroup(-e.id, -a.id))
        assertEquals(listOf(e, a, b), m.groups)
        assertTrue(m.moveGroup(-b.id, -a.id))
        val tabs = m.flatInGroupOrder(listOf<Long>(1, 2, 3, 4, 5), id)
        assertEquals(listOf<Long>(4, 5, 3, 1, 2), tabs)
        m.syncGroupOrder(tabs, id)
        assertEquals(listOf(e, b, a), m.groups)
    }

    @Test
    fun groupOrderFollowsTabs() {
        val a = group(3, 4)
        val e = group().apply { keep = true }
        val b = group(1, 2)
        m.syncGroupOrder(listOf<Long>(1, 2, 3, 4), id)
        assertEquals(listOf(b, e, a), m.groups)
    }
}
