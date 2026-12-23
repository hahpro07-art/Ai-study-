package com.example.ui.components

import com.example.core.AppLanguage
import com.example.data.ai.Connection3D
import com.example.data.ai.ConnectionStyle3D
import com.example.data.ai.Explanation3DScene
import com.example.data.ai.Layer3D
import com.example.data.ai.MotionType
import com.example.data.ai.Node3D
import com.example.data.ai.Shape3D
import com.example.ui.components.tutor.BloomTutorDepth
import com.example.ui.components.tutor.buildPedagogyPrompt
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebGL3DSerializerTest {

    private fun sampleScene() = Explanation3DScene(
        sceneTitle = "الميتوكوندريا",
        overview = "مصنع الطاقة في الخلية",
        nodes = listOf(
            Node3D(
                id = "outer_membrane",
                label = "الغشاء الخارجي",
                x = 0f,
                y = 0f,
                z = 0f,
                radius = 0.45f,
                shape = Shape3D.MITOCHONDRION,
                colorRole = "PRIMARY",
                explanation = "يحيط بالعضية",
                fileName = "bio.pdf",
                pageNumber = 12,
                layer = Layer3D.OUTER_SHELL,
                opacity = 0.55f,
                motionType = MotionType.NONE
            ),
            Node3D(
                id = "matrix",
                label = "الحشوة الداخلية",
                x = 0.2f,
                y = 0.1f,
                z = -0.1f,
                radius = 0.22f,
                shape = Shape3D.ATOM_SPHERE,
                colorRole = "ACCENT",
                explanation = "مقر دورة كريبس",
                fileName = "bio.pdf",
                pageNumber = 13,
                layer = Layer3D.INTERNAL,
                motionType = MotionType.ORBIT
            )
        ),
        connections = listOf(
            Connection3D(
                fromId = "outer_membrane",
                toId = "matrix",
                label = "نقل الإلكترونات",
                animatedFlow = true,
                bondOrder = 2,
                style = ConnectionStyle3D.FLOW
            )
        ),
        guidedSteps = emptyList()
    )

    @Test
    fun serializeScene3DForWebGl_includesNodesArabicLabelsAndConnections() {
        val json = serializeScene3DForWebGl(sampleScene())
        val root = JSONObject(json)

        val nodes = root.getJSONArray("nodes")
        assertEquals(2, nodes.length())
        val first = nodes.getJSONObject(0)
        assertEquals("outer_membrane", first.getString("id"))
        assertEquals("الغشاء الخارجي", first.getString("label"))
        assertEquals("MITOCHONDRION", first.getString("shape"))
        assertEquals("OUTER_SHELL", first.getString("layer"))

        val conns = root.getJSONArray("connections")
        assertEquals(1, conns.length())
        assertEquals(2, conns.getJSONObject(0).getInt("bondOrder"))
        assertTrue(conns.getJSONObject(0).getBoolean("animatedFlow"))
    }

    @Test
    fun serialize3DStateForWebGl_encodesExplodeXrayAutoOrbitAndLayers() {
        val json = serialize3DStateForWebGl(
            targetYaw = -30f,
            targetPitch = 15f,
            zoom = 1.4f,
            isPanMode = false,
            autoOrbit = true,
            animateMotion = true,
            cutaway = 0.5f,
            explode = 0.75f,
            xray = true,
            showLabels = true,
            selectedId = "matrix",
            visibleLayers = setOf(Layer3D.INTERNAL, Layer3D.PATHWAY_FIELD),
            hiddenNodeIds = setOf("outer_membrane")
        )
        val obj = JSONObject(json)
        assertTrue(obj.getBoolean("autoOrbit"))
        assertTrue(obj.getBoolean("xray"))
        assertEquals(0.75, obj.getDouble("explode"), 0.001)
        assertEquals(0.5, obj.getDouble("cutaway"), 0.001)
        assertEquals("matrix", obj.getString("selectedId"))
        assertFalse(obj.getJSONObject("visibleLayers").getBoolean("OUTER_SHELL"))
        assertTrue(obj.getJSONObject("visibleLayers").getBoolean("INTERNAL"))
        assertTrue(obj.getJSONObject("hiddenNodeIds").getBoolean("outer_membrane"))
    }

    @Test
    fun controller_resetView_clearsExplodeXrayAutoOrbitAndIncrementsResetVersion() {
        val controller = ThreeDInteractionController(sampleScene())
        controller.explodeRatio = 0.8f
        controller.xrayMode = true
        controller.autoOrbit = true
        controller.adjustZoom(0.4f)
        assertEquals(1, controller.cameraCommandVersion)

        controller.resetView()
        assertEquals(0f, controller.explodeRatio, 0.0001f)
        assertFalse(controller.xrayMode)
        assertFalse(controller.autoOrbit)
        assertEquals(1.0f, controller.zoom, 0.0001f)
        assertEquals(1, controller.resetCommandVersion)
    }

    @Test
    fun buildPedagogyPrompt_appendsBloomDepthAndSocraticDirective() {
        val arPrompt = buildPedagogyPrompt(
            baseAction = "اشرح الميتوكوندريا",
            depth = BloomTutorDepth.ANALYZE,
            socraticMode = true,
            language = AppLanguage.AR
        )
        assertTrue(arPrompt.contains("التحليل"))
        assertTrue(arPrompt.contains("السقراطي"))

        val enPrompt = buildPedagogyPrompt(
            baseAction = "Explain mitochondria",
            depth = BloomTutorDepth.APPLY,
            socraticMode = false,
            language = AppLanguage.EN
        )
        assertTrue(enPrompt.contains("Apply"))
        assertFalse(enPrompt.contains("Socratic Mode ON"))
    }
}
