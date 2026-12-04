package com.xconflict.game.render

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import com.xconflict.game.model.GameState

@SuppressLint("ViewConstructor")
class SpaceSurfaceView(
    context: Context,
    stateProvider: () -> GameState
) : GLSurfaceView(context) {

    val spaceRenderer = SpaceGLRenderer(stateProvider)

    private var prevX = 0f
    private var prevY = 0f
    private var isScaling = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                isScaling = true
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                spaceRenderer.cameraDist = (spaceRenderer.cameraDist / detector.scaleFactor).coerceIn(5.5f, 38f)
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                isScaling = false
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                spaceRenderer.resetCamera()
                return true
            }
        }
    )

    init {
        setEGLContextClientVersion(3)
        setRenderer(spaceRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                prevX = event.x
                prevY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isScaling && event.pointerCount == 1) {
                    val dx = event.x - prevX
                    val dy = event.y - prevY
                    spaceRenderer.cameraYaw -= dx * 0.0065f
                    spaceRenderer.cameraPitch = (spaceRenderer.cameraPitch + dy * 0.0055f).coerceIn(-1.1f, 1.25f)
                    prevX = event.x
                    prevY = event.y
                }
            }
        }
        return true
    }
}
