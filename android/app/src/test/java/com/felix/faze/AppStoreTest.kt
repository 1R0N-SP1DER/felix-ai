package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStoreTest {
    @Test fun aKnownNameGoesStraightToItsPage() {
        assertEquals("https://play.google.com/store/apps/details?id=org.mozilla.firefox", AppStore.link("Firefox"))
        assertTrue(AppStore.direct(" firefox "))
    }

    @Test fun aPackageIdIsUsedAsIs() {
        assertEquals("https://play.google.com/store/apps/details?id=com.foo.bar", AppStore.link("com.foo.bar"))
        assertTrue(AppStore.direct("com.foo.bar"))
    }

    @Test fun anUnknownNameFallsBackToSearchAndSaysSo() {
        assertEquals("https://play.google.com/store/search?q=Some+Thing&c=apps", AppStore.link("Some Thing"))
        assertFalse(AppStore.direct("Some Thing"))
    }

    @Test(expected = ToolFailure::class) fun emptyIsRefused() { AppStore.link(" ") }
}

class MarkedHandsTest {
    private val log = ArrayList<String>()
    private val hands = object : Hands {
        override fun tap(x: Int, y: Int): String { log.add("hands tap $x,$y"); return "ok" }
        override fun longPress(x: Int, y: Int): String { log.add("hands long $x,$y"); return "ok" }
        override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int): String { log.add("hands swipe"); return "ok" }
        override fun typeText(text: String): String { log.add("type"); return "ok" }
        override fun pressKey(key: String): String { log.add("key"); return "ok" }
    }
    private val marks = object : Marks {
        override fun tap(x: Int, y: Int, long: Boolean) { log.add(if (long) "mark long $x,$y" else "mark tap $x,$y") }
        override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int) { log.add("mark swipe") }
    }
    private val marked = MarkedHands(hands, marks)

    @Test fun aTapIsMarkedThenDone() {
        marked.tap(10, 20)
        assertEquals(listOf("mark tap 10,20", "hands tap 10,20"), log)
    }

    @Test fun aLongPressAndASwipeAreMarkedToo() {
        marked.longPress(1, 2)
        marked.swipe(1, 2, 3, 4)
        assertEquals(listOf("mark long 1,2", "hands long 1,2", "mark swipe", "hands swipe"), log)
    }

    @Test fun typingAndKeysHaveNothingToMark() {
        marked.typeText("hi")
        marked.pressKey("back")
        assertEquals(listOf("type", "key"), log)
    }
}
