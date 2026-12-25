package com.example.ui.components

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.ai.Explanation3DScene
import com.example.data.ai.Layer3D
import org.json.JSONArray
import org.json.JSONObject

/**
 * Serializes an [Explanation3DScene] into the safe JSON schema consumed by
 * `assets/scholar3d_engine.html` (`window.Scholar3D.setScene`).
 */
fun serializeScene3DForWebGl(scene: Explanation3DScene): String {
    val root = JSONObject()
    val nodesArr = JSONArray()
    scene.nodes.forEach { n ->
        nodesArr.put(
            JSONObject().apply {
                put("id", n.id)
                put("label", n.label)
                put("x", n.x.toDouble())
                put("y", n.y.toDouble())
                put("z", n.z.toDouble())
                put("radius", n.radius.toDouble())
                put("shape", n.shape.name)
                put("colorRole", n.colorRole)
                put("layer", n.layer.name)
                put("scaleX", n.scaleX.toDouble())
                put("scaleY", n.scaleY.toDouble())
                put("scaleZ", n.scaleZ.toDouble())
                put("opacity", n.opacity.toDouble())
                put("motionType", n.motionType.name)
            }
        )
    }
    val connArr = JSONArray()
    scene.connections.forEach { c ->
        connArr.put(
            JSONObject().apply {
                put("fromId", c.fromId)
                put("toId", c.toId)
                put("label", c.label)
                put("animatedFlow", c.animatedFlow)
                put("bondOrder", c.bondOrder)
                put("style", c.style.name)
            }
        )
    }
    root.put("nodes", nodesArr)
    root.put("connections", connArr)
    return root.toString()
}

/**
 * Serializes the live interactive camera, cutaway, explode, X-Ray, and layer visibility
 * flags into the JSON schema consumed by `window.Scholar3D.setState`.
 */
fun serialize3DStateForWebGl(
    targetYaw: Float? = null,
    targetPitch: Float? = null,
    zoom: Float? = null,
    isPanMode: Boolean,
    autoOrbit: Boolean,
    animateMotion: Boolean,
    cutaway: Float,
    explode: Float,
    xray: Boolean,
    showLabels: Boolean,
    selectedId: String,
    visibleLayers: Set<Layer3D>,
    hiddenNodeIds: Set<String>
): String {
    val obj = JSONObject()
    if (targetYaw != null) obj.put("targetYaw", targetYaw.toDouble())
    if (targetPitch != null) obj.put("targetPitch", targetPitch.toDouble())
    if (zoom != null) obj.put("zoom", zoom.toDouble())
    obj.put("isPanMode", isPanMode)
    obj.put("autoOrbit", autoOrbit)
    obj.put("animateMotion", animateMotion)
    obj.put("cutaway", cutaway.toDouble())
    obj.put("explode", explode.toDouble())
    obj.put("xray", xray)
    obj.put("showLabels", showLabels)
    obj.put("selectedId", selectedId)

    val layersObj = JSONObject()
    Layer3D.entries.forEach { layer ->
        layersObj.put(layer.name, layer in visibleLayers)
    }
    obj.put("visibleLayers", layersObj)

    val hiddenObj = JSONObject()
    hiddenNodeIds.forEach { id -> hiddenObj.put(id, true) }
    obj.put("hiddenNodeIds", hiddenObj)

    return obj.toString()
}

private class Scholar3DJsBridge(
    private val dispatch: (() -> Unit) -> Unit,
    private val onReadyCallback: () -> Unit,
    private val onNodeSelectedCallback: (nodeId: String, focusCamera: Boolean) -> Unit,
    private val onWebGlUnavailableCallback: () -> Unit
) {
    @JavascriptInterface
    fun onReady() {
        dispatch { onReadyCallback() }
    }

    @JavascriptInterface
    fun onNodeSelected(nodeId: String, focus: Boolean) {
        dispatch { onNodeSelectedCallback(nodeId, focus) }
    }

    @JavascriptInterface
    fun onWebGlUnavailable() {
        dispatch { onWebGlUnavailableCallback() }
    }
}

/**
 * Hardware-accelerated offline WebGL 3D scientific viewport backed by
 * `file:///android_asset/scholar3d_engine.html` (zero CDN, zero network calls).
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun WebGL3DViewport(
    scene: Explanation3DScene,
    controller: ThreeDInteractionController,
    onWebGlUnavailable: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestController by rememberUpdatedState(controller)
    val latestUnavailable by rememberUpdatedState(onWebGlUnavailable)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var engineReady by remember(scene) { mutableStateOf(false) }

    val sceneJson = remember(scene) { serializeScene3DForWebGl(scene) }

    // Track explicit camera commands (step change / zoom button / focus / reset) via version counter
    val cameraYaw = controller.targetYaw
    val cameraPitch = controller.targetPitch
    val cameraZoom = controller.zoom
    val cameraCommandVersion = controller.cameraCommandVersion
    val resetCommandVersion = controller.resetCommandVersion

    fun WebView.pushState(includeCamera: Boolean) {
        val stateJson = serialize3DStateForWebGl(
            targetYaw = if (includeCamera) latestController.targetYaw else null,
            targetPitch = if (includeCamera) latestController.targetPitch else null,
            zoom = if (includeCamera) latestController.zoom else null,
            isPanMode = latestController.isPanMode,
            autoOrbit = latestController.autoOrbit,
            animateMotion = latestController.animateMotion,
            cutaway = latestController.crossSectionRatio,
            explode = latestController.explodeRatio,
            xray = latestController.xrayMode,
            showLabels = latestController.showLabels,
            selectedId = latestController.selectedNodeId,
            visibleLayers = latestController.visibleLayers,
            hiddenNodeIds = latestController.hiddenNodeIds
        )
        evaluateJavascript(
            "window.Scholar3D && window.Scholar3D.setState(${JSONObject.quote(stateJson)});",
            null
        )
    }

    LaunchedEffect(engineReady, sceneJson, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!engineReady) return@LaunchedEffect
        wv.evaluateJavascript(
            "window.Scholar3D && window.Scholar3D.setScene(${JSONObject.quote(sceneJson)});",
            null
        )
        wv.pushState(includeCamera = true)
    }

    // Push non-camera visual controls immediately without snapping user's manual orbit
    LaunchedEffect(
        engineReady,
        webViewRef,
        controller.isPanMode,
        controller.autoOrbit,
        controller.animateMotion,
        controller.crossSectionRatio,
        controller.explodeRatio,
        controller.xrayMode,
        controller.showLabels,
        controller.selectedNodeId,
        controller.visibleLayers,
        controller.hiddenNodeIds
    ) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!engineReady) return@LaunchedEffect
        wv.pushState(includeCamera = false)
    }

    // Push explicit camera changes (guided steps, zoom +/-, focus node)
    LaunchedEffect(engineReady, webViewRef, cameraCommandVersion, cameraYaw, cameraPitch, cameraZoom) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!engineReady || cameraCommandVersion == 0) return@LaunchedEffect
        wv.pushState(includeCamera = true)
    }

    LaunchedEffect(engineReady, webViewRef, resetCommandVersion) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!engineReady || resetCommandVersion == 0) return@LaunchedEffect
        wv.evaluateJavascript("window.Scholar3D && window.Scholar3D.resetView();", null)
        wv.pushState(includeCamera = false)
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching { wv.removeJavascriptInterface("Scholar3DBridge") }
                runCatching { wv.stopLoading() }
                runCatching { wv.destroy() }
            }
            webViewRef = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                setBackgroundColor(android.graphics.Color.rgb(7, 17, 30))
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER

                settings.apply {
                    javaScriptEnabled = true
                    javaScriptCanOpenWindowsAutomatically = false
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    @Suppress("DEPRECATION")
                    allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    allowUniversalAccessFromFileURLs = false
                    mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    setSupportZoom(false)
                    builtInZoomControls = false
                    displayZoomControls = false
                    mediaPlaybackRequiresUserGesture = true
                }

                webChromeClient = WebChromeClient()
                val virtualHost = "appassets.androidplatform.net"
                val virtualEntryUrl = "https://$virtualHost/assets/scholar3d_engine.html"
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: android.webkit.WebResourceRequest?
                    ): Boolean {
                        return true // Strictly block all navigation away from the local 3D engine
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: android.webkit.WebResourceRequest?
                    ): android.webkit.WebResourceResponse? {
                        val uri = request?.url ?: return null
                        if (uri.scheme.equals("https", ignoreCase = true) &&
                            uri.host.equals(virtualHost, ignoreCase = true) &&
                            uri.path == "/assets/scholar3d_engine.html"
                        ) {
                            return runCatching {
                                android.webkit.WebResourceResponse(
                                    "text/html",
                                    "utf-8",
                                    context.assets.open("scholar3d_engine.html")
                                )
                            }.getOrNull()
                        }
                        // Block all external network/file subresource requests (zero CDN, zero exfiltration)
                        return android.webkit.WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            java.io.ByteArrayInputStream(ByteArray(0))
                        )
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (!engineReady && view != null) {
                            view.evaluateJavascript(
                                "typeof window.Scholar3D !== 'undefined';"
                            ) { result ->
                                if (result == "true") {
                                    engineReady = true
                                }
                            }
                        }
                    }

                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: android.webkit.RenderProcessGoneDetail?
                    ): Boolean {
                        com.example.core.AppLogger.w("WebGL3DViewport", "3D WebView renderer exited; falling back gracefully")
                        engineReady = false
                        webViewRef = null
                        if (view != null) {
                            runCatching { view.removeJavascriptInterface("Scholar3DBridge") }
                            runCatching { view.destroy() }
                        }
                        post { latestUnavailable() }
                        return true
                    }
                }

                addJavascriptInterface(
                    Scholar3DJsBridge(
                        dispatch = { action -> post(action) },
                        onReadyCallback = { engineReady = true },
                        onNodeSelectedCallback = { nodeId, focus ->
                            latestController.selectNode(nodeId, focusCamera = focus)
                        },
                        onWebGlUnavailableCallback = {
                            latestUnavailable()
                        }
                    ),
                    "Scholar3DBridge"
                )

                // Prevent parent LazyColumn from intercepting vertical orbit drags on the 3D stage
                setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN,
                        MotionEvent.ACTION_MOVE,
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        MotionEvent.ACTION_UP,
                        MotionEvent.ACTION_CANCEL -> {
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    false
                }

                webViewRef = this
                loadUrl(virtualEntryUrl)
            }
        }
    )
}
