package studio.mubilabs.glass.live

import android.graphics.*
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShaderBindingTest {
    @Test fun recordsTransparentTabLens() {
        val program=compileInkOptics()
        program.setInputShader("ink", LinearGradient(0f,0f,16f,16f,
            Color.TRANSPARENT,Color.BLACK,Shader.TileMode.MIRROR))
        program.setFloatUniform("capsule",180f,64f,106f,83f)
        program.setFloatUniform("rim",80f,83f)
        val paint=Paint().apply { shader=program }
        val node=RenderNode("TabLens")
        node.setPosition(0,0,600,128)
        for (motion in listOf(-.78f,0f,.78f)) {
            program.setFloatUniform("optical",2f,1f,motion,0f)
            val canvas=node.beginRecording()
            try { canvas.drawRect(0f,0f,600f,128f,paint) } finally { node.endRecording() }
            assertTrue(node.hasDisplayList())
            node.discardDisplayList()
        }
    }

    @Test fun recordsMorphingLensWithLighting() {
        val shader = compileOptics()
        shader.setInputShader("scene", LinearGradient(0f,0f,400f,200f,
            Color.BLUE,Color.CYAN,Shader.TileMode.CLAMP))
        val paint = Paint().apply { this.shader = shader }
        val node = RenderNode("MubifyGlass")
        for (shape in LensShape.entries) {
            val w = shape.width * 2f
            val h = shape.height * 2f
            val pad = 12f
            shader.setFloatUniform("geom", w, h, shape.corner * 2f, pad)
            shader.setFloatUniform("look", 2f, .85f, 0f)
            shader.setFloatUniform("optical", -.60f, -.80f, .27f, .24f)
            shader.setFloatUniform("navigation", 0f)
            shader.setFloatUniform("definition", definitionGain(.9f))
            shader.setFloatUniform("refraction", 1f)
            shader.setFloatUniform("liquid", 0f, .62f)
            shader.setFloatUniform("contour", 0f, 0f)
            shader.setFloatUniform("prism", .74f, -.20f)
            node.setPosition(0,0,w.toInt()+24,h.toInt()+24)
            val canvas = node.beginRecording()
            try {
                assertTrue(canvas.isHardwareAccelerated)
                canvas.drawRect(pad,pad,w+pad,h+pad,paint)
            } finally { node.endRecording() }
            assertTrue(node.hasDisplayList())
            node.discardDisplayList()
        }
    }

    @Test fun recordsNavigationChannelsAndWhiteBevelTogether() {
        val program = compileOptics()
        program.setInputShader("scene", LinearGradient(0f,0f,36f,0f,
            Color.BLACK,Color.WHITE,Shader.TileMode.MIRROR))
        val paint = Paint().apply { shader = program }
        val node = RenderNode("NavPrism")
        val resting = Lens.Frame(300f,160f,2000f,20f,2f,.75f,false,4f,.055f,.29f,
            navigation=true,indicator=true)
        node.setPosition(0,0,340,200)
        for (v in listOf(0f,1f,-1f,0f)) {
            val frame=resting.withMotion(androidx.compose.ui.geometry.Offset(.78f*v,0f),v,false)
            program.setFloatUniform("geom",frame.w,frame.h,frame.radius,frame.pad)
            program.setFloatUniform("look",frame.density,frame.strength,0f)
            program.setFloatUniform("optical",-.6f,-.8f,frame.magnification,frame.tint)
            program.setFloatUniform("navigation",2f)
            program.setFloatUniform("definition",frame.definition)
            program.setFloatUniform("liquid",0f,frame.flow)
            program.setFloatUniform("contour",v, .7f*kotlin.math.abs(v))
            program.setFloatUniform("prism",frame.prismX,frame.prismY)
            val canvas=node.beginRecording()
            try { canvas.drawRect(20f,20f,320f,180f,paint) } finally { node.endRecording() }
            assertTrue(node.hasDisplayList())
            node.discardDisplayList()
        }
    }

    @Test fun sharedButtonsUseOnlyTheChosenBubbleRadius() {
        val baseline=Lens.Frame(200f,100f,500f,12f,2f,.9f,false,7f,0f,0f,
            navigation=true,button=true,navBlurPx=11f)
        assertTrue(baseline.effectiveBlur == 0f)
        val shared=baseline.copy(shared=true)
        assertTrue(shared.effectiveBlur == 11f)
        for (level in listOf(-1f,0f,Float.NaN,Float.POSITIVE_INFINITY))
            assertTrue(shared.copy(navBlurPx=level).effectiveBlur == 0f)
        assertTrue(shared.copy(navBlurPx=99f).effectiveBlur == 24f)
    }

    @Test fun buttonAndMenuReceiveOnlyExplicitLocalMotion() {
        val base=Lens.Frame(200f,100f,500f,12f,2f,.9f,false,7f,0f,0f,
            navigation=true,shared=true,navBlurPx=8f)
        val vector=androidx.compose.ui.geometry.Offset(.5f,-.75f)
        val zero=androidx.compose.ui.geometry.Offset.Zero
        assertTrue(base.withMotion(vector,1f,false,interactive=true) === base)
        for (surface in listOf(base.copy(button=true),base.copy(menu=true))) {
            assertTrue(surface.withMotion(vector,1f,false) === surface)
            assertTrue(surface.withMotion(vector,1f,true,interactive=true) === surface)
            assertTrue(surface.withMotion(zero,1f,false,interactive=true) === surface)
            val active=surface.withMotion(vector,1f,false,interactive=true)
            assertTrue(active.prismX == vector.x && active.prismY == vector.y)
            assertTrue(active.flow == 0f && active.contour == zero)
            assertTrue(active.effectiveBlur == surface.effectiveBlur)
            assertTrue(active.kind == if (surface.button) 4f else 1f)
        }
    }
}
