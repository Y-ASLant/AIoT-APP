// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (GlassDock.kt) — GPL-3.0
package compose.iot.ui.theme.function

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect

private const val REFRACTION = """
uniform shader scene;
uniform float2 extent;
uniform float2 origin;
uniform float2 optics;
uniform float depth;
half4 main(float2 xy) {
    float2 p=xy-origin-extent*0.5;
    float radius=min(extent.x,extent.y)*0.5;
    float2 delta=p-clamp(p,-extent*0.5+radius,extent*0.5-radius);
    float d=length(delta);
    if (radius-d >= optics.x) return scene.eval(xy);
    float edge=clamp(1.0-(radius-d)/max(optics.x,0.001),0.0,1.0);
    float2 normal=delta/max(d,0.001);
    if (depth>0.5) { normal+=p/max(length(p),0.001); normal/=max(length(normal),0.001); }
    float bend=(1.0-sqrt(max(0.0,1.0-edge*edge)))*optics.y;
    half4 src=scene.eval(xy-normal*bend);
    float shine=edge*edge*edge*(0.05+0.21*max(0.0,dot(normal,float2(-0.6,-0.8))));
    return half4(mix(src.rgb,half3(src.a),half(shine)),src.a);
}
"""

private fun BackdropEffectScope.refract(lens: Boolean) {
    // Miuix 0.9.4 records the padded source at 1 / downscaleFactor. The bar inherits
    // the blur pass's scale, whereas the moving lens samples the original scene.
    if (lens) downscaleFactor = if (density >= 2f) 2 else 1
    val scale = downscaleFactor
    val origin = padding / scale
    val width = size.width / scale
    val height = size.height / scale
    val unit = density / scale
    runtimeShaderEffect(if (lens) "EclipseLens" else "EclipseBar", REFRACTION, "scene") {
        setFloatUniform("extent", width, height)
        setFloatUniform("origin", origin, origin)
        setFloatUniform("optics", (if (lens) 10f else 24f) * unit, (if (lens) 14f else 24f) * unit)
        setFloatUniform("depth", if (lens) 1f else 0f)
    }
}

internal fun Modifier.dockSurface(
    backdrop: LayerBackdrop?,
    shape: Shape,
    tint: Color,
    liquid: Boolean = false,
    transform: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier {
    if (backdrop == null) {
        val layer = if (transform == null) this else graphicsLayer(transform)
        return layer.background(tint, shape)
    }
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        layerBlock = transform,
        effects = {
            if (size.isSpecified) {
                blur(if (liquid) 4.dp.toPx() else 12.dp.toPx())
                if (liquid) refract(lens = false)
            }
        },
        onDrawSurface = { drawRect(tint) },
    )
}

@Composable
internal fun DockLens(
    backdrop: LayerBackdrop,
    motion: DockMotion,
    rtl: Boolean,
    dark: Boolean,
    tint: Color,
    accent: Color,
    modifier: Modifier,
) {
    val rim =
        remember(dark) {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(if (dark) .48f else .94f),
                    Color.White.copy(.10f),
                    Color.White.copy(.52f),
                ),
            )
        }
    Box(
        modifier
            .drawWithContent { if (motion.pressure > .001f) drawContent() }
            .drawBackdrop(
                backdrop = backdrop,
                shape = { CircleShape },
                layerBlock = {
                    translationX = motion.position * size.width * if (rtl) -1f else 1f
                    scaleX = motion.lensWidth(true)
                    scaleY = motion.lensHeight(true)
                    alpha = motion.pressure.coerceIn(0f, 1f)
                    shape = CircleShape
                    shadowElevation = 8.dp.toPx() * alpha
                },
                effects = { if (size.isSpecified) refract(lens = true) },
                onDrawSurface = {
                    drawRect(tint)
                    drawRect(accent.copy(.045f))
                },
            ).border(.85.dp, rim, CircleShape),
    )
}
