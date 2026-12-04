package com.xconflict.game.render

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.*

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

    private fun addTri(
        out: MutableList<Float>,
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float
    ) {
        val ux = bx - ax; val uy = by - ay; val uz = bz - az
        val vx = cx - ax; val vy = cy - ay; val vz = cz - az
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= len; ny /= len; nz /= len

        out.add(ax); out.add(ay); out.add(az); out.add(nx); out.add(ny); out.add(nz)
        out.add(bx); out.add(by); out.add(bz); out.add(nx); out.add(ny); out.add(nz)
        out.add(cx); out.add(cy); out.add(cz); out.add(nx); out.add(ny); out.add(nz)
    }

    private fun addQuad(
        out: MutableList<Float>,
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float,
        dx: Float, dy: Float, dz: Float
    ) {
        addTri(out, ax, ay, az, bx, by, bz, cx, cy, cz)
        addTri(out, ax, ay, az, cx, cy, cz, dx, dy, dz)
    }

    /** Chiseled faceted 3D asteroid mesh. */
    fun createAsteroidMesh(stacks: Int = 6, slices: Int = 9): MeshData {
        val out = mutableListOf<Float>()
        fun rockPos(lat: Float, lon: Float): Triple<Float, Float, Float> {
            val cl = cos(lat); val sl = sin(lat)
            val cn = cos(lon); val sn = sin(lon)
            val x = cl * cn; val y = sl; val z = cl * sn
            val bump = 0.84f + 0.16f * sin(x * 4.3f + y * 3.1f) * cos(z * 4.7f - x * 2.3f) +
                0.08f * sin(y * 7.1f + z * 5.2f)
            return Triple(x * bump, y * bump * 0.82f, z * bump)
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
                addQuad(
                    out,
                    p00.first, p00.second, p00.third,
                    p10.first, p10.second, p10.third,
                    p11.first, p11.second, p11.third,
                    p01.first, p01.second, p01.third
                )
            }
        }
        val arr = out.toFloatArray()
        return MeshData(toFloatBuffer(arr), arr.size / 6)
    }

    /** Smooth sphere for planets, moons, and explosions. */
    fun createSphereMesh(stacks: Int = 14, slices: Int = 20): MeshData {
        val out = mutableListOf<Float>()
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

                val p00 = Triple(cl0 * cn0, sl0, cl0 * sn0)
                val p10 = Triple(cl1 * cn0, sl1, cl1 * sn0)
                val p11 = Triple(cl1 * cn1, sl1, cl1 * sn1)
                val p01 = Triple(cl0 * cn1, sl0, cl0 * sn1)

                fun pushSmooth(p: Triple<Float, Float, Float>) {
                    out.add(p.first); out.add(p.second); out.add(p.third)
                    out.add(p.first); out.add(p.second); out.add(p.third)
                }
                pushSmooth(p00); pushSmooth(p10); pushSmooth(p11)
                pushSmooth(p00); pushSmooth(p11); pushSmooth(p01)
            }
        }
        val arr = out.toFloatArray()
        return MeshData(toFloatBuffer(arr), arr.size / 6)
    }

    /** Sleek industrial combat/frigate starship hull pointing along +Z. */
    fun createCombatShipMesh(): MeshData {
        val out = mutableListOf<Float>()
        // Forward nose pyramid
        val nose = Triple(0f, 0f, 1.35f)
        val topMid = Triple(0f, 0.28f, -0.15f)
        val botMid = Triple(0f, -0.20f, -0.15f)
        val leftWing = Triple(-0.88f, -0.05f, -0.55f)
        val rightWing = Triple(0.88f, -0.05f, -0.55f)
        val tailTop = Triple(0f, 0.20f, -0.95f)
        val tailBot = Triple(0f, -0.18f, -0.95f)
        val tailL = Triple(-0.38f, 0f, -0.95f)
        val tailR = Triple(0.38f, 0f, -0.95f)

        // Upper hull
        addTri(out, nose.first, nose.second, nose.third, leftWing.first, leftWing.second, leftWing.third, topMid.first, topMid.second, topMid.third)
        addTri(out, nose.first, nose.second, nose.third, topMid.first, topMid.second, topMid.third, rightWing.first, rightWing.second, rightWing.third)
        // Lower hull
        addTri(out, nose.first, nose.second, nose.third, botMid.first, botMid.second, botMid.third, leftWing.first, leftWing.second, leftWing.third)
        addTri(out, nose.first, nose.second, nose.third, rightWing.first, rightWing.second, rightWing.third, botMid.first, botMid.second, botMid.third)
        // Rear engine deck
        addTri(out, topMid.first, topMid.second, topMid.third, leftWing.first, leftWing.second, leftWing.third, tailL.first, tailL.second, tailL.third)
        addTri(out, topMid.first, topMid.second, topMid.third, tailL.first, tailL.second, tailL.third, tailTop.first, tailTop.second, tailTop.third)
        addTri(out, topMid.first, topMid.second, topMid.third, tailTop.first, tailTop.second, tailTop.third, tailR.first, tailR.second, tailR.third)
        addTri(out, topMid.first, topMid.second, topMid.third, tailR.first, tailR.second, tailR.third, rightWing.first, rightWing.second, rightWing.third)

        addTri(out, botMid.first, botMid.second, botMid.third, tailL.first, tailL.second, tailL.third, leftWing.first, leftWing.second, leftWing.third)
        addTri(out, botMid.first, botMid.second, botMid.third, tailBot.first, tailBot.second, tailBot.third, tailL.first, tailL.second, tailL.third)
        addTri(out, botMid.first, botMid.second, botMid.third, tailR.first, tailR.second, tailR.third, tailBot.first, tailBot.second, tailBot.third)
        addTri(out, botMid.first, botMid.second, botMid.third, rightWing.first, rightWing.second, rightWing.third, tailR.first, tailR.second, tailR.third)

        // Stern cap
        addTri(out, tailTop.first, tailTop.second, tailTop.third, tailL.first, tailL.second, tailL.third, tailBot.first, tailBot.second, tailBot.third)
        addTri(out, tailTop.first, tailTop.second, tailTop.third, tailBot.first, tailBot.second, tailBot.third, tailR.first, tailR.second, tailR.third)

        val arr = out.toFloatArray()
        return MeshData(toFloatBuffer(arr), arr.size / 6)
    }

    /** Heavy twin-boom industrial Mining Barge / Exhumer hull pointing along +Z. */
    fun createMiningShipMesh(): MeshData {
        val out = mutableListOf<Float>()
        fun addBox(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float) {
            val x0 = cx - sx; val x1 = cx + sx
            val y0 = cy - sy; val y1 = cy + sy
            val z0 = cz - sz; val z1 = cz + sz
            // Front (+Z) & Back (-Z)
            addQuad(out, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1)
            addQuad(out, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0)
            // Top (+Y) & Bottom (-Y)
            addQuad(out, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0)
            addQuad(out, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1)
            // Left (-X) & Right (+X)
            addQuad(out, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0)
            addQuad(out, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1)
        }
        // Central industrial ore hold hull
        addBox(0f, 0f, -0.25f, 0.45f, 0.28f, 0.72f)
        // Twin forward mining booms
        addBox(-0.48f, -0.02f, 0.55f, 0.16f, 0.16f, 0.65f)
        addBox(0.48f, -0.02f, 0.55f, 0.16f, 0.16f, 0.65f)
        // Elevated command bridge
        addBox(0f, 0.34f, -0.45f, 0.26f, 0.16f, 0.32f)

        val arr = out.toFloatArray()
        return MeshData(toFloatBuffer(arr), arr.size / 6)
    }

    /** Ring / Torus mesh for Stations and Stargates. */
    fun createRingMesh(majorR: Float = 1.0f, minorR: Float = 0.18f, segs: Int = 18, tubeSegs: Int = 8): MeshData {
        val out = mutableListOf<Float>()
        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i / segs).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
            for (j in 0 until tubeSegs) {
                val b0 = (2.0 * PI * j / tubeSegs).toFloat()
                val b1 = (2.0 * PI * (j + 1) / tubeSegs).toFloat()
                fun pt(a: Float, b: Float): Triple<Float, Float, Float> {
                    val r = majorR + minorR * cos(b)
                    return Triple(r * cos(a), minorR * sin(b), r * sin(a))
                }
                val p00 = pt(a0, b0)
                val p10 = pt(a1, b0)
                val p11 = pt(a1, b1)
                val p01 = pt(a0, b1)
                addQuad(
                    out,
                    p00.first, p00.second, p00.third,
                    p10.first, p10.second, p10.third,
                    p11.first, p11.second, p11.third,
                    p01.first, p01.second, p01.third
                )
            }
        }
        val arr = out.toFloatArray()
        return MeshData(toFloatBuffer(arr), arr.size / 6)
    }

    /** Octahedral crystal/spire for Stashes, Wrecks, and Sovereignty Beacons. */
    fun createSpireMesh(): MeshData {
        val out = mutableListOf<Float>()
        val top = Triple(0f, 1.35f, 0f)
        val bot = Triple(0f, -1.35f, 0f)
        val r = 0.65f
        val pts = listOf(
            Triple(r, 0f, 0f),
            Triple(0f, 0f, r),
            Triple(-r, 0f, 0f),
            Triple(0f, 0f, -r)
        )
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            addTri(out, top.first, top.second, top.third, a.first, a.second, a.third, b.first, b.second, b.third)
            addTri(out, bot.first, bot.second, bot.third, b.first, b.second, b.third, a.first, a.second, a.third)
        }
        val arr = out.toFloatArray()
        return MeshData(toFloatBuffer(arr), arr.size / 6)
    }

    /** Line-loop circle on XZ plane for tactical rings, target reticles, and scan pulse. */
    fun createCircleLineBuffer(segments: Int = 48): Pair<FloatBuffer, Int> {
        val arr = FloatArray(segments * 3)
        for (i in 0 until segments) {
            val a = (2.0 * PI * i / segments).toFloat()
            arr[i * 3] = cos(a)
            arr[i * 3 + 1] = 0f
            arr[i * 3 + 2] = sin(a)
        }
        return toFloatBuffer(arr) to segments
    }
}
