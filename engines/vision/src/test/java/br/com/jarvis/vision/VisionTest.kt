package br.com.jarvis.vision

import org.junit.Assert.*
import org.junit.Test

class VisionTest {
    @Test fun overlappingCaptionsMoveOrHideWithinUsableArea() {
        val first = placeCaption(290f, 20f, 100f, 30f, 4f, 50f, 300f, 150f, emptyList())!!
        assertEquals(CaptionSlot(200f, 50f, 100f), first)
        val next = placeCaption(290f, 20f, 100f, 30f, 4f, 50f, 300f, 150f, listOf(first))!!
        assertTrue(next.top >= first.top + 30)
        assertNull(placeCaption(290f, 20f, 100f, 30f, 4f, 50f, 300f, 90f, listOf(first)))
    }

    @Test fun normalFiltersAndSurveyRestoresEverything() {
        val engine = VisionEngine()
        engine.open()
        val bottle = project("garrafa", .1f, .2f, .3f, .6f, false, .87f)
        val boxes = listOf(bottle, bottle.copy(label = "pessoa"), bottle.copy(label = "rosto", confidence = null))
        assertTrue(visible(boxes, engine.controls.value).isEmpty())
        engine.search("garrafa")
        assertEquals(listOf(bottle), visible(boxes, engine.controls.value))
        engine.mode(true)
        assertEquals(boxes, visible(boxes, engine.controls.value))
        engine.analyze(false)
        assertTrue(visible(boxes, engine.controls.value).isEmpty())
        engine.mode(false)
        assertEquals(listOf(bottle), visible(boxes, engine.controls.value))
        engine.close()
        assertNull(engine.controls.value.search)
    }

    @Test fun projectionMirrorsOnlyHorizontalAxisAndClipsEdges() {
        val rear = project("celular", -.1f, .3f, .25f, 1.1f, false, .92f)
        val front = project("celular", -.1f, .3f, .25f, 1.1f, true, .92f)
        assertEquals(0, rear.position)
        assertEquals(2, front.position)
        assertEquals(rear.copy(x = .75f, right = 1f), front)
        assertEquals(1f, front.bottom, .001f)
        assertEquals(1, front.copy(x = .4f, right = .6f).position)
    }

    @Test fun historyExpiresAndCountsNeverIncludeFaces() {
        val labels = List(25) { "item$it" }
        val box = project(labels[0], 0f, 0f, .2f, .3f, false, .81f)
        val boxes = listOf(box, box.copy(label = labels[15]), box.copy(label = labels[24]),
            box.copy(label = "rosto", confidence = null), box.copy(label = labels[1]))
        assertEquals(Totals(1, 2, 1), totals(boxes, labels))
        val history = RecentLabels()
        assertEquals(listOf(labels[1], labels[24], labels[15]), history.update(boxes, 0))
        history.update(listOf(box, box), 1000)
        assertEquals(listOf(box.label), history.update(emptyList(), 15000))
        assertTrue(history.update(emptyList(), 16000).isEmpty())
    }

    @Test fun categoryLookupIsRestrictedToModelLabels() {
        val labels = listOf("ônibus", "celular", "notebook", "objeto")
        assertEquals("ônibus", resolveLabel("ONIBUS", labels))
        assertEquals("notebook", resolveLabel("computador", labels))
        assertNull(resolveLabel("objeto", labels))
        assertNull(resolveLabel("chave", labels))
    }

    @Test fun matchesOnlyOnceWithinSameCategoryAndExpires() {
        val tracker = ObjectTrackingEngine()
        val box = Box("garrafa", .1f, .1f, .4f, .4f)
        val id = tracker.track(listOf(box)).single().id
        val next = tracker.track(listOf(box.copy(x = .12f), box, box.copy(label = "pessoa")))
        assertEquals(id, next.first().id)
        assertEquals(3, next.map { it.id }.distinct().size)
        tracker.track(emptyList())
        assertNotEquals(id, tracker.track(listOf(box)).single().id)
    }

    @Test fun slowsDownAndScalesFrames() {
        val monitor = VisionPerformanceMonitor()
        assertTrue(monitor.accept(0, false))
        assertFalse(monitor.accept(100, false))
        monitor.finish(240)
        assertEquals(480, monitor.width(false))
        assertFalse(monitor.accept(250, false))
        assertFalse(monitor.accept(400, true))
        assertTrue(monitor.accept(500, true))
        assertEquals(2f, monitor.fps, .01f)
        monitor.finish(550)
        assertEquals(640, monitor.width(false))
    }

    @Test fun clearsStateAndDisablesFrontTorch() {
        val engine = VisionEngine()
        assertNull(engine.counts())
        engine.open()
        engine.torch(true)
        assertTrue(engine.controls.value.torch)
        engine.switchCamera()
        engine.torch(true)
        assertFalse(engine.controls.value.torch)
        engine.analyze(false)
        assertFalse(engine.controls.value.analyzing)
        engine.close()
        assertEquals(Controls(), engine.controls.value)
    }
}
