package com.xconflict.game.render

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.*
import kotlin.random.Random

/**
 * 10 floats per vertex (stride = 40 bytes):
 * (x, y, z, nx, ny, nz, r, g, b, emissive)
 */
data class MeshData(
    val buffer: FloatBuffer,
    val vertexCount: Int
)

object MeshFactory {

    private fun toFloatBuffer(data: FloatArray): FloatBuffer {
        val bb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer()
        fb.put(data)
        fb.position(0)
        return fb
    }

    private class MeshBuilder {
        private val data = ArrayList<Float>(4096)

        fun pushVertex(
            x: Float, y: Float, z: Float,
            nx: Float, ny: Float, nz: Float,
            r: Float, g: Float, b: Float, em: Float
        ) {
            data.add(x); data.add(y); data.add(z)
            data.add(nx); data.add(ny); data.add(nz)
            data.add(r); data.add(g); data.add(b); data.add(em)
        }

        fun addTri(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float,
            r: Float, g: Float, b: Float, em: Float = 0f
        ) {
            val ux = bx - ax; val uy = by - ay; val uz = bz - az
            val vx = cx - ax; val vy = cy - ay; val vz = cz - az
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            nx /= len; ny /= len; nz /= len
            pushVertex(ax, ay, az, nx, ny, nz, r, g, b, em)
            pushVertex(bx, by, bz, nx, ny, nz, r, g, b, em)
            pushVertex(cx, cy, cz, nx, ny, nz, r, g, b, em)
        }

        fun addQuad(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float,
            dx: Float, dy: Float, dz: Float,
            r: Float, g: Float, b: Float, em: Float = 0f
        ) {
            addTri(ax, ay, az, bx, by, bz, cx, cy, cz, r, g, b, em)
            addTri(ax, ay, az, cx, cy, cz, dx, dy, dz, r, g, b, em)
        }

        fun addBox(
            cx: Float, cy: Float, cz: Float,
            sx: Float, sy: Float, sz: Float,
            r: Float, g: Float, b: Float, em: Float = 0f
        ) {
            addRotatedBox(cx, cy, cz, sx, sy, sz, 0f, 0f, 0f, r, g, b, em)
        }

        fun addRotatedBox(
            cx: Float, cy: Float, cz: Float,
            sx: Float, sy: Float, sz: Float,
            rotX: Float = 0f, rotY: Float = 0f, rotZ: Float = 0f,
            r: Float, g: Float, b: Float, em: Float = 0f
        ) {
            fun xf(lx: Float, ly: Float, lz: Float): Triple<Float, Float, Float> {
                var x = lx; var y = ly; var z = lz
                if (rotX != 0f) {
                    val c = cos(rotX); val s = sin(rotX)
                    val ny = y * c - z * s; val nz = y * s + z * c
                    y = ny; z = nz
                }
                if (rotY != 0f) {
                    val c = cos(rotY); val s = sin(rotY)
                    val nx = x * c + z * s; val nz = -x * s + z * c
                    x = nx; z = nz
                }
                if (rotZ != 0f) {
                    val c = cos(rotZ); val s = sin(rotZ)
                    val nx = x * c - y * s; val ny = x * s + y * c
                    x = nx; y = ny
                }
                return Triple(cx + x, cy + y, cz + z)
            }

            val p000 = xf(-sx, -sy, -sz)
            val p100 = xf(sx, -sy, -sz)
            val p110 = xf(sx, sy, -sz)
            val p010 = xf(-sx, sy, -sz)
            val p001 = xf(-sx, -sy, sz)
            val p101 = xf(sx, -sy, sz)
            val p111 = xf(sx, sy, sz)
            val p011 = xf(-sx, sy, sz)

            fun q(a: Triple<Float, Float, Float>, b2: Triple<Float, Float, Float>, c: Triple<Float, Float, Float>, d: Triple<Float, Float, Float>, shade: Float) {
                addQuad(
                    a.first, a.second, a.third,
                    b2.first, b2.second, b2.third,
                    c.first, c.second, c.third,
                    d.first, d.second, d.third,
                    r * shade, g * shade, b * shade, em
                )
            }
            // Front (+Z), Back (-Z), Top (+Y), Bottom (-Y), Left (-X), Right (+X)
            q(p001, p101, p111, p011, 1.00f)
            q(p100, p000, p010, p110, 0.90f)
            q(p011, p111, p110, p010, 1.05f)
            q(p000, p100, p101, p001, 0.80f)
            q(p000, p001, p011, p010, 0.92f)
            q(p101, p100, p110, p111, 0.92f)
        }

        /** Extruded tapered fuselage segment along Z from z0 to z1. */
        fun addTaperedHullZ(
            z0: Float, w0: Float, h0Top: Float, h0Bot: Float, yOff0: Float,
            z1: Float, w1: Float, h1Top: Float, h1Bot: Float, yOff1: Float,
            r: Float, g: Float, b: Float, em: Float = 0f,
            capFront: Boolean = true, capBack: Boolean = true
        ) {
            val a0 = Triple(-w0, yOff0 - h0Bot, z0)
            val b0 = Triple(w0, yOff0 - h0Bot, z0)
            val c0 = Triple(w0 * 0.72f, yOff0 + h0Top, z0)
            val d0 = Triple(-w0 * 0.72f, yOff0 + h0Top, z0)

            val a1 = Triple(-w1, yOff1 - h1Bot, z1)
            val b1 = Triple(w1, yOff1 - h1Bot, z1)
            val c1 = Triple(w1 * 0.72f, yOff1 + h1Top, z1)
            val d1 = Triple(-w1 * 0.72f, yOff1 + h1Top, z1)

            // Top, Bottom, Left, Right
            addQuad(d1.first, d1.second, d1.third, c1.first, c1.second, c1.third, c0.first, c0.second, c0.third, d0.first, d0.second, d0.third, r, g, b, em)
            addQuad(a0.first, a0.second, a0.third, b0.first, b0.second, b0.third, b1.first, b1.second, b1.third, a1.first, a1.second, a1.third, r * 0.8f, g * 0.8f, b * 0.8f, em)
            addQuad(a0.first, a0.second, a0.third, a1.first, a1.second, a1.third, d1.first, d1.second, d1.third, d0.first, d0.second, d0.third, r * 0.9f, g * 0.9f, b * 0.9f, em)
            addQuad(b1.first, b1.second, b1.third, b0.first, b0.second, b0.third, c0.first, c0.second, c0.third, c1.first, c1.second, c1.third, r * 0.9f, g * 0.9f, b * 0.9f, em)

            if (capFront) {
                addQuad(a1.first, a1.second, a1.third, b1.first, b1.second, b1.third, c1.first, c1.second, c1.third, d1.first, d1.second, d1.third, r, g, b, em)
            }
            if (capBack) {
                addQuad(b0.first, b0.second, b0.third, a0.first, a0.second, a0.third, d0.first, d0.second, d0.third, c0.first, c0.second, c0.third, r * 0.85f, g * 0.85f, b * 0.85f, em)
            }
        }

        /** Vertical (Y-axis) or Z-axis cylinder / frustum. */
        fun addCylinderY(
            cx: Float, y0: Float, y1: Float, cz: Float,
            r0: Float, r1: Float, segs: Int,
            r: Float, g: Float, b: Float, em: Float = 0f,
            capTop: Boolean = true, capBot: Boolean = true
        ) {
            for (i in 0 until segs) {
                val a0 = (2.0 * PI * i / segs).toFloat()
                val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                addQuad(
                    cx + r0 * c0, y0, cz + r0 * s0,
                    cx + r0 * c1, y0, cz + r0 * s1,
                    cx + r1 * c1, y1, cz + r1 * s1,
                    cx + r1 * c0, y1, cz + r1 * s0,
                    r, g, b, em
                )
                if (capTop && r1 > 0.001f) {
                    addTri(cx, y1, cz, cx + r1 * c1, y1, cz + r1 * s1, cx + r1 * c0, y1, cz + r1 * s0, r * 1.05f, g * 1.05f, b * 1.05f, em)
                }
                if (capBot && r0 > 0.001f) {
                    addTri(cx, y0, cz, cx + r0 * c0, y0, cz + r0 * s0, cx + r0 * c1, y0, cz + r0 * s1, r * 0.82f, g * 0.82f, b * 0.82f, em)
                }
            }
        }

        fun addCylinderZ(
            cx: Float, cy: Float, z0: Float, z1: Float,
            r0: Float, r1: Float, segs: Int,
            r: Float, g: Float, b: Float, em: Float = 0f,
            capFront: Boolean = true, capBack: Boolean = true
        ) {
            for (i in 0 until segs) {
                val a0 = (2.0 * PI * i / segs).toFloat()
                val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                addQuad(
                    cx + r0 * c0, cy + r0 * s0, z0,
                    cx + r1 * c0, cy + r1 * s0, z1,
                    cx + r1 * c1, cy + r1 * s1, z1,
                    cx + r0 * c1, cy + r0 * s1, z0,
                    r, g, b, em
                )
                if (capFront && r1 > 0.001f) {
                    addTri(cx, cy, z1, cx + r1 * c0, cy + r1 * s0, z1, cx + r1 * c1, cy + r1 * s1, z1, r, g, b, em)
                }
                if (capBack && r0 > 0.001f) {
                    addTri(cx, cy, z0, cx + r0 * c1, cy + r0 * s1, z0, cx + r0 * c0, cy + r0 * s0, z0, r * 0.75f, g * 0.75f, b * 0.75f, em)
                }
            }
        }

        /** Square-section structural ring in XZ plane. */
        fun addStructuralRingXZ(
            cy: Float, innerR: Float, outerR: Float, halfH: Float, segs: Int,
            r: Float, g: Float, b: Float, em: Float = 0f
        ) {
            for (i in 0 until segs) {
                val a0 = (2.0 * PI * i / segs).toFloat()
                val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                // Top, Bottom, Outer, Inner
                addQuad(
                    innerR * c0, cy + halfH, innerR * s0,
                    outerR * c0, cy + halfH, outerR * s0,
                    outerR * c1, cy + halfH, outerR * s1,
                    innerR * c1, cy + halfH, innerR * s1,
                    r * 1.05f, g * 1.05f, b * 1.05f, em
                )
                addQuad(
                    outerR * c0, cy - halfH, outerR * s0,
                    innerR * c0, cy - halfH, innerR * s0,
                    innerR * c1, cy - halfH, innerR * s1,
                    outerR * c1, cy - halfH, outerR * s1,
                    r * 0.8f, g * 0.8f, b * 0.8f, em
                )
                addQuad(
                    outerR * c0, cy - halfH, outerR * s0,
                    outerR * c1, cy - halfH, outerR * s1,
                    outerR * c1, cy + halfH, outerR * s1,
                    outerR * c0, cy + halfH, outerR * s0,
                    r, g, b, em
                )
                addQuad(
                    innerR * c1, cy - halfH, innerR * s1,
                    innerR * c0, cy - halfH, innerR * s0,
                    innerR * c0, cy + halfH, innerR * s0,
                    innerR * c1, cy + halfH, innerR * s1,
                    r * 0.88f, g * 0.88f, b * 0.88f, em
                )
            }
        }

        fun build(): MeshData {
            val arr = FloatArray(data.size)
            for (i in data.indices) arr[i] = data[i]
            return MeshData(toFloatBuffer(arr), arr.size / 10)
        }
    }

    /** Monumental Upwell-style Citadel with dark gunmetal armor, 3 cantilevered docking wings, and lit bays. */
    fun createCitadelMesh(): MeshData {
        val mb = MeshBuilder()
        val dark = Triple(0.11f, 0.13f, 0.17f)
        val armor = Triple(0.24f, 0.27f, 0.34f)
        val trim = Triple(0.56f, 0.44f, 0.24f)
        val cyanGlow = Triple(0.22f, 0.88f, 1.00f)
        val goldGlow = Triple(1.00f, 0.66f, 0.20f)

        // Central armored octagonal core tiers
        mb.addCylinderY(0f, -0.95f, -0.35f, 0f, 0.22f, 0.46f, 8, dark.first, dark.second, dark.third)
        mb.addCylinderY(0f, -0.35f, 0.25f, 0f, 0.54f, 0.48f, 8, armor.first, armor.second, armor.third)
        mb.addCylinderY(0f, 0.25f, 0.68f, 0f, 0.42f, 0.25f, 8, dark.first, dark.second, dark.third)
        mb.addCylinderY(0f, 0.68f, 1.30f, 0f, 0.13f, 0.03f, 8, armor.first, armor.second, armor.third)
        // Lit spire tip & lower reactor keel
        mb.addCylinderY(0f, 1.30f, 1.48f, 0f, 0.04f, 0.01f, 8, cyanGlow.first, cyanGlow.second, cyanGlow.third, 1.25f)
        mb.addCylinderY(0f, -1.18f, -0.95f, 0f, 0.06f, 0.20f, 8, goldGlow.first, goldGlow.second, goldGlow.third, 1.15f)

        // Narrow recessed lit command deck strips
        mb.addStructuralRingXZ(0.05f, 0.50f, 0.55f, 0.022f, 8, cyanGlow.first, cyanGlow.second, cyanGlow.third, 0.95f)
        mb.addStructuralRingXZ(0.36f, 0.38f, 0.43f, 0.018f, 8, goldGlow.first, goldGlow.second, goldGlow.third, 0.95f)
        // Outer defensive armor ring collar
        mb.addStructuralRingXZ(-0.08f, 0.86f, 1.04f, 0.055f, 12, dark.first, dark.second, dark.third)
        mb.addStructuralRingXZ(-0.08f, 0.84f, 0.88f, 0.020f, 12, trim.first, trim.second, trim.third, 0.35f)

        // 6 vertical structural buttress ribs around the core
        for (b in 0 until 6) {
            val ang = (b * PI / 3.0).toFloat()
            mb.addRotatedBox(cos(ang) * 0.49f, 0.12f, sin(ang) * 0.49f, 0.06f, 0.46f, 0.05f, rotY = -ang, r = dark.first, g = dark.second, b = dark.third)
        }

        // 3 sweeping cantilevered docking wing arms (120 degrees apart)
        for (k in 0 until 3) {
            val ang = (k * 2.0 * PI / 3.0).toFloat()
            val ca = cos(ang); val sa = sin(ang)
            val px = ca * 0.94f; val pz = sa * 0.94f
            mb.addRotatedBox(px, 0.02f, pz, 0.60f, 0.09f, 0.20f, rotY = -ang, r = armor.first, g = armor.second, b = armor.third)
            mb.addRotatedBox(ca * 0.78f, 0.17f, sa * 0.78f, 0.38f, 0.07f, 0.09f, rotY = -ang, r = dark.first, g = dark.second, b = dark.third)
            // Docking bay glowing cyan hangar opening
            mb.addRotatedBox(ca * 1.50f, 0.02f, sa * 1.50f, 0.05f, 0.05f, 0.13f, rotY = -ang, r = cyanGlow.first, g = cyanGlow.second, b = cyanGlow.third, em = 1.2f)
            // Runway guide strip along wing
            mb.addRotatedBox(ca * 1.04f, 0.12f, sa * 1.04f, 0.44f, 0.012f, 0.025f, rotY = -ang, r = goldGlow.first, g = goldGlow.second, b = goldGlow.third, em = 0.95f)
        }
        return mb.build()
    }

    /** Heavy armored double-ring Stargate with 4 radial accelerator pylons. */
    fun createStargateMesh(): MeshData {
        val mb = MeshBuilder()
        val steel = Triple(0.32f, 0.37f, 0.45f)
        val dark = Triple(0.16f, 0.19f, 0.24f)
        val cyan = Triple(0.22f, 0.85f, 1.00f)

        // Outer & inner vertical rings (built in XZ then rotated? No, build in XY directly via boxes around ring!)
        val segs = 24
        for (i in 0 until segs) {
            val a = (2.0 * PI * i / segs).toFloat()
            val cx = cos(a) * 1.05f
            val cy = sin(a) * 1.05f
            mb.addRotatedBox(cx, cy, 0f, 0.16f, 0.12f, 0.22f, rotZ = a, r = steel.first, g = steel.second, b = steel.third)
            // Inner glowing conduit ring
            val ix = cos(a) * 0.88f
            val iy = sin(a) * 0.88f
            mb.addRotatedBox(ix, iy, 0f, 0.04f, 0.13f, 0.08f, rotZ = a, r = cyan.first, g = cyan.second, b = cyan.third, em = 1.0f)
        }
        // 4 massive radial accelerator pylons
        for (p in 0 until 4) {
            val a = (p * PI / 2.0 + PI / 4.0).toFloat()
            val px = cos(a) * 1.28f
            val py = sin(a) * 1.28f
            mb.addRotatedBox(px, py, 0f, 0.28f, 0.11f, 0.34f, rotZ = a, r = dark.first, g = dark.second, b = dark.third)
            val gx = cos(a) * 1.02f
            val gy = sin(a) * 1.02f
            mb.addRotatedBox(gx, gy, 0f, 0.16f, 0.04f, 0.38f, rotZ = a, r = cyan.first, g = cyan.second, b = cyan.third, em = 1.1f)
        }
        return mb.build()
    }

    /** Player ship meshes by hullShapeId (0..7) pointing along +Z. */
    fun createShipMesh(hullShapeId: Int): MeshData {
        val mb = MeshBuilder()
        val hullDark = Triple(0.24f, 0.28f, 0.34f)
        val hullLight = Triple(0.62f, 0.66f, 0.72f)
        val indOrange = Triple(0.88f, 0.50f, 0.16f)
        val indGold = Triple(0.95f, 0.68f, 0.24f)
        val cyan = Triple(0.22f, 0.88f, 1.00f)
        val amber = Triple(1.00f, 0.62f, 0.18f)

        when (hullShapeId) {
            1 -> {
                // Mining Frigate (Prospector / Harvester) - Venture-style twin forward ore booms
                mb.addTaperedHullZ(-0.85f, 0.42f, 0.24f, 0.20f, 0f, 0.25f, 0.34f, 0.22f, 0.18f, 0f, indOrange.first, indOrange.second, indOrange.third)
                // Twin forward mining arms
                mb.addBox(-0.44f, -0.02f, 0.52f, 0.13f, 0.12f, 0.68f, indGold.first, indGold.second, indGold.third)
                mb.addBox(0.44f, -0.02f, 0.52f, 0.13f, 0.12f, 0.68f, indGold.first, indGold.second, indGold.third)
                // Laser emitter tips
                mb.addBox(-0.44f, -0.02f, 1.22f, 0.08f, 0.08f, 0.06f, cyan.first, cyan.second, cyan.third, 1.1f)
                mb.addBox(0.44f, -0.02f, 1.22f, 0.08f, 0.08f, 0.06f, cyan.first, cyan.second, cyan.third, 1.1f)
                // Dorsal ore canister & cockpit
                mb.addBox(0f, 0.28f, -0.25f, 0.22f, 0.14f, 0.38f, hullDark.first, hullDark.second, hullDark.third)
                mb.addBox(0f, 0.24f, 0.18f, 0.16f, 0.08f, 0.14f, cyan.first, cyan.second, cyan.third, 0.9f)
                // Twin engine pods
                mb.addCylinderZ(-0.24f, 0f, -1.05f, -0.78f, 0.13f, 0.15f, 8, hullDark.first, hullDark.second, hullDark.third)
                mb.addCylinderZ(0.24f, 0f, -1.05f, -0.78f, 0.13f, 0.15f, 8, hullDark.first, hullDark.second, hullDark.third)
                mb.addCylinderZ(-0.24f, 0f, -1.08f, -1.04f, 0.09f, 0.09f, 8, amber.first, amber.second, amber.third, 1.2f)
                mb.addCylinderZ(0.24f, 0f, -1.08f, -1.04f, 0.09f, 0.09f, 8, amber.first, amber.second, amber.third, 1.2f)
            }
            2 -> {
                // Mining Barge / Exhumer - heavy industrial strip-miner platform
                mb.addTaperedHullZ(-0.95f, 0.56f, 0.30f, 0.24f, 0f, 0.45f, 0.46f, 0.26f, 0.20f, 0f, indOrange.first, indOrange.second, indOrange.third)
                // Heavy dual strip booms
                mb.addBox(-0.62f, -0.03f, 0.65f, 0.16f, 0.16f, 0.78f, hullDark.first, hullDark.second, hullDark.third)
                mb.addBox(0.62f, -0.03f, 0.65f, 0.16f, 0.16f, 0.78f, hullDark.first, hullDark.second, hullDark.third)
                mb.addBox(-0.62f, -0.03f, 1.45f, 0.10f, 0.10f, 0.08f, cyan.first, cyan.second, cyan.third, 1.1f)
                mb.addBox(0.62f, -0.03f, 1.45f, 0.10f, 0.10f, 0.08f, cyan.first, cyan.second, cyan.third, 1.1f)
                // Dorsal ore silos
                mb.addCylinderZ(-0.24f, 0.32f, -0.75f, 0.15f, 0.16f, 0.16f, 8, indGold.first, indGold.second, indGold.third)
                mb.addCylinderZ(0.24f, 0.32f, -0.75f, 0.15f, 0.16f, 0.16f, 8, indGold.first, indGold.second, indGold.third)
                // Command bridge
                mb.addBox(0f, 0.38f, -0.45f, 0.22f, 0.12f, 0.24f, hullLight.first, hullLight.second, hullLight.third)
                mb.addBox(0f, 0.40f, -0.20f, 0.18f, 0.05f, 0.04f, cyan.first, cyan.second, cyan.third, 1.0f)
                // Quad thrusters
                for (tx in listOf(-0.36f, -0.14f, 0.14f, 0.36f)) {
                    mb.addCylinderZ(tx, -0.02f, -1.10f, -0.92f, 0.09f, 0.11f, 8, hullDark.first, hullDark.second, hullDark.third)
                    mb.addCylinderZ(tx, -0.02f, -1.12f, -1.09f, 0.07f, 0.07f, 8, amber.first, amber.second, amber.third, 1.2f)
                }
            }
            3 -> {
                // Combat Frigate / Destroyer - split-prow railgun interceptor
                mb.addTaperedHullZ(-0.95f, 0.36f, 0.20f, 0.16f, 0f, 0.65f, 0.16f, 0.12f, 0.10f, 0.02f, hullLight.first, hullLight.second, hullLight.third)
                // Split forward mandibles
                mb.addTaperedHullZ(0.35f, 0.12f, 0.08f, 0.07f, 0f, 1.38f, 0.04f, 0.04f, 0.04f, 0f, hullDark.first, hullDark.second, hullDark.third)
                mb.addBox(-0.20f, 0f, 0.85f, 0.07f, 0.06f, 0.48f, hullDark.first, hullDark.second, hullDark.third)
                mb.addBox(0.20f, 0f, 0.85f, 0.07f, 0.06f, 0.48f, hullDark.first, hullDark.second, hullDark.third)
                // Swept delta wings
                mb.addRotatedBox(-0.56f, -0.03f, -0.45f, 0.48f, 0.035f, 0.24f, rotY = 0.42f, r = hullDark.first, g = hullDark.second, b = hullDark.third)
                mb.addRotatedBox(0.56f, -0.03f, -0.45f, 0.48f, 0.035f, 0.24f, rotY = -0.42f, r = hullDark.first, g = hullDark.second, b = hullDark.third)
                // Glowing cockpit & dorsal trim
                mb.addBox(0f, 0.18f, 0.20f, 0.11f, 0.06f, 0.22f, cyan.first, cyan.second, cyan.third, 1.0f)
                mb.addBox(-0.62f, 0.01f, -0.52f, 0.24f, 0.02f, 0.04f, amber.first, amber.second, amber.third, 0.9f)
                mb.addBox(0.62f, 0.01f, -0.52f, 0.24f, 0.02f, 0.04f, amber.first, amber.second, amber.third, 0.9f)
                // Twin rear thrusters
                mb.addCylinderZ(-0.18f, 0f, -1.08f, -0.90f, 0.10f, 0.12f, 8, hullDark.first, hullDark.second, hullDark.third)
                mb.addCylinderZ(0.18f, 0f, -1.08f, -0.90f, 0.10f, 0.12f, 8, hullDark.first, hullDark.second, hullDark.third)
                mb.addCylinderZ(-0.18f, 0f, -1.10f, -1.07f, 0.07f, 0.07f, 8, cyan.first, cyan.second, cyan.third, 1.25f)
                mb.addCylinderZ(0.18f, 0f, -1.10f, -1.07f, 0.07f, 0.07f, 8, cyan.first, cyan.second, cyan.third, 1.25f)
            }
            4 -> {
                // Cruiser / Battlecruiser - layered armored warship
                mb.addTaperedHullZ(-1.05f, 0.48f, 0.28f, 0.22f, 0f, 0.40f, 0.36f, 0.24f, 0.18f, 0f, hullLight.first, hullLight.second, hullLight.third)
                mb.addTaperedHullZ(0.40f, 0.36f, 0.24f, 0.18f, 0f, 1.45f, 0.10f, 0.09f, 0.08f, -0.02f, hullDark.first, hullDark.second, hullDark.third)
                // Broadside sponsons & swept wing fins
                mb.addRotatedBox(-0.68f, 0f, -0.25f, 0.52f, 0.06f, 0.34f, rotY = 0.32f, r = hullDark.first, g = hullDark.second, b = hullDark.third)
                mb.addRotatedBox(0.68f, 0f, -0.25f, 0.52f, 0.06f, 0.34f, rotY = -0.32f, r = hullDark.first, g = hullDark.second, b = hullDark.third)
                // Elevated bridge & glowing windows
                mb.addBox(0f, 0.30f, -0.35f, 0.18f, 0.12f, 0.35f, hullLight.first, hullLight.second, hullLight.third)
                mb.addBox(0f, 0.32f, 0.02f, 0.14f, 0.04f, 0.04f, cyan.first, cyan.second, cyan.third, 1.0f)
                mb.addBox(0f, 0.25f, 0.45f, 0.06f, 0.03f, 0.55f, amber.first, amber.second, amber.third, 0.85f)
                // Triple engine bank
                for (tx in listOf(-0.26f, 0f, 0.26f)) {
                    mb.addCylinderZ(tx, 0f, -1.18f, -1.00f, 0.11f, 0.13f, 8, hullDark.first, hullDark.second, hullDark.third)
                    mb.addCylinderZ(tx, 0f, -1.20f, -1.16f, 0.08f, 0.08f, 8, cyan.first, cyan.second, cyan.third, 1.25f)
                }
            }
            5 -> {
                // Battleship (Leviathan) - colossal terraced dread-cruiser
                mb.addTaperedHullZ(-1.25f, 0.58f, 0.34f, 0.28f, 0f, 0.45f, 0.44f, 0.30f, 0.24f, 0f, hullDark.first, hullDark.second, hullDark.third)
                mb.addTaperedHullZ(0.45f, 0.44f, 0.30f, 0.24f, 0f, 1.65f, 0.14f, 0.12f, 0.10f, 0f, hullLight.first, hullLight.second, hullLight.third)
                // Dual forward siege lances
                mb.addBox(-0.24f, 0.04f, 1.10f, 0.08f, 0.08f, 0.65f, hullDark.first, hullDark.second, hullDark.third)
                mb.addBox(0.24f, 0.04f, 1.10f, 0.08f, 0.08f, 0.65f, hullDark.first, hullDark.second, hullDark.third)
                mb.addBox(-0.24f, 0.04f, 1.76f, 0.05f, 0.05f, 0.06f, amber.first, amber.second, amber.third, 1.2f)
                mb.addBox(0.24f, 0.04f, 1.76f, 0.05f, 0.05f, 0.06f, amber.first, amber.second, amber.third, 1.2f)
                // Broad armored wings
                mb.addRotatedBox(-0.82f, -0.02f, -0.35f, 0.64f, 0.08f, 0.45f, rotY = 0.28f, r = hullLight.first, g = hullLight.second, b = hullLight.third)
                mb.addRotatedBox(0.82f, -0.02f, -0.35f, 0.64f, 0.08f, 0.45f, rotY = -0.28f, r = hullLight.first, g = hullLight.second, b = hullLight.third)
                // Cathedral command tower
                mb.addBox(0f, 0.40f, -0.50f, 0.22f, 0.18f, 0.44f, hullDark.first, hullDark.second, hullDark.third)
                mb.addBox(0f, 0.45f, -0.05f, 0.18f, 0.05f, 0.04f, cyan.first, cyan.second, cyan.third, 1.1f)
                // 4 heavy engine pods
                for (tx in listOf(-0.38f, -0.14f, 0.14f, 0.38f)) {
                    mb.addCylinderZ(tx, 0f, -1.40f, -1.20f, 0.11f, 0.13f, 8, hullDark.first, hullDark.second, hullDark.third)
                    mb.addCylinderZ(tx, 0f, -1.42f, -1.38f, 0.08f, 0.08f, 8, cyan.first, cyan.second, cyan.third, 1.3f)
                }
            }
            6 -> {
                // Covert Explorer (Specter) - sleek stealth dart + astrometric sensor halo
                mb.addTaperedHullZ(-0.85f, 0.34f, 0.16f, 0.14f, 0f, 1.35f, 0.05f, 0.05f, 0.05f, 0f, 0.22f, 0.28f, 0.36f)
                mb.addRotatedBox(-0.52f, 0f, -0.35f, 0.42f, 0.025f, 0.22f, rotY = 0.55f, r = 0.32f, g = 0.42f, b = 0.55f)
                mb.addRotatedBox(0.52f, 0f, -0.35f, 0.42f, 0.025f, 0.22f, rotY = -0.55f, r = 0.32f, g = 0.42f, b = 0.55f)
                // Sensor halo ring around stern
                mb.addStructuralRingXZ(0f, 0.55f, 0.64f, 0.03f, 16, cyan.first, cyan.second, cyan.third, 1.0f)
                mb.addBox(0f, 0.14f, 0.35f, 0.09f, 0.04f, 0.20f, cyan.first, cyan.second, cyan.third, 1.0f)
                mb.addCylinderZ(0f, 0f, -0.95f, -0.85f, 0.10f, 0.10f, 8, cyan.first, cyan.second, cyan.third, 1.3f)
            }
            7 -> {
                // Industrial Hauler (Titan Hauler) - spinal freighter with 6 glowing cargo pods
                mb.addBox(0f, 0f, 0f, 0.18f, 0.16f, 1.25f, hullDark.first, hullDark.second, hullDark.third)
                for (zPos in listOf(-0.45f, 0.08f, 0.62f)) {
                    mb.addBox(-0.36f, 0f, zPos, 0.18f, 0.20f, 0.22f, indOrange.first, indOrange.second, indOrange.third)
                    mb.addBox(0.36f, 0f, zPos, 0.18f, 0.20f, 0.22f, indOrange.first, indOrange.second, indOrange.third)
                    mb.addBox(-0.36f, 0.21f, zPos, 0.12f, 0.02f, 0.14f, amber.first, amber.second, amber.third, 0.8f)
                    mb.addBox(0.36f, 0.21f, zPos, 0.12f, 0.02f, 0.14f, amber.first, amber.second, amber.third, 0.8f)
                }
                mb.addBox(0f, 0.24f, 1.08f, 0.22f, 0.14f, 0.22f, hullLight.first, hullLight.second, hullLight.third)
                mb.addBox(0f, 0.26f, 1.31f, 0.18f, 0.05f, 0.03f, cyan.first, cyan.second, cyan.third, 1.0f)
                mb.addCylinderZ(-0.22f, 0f, -1.35f, -1.15f, 0.14f, 0.16f, 8, hullDark.first, hullDark.second, hullDark.third)
                mb.addCylinderZ(0.22f, 0f, -1.35f, -1.15f, 0.14f, 0.16f, 8, hullDark.first, hullDark.second, hullDark.third)
                mb.addCylinderZ(-0.22f, 0f, -1.37f, -1.34f, 0.10f, 0.10f, 8, amber.first, amber.second, amber.third, 1.2f)
                mb.addCylinderZ(0.22f, 0f, -1.37f, -1.34f, 0.10f, 0.10f, 8, amber.first, amber.second, amber.third, 1.2f)
            }
            else -> {
                // 0: Corvette (Drifter Mk I) - sleek starter interceptor
                mb.addTaperedHullZ(-0.85f, 0.38f, 0.22f, 0.18f, 0f, 0.25f, 0.28f, 0.18f, 0.14f, 0f, hullLight.first, hullLight.second, hullLight.third)
                mb.addTaperedHullZ(0.25f, 0.28f, 0.18f, 0.14f, 0f, 1.30f, 0.07f, 0.07f, 0.07f, 0f, hullDark.first, hullDark.second, hullDark.third)
                mb.addRotatedBox(-0.54f, -0.04f, -0.35f, 0.44f, 0.04f, 0.22f, rotY = 0.45f, r = hullDark.first, g = hullDark.second, b = hullDark.third)
                mb.addRotatedBox(0.54f, -0.04f, -0.35f, 0.44f, 0.04f, 0.22f, rotY = -0.45f, r = hullDark.first, g = hullDark.second, b = hullDark.third)
                // Glowing cyan canopy & orange racing stripes
                mb.addBox(0f, 0.19f, 0.25f, 0.12f, 0.07f, 0.24f, cyan.first, cyan.second, cyan.third, 1.0f)
                mb.addBox(-0.26f, 0.16f, -0.25f, 0.04f, 0.02f, 0.44f, amber.first, amber.second, amber.third, 0.8f)
                mb.addBox(0.26f, 0.16f, -0.25f, 0.04f, 0.02f, 0.44f, amber.first, amber.second, amber.third, 0.8f)
                // Twin rear thrusters
                mb.addCylinderZ(-0.18f, 0f, -0.98f, -0.80f, 0.11f, 0.13f, 8, hullDark.first, hullDark.second, hullDark.third)
                mb.addCylinderZ(0.18f, 0f, -0.98f, -0.80f, 0.11f, 0.13f, 8, hullDark.first, hullDark.second, hullDark.third)
                mb.addCylinderZ(-0.18f, 0f, -1.00f, -0.97f, 0.08f, 0.08f, 8, cyan.first, cyan.second, cyan.third, 1.25f)
                mb.addCylinderZ(0.18f, 0f, -1.00f, -0.97f, 0.08f, 0.08f, 8, cyan.first, cyan.second, cyan.third, 1.25f)
            }
        }
        return mb.build()
    }

    /** Aggressive obsidian & crimson pirate warship hull pointing along +Z. */
    fun createPirateShipMesh(shapeId: Int): MeshData {
        val mb = MeshBuilder()
        val obsidian = Triple(0.15f, 0.15f, 0.19f)
        val crimsonArmor = Triple(0.55f, 0.14f, 0.16f)
        val redGlow = Triple(1.00f, 0.22f, 0.20f)

        val scale = if (shapeId == 5) 1.25f else if (shapeId == 4) 1.1f else 1.0f
        mb.addTaperedHullZ(-0.90f * scale, 0.34f * scale, 0.22f * scale, 0.18f * scale, 0f, 0.35f * scale, 0.24f * scale, 0.18f * scale, 0.14f * scale, 0f, obsidian.first, obsidian.second, obsidian.third)
        // Forward twin swept fangs
        mb.addRotatedBox(-0.24f * scale, 0f, 0.72f * scale, 0.08f * scale, 0.06f * scale, 0.52f * scale, rotY = -0.18f, r = crimsonArmor.first, g = crimsonArmor.second, b = crimsonArmor.third)
        mb.addRotatedBox(0.24f * scale, 0f, 0.72f * scale, 0.08f * scale, 0.06f * scale, 0.52f * scale, rotY = 0.18f, r = crimsonArmor.first, g = crimsonArmor.second, b = crimsonArmor.third)
        // Forward-swept jagged wings
        mb.addRotatedBox(-0.62f * scale, 0.05f, -0.15f, 0.48f * scale, 0.04f, 0.20f * scale, rotY = -0.52f, rotZ = 0.18f, r = crimsonArmor.first, g = crimsonArmor.second, b = crimsonArmor.third)
        mb.addRotatedBox(0.62f * scale, 0.05f, -0.15f, 0.48f * scale, 0.04f, 0.20f * scale, rotY = 0.52f, rotZ = -0.18f, r = crimsonArmor.first, g = crimsonArmor.second, b = crimsonArmor.third)
        // Glowing red reactor core & engine slits
        mb.addBox(0f, 0.18f * scale, 0.10f, 0.10f * scale, 0.05f, 0.26f * scale, redGlow.first, redGlow.second, redGlow.third, 1.15f)
        mb.addCylinderZ(-0.18f * scale, 0f, -1.02f * scale, -0.86f * scale, 0.10f * scale, 0.12f * scale, 8, redGlow.first, redGlow.second, redGlow.third, 1.25f)
        mb.addCylinderZ(0.18f * scale, 0f, -1.02f * scale, -0.86f * scale, 0.10f * scale, 0.12f * scale, 8, redGlow.first, redGlow.second, redGlow.third, 1.25f)
        return mb.build()
    }

    /** Higher-detail faceted craggy asteroid variant (variants 0..2). */
    fun createAsteroidVariant(variant: Int): MeshData {
        val mb = MeshBuilder()
        val stacks = 9
        val slices = 13
        val phase = variant * 2.17f

        fun rockPos(lat: Float, lon: Float): Triple<Float, Float, Float> {
            val cl = cos(lat); val sl = sin(lat)
            val cn = cos(lon); val sn = sin(lon)
            val x = cl * cn; val y = sl; val z = cl * sn
            val n1 = sin(x * 3.7f + phase) * cos(y * 3.1f - phase) * sin(z * 4.1f + phase)
            val n2 = sin(y * 6.8f - z * 5.4f + phase) * 0.45f
            val n3 = abs(cos(x * 9.2f + z * 8.1f)) * 0.25f
            val r = (0.78f + 0.28f * n1 + 0.12f * n2 - 0.10f * n3).coerceIn(0.45f, 1.25f)
            val squashY = if (variant == 1) 0.72f else if (variant == 2) 1.08f else 0.85f
            return Triple(x * r, y * r * squashY, z * r)
        }

        for (i in 0 until stacks) {
            val lat0 = (-PI / 2.0 + PI * i / stacks).toFloat()
            val lat1 = (-PI / 2.0 + PI * (i + 1) / stacks).toFloat()
            for (j in 0 until slices) {
                val lon0 = (2.0 * PI * j / slices).toFloat()
                val lon1 = (2.0 * PI * (j + 1) / slices).toFloat()
                val p00 = rockPos(lat0, lon0)
                val p10 = rockPos(lat1, lon0)
                val p11 = rockPos(lat1, lon1)
                val p01 = rockPos(lat0, lon1)
                val radAvg = (sqrt(p00.first * p00.first + p00.second * p00.second + p00.third * p00.third) +
                    sqrt(p11.first * p11.first + p11.second * p11.second + p11.third * p11.third)) * 0.5f
                val shade = (0.62f + (radAvg - 0.5f) * 0.8f).coerceIn(0.45f, 1.08f)
                mb.addQuad(
                    p00.first, p00.second, p00.third,
                    p10.first, p10.second, p10.third,
                    p11.first, p11.second, p11.third,
                    p01.first, p01.second, p01.third,
                    shade, shade, shade, 0f
                )
            }
        }
        return mb.build()
    }

    /** High-res smooth sphere for planets, moons, atmosphere shells, bubbles, and fireballs. */
    fun createSmoothSphereMesh(stacks: Int = 24, slices: Int = 36): MeshData {
        val mb = MeshBuilder()
        for (i in 0 until stacks) {
            val lat0 = (-PI / 2.0 + PI * i / stacks).toFloat()
            val lat1 = (-PI / 2.0 + PI * (i + 1) / stacks).toFloat()
            val cl0 = cos(lat0); val sl0 = sin(lat0)
            val cl1 = cos(lat1); val sl1 = sin(lat1)
            for (j in 0 until slices) {
                val lon0 = (2.0 * PI * j / slices).toFloat()
                val lon1 = (2.0 * PI * (j + 1) / slices).toFloat()
                val cn0 = cos(lon0); val sn0 = sin(lon0)
                val cn1 = cos(lon1); val sn1 = sin(lon1)

                fun pushSmooth(x: Float, y: Float, z: Float) {
                    mb.pushVertex(x, y, z, x, y, z, 1f, 1f, 1f, 0f)
                }
                val x00 = cl0 * cn0; val z00 = cl0 * sn0
                val x10 = cl1 * cn0; val z10 = cl1 * sn0
                val x11 = cl1 * cn1; val z11 = cl1 * sn1
                val x01 = cl0 * cn1; val z01 = cl0 * sn1

                pushSmooth(x00, sl0, z00); pushSmooth(x10, sl1, z10); pushSmooth(x11, sl1, z11)
                pushSmooth(x00, sl0, z00); pushSmooth(x11, sl1, z11); pushSmooth(x01, sl0, z01)
            }
        }
        return mb.build()
    }

    /** Thin flat Saturn-style planetary ring disk with concentric density bands. */
    fun createFlatRingDiskMesh(segs: Int = 56): MeshData {
        val mb = MeshBuilder()
        val bands = listOf(
            Triple(1.32f, 1.56f, 0.85f),
            Triple(1.60f, 1.95f, 1.00f),
            Triple(2.02f, 2.25f, 0.65f)
        )
        for ((rIn, rOut, bright) in bands) {
            for (i in 0 until segs) {
                val a0 = (2.0 * PI * i / segs).toFloat()
                val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                mb.pushVertex(rIn * c0, 0f, rIn * s0, 0f, 1f, 0f, bright, bright * 0.92f, bright * 0.80f, 0.18f)
                mb.pushVertex(rOut * c0, 0f, rOut * s0, 0f, 1f, 0f, bright, bright * 0.92f, bright * 0.80f, 0.18f)
                mb.pushVertex(rOut * c1, 0f, rOut * s1, 0f, 1f, 0f, bright, bright * 0.92f, bright * 0.80f, 0.18f)
                mb.pushVertex(rIn * c0, 0f, rIn * s0, 0f, 1f, 0f, bright, bright * 0.92f, bright * 0.80f, 0.18f)
                mb.pushVertex(rOut * c1, 0f, rOut * s1, 0f, 1f, 0f, bright, bright * 0.92f, bright * 0.80f, 0.18f)
                mb.pushVertex(rIn * c1, 0f, rIn * s1, 0f, 1f, 0f, bright, bright * 0.92f, bright * 0.80f, 0.18f)
            }
        }
        return mb.build()
    }

    /** Sovereignty Command Hub spire with rotating armor ring & faction beacon core. */
    fun createSovHubMesh(): MeshData {
        val mb = MeshBuilder()
        val dark = Triple(0.20f, 0.22f, 0.28f)
        val gold = Triple(0.96f, 0.60f, 0.16f)
        mb.addCylinderY(0f, -1.1f, 1.1f, 0f, 0.34f, 0.16f, 6, dark.first, dark.second, dark.third)
        mb.addStructuralRingXZ(0f, 0.72f, 0.94f, 0.08f, 12, dark.first, dark.second, dark.third)
        mb.addStructuralRingXZ(0.18f, 0.56f, 0.64f, 0.03f, 12, gold.first, gold.second, gold.third, 1.0f)
        mb.addCylinderY(0f, 1.1f, 1.45f, 0f, 0.08f, 0.02f, 6, gold.first, gold.second, gold.third, 1.2f)
        return mb.build()
    }

    /** Data/Relic Stash vault cube with glowing holographic bands. */
    fun createStashVaultMesh(): MeshData {
        val mb = MeshBuilder()
        mb.addBox(0f, 0f, 0f, 0.42f, 0.42f, 0.42f, 0.22f, 0.28f, 0.36f)
        mb.addBox(0f, 0f, 0f, 0.46f, 0.08f, 0.46f, 0.20f, 0.88f, 1.00f, 1.0f)
        mb.addBox(0f, 0f, 0f, 0.08f, 0.46f, 0.46f, 0.20f, 0.88f, 1.00f, 1.0f)
        return mb.build()
    }

    /** Twisted broken hull wreckage. */
    fun createWreckMesh(): MeshData {
        val mb = MeshBuilder()
        mb.addRotatedBox(-0.18f, 0f, 0.10f, 0.48f, 0.12f, 0.24f, rotX = 0.35f, rotY = 0.5f, r = 0.32f, g = 0.34f, b = 0.38f)
        mb.addRotatedBox(0.24f, 0.10f, -0.15f, 0.32f, 0.08f, 0.18f, rotZ = -0.45f, r = 0.42f, g = 0.30f, b = 0.24f)
        mb.addBox(0f, 0f, 0f, 0.10f, 0.10f, 0.10f, 0.95f, 0.45f, 0.15f, 0.9f)
        return mb.build()
    }

    /** Sleek automated Sentry Gun platform. */
    fun createSentryTurretMesh(): MeshData {
        val mb = MeshBuilder()
        mb.addCylinderY(0f, -0.55f, 0.20f, 0f, 0.45f, 0.32f, 8, 0.24f, 0.28f, 0.34f)
        mb.addBox(0f, 0.32f, 0f, 0.32f, 0.18f, 0.38f, 0.42f, 0.48f, 0.56f)
        mb.addCylinderZ(-0.14f, 0.32f, 0.35f, 1.05f, 0.06f, 0.05f, 6, 0.22f, 0.82f, 1.0f, 0.7f)
        mb.addCylinderZ(0.14f, 0.32f, 0.35f, 1.05f, 0.06f, 0.05f, 6, 0.22f, 0.82f, 1.0f, 0.7f)
        return mb.build()
    }

    /** Sleek combat drone dart. */
    fun createDroneMesh(): MeshData {
        val mb = MeshBuilder()
        mb.addTaperedHullZ(-0.6f, 0.35f, 0.14f, 0.12f, 0f, 0.8f, 0.06f, 0.05f, 0.05f, 0f, 0.32f, 0.38f, 0.46f)
        mb.addBox(0f, 0.06f, -0.1f, 0.55f, 0.03f, 0.15f, 0.20f, 0.88f, 1.0f, 0.9f)
        return mb.build()
    }

    /** Glowing exhaust cone pointing toward -Z for additive thruster plumes. */
    fun createThrusterConeMesh(): MeshData {
        val mb = MeshBuilder()
        mb.addCylinderZ(0f, 0f, -1.0f, 0.0f, 0.01f, 0.36f, 10, 1f, 1f, 1f, 1f, capFront = false, capBack = false)
        return mb.build()
    }

    /** Flat disc in XY plane for Stargate portal vortex. */
    fun createPortalDiscMesh(segs: Int = 36): MeshData {
        val mb = MeshBuilder()
        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i / segs).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
            mb.pushVertex(0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f)
            mb.pushVertex(cos(a0), sin(a0), 0f, 0f, 0f, 1f, 0.2f, 0.8f, 1f, 0.4f)
            mb.pushVertex(cos(a1), sin(a1), 0f, 0f, 0f, 1f, 0.2f, 0.8f, 1f, 0.4f)
        }
        return mb.build()
    }

    /** Line-loop circle on XZ plane for tactical range rings. */
    fun createCircleLineBuffer(segments: Int = 64): Pair<FloatBuffer, Int> {
        val arr = FloatArray(segments * 3)
        for (i in 0 until segments) {
            val a = (2.0 * PI * i / segments).toFloat()
            arr[i * 3] = cos(a)
            arr[i * 3 + 1] = 0f
            arr[i * 3 + 2] = sin(a)
        }
        return toFloatBuffer(arr) to segments
    }

    /** 3D space dust motes (positions in [-25..25]^3) for subtle parallax speed feel. */
    fun createSpaceDustPoints(count: Int = 240): Pair<FloatBuffer, Int> {
        val rng = Random(4242)
        val arr = FloatArray(count * 3)
        for (i in 0 until count) {
            arr[i * 3] = (rng.nextFloat() - 0.5f) * 44f
            arr[i * 3 + 1] = (rng.nextFloat() - 0.5f) * 26f
            arr[i * 3 + 2] = (rng.nextFloat() - 0.5f) * 44f
        }
        return toFloatBuffer(arr) to count
    }
}
