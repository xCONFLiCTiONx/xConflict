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

private data class HullStation(
    val z: Float,
    val halfW: Float,
    val chineW: Float,
    val topH: Float,
    val botH: Float,
    val yOff: Float = 0f,
    val topChineH: Float = topH * 0.58f,
    val botChineH: Float = botH * 0.58f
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
        private val data = ArrayList<Float>(8192)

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

        fun addQuadV(
            a: Triple<Float, Float, Float>,
            b2: Triple<Float, Float, Float>,
            c: Triple<Float, Float, Float>,
            d: Triple<Float, Float, Float>,
            r: Float, g: Float, b: Float, em: Float = 0f
        ) {
            addQuad(
                a.first, a.second, a.third,
                b2.first, b2.second, b2.third,
                c.first, c.second, c.third,
                d.first, d.second, d.third,
                r, g, b, em
            )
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
                addQuadV(a, b2, c, d, r * shade, g * shade, b * shade, em)
            }
            q(p001, p101, p111, p011, 1.00f)
            q(p100, p000, p010, p110, 0.90f)
            q(p011, p111, p110, p010, 1.06f)
            q(p000, p100, p101, p001, 0.78f)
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

            addQuadV(d1, c1, c0, d0, r, g, b, em)
            addQuadV(a0, b0, b1, a1, r * 0.8f, g * 0.8f, b * 0.8f, em)
            addQuadV(a0, a1, d1, d0, r * 0.9f, g * 0.9f, b * 0.9f, em)
            addQuadV(b1, b0, c0, c1, r * 0.9f, g * 0.9f, b * 0.9f, em)

            if (capFront) addQuadV(a1, b1, c1, d1, r, g, b, em)
            if (capBack) addQuadV(b0, a0, d0, c0, r * 0.85f, g * 0.85f, b * 0.85f, em)
        }

        /**
         * Sleek 8-point octagonal chined cross-section lofted along Z across multiple stations.
         * Produces beveled upper/lower armor chines instead of boxy slabs.
         */
        fun addLoftedHull(
            stations: List<HullStation>,
            r: Float, g: Float, b: Float,
            bellyR: Float = r * 0.78f, bellyG: Float = g * 0.78f, bellyB: Float = b * 0.78f,
            em: Float = 0f,
            capFront: Boolean = true,
            capBack: Boolean = true
        ) {
            if (stations.size < 2) return
            fun ring(st: HullStation): List<Triple<Float, Float, Float>> = listOf(
                Triple(-st.chineW, st.yOff + st.topH, st.z),         // 0: top-left deck
                Triple(st.chineW, st.yOff + st.topH, st.z),          // 1: top-right deck
                Triple(st.halfW, st.yOff + st.topChineH, st.z),      // 2: right upper chine
                Triple(st.halfW, st.yOff - st.botChineH, st.z),      // 3: right lower chine
                Triple(st.chineW, st.yOff - st.botH, st.z),          // 4: bottom-right keel
                Triple(-st.chineW, st.yOff - st.botH, st.z),         // 5: bottom-left keel
                Triple(-st.halfW, st.yOff - st.botChineH, st.z),     // 6: left lower chine
                Triple(-st.halfW, st.yOff + st.topChineH, st.z)      // 7: left upper chine
            )

            val rings = stations.map { ring(it) }
            for (s in 0 until rings.size - 1) {
                val r0 = rings[s]
                val r1 = rings[s + 1]
                for (i in 0 until 8) {
                    val ni = (i + 1) % 8
                    val isBottom = i in 3..5
                    val cr = if (isBottom) bellyR else r * (if (i == 0) 1.04f else 0.94f)
                    val cg = if (isBottom) bellyG else g * (if (i == 0) 1.04f else 0.94f)
                    val cb = if (isBottom) bellyB else b * (if (i == 0) 1.04f else 0.94f)
                    // Outward winding from station s (back) to s+1 (front +Z)
                    addQuadV(r0[ni], r0[i], r1[i], r1[ni], cr.coerceAtMost(1f), cg.coerceAtMost(1f), cb.coerceAtMost(1f), em)
                }
            }
            if (capBack) {
                val back = rings.first()
                for (i in 1 until 7) {
                    addTri(
                        back[0].first, back[0].second, back[0].third,
                        back[i].first, back[i].second, back[i].third,
                        back[i + 1].first, back[i + 1].second, back[i + 1].third,
                        r * 0.80f, g * 0.80f, b * 0.80f, em
                    )
                }
            }
            if (capFront) {
                val front = rings.last()
                for (i in 1 until 7) {
                    addTri(
                        front[0].first, front[0].second, front[0].third,
                        front[i + 1].first, front[i + 1].second, front[i + 1].third,
                        front[i].first, front[i].second, front[i].third,
                        r * 0.98f, g * 0.98f, b * 0.98f, em
                    )
                }
            }
        }

        /** Swept tapered beveled airfoil wing extending from rootX to tipX on left (-1) or right (+1). */
        fun addSweptWing(
            side: Float, // -1f = port, +1f = starboard
            rootX: Float, rootZFront: Float, rootZBack: Float, rootY: Float, rootThick: Float,
            tipX: Float, tipZFront: Float, tipZBack: Float, tipY: Float, tipThick: Float,
            r: Float, g: Float, b: Float, em: Float = 0f
        ) {
            val rfT = Triple(side * rootX, rootY + rootThick, rootZFront)
            val rbT = Triple(side * rootX, rootY + rootThick, rootZBack)
            val rfB = Triple(side * rootX, rootY - rootThick, rootZFront)
            val rbB = Triple(side * rootX, rootY - rootThick, rootZBack)

            val tfT = Triple(side * tipX, tipY + tipThick, tipZFront)
            val tbT = Triple(side * tipX, tipY + tipThick, tipZBack)
            val tfB = Triple(side * tipX, tipY - tipThick, tipZFront)
            val tbB = Triple(side * tipX, tipY - tipThick, tipZBack)

            if (side > 0f) {
                addQuadV(rfT, rbT, tbT, tfT, r * 1.05f, g * 1.05f, b * 1.05f, em) // top
                addQuadV(rbB, rfB, tfB, tbB, r * 0.78f, g * 0.78f, b * 0.78f, em) // bottom
                addQuadV(rfB, rfT, tfT, tfB, r * 0.96f, g * 0.96f, b * 0.96f, em) // leading edge
                addQuadV(rbT, rbB, tbB, tbT, r * 0.84f, g * 0.84f, b * 0.84f, em) // trailing edge
                addQuadV(tfB, tfT, tbT, tbB, r * 0.92f, g * 0.92f, b * 0.92f, em) // tip
            } else {
                addQuadV(rbT, rfT, tfT, tbT, r * 1.05f, g * 1.05f, b * 1.05f, em) // top
                addQuadV(rfB, rbB, tbB, tfB, r * 0.78f, g * 0.78f, b * 0.78f, em) // bottom
                addQuadV(rfT, rfB, tfB, tfT, r * 0.96f, g * 0.96f, b * 0.96f, em) // leading edge
                addQuadV(rbB, rbT, tbT, tbB, r * 0.84f, g * 0.84f, b * 0.84f, em) // trailing edge
                addQuadV(tfT, tfB, tbB, tbT, r * 0.92f, g * 0.92f, b * 0.92f, em) // tip
            }
        }

        /** Smooth-normal vertical (Y-axis) cylinder / frustum. */
        fun addCylinderY(
            cx: Float, y0: Float, y1: Float, cz: Float,
            r0: Float, r1: Float, segs: Int,
            r: Float, g: Float, b: Float, em: Float = 0f,
            capTop: Boolean = true, capBot: Boolean = true,
            smoothNormals: Boolean = false
        ) {
            for (i in 0 until segs) {
                val a0 = (2.0 * PI * i / segs).toFloat()
                val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                if (smoothNormals) {
                    val dy = (y1 - y0).coerceAtLeast(1e-4f)
                    val slope = (r0 - r1) / dy
                    fun pushSmooth(px: Float, py: Float, pz: Float, nx0: Float, nz0: Float) {
                        val len = sqrt(nx0 * nx0 + slope * slope + nz0 * nz0).coerceAtLeast(1e-4f)
                        pushVertex(px, py, pz, nx0 / len, slope / len, nz0 / len, r, g, b, em)
                    }
                    val p00 = Triple(cx + r0 * c0, y0, cz + r0 * s0)
                    val p01 = Triple(cx + r0 * c1, y0, cz + r0 * s1)
                    val p11 = Triple(cx + r1 * c1, y1, cz + r1 * s1)
                    val p10 = Triple(cx + r1 * c0, y1, cz + r1 * s0)
                    pushSmooth(p00.first, p00.second, p00.third, c0, s0)
                    pushSmooth(p01.first, p01.second, p01.third, c1, s1)
                    pushSmooth(p11.first, p11.second, p11.third, c1, s1)
                    pushSmooth(p00.first, p00.second, p00.third, c0, s0)
                    pushSmooth(p11.first, p11.second, p11.third, c1, s1)
                    pushSmooth(p10.first, p10.second, p10.third, c0, s0)
                } else {
                    addQuad(
                        cx + r0 * c0, y0, cz + r0 * s0,
                        cx + r0 * c1, y0, cz + r0 * s1,
                        cx + r1 * c1, y1, cz + r1 * s1,
                        cx + r1 * c0, y1, cz + r1 * s0,
                        r, g, b, em
                    )
                }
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
            capFront: Boolean = true, capBack: Boolean = true,
            smoothNormals: Boolean = false
        ) {
            for (i in 0 until segs) {
                val a0 = (2.0 * PI * i / segs).toFloat()
                val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                if (smoothNormals) {
                    val dz = (z1 - z0).coerceAtLeast(1e-4f)
                    val slope = (r0 - r1) / dz
                    fun pushSmooth(px: Float, py: Float, pz: Float, nx0: Float, ny0: Float) {
                        val len = sqrt(nx0 * nx0 + ny0 * ny0 + slope * slope).coerceAtLeast(1e-4f)
                        pushVertex(px, py, pz, nx0 / len, ny0 / len, slope / len, r, g, b, em)
                    }
                    pushSmooth(cx + r0 * c0, cy + r0 * s0, z0, c0, s0)
                    pushSmooth(cx + r1 * c0, cy + r1 * s0, z1, c0, s0)
                    pushSmooth(cx + r1 * c1, cy + r1 * s1, z1, c1, s1)
                    pushSmooth(cx + r0 * c0, cy + r0 * s0, z0, c0, s0)
                    pushSmooth(cx + r1 * c1, cy + r1 * s1, z1, c1, s1)
                    pushSmooth(cx + r0 * c1, cy + r0 * s1, z0, c1, s1)
                } else {
                    addQuad(
                        cx + r0 * c0, cy + r0 * s0, z0,
                        cx + r1 * c0, cy + r1 * s0, z1,
                        cx + r1 * c1, cy + r1 * s1, z1,
                        cx + r0 * c1, cy + r0 * s1, z0,
                        r, g, b, em
                    )
                }
                if (capFront && r1 > 0.001f) {
                    addTri(cx, cy, z1, cx + r1 * c0, cy + r1 * s0, z1, cx + r1 * c1, cy + r1 * s1, z1, r, g, b, em)
                }
                if (capBack && r0 > 0.001f) {
                    addTri(cx, cy, z0, cx + r0 * c1, cy + r0 * s1, z0, cx + r0 * c0, cy + r0 * s0, z0, r * 0.75f, g * 0.75f, b * 0.75f, em)
                }
            }
        }

        /** Armored thruster nacelle with recessed dark inner shroud and glowing plasma turbine core. */
        fun addEngineNacelle(
            cx: Float, cy: Float, zBack: Float, zFront: Float,
            radius: Float,
            cowlingColor: Triple<Float, Float, Float>,
            glowColor: Triple<Float, Float, Float>,
            em: Float = 1.65f
        ) {
            // Outer cowling sleeve
            addCylinderZ(
                cx, cy, zBack, zFront,
                radius * 0.92f, radius, 12,
                cowlingColor.first, cowlingColor.second, cowlingColor.third,
                capBack = false, smoothNormals = true
            )
            // Recessed dark nozzle collar
            addCylinderZ(
                cx, cy, zBack - 0.04f, zBack + 0.02f,
                radius * 0.76f, radius * 0.90f, 12,
                0.10f, 0.12f, 0.16f,
                capBack = false, capFront = false, smoothNormals = true
            )
            // Bright recessed plasma core disc
            addCylinderZ(
                cx, cy, zBack + 0.01f, zBack + 0.05f,
                radius * 0.66f, radius * 0.66f, 12,
                glowColor.first, glowColor.second, glowColor.third,
                em = em, capFront = false, capBack = true
            )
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

    /**
     * Monumental Upwell-style space cathedral Citadel:
     * 16-sided smooth stepped armored tiers, recessed lit hangar bays, radial buttress ribs,
     * lower glowing plasma reactor keel, and soaring antenna command spire.
     */
    fun createCitadelMesh(): MeshData {
        val mb = MeshBuilder()
        val obsidian = Triple(0.11f, 0.13f, 0.18f)
        val armor = Triple(0.24f, 0.28f, 0.36f)
        val titanium = Triple(0.42f, 0.47f, 0.56f)
        val bronze = Triple(0.58f, 0.44f, 0.24f)
        val cyanGlow = Triple(0.22f, 0.90f, 1.00f)
        val goldGlow = Triple(1.00f, 0.68f, 0.22f)

        // Lower reactor keel & glowing plasma core
        mb.addCylinderY(0f, -1.28f, -1.04f, 0f, 0.02f, 0.14f, 16, goldGlow.first, goldGlow.second, goldGlow.third, em = 1.65f, smoothNormals = true)
        mb.addCylinderY(0f, -1.04f, -0.52f, 0f, 0.14f, 0.38f, 16, obsidian.first, obsidian.second, obsidian.third, smoothNormals = true)
        mb.addCylinderY(0f, -0.52f, -0.26f, 0f, 0.44f, 0.56f, 16, armor.first, armor.second, armor.third, smoothNormals = true)
        // Main fluted promenade & command decks (receives procedural deck windows via matType = 3)
        mb.addCylinderY(0f, -0.26f, 0.24f, 0f, 0.60f, 0.52f, 16, titanium.first, titanium.second, titanium.third, smoothNormals = true)
        mb.addCylinderY(0f, 0.24f, 0.58f, 0f, 0.48f, 0.34f, 16, armor.first, armor.second, armor.third, smoothNormals = true)
        mb.addCylinderY(0f, 0.58f, 0.92f, 0f, 0.30f, 0.16f, 16, obsidian.first, obsidian.second, obsidian.third, smoothNormals = true)
        // Tapered cathedral command spire + needle antenna
        mb.addCylinderY(0f, 0.92f, 1.48f, 0f, 0.11f, 0.025f, 16, titanium.first, titanium.second, titanium.third, smoothNormals = true)
        mb.addCylinderY(0f, 1.48f, 1.72f, 0f, 0.026f, 0.008f, 12, cyanGlow.first, cyanGlow.second, cyanGlow.third, em = 1.8f, smoothNormals = true)

        // Illuminated deck rings & reactor containment collars
        mb.addStructuralRingXZ(-0.70f, 0.26f, 0.32f, 0.016f, 16, goldGlow.first, goldGlow.second, goldGlow.third, 1.25f)
        mb.addStructuralRingXZ(-0.04f, 0.58f, 0.63f, 0.022f, 16, cyanGlow.first, cyanGlow.second, cyanGlow.third, 1.35f)
        mb.addStructuralRingXZ(0.36f, 0.41f, 0.46f, 0.018f, 16, goldGlow.first, goldGlow.second, goldGlow.third, 1.25f)
        mb.addStructuralRingXZ(0.74f, 0.22f, 0.26f, 0.014f, 16, cyanGlow.first, cyanGlow.second, cyanGlow.third, 1.35f)
        mb.addStructuralRingXZ(1.16f, 0.08f, 0.12f, 0.012f, 12, bronze.first, bronze.second, bronze.third, 0.6f)

        // 6 vertical cathedral buttress fins around central core
        for (b in 0 until 6) {
            val ang = (b * PI / 3.0).toFloat()
            val ca = cos(ang); val sa = sin(ang)
            mb.addRotatedBox(ca * 0.54f, 0.04f, sa * 0.54f, 0.07f, 0.56f, 0.055f, rotY = -ang, r = obsidian.first, g = obsidian.second, b = obsidian.third)
            mb.addRotatedBox(ca * 0.44f, 0.60f, sa * 0.44f, 0.12f, 0.14f, 0.03f, rotY = -ang, rotZ = 0.38f, r = titanium.first, g = titanium.second, b = titanium.third)
            // Tiny amber beacon at buttress top
            mb.addRotatedBox(ca * 0.59f, 0.62f, sa * 0.59f, 0.018f, 0.025f, 0.018f, rotY = -ang, r = goldGlow.first, g = goldGlow.second, b = goldGlow.third, em = 1.5f)
        }

        // 3 sweeping cantilevered docking wings (120 degrees apart) with sculpted hangars & guide trusses
        for (k in 0 until 3) {
            val ang = (k * 2.0 * PI / 3.0).toFloat()
            val ca = cos(ang); val sa = sin(ang)
            // Main armored wing deck
            mb.addRotatedBox(ca * 0.96f, 0.01f, sa * 0.96f, 0.62f, 0.075f, 0.21f, rotY = -ang, r = armor.first, g = armor.second, b = armor.third)
            // Upper & lower support trusses
            mb.addRotatedBox(ca * 0.80f, 0.16f, sa * 0.80f, 0.42f, 0.055f, 0.09f, rotY = -ang, rotZ = -0.14f, r = obsidian.first, g = obsidian.second, b = obsidian.third)
            mb.addRotatedBox(ca * 0.78f, -0.13f, sa * 0.78f, 0.38f, 0.045f, 0.08f, rotY = -ang, rotZ = 0.16f, r = obsidian.first, g = obsidian.second, b = obsidian.third)
            // Flank wingtip stabilizer fins
            mb.addRotatedBox(ca * 1.46f - sa * 0.20f, 0.03f, sa * 1.46f + ca * 0.20f, 0.16f, 0.12f, 0.025f, rotY = -ang, r = titanium.first, g = titanium.second, b = titanium.third)
            mb.addRotatedBox(ca * 1.46f + sa * 0.20f, 0.03f, sa * 1.46f - ca * 0.20f, 0.16f, 0.12f, 0.025f, rotY = -ang, r = titanium.first, g = titanium.second, b = titanium.third)
            // Recessed bright cyan hangar aperture
            mb.addRotatedBox(ca * 1.54f, 0.01f, sa * 1.54f, 0.035f, 0.045f, 0.14f, rotY = -ang, r = cyanGlow.first, g = cyanGlow.second, b = cyanGlow.third, em = 1.75f)
            // Runway guide strips
            mb.addRotatedBox(ca * 1.08f, 0.092f, sa * 1.08f, 0.45f, 0.010f, 0.022f, rotY = -ang, r = goldGlow.first, g = goldGlow.second, b = goldGlow.third, em = 1.35f)
        }
        return mb.build()
    }

    /** Counter-rotating outer orbital defense collar around Citadels. */
    fun createCitadelOuterRingMesh(): MeshData {
        val mb = MeshBuilder()
        val dark = Triple(0.16f, 0.19f, 0.25f)
        val trim = Triple(0.45f, 0.50f, 0.58f)
        val cyan = Triple(0.22f, 0.88f, 1.00f)
        val gold = Triple(1.00f, 0.66f, 0.20f)

        mb.addStructuralRingXZ(-0.08f, 1.18f, 1.32f, 0.038f, 24, dark.first, dark.second, dark.third)
        mb.addStructuralRingXZ(-0.08f, 1.14f, 1.18f, 0.015f, 24, cyan.first, cyan.second, cyan.third, 1.3f)

        for (i in 0 until 8) {
            val a = (i * PI / 4.0).toFloat()
            val ca = cos(a); val sa = sin(a)
            mb.addRotatedBox(ca * 1.25f, -0.08f, sa * 1.25f, 0.11f, 0.065f, 0.08f, rotY = -a, r = trim.first, g = trim.second, b = trim.third)
            if (i % 2 == 0) {
                mb.addRotatedBox(ca * 1.34f, -0.08f, sa * 1.34f, 0.025f, 0.035f, 0.025f, rotY = -a, r = gold.first, g = gold.second, b = gold.third, em = 1.6f)
            }
        }
        return mb.build()
    }

    /** Heavy armored double-ring Stargate with 4 radial accelerator pylons. */
    fun createStargateMesh(): MeshData {
        val mb = MeshBuilder()
        val steel = Triple(0.36f, 0.42f, 0.50f)
        val dark = Triple(0.14f, 0.17f, 0.22f)
        val cyan = Triple(0.22f, 0.88f, 1.00f)
        val amber = Triple(1.00f, 0.64f, 0.18f)

        val segs = 32
        for (i in 0 until segs) {
            val a = (2.0 * PI * i / segs).toFloat()
            val ca = cos(a); val sa = sin(a)
            mb.addRotatedBox(ca * 1.08f, sa * 1.08f, 0f, 0.14f, 0.12f, 0.22f, rotZ = a, r = steel.first, g = steel.second, b = steel.third)
            mb.addRotatedBox(ca * 0.96f, sa * 0.96f, 0f, 0.04f, 0.11f, 0.26f, rotZ = a, r = dark.first, g = dark.second, b = dark.third)
            mb.addRotatedBox(ca * 0.89f, sa * 0.89f, 0f, 0.032f, 0.10f, 0.08f, rotZ = a, r = cyan.first, g = cyan.second, b = cyan.third, em = 1.5f)
        }
        for (p in 0 until 4) {
            val a = (p * PI / 2.0 + PI / 4.0).toFloat()
            val ca = cos(a); val sa = sin(a)
            mb.addRotatedBox(ca * 1.32f, sa * 1.32f, 0f, 0.30f, 0.10f, 0.34f, rotZ = a, r = dark.first, g = dark.second, b = dark.third)
            mb.addRotatedBox(ca * 1.12f, sa * 1.12f, 0f, 0.18f, 0.04f, 0.38f, rotZ = a, r = cyan.first, g = cyan.second, b = cyan.third, em = 1.55f)
            mb.addRotatedBox(ca * 1.60f, sa * 1.60f, 0f, 0.04f, 0.03f, 0.04f, rotZ = a, r = amber.first, g = amber.second, b = amber.third, em = 1.6f)
        }
        return mb.build()
    }

    /** Player ship meshes by hullShapeId (0..7) pointing along +Z. */
    fun createShipMesh(hullShapeId: Int): MeshData {
        val mb = MeshBuilder()
        val hullDark = Triple(0.18f, 0.22f, 0.28f)
        val hullMid = Triple(0.36f, 0.42f, 0.50f)
        val hullLight = Triple(0.64f, 0.69f, 0.76f)
        val indOrange = Triple(0.86f, 0.48f, 0.14f)
        val indGold = Triple(0.95f, 0.68f, 0.24f)
        val cyan = Triple(0.24f, 0.90f, 1.00f)
        val amber = Triple(1.00f, 0.62f, 0.18f)
        val portRed = Triple(1.00f, 0.22f, 0.22f)
        val stbdGreen = Triple(0.20f, 0.95f, 0.48f)

        when (hullShapeId) {
            1 -> {
                // Mining Frigate (Prospector / Harvester) - rugged industrial Venture-inspired twin-boom rig
                mb.addLoftedHull(
                    listOf(
                        HullStation(-0.92f, 0.34f, 0.20f, 0.20f, 0.16f),
                        HullStation(-0.30f, 0.42f, 0.26f, 0.24f, 0.20f),
                        HullStation(0.32f, 0.32f, 0.18f, 0.20f, 0.16f),
                        HullStation(0.62f, 0.18f, 0.10f, 0.12f, 0.10f)
                    ),
                    indOrange.first, indOrange.second, indOrange.third
                )
                // Twin forward mining booms + recessed emitter tips
                for (side in listOf(-1f, 1f)) {
                    mb.addBox(side * 0.46f, -0.02f, 0.58f, 0.12f, 0.10f, 0.68f, indGold.first, indGold.second, indGold.third)
                    mb.addBox(side * 0.46f, 0.08f, 0.45f, 0.06f, 0.03f, 0.42f, hullDark.first, hullDark.second, hullDark.third)
                    mb.addBox(side * 0.46f, -0.02f, 1.28f, 0.07f, 0.07f, 0.05f, cyan.first, cyan.second, cyan.third, 1.6f)
                }
                // Dorsal ore canister & armored bridge visor
                mb.addCylinderZ(0f, 0.28f, -0.72f, 0.02f, 0.17f, 0.17f, 10, hullDark.first, hullDark.second, hullDark.third, smoothNormals = true)
                mb.addBox(0f, 0.23f, 0.22f, 0.16f, 0.07f, 0.16f, hullMid.first, hullMid.second, hullMid.third)
                mb.addBox(0f, 0.24f, 0.36f, 0.13f, 0.028f, 0.03f, cyan.first, cyan.second, cyan.third, 1.55f)
                // Twin armored engine nacelles
                mb.addEngineNacelle(-0.24f, 0f, -1.08f, -0.78f, 0.14f, hullDark, amber, 1.7f)
                mb.addEngineNacelle(0.24f, 0f, -1.08f, -0.78f, 0.14f, hullDark, amber, 1.7f)
            }
            2 -> {
                // Mining Barge / Exhumer - wide heavy industrial strip-miner platform
                mb.addLoftedHull(
                    listOf(
                        HullStation(-1.05f, 0.48f, 0.30f, 0.28f, 0.22f),
                        HullStation(-0.25f, 0.58f, 0.38f, 0.30f, 0.24f),
                        HullStation(0.50f, 0.44f, 0.28f, 0.24f, 0.18f),
                        HullStation(0.85f, 0.26f, 0.15f, 0.14f, 0.12f)
                    ),
                    indOrange.first, indOrange.second, indOrange.third
                )
                for (side in listOf(-1f, 1f)) {
                    mb.addBox(side * 0.65f, -0.02f, 0.66f, 0.15f, 0.14f, 0.78f, hullDark.first, hullDark.second, hullDark.third)
                    mb.addBox(side * 0.65f, -0.02f, 1.46f, 0.09f, 0.09f, 0.06f, cyan.first, cyan.second, cyan.third, 1.6f)
                    mb.addCylinderZ(side * 0.25f, 0.33f, -0.82f, 0.16f, 0.16f, 0.16f, 12, indGold.first, indGold.second, indGold.third, smoothNormals = true)
                }
                mb.addBox(0f, 0.39f, -0.45f, 0.22f, 0.11f, 0.24f, hullLight.first, hullLight.second, hullLight.third)
                mb.addBox(0f, 0.41f, -0.20f, 0.18f, 0.035f, 0.03f, cyan.first, cyan.second, cyan.third, 1.6f)
                for (tx in listOf(-0.38f, -0.14f, 0.14f, 0.38f)) {
                    mb.addEngineNacelle(tx, -0.02f, -1.16f, -0.92f, 0.105f, hullDark, amber, 1.7f)
                }
            }
            3 -> {
                // Combat Frigate / Destroyer - split-prow railgun interceptor
                mb.addLoftedHull(
                    listOf(
                        HullStation(-1.02f, 0.30f, 0.18f, 0.18f, 0.14f),
                        HullStation(-0.20f, 0.38f, 0.22f, 0.20f, 0.15f),
                        HullStation(0.65f, 0.18f, 0.10f, 0.12f, 0.10f),
                        HullStation(1.42f, 0.05f, 0.03f, 0.04f, 0.04f)
                    ),
                    hullLight.first, hullLight.second, hullLight.third
                )
                for (side in listOf(-1f, 1f)) {
                    mb.addBox(side * 0.22f, 0f, 0.86f, 0.065f, 0.055f, 0.52f, hullDark.first, hullDark.second, hullDark.third)
                    mb.addSweptWing(side, 0.30f, 0.05f, -0.68f, -0.02f, 0.035f, 0.98f, -0.45f, -0.92f, -0.06f, 0.016f, hullMid.first, hullMid.second, hullMid.third)
                    mb.addBox(side * 0.62f, 0.02f, -0.52f, 0.20f, 0.015f, 0.03f, amber.first, amber.second, amber.third, 1.25f)
                }
                mb.addBox(0f, 0.16f, 0.24f, 0.095f, 0.045f, 0.22f, hullDark.first, hullDark.second, hullDark.third)
                mb.addBox(0f, 0.175f, 0.36f, 0.075f, 0.022f, 0.11f, cyan.first, cyan.second, cyan.third, 1.65f)
                mb.addEngineNacelle(-0.18f, 0f, -1.12f, -0.88f, 0.115f, hullDark, cyan, 1.75f)
                mb.addEngineNacelle(0.18f, 0f, -1.12f, -0.88f, 0.115f, hullDark, cyan, 1.75f)
            }
            4 -> {
                // Cruiser / Battlecruiser - layered armored warship
                mb.addLoftedHull(
                    listOf(
                        HullStation(-1.12f, 0.38f, 0.22f, 0.24f, 0.18f),
                        HullStation(-0.35f, 0.50f, 0.30f, 0.28f, 0.22f),
                        HullStation(0.55f, 0.36f, 0.22f, 0.22f, 0.16f),
                        HullStation(1.52f, 0.10f, 0.06f, 0.08f, 0.07f, -0.02f)
                    ),
                    hullLight.first, hullLight.second, hullLight.third
                )
                for (side in listOf(-1f, 1f)) {
                    mb.addSweptWing(side, 0.38f, 0.22f, -0.78f, 0f, 0.055f, 1.16f, -0.26f, -0.96f, -0.04f, 0.022f, hullDark.first, hullDark.second, hullDark.third)
                }
                mb.addBox(0f, 0.29f, -0.35f, 0.18f, 0.11f, 0.34f, hullMid.first, hullMid.second, hullMid.third)
                mb.addBox(0f, 0.32f, -0.02f, 0.14f, 0.032f, 0.03f, cyan.first, cyan.second, cyan.third, 1.65f)
                mb.addBox(0f, 0.23f, 0.45f, 0.055f, 0.025f, 0.55f, amber.first, amber.second, amber.third, 1.25f)
                for (tx in listOf(-0.26f, 0f, 0.26f)) {
                    mb.addEngineNacelle(tx, 0f, -1.24f, -0.98f, 0.12f, hullDark, cyan, 1.75f)
                }
            }
            5 -> {
                // Battleship (Leviathan) - colossal terraced dread-cruiser
                mb.addLoftedHull(
                    listOf(
                        HullStation(-1.32f, 0.48f, 0.28f, 0.32f, 0.24f),
                        HullStation(-0.40f, 0.62f, 0.38f, 0.36f, 0.28f),
                        HullStation(0.65f, 0.46f, 0.28f, 0.28f, 0.22f),
                        HullStation(1.75f, 0.14f, 0.08f, 0.11f, 0.09f)
                    ),
                    hullDark.first, hullDark.second, hullDark.third
                )
                for (side in listOf(-1f, 1f)) {
                    mb.addBox(side * 0.24f, 0.04f, 1.15f, 0.08f, 0.07f, 0.68f, hullMid.first, hullMid.second, hullMid.third)
                    mb.addBox(side * 0.24f, 0.04f, 1.84f, 0.045f, 0.045f, 0.05f, amber.first, amber.second, amber.third, 1.65f)
                    mb.addSweptWing(side, 0.46f, 0.28f, -0.92f, -0.02f, 0.075f, 1.44f, -0.20f, -1.08f, -0.05f, 0.025f, hullLight.first, hullLight.second, hullLight.third)
                }
                mb.addBox(0f, 0.39f, -0.52f, 0.22f, 0.16f, 0.44f, hullDark.first, hullDark.second, hullDark.third)
                mb.addBox(0f, 0.44f, -0.07f, 0.18f, 0.036f, 0.035f, cyan.first, cyan.second, cyan.third, 1.7f)
                for (tx in listOf(-0.38f, -0.14f, 0.14f, 0.38f)) {
                    mb.addEngineNacelle(tx, 0f, -1.46f, -1.18f, 0.125f, hullDark, cyan, 1.8f)
                }
            }
            6 -> {
                // Covert Explorer (Specter) - sleek stealth dart + astrometric sensor halo
                mb.addLoftedHull(
                    listOf(
                        HullStation(-0.90f, 0.28f, 0.16f, 0.14f, 0.12f),
                        HullStation(-0.10f, 0.34f, 0.20f, 0.16f, 0.13f),
                        HullStation(1.40f, 0.045f, 0.025f, 0.04f, 0.04f)
                    ),
                    0.20f, 0.26f, 0.34f
                )
                for (side in listOf(-1f, 1f)) {
                    mb.addSweptWing(side, 0.26f, 0.12f, -0.64f, 0f, 0.025f, 0.96f, -0.45f, -0.85f, 0f, 0.012f, 0.32f, 0.42f, 0.55f)
                }
                mb.addStructuralRingXZ(0f, 0.56f, 0.64f, 0.024f, 20, cyan.first, cyan.second, cyan.third, 1.55f)
                mb.addBox(0f, 0.14f, 0.35f, 0.08f, 0.028f, 0.18f, cyan.first, cyan.second, cyan.third, 1.6f)
                mb.addEngineNacelle(0f, 0f, -0.98f, -0.82f, 0.11f, hullDark, cyan, 1.8f)
            }
            7 -> {
                // Industrial Hauler (Titan Hauler) - spinal freighter with 6 glowing cargo pods
                mb.addLoftedHull(
                    listOf(
                        HullStation(-1.28f, 0.20f, 0.12f, 0.16f, 0.16f),
                        HullStation(1.24f, 0.20f, 0.12f, 0.16f, 0.16f)
                    ),
                    hullDark.first, hullDark.second, hullDark.third
                )
                for (zPos in listOf(-0.48f, 0.08f, 0.64f)) {
                    for (side in listOf(-1f, 1f)) {
                        mb.addBox(side * 0.37f, 0f, zPos, 0.17f, 0.19f, 0.21f, indOrange.first, indOrange.second, indOrange.third)
                        mb.addBox(side * 0.37f, 0.20f, zPos, 0.11f, 0.018f, 0.13f, amber.first, amber.second, amber.third, 1.3f)
                    }
                }
                mb.addBox(0f, 0.24f, 1.08f, 0.22f, 0.13f, 0.22f, hullLight.first, hullLight.second, hullLight.third)
                mb.addBox(0f, 0.26f, 1.31f, 0.17f, 0.032f, 0.03f, cyan.first, cyan.second, cyan.third, 1.6f)
                mb.addEngineNacelle(-0.22f, 0f, -1.40f, -1.16f, 0.15f, hullDark, amber, 1.75f)
                mb.addEngineNacelle(0.22f, 0f, -1.40f, -1.16f, 0.15f, hullDark, amber, 1.75f)
            }
            else -> {
                // 0: Corvette (Drifter Mk I) - sleek chined arrow interceptor with swept delta wings,
                // recessed bridge canopy, dorsal fin, port/starboard nav beacons & twin ion nacelles
                mb.addLoftedHull(
                    stations = listOf(
                        HullStation(-0.92f, 0.34f, 0.20f, 0.18f, 0.15f, 0f),
                        HullStation(-0.42f, 0.42f, 0.25f, 0.21f, 0.17f, 0f),
                        HullStation(0.24f, 0.30f, 0.18f, 0.16f, 0.13f, 0.01f),
                        HullStation(0.84f, 0.16f, 0.09f, 0.10f, 0.08f, 0.0f),
                        HullStation(1.38f, 0.045f, 0.022f, 0.045f, 0.040f, -0.015f)
                    ),
                    r = hullLight.first, g = hullLight.second, b = hullLight.third,
                    bellyR = hullDark.first, bellyG = hullDark.second, bellyB = hullDark.third
                )
                // Upper dorsal armor cowling & sleek dark canopy frame + thin cyan bridge slit
                mb.addLoftedHull(
                    stations = listOf(
                        HullStation(-0.48f, 0.16f, 0.10f, 0.08f, 0.0f, 0.19f),
                        HullStation(0.05f, 0.14f, 0.09f, 0.09f, 0.0f, 0.17f),
                        HullStation(0.56f, 0.07f, 0.04f, 0.04f, 0.0f, 0.12f)
                    ),
                    r = hullDark.first, g = hullDark.second, b = hullDark.third
                )
                mb.addBox(0f, 0.205f, 0.32f, 0.082f, 0.018f, 0.14f, cyan.first, cyan.second, cyan.third, 1.75f)
                // Dorsal spine stabilizer fin
                mb.addRotatedBox(0f, 0.27f, -0.58f, 0.022f, 0.11f, 0.26f, rotX = -0.35f, r = hullMid.first, g = hullMid.second, b = hullMid.third)
                // Twin warm orange racing stripes cleanly atop upper deck
                mb.addBox(-0.13f, 0.202f, -0.24f, 0.024f, 0.014f, 0.44f, amber.first, amber.second, amber.third, 1.45f)
                mb.addBox(0.13f, 0.202f, -0.24f, 0.024f, 0.014f, 0.44f, amber.first, amber.second, amber.third, 1.45f)
                // Swept beveled delta wings + turned-down wingtip winglets + port/starboard nav lights
                mb.addSweptWing(-1f, 0.34f, 0.08f, -0.76f, -0.02f, 0.036f, 1.04f, -0.46f, -0.94f, -0.05f, 0.016f, hullMid.first, hullMid.second, hullMid.third)
                mb.addSweptWing(1f, 0.34f, 0.08f, -0.76f, -0.02f, 0.036f, 1.04f, -0.46f, -0.94f, -0.05f, 0.016f, hullMid.first, hullMid.second, hullMid.third)
                mb.addRotatedBox(-1.05f, -0.10f, -0.72f, 0.018f, 0.08f, 0.20f, rotZ = -0.22f, r = hullDark.first, g = hullDark.second, b = hullDark.third)
                mb.addRotatedBox(1.05f, -0.10f, -0.72f, 0.018f, 0.08f, 0.20f, rotZ = 0.22f, r = hullDark.first, g = hullDark.second, b = hullDark.third)
                mb.addBox(-1.05f, -0.04f, -0.54f, 0.022f, 0.020f, 0.030f, portRed.first, portRed.second, portRed.third, 1.75f)
                mb.addBox(1.05f, -0.04f, -0.54f, 0.022f, 0.020f, 0.030f, stbdGreen.first, stbdGreen.second, stbdGreen.third, 1.75f)
                // Twin armored ion nacelles
                mb.addEngineNacelle(-0.19f, 0.01f, -1.04f, -0.78f, 0.125f, hullDark, cyan, 1.85f)
                mb.addEngineNacelle(0.19f, 0.01f, -1.04f, -0.78f, 0.125f, hullDark, cyan, 1.85f)
            }
        }
        return mb.build()
    }

    /** Aggressive obsidian & crimson pirate warship hull pointing along +Z. */
    fun createPirateShipMesh(shapeId: Int): MeshData {
        val mb = MeshBuilder()
        val obsidian = Triple(0.14f, 0.15f, 0.20f)
        val crimsonArmor = Triple(0.58f, 0.13f, 0.16f)
        val redGlow = Triple(1.00f, 0.20f, 0.20f)

        val scale = if (shapeId == 5) 1.25f else if (shapeId == 4) 1.1f else 1.0f
        mb.addLoftedHull(
            listOf(
                HullStation(-0.96f * scale, 0.34f * scale, 0.20f * scale, 0.20f * scale, 0.16f * scale),
                HullStation(-0.20f * scale, 0.36f * scale, 0.22f * scale, 0.20f * scale, 0.16f * scale),
                HullStation(0.45f * scale, 0.20f * scale, 0.12f * scale, 0.14f * scale, 0.12f * scale),
                HullStation(1.05f * scale, 0.05f * scale, 0.025f * scale, 0.05f * scale, 0.05f * scale)
            ),
            obsidian.first, obsidian.second, obsidian.third
        )
        for (side in listOf(-1f, 1f)) {
            // Forward twin swept fangs
            mb.addRotatedBox(side * 0.24f * scale, 0f, 0.74f * scale, 0.075f * scale, 0.055f * scale, 0.54f * scale, rotY = side * 0.18f, r = crimsonArmor.first, g = crimsonArmor.second, b = crimsonArmor.third)
            // Forward-swept jagged predator wings
            mb.addSweptWing(side, 0.28f * scale, 0.18f * scale, -0.45f * scale, 0.03f, 0.04f, 0.98f * scale, 0.45f * scale, 0.02f * scale, 0.12f, 0.015f, crimsonArmor.first, crimsonArmor.second, crimsonArmor.third)
        }
        // Dorsal predator spine & glowing crimson reactor slit
        mb.addRotatedBox(0f, 0.24f * scale, -0.35f * scale, 0.03f * scale, 0.12f * scale, 0.32f * scale, rotX = 0.25f, r = obsidian.first, g = obsidian.second, b = obsidian.third)
        mb.addBox(0f, 0.17f * scale, 0.14f * scale, 0.08f * scale, 0.035f, 0.26f * scale, redGlow.first, redGlow.second, redGlow.third, 1.7f)
        mb.addEngineNacelle(-0.18f * scale, 0f, -1.06f * scale, -0.84f * scale, 0.115f * scale, obsidian, redGlow, 1.8f)
        mb.addEngineNacelle(0.18f * scale, 0f, -1.06f * scale, -0.84f * scale, 0.115f * scale, obsidian, redGlow, 1.8f)
        return mb.build()
    }

    /** High-detail faceted craggy asteroid variant (variants 0..2). */
    fun createAsteroidVariant(variant: Int): MeshData {
        val mb = MeshBuilder()
        val stacks = 14
        val slices = 20
        val phase = variant * 2.17f

        fun rockPos(lat: Float, lon: Float): Triple<Float, Float, Float> {
            val cl = cos(lat); val sl = sin(lat)
            val cn = cos(lon); val sn = sin(lon)
            val x = cl * cn; val y = sl; val z = cl * sn
            val n1 = sin(x * 3.5f + phase) * cos(y * 3.1f - phase) * sin(z * 3.9f + phase)
            val n2 = sin(y * 6.8f - z * 5.4f + phase) * 0.42f
            val n3 = abs(cos(x * 10.5f + z * 9.2f - y * 7.1f)) * 0.24f
            // Subtle crater depression
            val crater = max(0f, 0.45f - hypot(x - 0.52f, y - 0.38f)) * 0.38f
            val r = (0.80f + 0.27f * n1 + 0.12f * n2 - 0.10f * n3 - crater).coerceIn(0.42f, 1.24f)
            val squashY = if (variant == 1) 0.72f else if (variant == 2) 1.08f else 0.86f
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
                val shade = (0.52f + (radAvg - 0.45f) * 0.95f).coerceIn(0.38f, 1.08f)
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
    fun createSmoothSphereMesh(stacks: Int = 32, slices: Int = 48): MeshData {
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

    /** Thin flat Saturn-style planetary ring disk with concentric density bands and Cassini gap. */
    fun createFlatRingDiskMesh(segs: Int = 72): MeshData {
        val mb = MeshBuilder()
        val bands = listOf(
            Triple(1.30f, 1.54f, 0.72f),
            Triple(1.57f, 1.84f, 1.00f),
            Triple(1.94f, 2.24f, 0.58f),
            Triple(2.26f, 2.38f, 0.28f)
        )
        for ((rIn, rOut, bright) in bands) {
            for (i in 0 until segs) {
                val a0 = (2.0 * PI * i / segs).toFloat()
                val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                mb.pushVertex(rIn * c0, 0f, rIn * s0, 0f, 1f, 0f, bright, bright * 0.94f, bright * 0.84f, 0.16f)
                mb.pushVertex(rOut * c0, 0f, rOut * s0, 0f, 1f, 0f, bright, bright * 0.94f, bright * 0.84f, 0.16f)
                mb.pushVertex(rOut * c1, 0f, rOut * s1, 0f, 1f, 0f, bright, bright * 0.94f, bright * 0.84f, 0.16f)
                mb.pushVertex(rIn * c0, 0f, rIn * s0, 0f, 1f, 0f, bright, bright * 0.94f, bright * 0.84f, 0.16f)
                mb.pushVertex(rOut * c1, 0f, rOut * s1, 0f, 1f, 0f, bright, bright * 0.94f, bright * 0.84f, 0.16f)
                mb.pushVertex(rIn * c1, 0f, rIn * s1, 0f, 1f, 0f, bright, bright * 0.94f, bright * 0.84f, 0.16f)
            }
        }
        return mb.build()
    }

    /** Sovereignty Command Hub spire with rotating armor ring & faction beacon core. */
    fun createSovHubMesh(): MeshData {
        val mb = MeshBuilder()
        val dark = Triple(0.18f, 0.21f, 0.28f)
        val gold = Triple(0.98f, 0.62f, 0.18f)
        val cyan = Triple(0.22f, 0.88f, 1.00f)
        mb.addCylinderY(0f, -1.15f, 1.15f, 0f, 0.34f, 0.14f, 12, dark.first, dark.second, dark.third, smoothNormals = true)
        mb.addStructuralRingXZ(0f, 0.72f, 0.94f, 0.07f, 16, dark.first, dark.second, dark.third)
        mb.addStructuralRingXZ(0.18f, 0.56f, 0.64f, 0.025f, 16, gold.first, gold.second, gold.third, 1.4f)
        mb.addStructuralRingXZ(-0.22f, 0.44f, 0.50f, 0.020f, 16, cyan.first, cyan.second, cyan.third, 1.3f)
        mb.addCylinderY(0f, 1.15f, 1.52f, 0f, 0.07f, 0.015f, 10, gold.first, gold.second, gold.third, 1.65f, smoothNormals = true)
        return mb.build()
    }

    /** Data/Relic Stash vault cube with armored frame & glowing holographic bands. */
    fun createStashVaultMesh(): MeshData {
        val mb = MeshBuilder()
        mb.addBox(0f, 0f, 0f, 0.40f, 0.40f, 0.40f, 0.20f, 0.26f, 0.36f)
        mb.addBox(0f, 0f, 0f, 0.45f, 0.06f, 0.45f, 0.22f, 0.90f, 1.00f, 1.55f)
        mb.addBox(0f, 0f, 0f, 0.06f, 0.45f, 0.45f, 0.22f, 0.90f, 1.00f, 1.55f)
        mb.addBox(0f, 0f, 0f, 0.45f, 0.45f, 0.06f, 0.95f, 0.62f, 0.18f, 1.25f)
        return mb.build()
    }

    /** Twisted broken hull wreckage with glowing smoldering core. */
    fun createWreckMesh(): MeshData {
        val mb = MeshBuilder()
        mb.addRotatedBox(-0.18f, 0f, 0.10f, 0.48f, 0.11f, 0.24f, rotX = 0.35f, rotY = 0.5f, r = 0.30f, g = 0.33f, b = 0.38f)
        mb.addRotatedBox(0.24f, 0.10f, -0.15f, 0.34f, 0.07f, 0.18f, rotZ = -0.45f, r = 0.42f, g = 0.30f, b = 0.24f)
        mb.addRotatedBox(-0.08f, -0.12f, -0.22f, 0.26f, 0.04f, 0.14f, rotY = -0.6f, rotZ = 0.3f, r = 0.24f, g = 0.26f, b = 0.30f)
        mb.addBox(0f, 0f, 0f, 0.09f, 0.09f, 0.09f, 1.00f, 0.48f, 0.14f, 1.5f)
        return mb.build()
    }

    /** Sleek automated Sentry Gun platform with dual rail barrels. */
    fun createSentryTurretMesh(): MeshData {
        val mb = MeshBuilder()
        mb.addCylinderY(0f, -0.58f, 0.20f, 0f, 0.46f, 0.30f, 12, 0.22f, 0.26f, 0.33f, smoothNormals = true)
        mb.addStructuralRingXZ(0.18f, 0.30f, 0.38f, 0.03f, 12, 0.22f, 0.86f, 1.0f, 1.2f)
        mb.addBox(0f, 0.34f, 0f, 0.30f, 0.16f, 0.38f, 0.42f, 0.48f, 0.58f)
        mb.addCylinderZ(-0.14f, 0.34f, 0.34f, 1.12f, 0.055f, 0.042f, 10, 0.24f, 0.86f, 1.0f, 1.25f, smoothNormals = true)
        mb.addCylinderZ(0.14f, 0.34f, 0.34f, 1.12f, 0.055f, 0.042f, 10, 0.24f, 0.86f, 1.0f, 1.25f, smoothNormals = true)
        return mb.build()
    }

    /** Sleek combat drone dart with swept wings and bright core. */
    fun createDroneMesh(): MeshData {
        val mb = MeshBuilder()
        mb.addLoftedHull(
            listOf(
                HullStation(-0.62f, 0.28f, 0.16f, 0.12f, 0.10f),
                HullStation(0.05f, 0.26f, 0.14f, 0.12f, 0.10f),
                HullStation(0.84f, 0.05f, 0.025f, 0.045f, 0.045f)
            ),
            0.34f, 0.40f, 0.48f
        )
        mb.addSweptWing(-1f, 0.20f, 0.05f, -0.35f, 0f, 0.025f, 0.68f, -0.25f, -0.52f, 0f, 0.012f, 0.20f, 0.88f, 1.0f, 1.35f)
        mb.addSweptWing(1f, 0.20f, 0.05f, -0.35f, 0f, 0.025f, 0.68f, -0.25f, -0.52f, 0f, 0.012f, 0.20f, 0.88f, 1.0f, 1.35f)
        mb.addCylinderZ(0f, 0f, -0.66f, -0.58f, 0.08f, 0.08f, 8, 0.24f, 0.90f, 1.0f, 1.6f)
        return mb.build()
    }

    /**
     * Tapered exhaust cone pointing toward -Z for additive gradient thruster plumes.
     * Local z goes from 0.0 (nozzle) to -1.0 (tail) so FX_FRAG can smoothly fade out.
     */
    fun createThrusterConeMesh(): MeshData {
        val mb = MeshBuilder()
        mb.addCylinderZ(0f, 0f, -1.0f, 0.0f, 0.02f, 0.34f, 14, 1f, 1f, 1f, 1f, capFront = false, capBack = false, smoothNormals = true)
        mb.addCylinderZ(0f, 0f, -0.58f, 0.0f, 0.01f, 0.20f, 12, 1f, 1f, 1f, 1.4f, capFront = false, capBack = false, smoothNormals = true)
        return mb.build()
    }

    /** Flat disc in XY plane for Stargate portal vortex. */
    fun createPortalDiscMesh(segs: Int = 48): MeshData {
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
    fun createCircleLineBuffer(segments: Int = 96): Pair<FloatBuffer, Int> {
        val arr = FloatArray(segments * 3)
        for (i in 0 until segments) {
            val a = (2.0 * PI * i / segments).toFloat()
            arr[i * 3] = cos(a)
            arr[i * 3 + 1] = 0f
            arr[i * 3 + 2] = sin(a)
        }
        return toFloatBuffer(arr) to segments
    }

    /** Cardinal and intercardinal tick marks for the ship's tactical ecliptic ring. */
    fun createTacticalTicksBuffer(): Pair<FloatBuffer, Int> {
        val verts = ArrayList<Float>()
        for (i in 0 until 16) {
            val a = (2.0 * PI * i / 16.0).toFloat()
            val ca = cos(a); val sa = sin(a)
            val rIn = if (i % 4 == 0) 0.86f else 0.94f
            val rOut = 1.04f
            verts.add(ca * rIn); verts.add(0f); verts.add(sa * rIn)
            verts.add(ca * rOut); verts.add(0f); verts.add(sa * rOut)
        }
        val arr = FloatArray(verts.size) { verts[it] }
        return toFloatBuffer(arr) to (arr.size / 3)
    }

    /** 3D space dust motes (positions in [-22..22] x [-13..13] x [-22..22]) for parallax feel. */
    fun createSpaceDustPoints(count: Int = 260): Pair<FloatBuffer, Int> {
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
