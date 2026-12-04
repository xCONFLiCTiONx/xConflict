package com.xconflict.game.render

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import com.xconflict.game.model.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

data class ProjectedEntity(
    val id: String,
    val screenX: Float,
    val screenY: Float,
    val inFront: Boolean,
    val distWorld: Float
)

class SpaceGLRenderer(
    private val stateProvider: () -> GameState
) : GLSurfaceView.Renderer {

    @Volatile var targetYaw: Float = 0.72f
    @Volatile var targetPitch: Float = 0.22f
    @Volatile var targetDist: Float = 9.5f

    private var cameraYaw: Float = 0.72f
    private var cameraPitch: Float = 0.22f
    private var cameraDist: Float = 9.5f

    @Volatile var projectedEntities: List<ProjectedEntity> = emptyList()
    @Volatile var viewportWidth: Int = 1
    @Volatile var viewportHeight: Int = 1

    private var width = 1
    private var height = 1
    private var currentFov = 52f
    private var startTimeNs = System.nanoTime()
    private var lastFrameNs = System.nanoTime()

    // Render-side ship pose smoothing to eliminate scheduler/VSync phase beat
    private var renderShipX = 0f
    private var renderShipY = 0f
    private var renderShipZ = 0f
    private var renderShipYaw = 0f
    private var renderShipInitialized = false
    private var lastRenderedSiteId: String? = null
    private var lastRenderedSystemId: String? = null

    // Shader programs
    private var bgProgram = 0
    private var pbrProgram = 0
    private var fxProgram = 0
    private var beamProgram = 0
    private var lineProgram = 0

    // Geometry
    private lateinit var quadBuffer: FloatBuffer
    private lateinit var beamQuadBuffer: FloatBuffer
    private lateinit var citadelMesh: MeshData
    private lateinit var stargateMesh: MeshData
    private lateinit var pirateFrigateMesh: MeshData
    private lateinit var pirateCruiserMesh: MeshData
    private lateinit var pirateDreadMesh: MeshData
    private val shipMeshes = mutableMapOf<Int, MeshData>()
    private lateinit var asteroidMeshes: List<MeshData>
    private lateinit var sphereMesh: MeshData
    private lateinit var flatRingMesh: MeshData
    private lateinit var sovHubMesh: MeshData
    private lateinit var stashVaultMesh: MeshData
    private lateinit var wreckMesh: MeshData
    private lateinit var sentryMesh: MeshData
    private lateinit var droneMesh: MeshData
    private lateinit var thrusterMesh: MeshData
    private lateinit var portalDiscMesh: MeshData
    private lateinit var circleBuffer: FloatBuffer
    private var circleVertexCount = 0
    private lateinit var dustBuffer: FloatBuffer
    private var dustVertexCount = 0

    // Matrices
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    fun resetCamera() {
        targetYaw = 0.72f
        targetPitch = 0.22f
        targetDist = 9.5f
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.02f, 0.025f, 0.04f, 1f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        bgProgram = createProgram("BG", BG_VERT, BG_FRAG)
        pbrProgram = createProgram("PBR", PBR_VERT, PBR_FRAG)
        fxProgram = createProgram("FX", FX_VERT, FX_FRAG)
        beamProgram = createProgram("BEAM", BEAM_VERT, BEAM_FRAG)
        lineProgram = createProgram("LINE", LINE_VERT, LINE_FRAG)

        val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        quadBuffer = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(quad); position(0)
        }
        // 4 vertices * 5 floats (x,y,z, u,v) for billboarded beam quad
        beamQuadBuffer = ByteBuffer.allocateDirect(4 * 5 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

        citadelMesh = MeshFactory.createCitadelMesh()
        stargateMesh = MeshFactory.createStargateMesh()
        for (id in 0..7) {
            shipMeshes[id] = MeshFactory.createShipMesh(id)
        }
        pirateFrigateMesh = MeshFactory.createPirateShipMesh(3)
        pirateCruiserMesh = MeshFactory.createPirateShipMesh(4)
        pirateDreadMesh = MeshFactory.createPirateShipMesh(5)
        asteroidMeshes = listOf(
            MeshFactory.createAsteroidVariant(0),
            MeshFactory.createAsteroidVariant(1),
            MeshFactory.createAsteroidVariant(2)
        )
        sphereMesh = MeshFactory.createSmoothSphereMesh()
        flatRingMesh = MeshFactory.createFlatRingDiskMesh()
        sovHubMesh = MeshFactory.createSovHubMesh()
        stashVaultMesh = MeshFactory.createStashVaultMesh()
        wreckMesh = MeshFactory.createWreckMesh()
        sentryMesh = MeshFactory.createSentryTurretMesh()
        droneMesh = MeshFactory.createDroneMesh()
        thrusterMesh = MeshFactory.createThrusterConeMesh()
        portalDiscMesh = MeshFactory.createPortalDiscMesh()

        val (cb, cv) = MeshFactory.createCircleLineBuffer()
        circleBuffer = cb
        circleVertexCount = cv

        val (db, dv) = MeshFactory.createSpaceDustPoints()
        dustBuffer = db
        dustVertexCount = dv
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        viewportWidth = width
        viewportHeight = height
        GLES30.glViewport(0, 0, width, height)
        updateProjection(52f)
    }

    private fun updateProjection(fovDeg: Float) {
        currentFov = fovDeg
        val aspect = width.toFloat() / height.toFloat()
        Matrix.perspectiveM(projMatrix, 0, fovDeg, aspect, 0.35f, 360f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val state = stateProvider()

        // Battery-friendly FPS governor (only sleep when explicitly capped below 55 FPS; let native VSync pace 60 FPS)
        val effectiveFps = when {
            state.settings.batterySaver && state.flightMode == FlightMode.DOCKED -> 18
            state.settings.batterySaver && state.activeOverlay != ActiveOverlay.NONE -> 20
            else -> state.settings.targetFps.coerceIn(24, 60)
        }
        if (effectiveFps < 55) {
            val targetFrameNs = 1_000_000_000L / effectiveFps
            val nowNs = System.nanoTime()
            val elapsedNs = nowNs - lastFrameNs
            if (elapsedNs < targetFrameNs) {
                val sleepMs = (targetFrameNs - elapsedNs) / 1_000_000L
                if (sleepMs > 1L) {
                    try { Thread.sleep(sleepMs) } catch (_: InterruptedException) {}
                }
            }
        }
        val frameDt = ((System.nanoTime() - lastFrameNs) / 1_000_000_000f).coerceIn(0.004f, 0.08f)
        lastFrameNs = System.nanoTime()
        val timeSec = (lastFrameNs - startTimeNs) / 1_000_000_000f

        // Micro-smooth ship kinematics across VSync vs simulation phase
        val shouldSnapShip = !renderShipInitialized ||
            state.currentSiteId != lastRenderedSiteId ||
            state.currentSystemId != lastRenderedSystemId ||
            state.flightMode == FlightMode.DOCKED ||
            hypot(state.shipX - renderShipX, state.shipZ - renderShipZ) > 6f
        if (shouldSnapShip) {
            renderShipX = state.shipX
            renderShipY = state.shipY
            renderShipZ = state.shipZ
            renderShipYaw = state.shipYaw
            renderShipInitialized = true
            lastRenderedSiteId = state.currentSiteId
            lastRenderedSystemId = state.currentSystemId
        } else {
            val shipAlpha = 1f - exp(-frameDt * 26f)
            renderShipX += (state.shipX - renderShipX) * shipAlpha
            renderShipY += (state.shipY - renderShipY) * shipAlpha
            renderShipZ += (state.shipZ - renderShipZ) * shipAlpha
            renderShipYaw = lerpAngle(renderShipYaw, state.shipYaw, shipAlpha)
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val sys = state.currentSystem
        val isWarping = state.flightMode == FlightMode.WARPING
        val isJumping = state.flightMode == FlightMode.JUMPING
        val warpAmt = if (isWarping) (0.35f + sin(state.warpProgress * PI.toFloat()) * 0.65f) else 0f
        val jumpAmt = if (isJumping) (0.4f + sin(state.jumpProgress * PI.toFloat()) * 0.8f) else 0f

        // Smooth FOV kick during warp/jump
        val desiredFov = when {
            isJumping -> 68f
            isWarping -> 64f
            state.flightMode == FlightMode.ALIGNING -> 55f
            else -> 52f
        }
        if (abs(desiredFov - currentFov) > 0.1f) {
            updateProjection(currentFov + (desiredFov - currentFov) * (frameDt * 6f).coerceAtMost(1f))
        }

        // Smooth camera damping
        val damp = (frameDt * 10f).coerceAtMost(1f)
        val isDockedShowcase = state.flightMode == FlightMode.DOCKED
        if (isDockedShowcase) {
            // Showcase Citadel & Ship cleanly in the left 30% viewport window when docked
            cameraYaw += (-0.42f + sin(timeSec * 0.15f) * 0.14f - cameraYaw) * (frameDt * 3f).coerceAtMost(1f)
            cameraPitch += (0.20f - cameraPitch) * damp
            cameraDist += (13.2f - cameraDist) * damp
        } else {
            cameraYaw += (targetYaw - cameraYaw) * damp
            cameraPitch += (targetPitch.coerceIn(-1.15f, 1.25f) - cameraPitch) * damp
            cameraDist += (targetDist.coerceIn(5.0f, 38f) - cameraDist) * damp
        }

        val shake = if (isWarping || isJumping) (sin(timeSec * 42f) * 0.045f) else 0f
        val focusX = renderShipX + (if (isDockedShowcase) 3.6f else 0f) + shake
        val focusY = renderShipY + shake * 0.5f
        val focusZ = renderShipZ - (if (isDockedShowcase) 4.8f else 0f)
        val eyeX = focusX + cameraDist * cos(cameraPitch) * sin(cameraYaw)
        val eyeY = focusY + cameraDist * sin(cameraPitch)
        val eyeZ = focusZ + cameraDist * cos(cameraPitch) * cos(cameraYaw)

        Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, focusX, focusY, focusZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Camera basis vectors for true 3D skybox & billboarded beams
        var fx = focusX - eyeX; var fy = focusY - eyeY; var fz = focusZ - eyeZ
        val fl = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-5f)
        fx /= fl; fy /= fl; fz /= fl
        // right = normalize(cross(fwd, worldUp(0,1,0))) = (-fz, 0, fx)
        var rx = -fz; var ry = 0f; var rz = fx
        val rl = sqrt(rx * rx + rz * rz).coerceAtLeast(1e-5f)
        rx /= rl; rz /= rl
        // camUp = cross(right, fwd)
        val ux = ry * fz - rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy - ry * fx

        // System Sun direction (matches skybox sun & PBR key light!)
        val sunA = sys.sunAngleRad
        var sx = cos(sunA) * 0.85f
        var sy = 0.34f + 0.14f * sin(sunA * 1.7f)
        var sz = sin(sunA) * 0.85f
        val sl = sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-5f)
        sx /= sl; sy /= sl; sz /= sl

        // 1. 3D Spherical Skybox (Nebula, Dust Lanes, Starfields, Blazing Sun & Warp Tunnel)
        drawSkybox(timeSec, sys.nebulaR, sys.nebulaG, sys.nebulaB, warpAmt, jumpAmt, fx, fy, fz, rx, ry, rz, ux, uy, uz, sx, sy, sz)

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)

        // 2. Distant Planet, Atmospheric Halo & Translucent Ring System (framed majestically in upper sky)
        val planetX = focusX - sx * 108f + sz * 34f
        val planetY = focusY + 24f
        val planetZ = focusZ - sz * 108f - sx * 34f
        val pColR = (0.28f + sys.nebulaR * 0.7f).coerceAtMost(0.95f)
        val pColG = (0.26f + sys.nebulaG * 0.7f).coerceAtMost(0.95f)
        val pColB = (0.34f + sys.nebulaB * 0.7f).coerceAtMost(0.95f)
        drawPbrMesh(
            mesh = sphereMesh,
            x = planetX, y = planetY, z = planetZ,
            scaleX = 15.5f, scaleY = 15.5f, scaleZ = 15.5f,
            rotY = timeSec * 0.02f,
            sunX = sx, sunY = sy, sunZ = sz,
            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ,
            tintR = pColR, tintG = pColG, tintB = pColB,
            accentR = if (sys.security >= 0.5) 0.9f else 0.1f, accentG = 0.55f, accentB = 0.25f,
            matType = 2
        )

        // 3. Player Ship (with Gate Cloak translucent shimmer!)
        val shipMesh = shipMeshes[state.activeShip.hullShapeId] ?: shipMeshes[0]!!
        val shipScale = when (state.activeShip.hullShapeId) {
            5 -> 1.55f
            4, 2 -> 1.28f
            7 -> 1.35f
            else -> 1.0f
        }
        val isCloaked = state.gateCloakRemainingSec > 0f
        if (isCloaked) {
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        }
        drawPbrMesh(
            mesh = shipMesh,
            x = renderShipX, y = renderShipY, z = renderShipZ,
            scaleX = shipScale, scaleY = shipScale, scaleZ = shipScale,
            rotY = renderShipYaw,
            sunX = sx, sunY = sy, sunZ = sz,
            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ,
            tintR = if (isCloaked) 0.45f else 1.0f,
            tintG = if (isCloaked) 0.95f else 1.0f,
            tintB = if (isCloaked) 1.15f else 1.0f,
            matType = 0,
            alpha = if (isCloaked) 0.46f else 1.0f
        )

        // Orbiting combat drones
        if (state.dronesDeployed && state.activeShip.droneBandwidth > 0 && !isWarping && !isJumping) {
            for (d in 0 until state.activeShip.droneBandwidth) {
                val a = timeSec * 1.9f + d * (2f * PI.toFloat() / state.activeShip.droneBandwidth)
                drawPbrMesh(
                    mesh = droneMesh,
                    x = renderShipX + cos(a) * 2.5f,
                    y = renderShipY + 0.55f + sin(a * 2f) * 0.22f,
                    z = renderShipZ + sin(a) * 2.5f,
                    scaleX = 0.42f, scaleY = 0.42f, scaleZ = 0.42f,
                    rotY = -a,
                    sunX = sx, sunY = sy, sunZ = sz,
                    nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
                    eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                )
            }
        }

        // 4. Space Entities (Solid PBR Pass)
        val projectedList = ArrayList<ProjectedEntity>(state.entities.size)
        if (!isWarping && !isJumping) {
            for (e in state.entities) {
                when (e.type) {
                    EntityType.ASTEROID -> {
                        val ore = e.oreType ?: OreType.FELDSPAR
                        val variant = abs(e.seed.toInt()) % asteroidMeshes.size
                        drawPbrMesh(
                            mesh = asteroidMeshes[variant],
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius, scaleY = e.radius, scaleZ = e.radius,
                            rotY = timeSec * 0.08f + e.seed, rotX = e.seed * 0.25f,
                            sunX = sx, sunY = sy, sunZ = sz,
                            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
                            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ,
                            tintR = 0.52f + ore.colorR * 0.28f,
                            tintG = 0.50f + ore.colorG * 0.28f,
                            tintB = 0.50f + ore.colorB * 0.28f,
                            accentR = ore.colorR, accentG = ore.colorG, accentB = ore.colorB,
                            matType = 1
                        )
                    }
                    EntityType.PIRATE_RAT -> {
                        val yaw = atan2(renderShipX - e.x, renderShipZ - e.z)
                        val pMesh = when (e.shipShapeId) {
                            5 -> pirateDreadMesh
                            4 -> pirateCruiserMesh
                            else -> pirateFrigateMesh
                        }
                        drawPbrMesh(
                            mesh = pMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius, scaleY = e.radius, scaleZ = e.radius,
                            rotY = yaw,
                            sunX = sx, sunY = sy, sunZ = sz,
                            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
                            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.STATION -> {
                        drawPbrMesh(
                            mesh = citadelMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius, scaleY = e.radius, scaleZ = e.radius,
                            rotY = timeSec * 0.04f,
                            sunX = sx, sunY = sy, sunZ = sz,
                            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
                            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.STARGATE -> {
                        drawPbrMesh(
                            mesh = stargateMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius, scaleY = e.radius, scaleZ = e.radius,
                            rotY = 0f,
                            sunX = sx, sunY = sy, sunZ = sz,
                            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
                            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.SENTRY_TURRET -> {
                        val targetRat = state.entities.firstOrNull { it.type == EntityType.PIRATE_RAT }
                        val yaw = if (targetRat != null) atan2(targetRat.x - e.x, targetRat.z - e.z) else 0f
                        drawPbrMesh(
                            mesh = sentryMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius, scaleY = e.radius, scaleZ = e.radius,
                            rotY = yaw,
                            sunX = sx, sunY = sy, sunZ = sz,
                            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
                            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.WRECK -> {
                        drawPbrMesh(
                            mesh = wreckMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius * 1.15f, scaleY = e.radius * 1.15f, scaleZ = e.radius * 1.15f,
                            rotY = timeSec * 0.2f + e.seed, rotX = 0.4f,
                            sunX = sx, sunY = sy, sunZ = sz,
                            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
                            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.STASH -> {
                        drawPbrMesh(
                            mesh = stashVaultMesh,
                            x = e.x, y = e.y + sin(timeSec * 1.8f) * 0.2f, z = e.z,
                            scaleX = 1.1f, scaleY = 1.1f, scaleZ = 1.1f,
                            rotY = timeSec * 0.7f, rotX = 0.35f,
                            sunX = sx, sunY = sy, sunZ = sz,
                            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
                            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.MOON_NODE -> {
                        drawPbrMesh(
                            mesh = sphereMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius, scaleY = e.radius, scaleZ = e.radius,
                            rotY = timeSec * 0.05f,
                            sunX = sx, sunY = sy, sunZ = sz,
                            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
                            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ,
                            tintR = 0.65f, tintG = 0.60f, tintB = 0.56f,
                            accentR = 0f, accentG = 0f, accentB = 0f,
                            matType = 2
                        )
                        drawPbrMesh(
                            mesh = sovHubMesh,
                            x = e.x, y = e.y + e.radius + 1.1f, z = e.z,
                            scaleX = 0.85f, scaleY = 0.85f, scaleZ = 0.85f,
                            rotY = timeSec * 0.5f,
                            sunX = sx, sunY = sy, sunZ = sz,
                            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
                            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.SOV_BEACON -> {
                        drawPbrMesh(
                            mesh = sovHubMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = 1.8f, scaleY = 1.8f, scaleZ = 1.8f,
                            rotY = timeSec * 0.45f,
                            sunX = sx, sunY = sy, sunZ = sz,
                            nr = sys.nebulaR, ng = sys.nebulaG, nb = sys.nebulaB,
                            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.WARP_BUBBLE -> {
                        // Rendered in additive pass below
                    }
                }

                // Project entity to 2D screen space for HUD tactical brackets & tap picking
                val proj = projectToScreen(e.x, e.y, e.z, renderShipX, renderShipY, renderShipZ)
                projectedList.add(ProjectedEntity(e.id, proj.first, proj.second, proj.third, hypot(e.x - renderShipX, e.z - renderShipZ)))
            }
        }
        projectedEntities = projectedList

        // 5. Subtle Tactical Ecliptic & Safe Tether Perimeter Rings (Line pass)
        if (!isWarping && !isJumping) {
            if (state.flightMode != FlightMode.DOCKED) {
                drawCircleRing(renderShipX, renderShipY - 0.55f, renderShipZ, 5.5f, 0.95f, 0.52f, 0.14f, 0.24f, 1.4f)
                drawCircleRing(renderShipX, renderShipY - 0.55f, renderShipZ, 11.5f, 0.40f, 0.65f, 0.85f, 0.16f, 1.1f)
            }
            if (state.isInCitadelTether) {
                val citadel = state.entities.firstOrNull { it.type == EntityType.STATION }
                if (citadel != null) {
                    val pulse = 0.28f + 0.14f * sin(timeSec * 2.5f)
                    drawCircleRing(citadel.x, citadel.y - 1.2f, citadel.z, 13.5f, 0.15f, 0.88f, 0.68f, pulse, 2.2f)
                    drawCircleRing(citadel.x, citadel.y - 1.2f, citadel.z, 18.5f, 0.22f, 0.80f, 0.95f, pulse * 0.65f, 1.5f)
                }
            }
        }

        // 6. Additive Volumetric FX Pass (Depth Write OFF, Additive Blending)
        GLES30.glDepthMask(false)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)

        // 6a. Distant Planet Atmosphere Rim + Flat Translucent Planetary Ring
        drawFxMesh(
            mesh = sphereMesh,
            x = planetX, y = planetY, z = planetZ,
            scaleX = 16.4f, scaleY = 16.4f, scaleZ = 16.4f,
            r = 0.28f + sys.nebulaR * 0.7f, g = 0.52f + sys.nebulaG * 0.5f, b = 0.95f,
            alpha = 0.35f, mode = 1, timeSec = timeSec, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
        )
        drawFxMesh(
            mesh = flatRingMesh,
            x = planetX, y = planetY, z = planetZ,
            scaleX = 16.5f, scaleY = 16.5f, scaleZ = 16.5f,
            rotY = timeSec * 0.015f, rotX = 0.42f, rotZ = 0.18f,
            r = 0.92f, g = 0.70f, b = 0.48f,
            alpha = 0.36f, mode = 0, timeSec = timeSec, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
        )

        // 6b. Player Ship Thruster Plume
        val mwdOn = state.modules.any { it.active && GameCatalog.moduleById[it.moduleId]?.category == ModuleCategory.MICROWARPDRIVE }
        val abOn = state.modules.any { it.active && GameCatalog.moduleById[it.moduleId]?.category == ModuleCategory.AFTERBURNER }
        val thrustLen = when {
            isWarping || isJumping -> 2.8f
            mwdOn -> 2.2f
            abOn -> 1.55f
            state.shipSpeedMs > 30f -> 0.95f
            else -> 0.42f
        } * shipScale
        val plumeFlicker = 0.88f + 0.12f * sin(timeSec * 38f)
        val pR = if (mwdOn) 0.65f else if (isWarping) 0.35f else 0.22f
        val pG = if (mwdOn) 0.45f else 0.85f
        val pB = 1.0f
        drawFxMesh(
            mesh = thrusterMesh,
            x = renderShipX - sin(renderShipYaw) * (0.95f * shipScale),
            y = renderShipY,
            z = renderShipZ - cos(renderShipYaw) * (0.95f * shipScale),
            scaleX = 0.55f * shipScale, scaleY = 0.55f * shipScale, scaleZ = thrustLen * plumeFlicker,
            rotY = renderShipYaw,
            r = pR, g = pG, b = pB,
            alpha = 0.75f, mode = 0, timeSec = timeSec, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
        )

        // 6b2. Active 3D Energy Shield Shell around Player Ship
        val shieldBoosterOn = state.modules.any {
            it.active && GameCatalog.moduleById[it.moduleId]?.category == ModuleCategory.SHIELD_BOOSTER
        }
        if (state.shield > 1f && !isWarping && !isJumping && (shieldBoosterOn || state.shield < state.maxShield * 0.99f)) {
            val takingHits = state.shield < state.maxShield * 0.98f
            val shieldPulse = if (takingHits) (0.30f + 0.14f * sin(timeSec * 8f)) else (0.18f + 0.04f * sin(timeSec * 2.5f))
            val shieldR = shipScale * 1.48f
            drawFxMesh(
                mesh = sphereMesh,
                x = renderShipX, y = renderShipY, z = renderShipZ,
                scaleX = shieldR, scaleY = shieldR * 0.68f, scaleZ = shieldR * 1.12f,
                rotY = renderShipYaw,
                r = 0.20f, g = 0.86f, b = 1.00f,
                alpha = shieldPulse, mode = 1, timeSec = timeSec, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
            )
        }

        if (!isWarping && !isJumping) {
            for (e in state.entities) {
                when (e.type) {
                    EntityType.STARGATE -> {
                        // Swirling Stargate Hyperspace Portal Disc
                        drawFxMesh(
                            mesh = portalDiscMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.radius * 0.82f, scaleY = e.radius * 0.82f, scaleZ = 1f,
                            r = 0.22f, g = 0.86f, b = 1.00f,
                            alpha = 0.72f, mode = 2, timeSec = timeSec, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    EntityType.STATION -> {
                        // Crisp Safe Tether ring aura rendered via line rings above (no pole artifacts)
                    }
                    EntityType.WARP_BUBBLE -> {
                        // Menacing Null-Sec Warp Interdiction Bubble Sphere
                        drawFxMesh(
                            mesh = sphereMesh,
                            x = e.x, y = e.y, z = e.z,
                            scaleX = e.bubbleRadius, scaleY = e.bubbleRadius * 0.85f, scaleZ = e.bubbleRadius,
                            r = 0.92f, g = 0.24f, b = 0.58f,
                            alpha = 0.34f, mode = 3, timeSec = timeSec, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                        )
                    }
                    else -> {}
                }
            }

            // 6c. Volumetric Camera-Billboarded Beams (Mining, Weapons, Drones, Citadel Tether)
            for (b in state.beams) {
                val bx1 = if (b.id.startsWith("mine_")) renderShipX else b.fromX
                val by1 = if (b.id.startsWith("mine_")) renderShipY else b.fromY
                val bz1 = if (b.id.startsWith("mine_")) renderShipZ else b.fromZ
                val bx2 = if (b.id == "tether") renderShipX else b.toX
                val by2 = if (b.id == "tether") renderShipY else b.toY
                val bz2 = if (b.id == "tether") renderShipZ else b.toZ
                drawBillboardBeam(
                    bx1, by1, bz1,
                    bx2, by2, bz2,
                    b.r, b.g, b.b,
                    halfWidth = if (b.isMining) 0.14f else 0.10f,
                    timeSec = timeSec,
                    eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                )
            }

            // 6d. 3D Explosions (Fireball + Shockwave Ring)
            for (ex in state.explosions) {
                val p = (ex.age / ex.maxAge).coerceIn(0f, 1f)
                val fade = (1f - p) * (1f - p)
                val coreR = ex.radius * (0.35f + p * 1.45f)
                drawFxMesh(
                    mesh = sphereMesh,
                    x = ex.x, y = ex.y, z = ex.z,
                    scaleX = coreR, scaleY = coreR, scaleZ = coreR,
                    r = ex.r, g = ex.g, b = ex.b,
                    alpha = fade * 0.85f, mode = 0, timeSec = timeSec, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                )
                drawFxMesh(
                    mesh = flatRingMesh,
                    x = ex.x, y = ex.y, z = ex.z,
                    scaleX = coreR * 1.1f, scaleY = coreR * 1.1f, scaleZ = coreR * 1.1f,
                    rotX = 0.45f, rotZ = 0.2f,
                    r = 1.0f, g = 0.78f, b = 0.38f,
                    alpha = fade * 0.75f, mode = 0, timeSec = timeSec, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                )
            }

            // 6e. Expanding System Scanner Wave Dome
            if (state.scanWaveProgress >= 0f) {
                val r = 2f + state.scanWaveProgress * 34f
                drawFxMesh(
                    mesh = sphereMesh,
                    x = renderShipX, y = renderShipY, z = renderShipZ,
                    scaleX = r, scaleY = r * 0.35f, scaleZ = r,
                    r = 0.22f, g = 0.86f, b = 1.0f,
                    alpha = (1f - state.scanWaveProgress) * 0.45f,
                    mode = 3, timeSec = timeSec, eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ
                )
            }
        }

        // 6f. Ambient 3D Space Dust Particles
        drawSpaceDust(focusX, focusY, focusZ)

        // Restore default blending & depth write
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(true)
    }

    private fun lerpAngle(a: Float, b: Float, t: Float): Float {
        var diff = (b - a) % (2f * PI.toFloat())
        if (diff > PI.toFloat()) diff -= 2f * PI.toFloat()
        if (diff < -PI.toFloat()) diff += 2f * PI.toFloat()
        return a + diff * t.coerceIn(0f, 1f)
    }

    private fun projectToScreen(wx: Float, wy: Float, wz: Float, shipX: Float, shipY: Float, shipZ: Float): Triple<Float, Float, Boolean> {
        val vec = floatArrayOf(wx, wy, wz, 1f)
        val out = FloatArray(4)
        Matrix.multiplyMV(out, 0, vpMatrix, 0, vec, 0)
        val w = out[3]
        if (w <= 0.1f) return Triple(-1000f, -1000f, false)
        val ndcX = out[0] / w
        val ndcY = out[1] / w
        val sx = (ndcX * 0.5f + 0.5f) * width
        val sy = (1f - (ndcY * 0.5f + 0.5f)) * height
        val onScreen = ndcX in -1.15f..1.15f && ndcY in -1.15f..1.15f
        return Triple(sx, sy, onScreen)
    }

    private fun drawSkybox(
        timeSec: Float, nr: Float, ng: Float, nb: Float,
        warpAmt: Float, jumpAmt: Float,
        fx: Float, fy: Float, fz: Float,
        rx: Float, ry: Float, rz: Float,
        ux: Float, uy: Float, uz: Float,
        sx: Float, sy: Float, sz: Float
    ) {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glUseProgram(bgProgram)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bgProgram, "uTime"), timeSec)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bgProgram, "uAspect"), width.toFloat() / height.toFloat())
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bgProgram, "uTanHalfFov"), tan(Math.toRadians(currentFov * 0.5)).toFloat())
        GLES30.glUniform3f(GLES30.glGetUniformLocation(bgProgram, "uNebula"), nr, ng, nb)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bgProgram, "uWarp"), warpAmt)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bgProgram, "uJump"), jumpAmt)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(bgProgram, "uCamFwd"), fx, fy, fz)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(bgProgram, "uCamRight"), rx, ry, rz)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(bgProgram, "uCamUp"), ux, uy, uz)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(bgProgram, "uSunDir"), sx, sy, sz)

        val posLoc = GLES30.glGetAttribLocation(bgProgram, "aPos")
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 2, GLES30.GL_FLOAT, false, 0, quadBuffer)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(posLoc)
    }

    private fun drawPbrMesh(
        mesh: MeshData,
        x: Float, y: Float, z: Float,
        scaleX: Float, scaleY: Float, scaleZ: Float,
        rotY: Float = 0f, rotX: Float = 0f, rotZ: Float = 0f,
        sunX: Float, sunY: Float, sunZ: Float,
        nr: Float, ng: Float, nb: Float,
        eyeX: Float, eyeY: Float, eyeZ: Float,
        tintR: Float = 1f, tintG: Float = 1f, tintB: Float = 1f,
        accentR: Float = 1f, accentG: Float = 0.6f, accentB: Float = 0.2f,
        matType: Int = 0,
        alpha: Float = 1f
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (rotY != 0f) Matrix.rotateM(modelMatrix, 0, Math.toDegrees(rotY.toDouble()).toFloat(), 0f, 1f, 0f)
        if (rotX != 0f) Matrix.rotateM(modelMatrix, 0, Math.toDegrees(rotX.toDouble()).toFloat(), 1f, 0f, 0f)
        if (rotZ != 0f) Matrix.rotateM(modelMatrix, 0, Math.toDegrees(rotZ.toDouble()).toFloat(), 0f, 0f, 1f)
        Matrix.scaleM(modelMatrix, 0, scaleX, scaleY, scaleZ)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUseProgram(pbrProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProgram, "uMvp"), 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProgram, "uModel"), 1, false, modelMatrix, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProgram, "uSunDir"), sunX, sunY, sunZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProgram, "uNebula"), nr, ng, nb)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProgram, "uEye"), eyeX, eyeY, eyeZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProgram, "uTint"), tintR, tintG, tintB)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProgram, "uAccent"), accentR, accentG, accentB)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProgram, "uMatType"), matType)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProgram, "uAlpha"), alpha)

        val posLoc = GLES30.glGetAttribLocation(pbrProgram, "aPos")
        val normLoc = GLES30.glGetAttribLocation(pbrProgram, "aNorm")
        val colLoc = GLES30.glGetAttribLocation(pbrProgram, "aColor")
        val emLoc = GLES30.glGetAttribLocation(pbrProgram, "aEmissive")

        mesh.buffer.position(0)
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 3, GLES30.GL_FLOAT, false, 40, mesh.buffer)

        mesh.buffer.position(3)
        GLES30.glEnableVertexAttribArray(normLoc)
        GLES30.glVertexAttribPointer(normLoc, 3, GLES30.GL_FLOAT, false, 40, mesh.buffer)

        mesh.buffer.position(6)
        GLES30.glEnableVertexAttribArray(colLoc)
        GLES30.glVertexAttribPointer(colLoc, 3, GLES30.GL_FLOAT, false, 40, mesh.buffer)

        mesh.buffer.position(9)
        GLES30.glEnableVertexAttribArray(emLoc)
        GLES30.glVertexAttribPointer(emLoc, 1, GLES30.GL_FLOAT, false, 40, mesh.buffer)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, mesh.vertexCount)

        GLES30.glDisableVertexAttribArray(posLoc)
        GLES30.glDisableVertexAttribArray(normLoc)
        GLES30.glDisableVertexAttribArray(colLoc)
        GLES30.glDisableVertexAttribArray(emLoc)
    }

    private fun drawFxMesh(
        mesh: MeshData,
        x: Float, y: Float, z: Float,
        scaleX: Float, scaleY: Float, scaleZ: Float,
        rotY: Float = 0f, rotX: Float = 0f, rotZ: Float = 0f,
        r: Float, g: Float, b: Float, alpha: Float,
        mode: Int, timeSec: Float,
        eyeX: Float, eyeY: Float, eyeZ: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (rotY != 0f) Matrix.rotateM(modelMatrix, 0, Math.toDegrees(rotY.toDouble()).toFloat(), 0f, 1f, 0f)
        if (rotX != 0f) Matrix.rotateM(modelMatrix, 0, Math.toDegrees(rotX.toDouble()).toFloat(), 1f, 0f, 0f)
        if (rotZ != 0f) Matrix.rotateM(modelMatrix, 0, Math.toDegrees(rotZ.toDouble()).toFloat(), 0f, 0f, 1f)
        Matrix.scaleM(modelMatrix, 0, scaleX, scaleY, scaleZ)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUseProgram(fxProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(fxProgram, "uMvp"), 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(fxProgram, "uModel"), 1, false, modelMatrix, 0)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(fxProgram, "uColor"), r, g, b, alpha)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(fxProgram, "uMode"), mode)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(fxProgram, "uTime"), timeSec)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(fxProgram, "uEye"), eyeX, eyeY, eyeZ)

        val posLoc = GLES30.glGetAttribLocation(fxProgram, "aPos")
        val normLoc = GLES30.glGetAttribLocation(fxProgram, "aNorm")
        mesh.buffer.position(0)
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 3, GLES30.GL_FLOAT, false, 40, mesh.buffer)
        mesh.buffer.position(3)
        GLES30.glEnableVertexAttribArray(normLoc)
        GLES30.glVertexAttribPointer(normLoc, 3, GLES30.GL_FLOAT, false, 40, mesh.buffer)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, mesh.vertexCount)
        GLES30.glDisableVertexAttribArray(posLoc)
        GLES30.glDisableVertexAttribArray(normLoc)
    }

    private fun drawBillboardBeam(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        r: Float, g: Float, b: Float,
        halfWidth: Float, timeSec: Float,
        eyeX: Float, eyeY: Float, eyeZ: Float
    ) {
        val dx = x1 - x0; val dy = y1 - y0; val dz = z1 - z0
        val mx = (x0 + x1) * 0.5f; val my = (y0 + y1) * 0.5f; val mz = (z0 + z1) * 0.5f
        val vx = eyeX - mx; val vy = eyeY - my; val vz = eyeZ - mz
        // side = normalize(cross(beamDir, viewDir))
        var sx = dy * vz - dz * vy
        var sy = dz * vx - dx * vz
        var sz = dx * vy - dy * vx
        val sl = sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-5f)
        sx = (sx / sl) * halfWidth
        sy = (sy / sl) * halfWidth
        sz = (sz / sl) * halfWidth

        beamQuadBuffer.position(0)
        beamQuadBuffer.put(x0 - sx); beamQuadBuffer.put(y0 - sy); beamQuadBuffer.put(z0 - sz); beamQuadBuffer.put(0f); beamQuadBuffer.put(0f)
        beamQuadBuffer.put(x0 + sx); beamQuadBuffer.put(y0 + sy); beamQuadBuffer.put(z0 + sz); beamQuadBuffer.put(0f); beamQuadBuffer.put(1f)
        beamQuadBuffer.put(x1 - sx); beamQuadBuffer.put(y1 - sy); beamQuadBuffer.put(z1 - sz); beamQuadBuffer.put(1f); beamQuadBuffer.put(0f)
        beamQuadBuffer.put(x1 + sx); beamQuadBuffer.put(y1 + sy); beamQuadBuffer.put(z1 + sz); beamQuadBuffer.put(1f); beamQuadBuffer.put(1f)
        beamQuadBuffer.position(0)

        GLES30.glUseProgram(beamProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(beamProgram, "uMvp"), 1, false, vpMatrix, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(beamProgram, "uColor"), r, g, b)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(beamProgram, "uTime"), timeSec)

        val posLoc = GLES30.glGetAttribLocation(beamProgram, "aPos")
        val uvLoc = GLES30.glGetAttribLocation(beamProgram, "aUv")
        beamQuadBuffer.position(0)
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 3, GLES30.GL_FLOAT, false, 20, beamQuadBuffer)
        beamQuadBuffer.position(3)
        GLES30.glEnableVertexAttribArray(uvLoc)
        GLES30.glVertexAttribPointer(uvLoc, 2, GLES30.GL_FLOAT, false, 20, beamQuadBuffer)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(posLoc)
        GLES30.glDisableVertexAttribArray(uvLoc)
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

    private fun drawSpaceDust(cx: Float, cy: Float, cz: Float) {
        // Snap dust grid around ship in 20-unit cells for seamless motion
        val gx = floor(cx / 20f) * 20f
        val gy = floor(cy / 16f) * 16f
        val gz = floor(cz / 20f) * 20f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, gx, gy, gz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUseProgram(lineProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(lineProgram, "uMvp"), 1, false, mvpMatrix, 0)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(lineProgram, "uColor"), 0.72f, 0.85f, 1.0f, 0.28f)

        val posLoc = GLES30.glGetAttribLocation(lineProgram, "aPos")
        dustBuffer.position(0)
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 3, GLES30.GL_FLOAT, false, 0, dustBuffer)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, dustVertexCount)
        GLES30.glDisableVertexAttribArray(posLoc)
    }

    private fun createProgram(label: String, vs: String, fs: String): Int {
        val v = compileShader(label, GLES30.GL_VERTEX_SHADER, vs)
        val f = compileShader(label, GLES30.GL_FRAGMENT_SHADER, fs)
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, v)
        GLES30.glAttachShader(p, f)
        GLES30.glLinkProgram(p)
        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            Log.e("SpaceGLRenderer", "$label link error: ${GLES30.glGetProgramInfoLog(p)}")
        }
        return p
    }

    private fun compileShader(label: String, type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e("SpaceGLRenderer", "$label compile error: ${GLES30.glGetShaderInfoLog(s)}")
        }
        return s
    }

    companion object {
        private const val BG_VERT = """#version 300 es
            in vec2 aPos;
            out vec2 vNdc;
            void main() {
                vNdc = aPos;
                gl_Position = vec4(aPos, 0.9999, 1.0);
            }
        """

        private const val BG_FRAG = """#version 300 es
            precision highp float;
            in vec2 vNdc;
            uniform float uTime;
            uniform float uAspect;
            uniform float uTanHalfFov;
            uniform vec3 uNebula;
            uniform float uWarp;
            uniform float uJump;
            uniform vec3 uCamFwd;
            uniform vec3 uCamRight;
            uniform vec3 uCamUp;
            uniform vec3 uSunDir;
            out vec4 fragColor;

            float hash3(vec3 p) {
                p = fract(p * vec3(0.1031, 0.1030, 0.0973));
                p += dot(p, p.yxz + 33.33);
                return fract((p.x + p.y) * p.z);
            }

            float noise3(vec3 x) {
                vec3 i = floor(x);
                vec3 f = fract(x);
                f = f * f * (3.0 - 2.0 * f);
                float n000 = hash3(i + vec3(0.0,0.0,0.0));
                float n100 = hash3(i + vec3(1.0,0.0,0.0));
                float n010 = hash3(i + vec3(0.0,1.0,0.0));
                float n110 = hash3(i + vec3(1.0,1.0,0.0));
                float n001 = hash3(i + vec3(0.0,0.0,1.0));
                float n101 = hash3(i + vec3(1.0,0.0,1.0));
                float n011 = hash3(i + vec3(0.0,1.0,1.0));
                float n111 = hash3(i + vec3(1.0,1.0,1.0));
                float nx00 = mix(n000, n100, f.x);
                float nx10 = mix(n010, n110, f.x);
                float nx01 = mix(n001, n101, f.x);
                float nx11 = mix(n011, n111, f.x);
                float nxy0 = mix(nx00, nx10, f.y);
                float nxy1 = mix(nx01, nx11, f.y);
                return mix(nxy0, nxy1, f.z);
            }

            float fbm(vec3 p) {
                float v = 0.0;
                float a = 0.55;
                for (int i = 0; i < 3; i++) {
                    v += a * noise3(p);
                    p = p * 2.07 + vec3(1.7, 9.2, 4.3);
                    a *= 0.48;
                }
                return v;
            }

            vec3 starLayer(vec3 rd, float scale, float density) {
                vec3 a = abs(rd);
                vec2 uv;
                float faceId;
                if (a.x >= a.y && a.x >= a.z) {
                    uv = rd.yz / a.x;
                    faceId = rd.x > 0.0 ? 1.0 : 2.0;
                } else if (a.y >= a.x && a.y >= a.z) {
                    uv = rd.xz / a.y;
                    faceId = rd.y > 0.0 ? 3.0 : 4.0;
                } else {
                    uv = rd.xy / a.z;
                    faceId = rd.z > 0.0 ? 5.0 : 6.0;
                }
                vec2 g = floor(uv * scale);
                vec2 f = fract(uv * scale) - 0.5;
                float h = hash3(vec3(g, faceId * 13.7));
                if (h < density) return vec3(0.0);
                vec2 jitter = (vec2(fract(h * 41.3), fract(h * 117.9)) - 0.5) * 0.55;
                float d = length(f - jitter);
                float twinkle = 0.80 + 0.20 * sin(uTime * (2.0 + fract(h * 19.0) * 3.0) + h * 120.0);
                float core = smoothstep(0.18, 0.015, d) * twinkle;
                float glow = exp(-d * 9.0) * 0.45 * twinkle;
                vec3 starTint = mix(vec3(0.75, 0.88, 1.0), vec3(1.0, 0.80, 0.55), fract(h * 27.1));
                return starTint * (core + glow);
            }

            void main() {
                vec3 rd = normalize(uCamFwd + vNdc.x * uAspect * uTanHalfFov * uCamRight + vNdc.y * uTanHalfFov * uCamUp);

                // Deep cosmos base + Milky Way band + 3D volumetric FBM nebula
                float band = exp(-pow((rd.y * 0.82 - rd.x * 0.45) * 3.2, 2.0));
                float n1 = fbm(rd * 2.6 + vec3(0.0, uTime * 0.004, 0.0));
                float n2 = fbm(rd * 5.2 - vec3(1.4, 2.1, uTime * 0.006));
                float dust = smoothstep(0.46, 0.78, n2);

                vec3 col = vec3(0.012, 0.015, 0.024);
                vec3 nebColorA = uNebula * 1.15;
                vec3 nebColorB = mix(uNebula.bgr, vec3(0.92, 0.48, 0.22), 0.35);
                float cloud = smoothstep(0.32, 0.88, n1 * 0.72 + band * 0.42);
                col += mix(nebColorA, nebColorB, n2) * cloud * (0.95 - dust * 0.52);
                col += vec3(0.08, 0.11, 0.17) * band * 0.38;

                // Dual star layers
                col += starLayer(rd, 56.0, 0.968) * 1.25;
                col += starLayer(rd, 118.0, 0.976) * 0.65;

                // Blazing Local Sun + Corona + Anamorphic Flare
                float sDot = max(dot(rd, normalize(uSunDir)), 0.0);
                float sunDisc = smoothstep(0.9965, 0.9985, sDot);
                float corona = pow(sDot, 42.0) * 0.85 + pow(sDot, 6.0) * 0.22;
                float flareLine = exp(-abs(dot(rd - uSunDir, uCamUp)) * 38.0) * pow(sDot, 12.0) * 0.45;
                vec3 sunCol = vec3(1.0, 0.82, 0.52);
                col += sunCol * corona + vec3(1.0, 0.96, 0.88) * sunDisc * 2.2 + vec3(0.38, 0.72, 1.0) * flareLine;

                // Warp / Stargate Jump Hyperspace Tunnel
                float tunnelAmt = max(uWarp, uJump);
                if (tunnelAmt > 0.02) {
                    vec2 p = vNdc * vec2(uAspect, 1.0);
                    float rad = length(p);
                    float ang = atan(p.y, p.x);
                    float streaks = pow(max(0.0, sin(ang * 26.0 + sin(ang * 9.0) * 2.5)), 5.0);
                    float wave = 0.55 + 0.45 * sin(rad * 18.0 - uTime * 22.0);
                    float centerMask = smoothstep(0.06, 0.55, rad);
                    vec3 warpTint = mix(vec3(0.22, 0.78, 1.0), vec3(1.0, 0.75, 0.28), uJump);
                    col += warpTint * (streaks * wave * centerMask * 0.95 + exp(-rad * 4.5) * 0.45) * tunnelAmt;
                }

                fragColor = vec4(col, 1.0);
            }
        """

        private const val PBR_VERT = """#version 300 es
            in vec3 aPos;
            in vec3 aNorm;
            in vec3 aColor;
            in float aEmissive;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            out vec3 vNorm;
            out vec3 vWorldPos;
            out vec3 vLocalPos;
            out vec3 vColor;
            out float vEmissive;
            void main() {
                vLocalPos = aPos;
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vNorm = normalize(mat3(uModel) * aNorm);
                vColor = aColor;
                vEmissive = aEmissive;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val PBR_FRAG = """#version 300 es
            precision highp float;
            in vec3 vNorm;
            in vec3 vWorldPos;
            in vec3 vLocalPos;
            in vec3 vColor;
            in float vEmissive;
            uniform vec3 uSunDir;
            uniform vec3 uNebula;
            uniform vec3 uEye;
            uniform vec3 uTint;
            uniform vec3 uAccent;
            uniform int uMatType;
            uniform float uAlpha;
            out vec4 fragColor;

            void main() {
                vec3 N = normalize(vNorm);
                vec3 L = normalize(uSunDir);
                vec3 V = normalize(uEye - vWorldPos);
                vec3 H = normalize(L + V);

                vec3 baseCol = vColor * uTint;

                if (uMatType == 1) {
                    // Asteroid procedural rock grain & ore veins
                    float vein = sin(vLocalPos.x * 11.0 + vLocalPos.y * 9.0) * cos(vLocalPos.z * 10.0 - vLocalPos.x * 6.0);
                    float oreSpark = smoothstep(0.45, 0.85, vein);
                    baseCol = mix(baseCol, uAccent * 1.15, oreSpark * 0.85);
                    float diff = max(dot(N, L), 0.0);
                    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0);
                    vec3 lit = baseCol * (vec3(0.08, 0.08, 0.10) + uNebula * 0.35 + diff * vec3(1.05, 0.96, 0.86));
                    lit += uAccent * oreSpark * 0.28 + uNebula * rim * 0.45;
                    fragColor = vec4(lit, uAlpha);
                    return;
                }

                if (uMatType == 2) {
                    // Planet / Moon surface + sweeping organic cloud bands + night-side city glow
                    float swirl = sin(vLocalPos.x * 3.1 + vLocalPos.z * 2.7) + 0.5 * cos(vLocalPos.y * 4.3 - vLocalPos.x * 2.2);
                    float bands = 0.5 + 0.5 * sin(vLocalPos.y * 11.0 + swirl * 1.9);
                    float cont = sin(vLocalPos.x * 2.7 + swirl * 0.9) * cos(vLocalPos.z * 2.4 + vLocalPos.y * 1.8);
                    baseCol = mix(baseCol * 0.62, baseCol * 1.32, smoothstep(-0.25, 0.45, cont));
                    baseCol = mix(baseCol, vec3(0.92, 0.95, 1.0), bands * 0.24);
                    float diff = smoothstep(-0.15, 0.85, dot(N, L));
                    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.2);
                    vec3 lit = baseCol * (vec3(0.03, 0.04, 0.06) + diff * 1.05);
                    if (uAccent.r > 0.5 && diff < 0.15) {
                        float cities = smoothstep(0.65, 0.92, sin(vLocalPos.x * 24.0 + swirl) * cos(vLocalPos.z * 24.0) * sin(vLocalPos.y * 16.0));
                        lit += vec3(1.0, 0.68, 0.26) * cities * (1.0 - diff * 5.0) * 0.65;
                    }
                    lit += mix(uNebula, vec3(0.35, 0.68, 1.0), 0.5) * rim * 0.65;
                    fragColor = vec4(lit, uAlpha);
                    return;
                }

                // MatType 0: Metallic Ships, Citadels & Stargates with multi-scale hull panel plating
                vec3 pCell = floor(vLocalPos * vec3(5.5, 6.5, 4.5));
                float pHash = fract(sin(dot(pCell, vec3(12.9898, 78.233, 45.164))) * 43758.5453);
                vec3 pFrac = fract(vLocalPos * vec3(5.5, 6.5, 4.5));
                float seam = step(0.05, pFrac.x) * step(0.05, pFrac.y) * step(0.05, pFrac.z);
                float panelShade = mix(0.76, 1.12, pHash) * mix(0.62, 1.0, seam);
                baseCol *= panelShade;

                float diff = max(dot(N, L), 0.0);
                float backBounce = max(dot(N, -L), 0.0) * 0.24;
                float spec = pow(max(dot(N, H), 0.0), 56.0) * 0.85;
                float fresnel = pow(1.0 - max(dot(N, V), 0.0), 2.6);

                vec3 ambient = vec3(0.07, 0.08, 0.11) + uNebula * 0.42;
                vec3 lit = baseCol * (ambient + diff * vec3(1.10, 1.02, 0.92) + backBounce * uNebula * 1.3);
                lit += vec3(1.0, 0.95, 0.88) * spec * mix(0.6, 1.2, pHash);
                lit += mix(uNebula, vec3(0.32, 0.78, 1.0), 0.45) * fresnel * 0.60;
                lit += vColor * vEmissive * 1.35;

                fragColor = vec4(lit, uAlpha);
            }
        """

        private const val FX_VERT = """#version 300 es
            in vec3 aPos;
            in vec3 aNorm;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            out vec3 vLocalPos;
            out vec3 vNorm;
            out vec3 vWorldPos;
            void main() {
                vLocalPos = aPos;
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vNorm = normalize(mat3(uModel) * aNorm);
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val FX_FRAG = """#version 300 es
            precision mediump float;
            in vec3 vLocalPos;
            in vec3 vNorm;
            in vec3 vWorldPos;
            uniform vec4 uColor;
            uniform int uMode;
            uniform float uTime;
            uniform vec3 uEye;
            out vec4 fragColor;

            void main() {
                vec3 N = normalize(vNorm);
                vec3 V = normalize(uEye - vWorldPos);
                float fresnel = pow(1.0 - abs(dot(N, V)), 2.2);

                if (uMode == 1) {
                    // Planet atmosphere rim halo
                    fragColor = vec4(uColor.rgb, uColor.a * fresnel * 1.4);
                    return;
                }
                if (uMode == 2) {
                    // Stargate swirling portal vortex
                    float r = length(vLocalPos.xy);
                    float a = atan(vLocalPos.y, vLocalPos.x);
                    float swirl = 0.55 + 0.45 * sin(a * 6.0 + r * 9.0 - uTime * 4.5);
                    float edge = smoothstep(1.0, 0.65, r) * (0.35 + 0.65 * r);
                    vec3 c = mix(uColor.rgb, vec3(1.0, 0.92, 0.72), smoothstep(0.45, 0.0, r));
                    fragColor = vec4(c, uColor.a * swirl * edge);
                    return;
                }
                if (uMode == 3) {
                    // Energy shield / Interdiction Bubble / Scan Dome
                    float latGrid = pow(abs(sin(vLocalPos.y * 16.0 - uTime * 2.5)), 8.0);
                    float lonGrid = pow(abs(sin(atan(vLocalPos.z, vLocalPos.x) * 10.0 + uTime)), 8.0);
                    float intensity = fresnel * 0.9 + (latGrid + lonGrid) * 0.25;
                    fragColor = vec4(uColor.rgb, uColor.a * clamp(intensity, 0.05, 1.0));
                    return;
                }
                // Mode 0: Thruster plumes / Explosions / Planetary Rings
                fragColor = uColor;
            }
        """

        private const val BEAM_VERT = """#version 300 es
            in vec3 aPos;
            in vec2 aUv;
            uniform mat4 uMvp;
            out vec2 vUv;
            void main() {
                vUv = aUv;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val BEAM_FRAG = """#version 300 es
            precision mediump float;
            in vec2 vUv;
            uniform vec3 uColor;
            uniform float uTime;
            out vec4 fragColor;
            void main() {
                float distFromCenter = abs(vUv.y - 0.5) * 2.0;
                float core = exp(-distFromCenter * 5.0);
                float halo = exp(-distFromCenter * 2.0) * 0.65;
                float pulse = 0.78 + 0.22 * sin(vUv.x * 26.0 - uTime * 18.0);
                vec3 col = mix(uColor, vec3(1.0), core * 0.82);
                fragColor = vec4(col, (core + halo) * pulse);
            }
        """

        private const val LINE_VERT = """#version 300 es
            in vec3 aPos;
            uniform mat4 uMvp;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
                gl_PointSize = 3.0;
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
