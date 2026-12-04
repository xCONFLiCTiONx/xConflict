package com.xconflict.game.render

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.xconflict.game.model.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

class SpaceGLRenderer(
    private val stateProvider: () -> GameState
) : GLSurfaceView.Renderer {

    @Volatile var cameraYaw: Float = 0.55f
    @Volatile var cameraPitch: Float = 0.34f
    @Volatile var cameraDist: Float = 13.5f

    private var width = 1
    private var height = 1
    private var startTimeNs = System.nanoTime()
    private var lastFrameNs = System.nanoTime()

    // Shader programs
    private var bgProgram = 0
    private var litProgram = 0
    private var lineProgram = 0

    // Geometry
    private lateinit var quadBuffer: FloatBuffer
    private lateinit var asteroidMesh: MeshData
    private lateinit var sphereMesh: MeshData
    private lateinit var combatShipMesh: MeshData
    private lateinit var miningShipMesh: MeshData
    private lateinit var ringMesh: MeshData
    private lateinit var spireMesh: MeshData
    private lateinit var circleBuffer: FloatBuffer
    private var circleVertexCount = 0
    private lateinit var beamBuffer: FloatBuffer

    // Matrices
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    fun resetCamera() {
        cameraYaw = 0.55f
        cameraPitch = 0.34f
        cameraDist = 13.5f
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.04f, 0.045f, 0.06f, 1f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        bgProgram = createProgram(BG_VERT, BG_FRAG)
        litProgram = createProgram(LIT_VERT, LIT_FRAG)
        lineProgram = createProgram(LINE_VERT, LINE_FRAG)

        val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        quadBuffer = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(quad); position(0)
        }
        beamBuffer = ByteBuffer.allocateDirect(6 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

        asteroidMesh = MeshFactory.createAsteroidMesh()
        sphereMesh = MeshFactory.createSphereMesh()
        combatShipMesh = MeshFactory.createCombatShipMesh()
        miningShipMesh = MeshFactory.createMiningShipMesh()
        ringMesh = MeshFactory.createRingMesh()
        spireMesh = MeshFactory.createSpireMesh()
        val (cb, cv) = MeshFactory.createCircleLineBuffer()
        circleBuffer = cb
        circleVertexCount = cv
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        GLES30.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.toFloat()
        Matrix.perspectiveM(projMatrix, 0, 52f, aspect, 0.4f, 260f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val state = stateProvider()

        // Battery-friendly FPS governor
        val effectiveFps = when {
            state.settings.batterySaver && (state.flightMode == FlightMode.DOCKED || state.activeOverlay != ActiveOverlay.NONE) -> 12
            else -> state.settings.targetFps.coerceIn(20, 60)
        }
        val targetFrameNs = 1_000_000_000L / effectiveFps
        val nowNs = System.nanoTime()
        val elapsedNs = nowNs - lastFrameNs
        if (elapsedNs < targetFrameNs) {
            val sleepMs = (targetFrameNs - elapsedNs) / 1_000_000L
            if (sleepMs > 1L) {
                try { Thread.sleep(sleepMs) } catch (_: InterruptedException) {}
            }
        }
        lastFrameNs = System.nanoTime()
        val timeSec = (lastFrameNs - startTimeNs) / 1_000_000_000f

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val sys = state.currentSystem
        val warpAmt = if (state.flightMode == FlightMode.WARPING) 1f else 0f

        // 1. Procedural Deep-Space Nebula + Starfield Skybox
        drawBackground(timeSec, sys.nebulaR, sys.nebulaG, sys.nebulaB, warpAmt)

        // Setup 3D Orbital Camera around player's ship
        val camYaw = if (state.flightMode == FlightMode.DOCKED) timeSec * 0.14f else cameraYaw
        val camPitch = cameraPitch.coerceIn(-1.1f, 1.25f)
        val camDist = cameraDist.coerceIn(5.5f, 38f)

        val focusX = state.shipX
        val focusY = state.shipY
        val focusZ = state.shipZ
        val eyeX = focusX + camDist * cos(camPitch) * sin(camYaw)
        val eyeY = focusY + camDist * sin(camPitch)
        val eyeZ = focusZ + camDist * cos(camPitch) * cos(camYaw)

        Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, focusX, focusY, focusZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)

        // 2. Distant Planet & Sun Backdrop (gives depth & scale)
        drawLitMesh(
            mesh = sphereMesh,
            x = focusX - 42f, y = focusY + 18f, z = focusZ - 75f,
            scaleX = 16f, scaleY = 16f, scaleZ = 16f,
            rotY = timeSec * 0.03f,
            r = 0.25f + sys.nebulaR * 0.6f, g = 0.24f + sys.nebulaG * 0.6f, b = 0.30f + sys.nebulaB * 0.6f,
            emissive = 0.08f, rim = 0.85f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
        )
        // Planet orbital ring
        drawLitMesh(
            mesh = ringMesh,
            x = focusX - 42f, y = focusY + 18f, z = focusZ - 75f,
            scaleX = 24f, scaleY = 0.4f, scaleZ = 24f,
            rotY = timeSec * 0.04f, rotX = 0.38f,
            r = 0.95f, g = 0.56f, b = 0.22f,
            emissive = 0.22f, rim = 0.4f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
        )

        // 3. Tactical Ecliptic Ring around Player Ship
        if (state.flightMode != FlightMode.DOCKED && state.flightMode != FlightMode.WARPING) {
            drawCircleRing(focusX, focusY - 0.5f, focusZ, 6.0f, 0.95f, 0.50f, 0.12f, 0.22f, 1.5f)
            drawCircleRing(focusX, focusY - 0.5f, focusZ, 12.0f, 0.45f, 0.50f, 0.58f, 0.14f, 1.0f)
        }

        // 4. Player Ship
        val isMiner = state.activeShip.hullShapeId == 1 || state.activeShip.hullShapeId == 2 || state.activeShip.hullShapeId == 7
        val shipMesh = if (isMiner) miningShipMesh else combatShipMesh
        val shipScale = when (state.activeShip.hullShapeId) {
            5 -> 1.65f
            4, 2 -> 1.35f
            7 -> 1.45f
            else -> 1.05f
        }
        drawLitMesh(
            mesh = shipMesh,
            x = state.shipX, y = state.shipY, z = state.shipZ,
            scaleX = shipScale, scaleY = shipScale, scaleZ = shipScale,
            rotY = state.shipYaw,
            r = if (isMiner) 0.88f else 0.78f,
            g = if (isMiner) 0.54f else 0.80f,
            b = if (isMiner) 0.18f else 0.86f,
            emissive = 0.14f, rim = 0.65f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
        )

        // Orbiting combat drones if deployed
        if (state.dronesDeployed && state.activeShip.droneBandwidth > 0 && state.flightMode != FlightMode.WARPING) {
            for (d in 0 until state.activeShip.droneBandwidth) {
                val a = timeSec * 1.8f + d * (2f * PI.toFloat() / state.activeShip.droneBandwidth)
                drawLitMesh(
                    mesh = spireMesh,
                    x = state.shipX + cos(a) * 2.4f,
                    y = state.shipY + 0.5f + sin(a * 2f) * 0.2f,
                    z = state.shipZ + sin(a) * 2.4f,
                    scaleX = 0.22f, scaleY = 0.18f, scaleZ = 0.22f,
                    rotY = -a,
                    r = 0.22f, g = 0.85f, b = 0.96f,
                    emissive = 0.55f, rim = 0.5f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                )
            }
        }

        // 5. Space Entities (Asteroids, Rats, Moons, Stations, Stargates, Stashes, Sov Beacons)
        if (state.flightMode != FlightMode.WARPING) {
            for (e in state.entities) {
                val isSelected = e.id == state.selectedEntityId
                val isLocked = e.id in state.lockedEntityIds
                when (e.type) {
                    EntityType.ASTEROID -> {
                        val ore = e.oreType ?: OreType.FELDSPAR
                        drawLitMesh(
                            mesh = asteroidMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius, scaleY = e.radius * 0.88f, scaleZ = e.radius,
                            rotY = timeSec * 0.12f + e.seed, rotX = e.seed * 0.3f,
                            r = ore.colorR * 0.78f, g = ore.colorG * 0.78f, b = ore.colorB * 0.78f,
                            emissive = 0.14f, rim = 0.55f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.PIRATE_RAT -> {
                        val yaw = atan2(state.shipX - e.x, state.shipZ - e.z)
                        drawLitMesh(
                            mesh = combatShipMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius, scaleY = e.radius, scaleZ = e.radius,
                            rotY = yaw,
                            r = 0.90f, g = 0.20f, b = 0.22f,
                            emissive = 0.22f, rim = 0.70f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.WRECK -> {
                        drawLitMesh(
                            mesh = spireMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = 0.55f, scaleY = 0.35f, scaleZ = 0.55f,
                            rotY = timeSec * 0.4f, rotX = 0.6f,
                            r = 0.62f, g = 0.64f, b = 0.68f,
                            emissive = 0.20f, rim = 0.5f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.STASH -> {
                        drawLitMesh(
                            mesh = spireMesh,
                            x = e.x, y = e.y + sin(timeSec * 2f) * 0.18f, z = e.z,
                            scaleX = 0.85f, scaleY = 0.95f, scaleZ = 0.85f,
                            rotY = timeSec * 0.9f,
                            r = 0.25f, g = 0.86f, b = 0.96f,
                            emissive = 0.45f, rim = 0.9f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.MOON_NODE -> {
                        drawLitMesh(
                            mesh = sphereMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius, scaleY = e.radius, scaleZ = e.radius,
                            rotY = timeSec * 0.08f,
                            r = 0.72f, g = 0.66f, b = 0.58f,
                            emissive = 0.12f, rim = 0.75f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                        drawLitMesh(
                            mesh = ringMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius * 1.45f, scaleY = 0.35f, scaleZ = e.radius * 1.45f,
                            rotY = -timeSec * 0.25f, rotX = 0.3f,
                            r = 0.95f, g = 0.50f, b = 0.12f,
                            emissive = 0.40f, rim = 0.6f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.SOV_BEACON -> {
                        val owned = e.crackProgress >= 0.99f
                        drawLitMesh(
                            mesh = spireMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = 1.6f, scaleY = 2.6f, scaleZ = 1.6f,
                            rotY = timeSec * 0.35f,
                            r = if (owned) 0.95f else 0.92f,
                            g = if (owned) 0.52f else 0.24f,
                            b = if (owned) 0.14f else 0.78f,
                            emissive = 0.45f, rim = 0.9f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                        drawLitMesh(
                            mesh = ringMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = 3.2f, scaleY = 0.5f, scaleZ = 3.2f,
                            rotY = -timeSec * 0.5f,
                            r = 0.98f, g = 0.68f, b = 0.25f,
                            emissive = 0.5f, rim = 0.6f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.STATION, EntityType.STARGATE -> {
                        drawLitMesh(
                            mesh = ringMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius, scaleY = e.radius * 0.5f, scaleZ = e.radius,
                            rotY = timeSec * 0.2f,
                            rotX = if (e.type == EntityType.STARGATE) 1.57f else 0.15f,
                            r = if (e.type == EntityType.STARGATE) 0.25f else 0.75f,
                            g = if (e.type == EntityType.STARGATE) 0.76f else 0.76f,
                            b = if (e.type == EntityType.STARGATE) 0.96f else 0.80f,
                            emissive = 0.35f, rim = 0.8f, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                }

                // Target selection / lock reticle ring
                if (isSelected || isLocked) {
                    val rr = if (e.type == EntityType.PIRATE_RAT) 0.95f else 0.96f
                    val gg = if (e.type == EntityType.PIRATE_RAT) 0.25f else 0.58f
                    val bb = if (e.type == EntityType.PIRATE_RAT) 0.25f else 0.15f
                    drawCircleRing(e.x, e.y, e.z, e.radius * 1.45f, rr, gg, bb, if (isLocked) 0.95f else 0.55f, if (isLocked) 3.0f else 1.8f)
                }
            }

            // 6. Active Mining & Weapon Beams
            for (b in state.beams) {
                drawBeam(b.fromX, b.fromY, b.fromZ, b.toX, b.toY, b.toZ, b.r, b.g, b.b, if (b.isMining) 0.92f else 0.98f, b.width * 2.2f)
            }

            // 7. Explosions
            for (ex in state.explosions) {
                val p = (ex.age / ex.maxAge).coerceIn(0f, 1f)
                val rad = ex.radius * (0.4f + p * 1.8f)
                drawCircleRing(ex.x, ex.y, ex.z, rad, ex.r, ex.g, ex.b, 1f - p, 4.0f)
            }

            // 8. Expanding System Scanner Pulse Wave
            if (state.scanWaveProgress >= 0f) {
                val r = 2f + state.scanWaveProgress * 32f
                drawCircleRing(state.shipX, state.shipY, state.shipZ, r, 0.22f, 0.84f, 0.98f, 1f - state.scanWaveProgress, 3.5f)
            }
        }
    }

    private fun drawBackground(timeSec: Float, nr: Float, ng: Float, nb: Float, warpAmt: Float) {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glUseProgram(bgProgram)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bgProgram, "uTime"), timeSec)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(bgProgram, "uRes"), width.toFloat(), height.toFloat())
        GLES30.glUniform3f(GLES30.glGetUniformLocation(bgProgram, "uNebula"), nr, ng, nb)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bgProgram, "uWarp"), warpAmt)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(bgProgram, "uCam"), cameraYaw, cameraPitch)

        val posLoc = GLES30.glGetAttribLocation(bgProgram, "aPos")
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 2, GLES30.GL_FLOAT, false, 0, quadBuffer)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(posLoc)
    }

    private fun drawLitMesh(
        mesh: MeshData,
        x: Float, y: Float, z: Float,
        scaleX: Float, scaleY: Float, scaleZ: Float,
        rotY: Float = 0f, rotX: Float = 0f,
        r: Float, g: Float, b: Float,
        emissive: Float, rim: Float,
        eyeX: Float, eyeY: Float, eyeZ: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (rotY != 0f) Matrix.rotateM(modelMatrix, 0, Math.toDegrees(rotY.toDouble()).toFloat(), 0f, 1f, 0f)
        if (rotX != 0f) Matrix.rotateM(modelMatrix, 0, Math.toDegrees(rotX.toDouble()).toFloat(), 1f, 0f, 0f)
        Matrix.scaleM(modelMatrix, 0, scaleX, scaleY, scaleZ)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUseProgram(litProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(litProgram, "uMvp"), 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(litProgram, "uModel"), 1, false, modelMatrix, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uColor"), r, g, b)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uEmissive"), emissive)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uRim"), rim)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uEye"), eyeX, eyeY, eyeZ)

        val posLoc = GLES30.glGetAttribLocation(litProgram, "aPos")
        val normLoc = GLES30.glGetAttribLocation(litProgram, "aNorm")
        mesh.buffer.position(0)
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 3, GLES30.GL_FLOAT, false, 24, mesh.buffer)
        mesh.buffer.position(3)
        GLES30.glEnableVertexAttribArray(normLoc)
        GLES30.glVertexAttribPointer(normLoc, 3, GLES30.GL_FLOAT, false, 24, mesh.buffer)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, mesh.vertexCount)

        GLES30.glDisableVertexAttribArray(posLoc)
        GLES30.glDisableVertexAttribArray(normLoc)
    }

    private fun drawCircleRing(x: Float, y: Float, z: Float, radius: Float, r: Float, g: Float, b: Float, a: Float, widthPx: Float) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.scaleM(modelMatrix, 0, radius, 1f, radius)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUseProgram(lineProgram)
        GLES30.glLineWidth(widthPx)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(lineProgram, "uMvp"), 1, false, mvpMatrix, 0)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(lineProgram, "uColor"), r, g, b, a)

        val posLoc = GLES30.glGetAttribLocation(lineProgram, "aPos")
        circleBuffer.position(0)
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 3, GLES30.GL_FLOAT, false, 0, circleBuffer)
        GLES30.glDrawArrays(GLES30.GL_LINE_LOOP, 0, circleVertexCount)
        GLES30.glDisableVertexAttribArray(posLoc)
    }

    private fun drawBeam(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, r: Float, g: Float, b: Float, a: Float, widthPx: Float) {
        beamBuffer.position(0)
        beamBuffer.put(x0); beamBuffer.put(y0); beamBuffer.put(z0)
        beamBuffer.put(x1); beamBuffer.put(y1); beamBuffer.put(z1)
        beamBuffer.position(0)

        GLES30.glUseProgram(lineProgram)
        GLES30.glLineWidth(widthPx)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(lineProgram, "uMvp"), 1, false, vpMatrix, 0)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(lineProgram, "uColor"), r, g, b, a)

        val posLoc = GLES30.glGetAttribLocation(lineProgram, "aPos")
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 3, GLES30.GL_FLOAT, false, 0, beamBuffer)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, 2)
        GLES30.glDisableVertexAttribArray(posLoc)
    }

    private fun createProgram(vs: String, fs: String): Int {
        val v = compileShader(GLES30.GL_VERTEX_SHADER, vs)
        val f = compileShader(GLES30.GL_FRAGMENT_SHADER, fs)
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, v)
        GLES30.glAttachShader(p, f)
        GLES30.glLinkProgram(p)
        return p
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        return s
    }

    companion object {
        private const val BG_VERT = """#version 300 es
            in vec2 aPos;
            out vec2 vUv;
            void main() {
                vUv = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos, 0.999, 1.0);
            }
        """

        private const val BG_FRAG = """#version 300 es
            precision mediump float;
            in vec2 vUv;
            uniform float uTime;
            uniform vec2 uRes;
            uniform vec3 uNebula;
            uniform float uWarp;
            uniform vec2 uCam;
            out vec4 fragColor;

            float hash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
            }

            void main() {
                vec2 uv = (vUv - 0.5) * vec2(uRes.x / max(uRes.y, 1.0), 1.0);
                vec2 p = uv + vec2(uCam.x * 0.15, -uCam.y * 0.12);

                // Smooth deep-space nebula clouds (low ALU for great battery life)
                float n1 = sin(p.x * 2.8 + uTime * 0.04) * cos(p.y * 2.4 - uTime * 0.03);
                float n2 = sin((p.x + p.y) * 4.5 - uTime * 0.05) * 0.5;
                float cloud = smoothstep(-0.35, 0.95, n1 * 0.6 + n2 * 0.4 + 0.25);
                vec3 col = vec3(0.035, 0.038, 0.052) + uNebula * cloud * 0.72;

                // Subtle distant warm sun glow
                float sun = exp(-length(p - vec2(0.55, 0.24)) * 3.8);
                col += vec3(0.95, 0.56, 0.22) * sun * 0.48;

                // Crisp parallax starfield
                vec2 grid = floor((p + 4.0) * 52.0);
                vec2 f = fract((p + 4.0) * 52.0) - 0.5;
                float h = hash(grid);
                if (h > 0.962) {
                    float d = length(f);
                    float twinkle = 0.75 + 0.25 * sin(uTime * 2.4 + h * 90.0);
                    float star = smoothstep(0.16, 0.01, d) * twinkle;
                    col += mix(vec3(0.85, 0.90, 1.0), vec3(1.0, 0.78, 0.52), fract(h * 19.0)) * star;
                }

                // Warp tunnel star-streaks
                if (uWarp > 0.1) {
                    float ang = atan(uv.y, uv.x);
                    float rad = length(uv);
                    float streak = pow(max(0.0, sin(ang * 24.0 + sin(ang * 7.0) * 3.0)), 6.0);
                    float ring = smoothstep(0.08, 0.65, rad) * (0.55 + 0.45 * sin(rad * 22.0 - uTime * 18.0));
                    col += vec3(0.35, 0.78, 1.0) * streak * ring * 0.85;
                }

                fragColor = vec4(col, 1.0);
            }
        """

        private const val LIT_VERT = """#version 300 es
            in vec3 aPos;
            in vec3 aNorm;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            out vec3 vNorm;
            out vec3 vWorldPos;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vNorm = normalize(mat3(uModel) * aNorm);
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val LIT_FRAG = """#version 300 es
            precision mediump float;
            in vec3 vNorm;
            in vec3 vWorldPos;
            uniform vec3 uColor;
            uniform float uEmissive;
            uniform float uRim;
            uniform vec3 uEye;
            out vec4 fragColor;

            void main() {
                vec3 N = normalize(vNorm);
                vec3 L = normalize(vec3(0.65, 0.55, 0.45));
                vec3 V = normalize(uEye - vWorldPos);
                float diff = max(dot(N, L), 0.0);
                float backFill = max(dot(N, -L), 0.0) * 0.18;
                float fresnel = pow(1.0 - max(dot(N, V), 0.0), 2.8) * uRim;

                vec3 lit = uColor * (0.24 + diff * 0.85 + backFill + uEmissive);
                lit += mix(uColor, vec3(1.0, 0.68, 0.30), 0.45) * fresnel * 0.65;
                fragColor = vec4(lit, 1.0);
            }
        """

        private const val LINE_VERT = """#version 300 es
            in vec3 aPos;
            uniform mat4 uMvp;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val LINE_FRAG = """#version 300 es
            precision mediump float;
            uniform vec4 uColor;
            out vec4 fragColor;
            void main() {
                fragColor = uColor;
            }
        """
    }
}
