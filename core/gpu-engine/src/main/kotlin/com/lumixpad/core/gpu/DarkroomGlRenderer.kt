package com.lumixpad.core.gpu

import android.content.Context
import android.opengl.GLES32
import android.opengl.GLSurfaceView
import com.lumixpad.core.model.EditParams
import com.lumixpad.core.model.LutInputSpace
import com.lumixpad.core.model.PortraitAnalysisResult
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * OpenGL ES 3.2 暗房实时渲染器：
 * - 64x64 局部液化网格（Vertex Shader 执行脸型与五官塑形）
 * - RGBA16F 线性光影 + OKLab 色彩 + 四面体 3D LUT + R8 精准面部肤色蒙版
 */
class DarkroomGlRenderer(private val context: Context) : GLSurfaceView.Renderer {

    @Volatile var editParams: EditParams = EditParams()
    @Volatile var portraitAnalysis: PortraitAnalysisResult? = null
    @Volatile var showSkinMask: Boolean = false
    @Volatile var splitCompare: Boolean = false
    @Volatile var splitRatio: Float = 0.5f

    private var programId: Int = 0
    private var vaoId: Int = 0
    private var indexCount: Int = 0

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES32.glClearColor(0.078f, 0.078f, 0.078f, 1.0f) // #141414 暗房中性灰
        val vertSrc = context.assets.open("shaders/portrait_liquify.vert").bufferedReader().use { it.readText() }
        val fragSrc = context.assets.open("shaders/darkroom_pro_color.frag").bufferedReader().use { it.readText() }
        programId = linkProgram(vertSrc, fragSrc)
        buildLiquifyGridMesh(cols = 64, rows = 64)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES32.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES32.glClear(GLES32.GL_COLOR_BUFFER_BIT)
        if (programId == 0 || vaoId == 0) return

        GLES32.glUseProgram(programId)
        bindUniforms()

        GLES32.glBindVertexArray(vaoId)
        GLES32.glDrawElements(GLES32.GL_TRIANGLES, indexCount, GLES32.GL_UNSIGNED_INT, 0)
        GLES32.glBindVertexArray(0)
    }

    private fun bindUniforms() {
        val p = editParams
        val setF = { name: String, v: Float -> GLES32.glUniform1f(GLES32.glGetUniformLocation(programId, name), v) }
        val setI = { name: String, v: Int -> GLES32.glUniform1i(GLES32.glGetUniformLocation(programId, name), v) }

        // 光影 & 色彩
        setF("uExposureEv", p.light.exposureEv)
        setF("uContrast", p.light.contrast / 100f)
        setF("uHighlights", p.light.highlights / 100f)
        setF("uShadows", p.light.shadows / 100f)
        setF("uWhites", p.light.whites / 100f)
        setF("uBlacks", p.light.blacks / 100f)
        setF("uFilmicShoulder", p.light.filmicShoulder)

        setF("uTempShift", p.color.tempKelvinShift / 100f)
        setF("uTintShift", p.color.tintShift / 100f)
        setF("uVibrance", p.color.vibrance / 100f)
        setF("uSaturation", p.color.saturation / 100f)
        setF("uColorDensity", p.color.colorDensity / 100f)

        // 人像液化与肤质
        setF("uFaceSlim", p.portrait.faceSlim / 100f)
        setF("uFaceNarrow", p.portrait.faceNarrow / 100f)
        setF("uCheekbone", p.portrait.cheekbone / 100f)
        setF("uJawline", p.portrait.jawline / 100f)
        setF("uChinLength", p.portrait.chinLength / 50f)
        setF("uDoubleChin", p.portrait.doubleChin / 100f)
        setF("uEyeEnlarge", p.portrait.eyeEnlarge / 100f)
        setF("uEyeDistance", p.portrait.eyeDistance / 50f)
        setF("uNoseSlim", p.portrait.noseSlim / 100f)
        setF("uMouthSmile", p.portrait.mouthSmile / 100f)
        setF("uLipPlump", p.portrait.lipPlump / 50f)

        setF("uSkinSmooth", p.portrait.skinSmooth / 100f)
        setF("uTextureKeep", p.portrait.textureKeep / 100f)
        setF("uShineRemove", p.portrait.shineRemove / 100f)
        setF("uSkinBright", p.portrait.skinBright / 50f)
        setF("uSkinRosy", p.portrait.skinRosy / 50f)
        setF("uSoftMist", p.portrait.softMist / 100f)
        setF("uVignette", p.portrait.portraitVignette / 100f)

        // LUT 与辅助显示
        setI("uHasLut", if (p.lut.cubeFilePath != null) 1 else 0)
        setI("uLutInputSpace", if (p.lut.inputSpace == LutInputSpace.PANASONIC_VLOG_VGAMUT) 0 else 1)
        setF("uLutStrength", p.lut.strength / 100f)
        setI("uLutColorOnly", if (p.lut.colorOnlyBlend) 1 else 0)
        setI("uShowSkinMask", if (showSkinMask) 1 else 0)
        setI("uSplitCompare", if (splitCompare) 1 else 0)
        setF("uSplitRatio", splitRatio)

        val lm = portraitAnalysis?.landmarks478.orEmpty()
        setI("uHasFace", if (lm.size >= 468) 1 else 0)
        if (lm.size >= 468) {
            val setPt = { name: String, idx: Int ->
                GLES32.glUniform2f(GLES32.glGetUniformLocation(programId, name), lm[idx].x, lm[idx].y)
            }
            setPt("uLeftEye", 159)
            setPt("uRightEye", 386)
            setPt("uNose", 4)
            setPt("uMouth", 13)
            setPt("uLeftCheek", 234)
            setPt("uRightCheek", 454)
            setPt("uLeftJaw", 172)
            setPt("uRightJaw", 397)
            setPt("uChin", 152)
        }
    }

    private fun buildLiquifyGridMesh(cols: Int, rows: Int) {
        val verts = FloatArray((cols + 1) * (rows + 1) * 4)
        var vIdx = 0
        for (r in 0..rows) {
            val v = r.toFloat() / rows
            val y = 1f - 2f * v
            for (c in 0..cols) {
                val u = c.toFloat() / cols
                val x = -1f + 2f * u
                verts[vIdx++] = x
                verts[vIdx++] = y
                verts[vIdx++] = u
                verts[vIdx++] = v
            }
        }
        val indices = IntArray(cols * rows * 6)
        var iIdx = 0
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val tl = r * (cols + 1) + c
                val tr = tl + 1
                val bl = tl + (cols + 1)
                val br = bl + 1
                indices[iIdx++] = tl; indices[iIdx++] = bl; indices[iIdx++] = tr
                indices[iIdx++] = tr; indices[iIdx++] = bl; indices[iIdx++] = br
            }
        }
        indexCount = indices.size

        val vao = IntArray(1); val vbo = IntArray(1); val ebo = IntArray(1)
        GLES32.glGenVertexArrays(1, vao, 0)
        GLES32.glGenBuffers(1, vbo, 0)
        GLES32.glGenBuffers(1, ebo, 0)
        vaoId = vao[0]

        GLES32.glBindVertexArray(vaoId)
        val vBuf: FloatBuffer = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(verts).apply { rewind() }
        GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, vbo[0])
        GLES32.glBufferData(GLES32.GL_ARRAY_BUFFER, verts.size * 4, vBuf, GLES32.GL_STATIC_DRAW)

        val iBuf: IntBuffer = ByteBuffer.allocateDirect(indices.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().put(indices).apply { rewind() }
        GLES32.glBindBuffer(GLES32.GL_ELEMENT_ARRAY_BUFFER, ebo[0])
        GLES32.glBufferData(GLES32.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, iBuf, GLES32.GL_STATIC_DRAW)

        GLES32.glVertexAttribPointer(0, 2, GLES32.GL_FLOAT, false, 16, 0)
        GLES32.glEnableVertexAttribArray(0)
        GLES32.glVertexAttribPointer(1, 2, GLES32.GL_FLOAT, false, 16, 8)
        GLES32.glEnableVertexAttribArray(1)
        GLES32.glBindVertexArray(0)
    }

    private fun linkProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES32.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES32.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES32.glCreateProgram()
        GLES32.glAttachShader(prog, vs)
        GLES32.glAttachShader(prog, fs)
        GLES32.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val id = GLES32.glCreateShader(type)
        GLES32.glShaderSource(id, src)
        GLES32.glCompileShader(id)
        return id
    }
}
