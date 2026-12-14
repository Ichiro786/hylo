@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package us.snakepit.hylo.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import us.snakepit.hylo.core.designsystem.color.HyloColorTokens
import us.snakepit.hylo.core.designsystem.motion.HyloMotion

/**
 * 12 curated Material 3 Expressive polygon identities for Hylo Agents (`D6`,
 * `docs/creative/DIRECTION-wave1-m3e.md`).
 *
 * This file (`ExpressivePrimitives.kt`) is the sole quarantine boundary opting into
 * [ExperimentalMaterial3ExpressiveApi].
 */
enum class AgentShapeId {
    COOKIE_9,
    SUNNY,
    SOFT_BURST,
    CLOVER_4,
    PILL,
    PENTAGON,
    GEM,
    ARCH,
    OVAL,
    SLANTED,
    FLOWER,
    HEART;

    internal fun basePolygon(): RoundedPolygon = when (this) {
        COOKIE_9 -> MaterialShapes.Cookie9Sided
        SUNNY -> MaterialShapes.Sunny
        SOFT_BURST -> MaterialShapes.SoftBurst
        CLOVER_4 -> MaterialShapes.Clover4Leaf
        PILL -> MaterialShapes.Pill
        PENTAGON -> MaterialShapes.Pentagon
        GEM -> MaterialShapes.Gem
        ARCH -> MaterialShapes.Arch
        OVAL -> MaterialShapes.Oval
        SLANTED -> MaterialShapes.Slanted
        FLOWER -> MaterialShapes.Flower
        HEART -> MaterialShapes.Heart
    }

    internal fun activeMorphPolygon(): RoundedPolygon = when (this) {
        COOKIE_9 -> MaterialShapes.Cookie12Sided
        SUNNY -> MaterialShapes.VerySunny
        SOFT_BURST -> MaterialShapes.Cookie12Sided
        CLOVER_4 -> MaterialShapes.Cookie4Sided
        PILL -> MaterialShapes.Oval
        PENTAGON -> MaterialShapes.Cookie6Sided
        GEM -> MaterialShapes.Diamond
        ARCH -> MaterialShapes.Bun
        OVAL -> MaterialShapes.Pill
        SLANTED -> MaterialShapes.Diamond
        FLOWER -> MaterialShapes.Clover8Leaf
        HEART -> MaterialShapes.Puffy
    }

    internal fun isCollapsedToCircleOrSquareOnActive(): Boolean {
        val active = activeMorphPolygon()
        return active === MaterialShapes.Circle || active === MaterialShapes.Square
    }

    internal fun createMorphShape(progress: Float): Shape = MorphPolygonShape(
        morph = Morph(start = basePolygon(), end = activeMorphPolygon()),
        progress = progress,
    )

    companion object {
        val DEFAULT: AgentShapeId = COOKIE_9

        fun fromIdOrDefault(rawId: String?): AgentShapeId {
            if (rawId.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull { it.name.equals(rawId, ignoreCase = true) } ?: DEFAULT
        }

        fun defaultForProfile(profileName: String): AgentShapeId {
            if (profileName == HyloColorTokens.DEFAULT_PROFILE_NAME) {
                return DEFAULT
            }
            val index = (profileName.hashCode() and Int.MAX_VALUE) % entries.size
            return entries[index]
        }
    }
}

/**
 * Curated polygon stamp / interactive avatar for Hylo Agent profiles and empty-hub emblems (`D6`).
 *
 * Enforces a `>= 48.dp` accessible touch target floor around the rendered [visualSize] polygon and
 * animates a spatial [Morph] between [AgentShapeId.basePolygon] and [AgentShapeId.activeMorphPolygon]
 * when [active] and [morphOnActive] are enabled.
 */
@Composable
fun AgentPolygonAvatar(
    shapeId: AgentShapeId,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    monogram: String? = null,
    active: Boolean = false,
    morphOnActive: Boolean = true,
    visualSize: Dp = 40.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    onClick: (() -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
) {
    val targetProgress = if (active && morphOnActive) 1f else 0f
    val morphProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = HyloMotion.spatialDefault(),
        label = "agent_polygon_morph",
    )
    val morph = remember(shapeId) {
        Morph(start = shapeId.basePolygon(), end = shapeId.activeMorphPolygon())
    }
    val polygonShape = remember(morph, morphProgress) {
        MorphPolygonShape(morph = morph, progress = morphProgress)
    }

    val minTouchExtent = maxOf(HyloMotion.MinimumTouchTarget, visualSize)
    val interactiveModifier = if (onClick != null) {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = minTouchExtent, minHeight = minTouchExtent)
            .then(interactiveModifier)
            .semantics(mergeDescendants = true) {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .clip(polygonShape)
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            if (content != null) {
                content()
            } else if (!monogram.isNullOrBlank()) {
                Text(
                    text = monogram.take(2),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Stable Hylo wrapper around M3 Expressive [LoadingIndicator] (`D6`).
 */
@Composable
fun HyloLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    contentDescription: String? = "Loading",
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    LoadingIndicator(
        modifier = modifier.then(semanticsModifier),
        color = color,
    )
}

/**
 * Determinate progress overload of [HyloLoadingIndicator] (`D6`).
 */
@Composable
fun HyloLoadingIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    contentDescription: String? = "Loading",
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    LoadingIndicator(
        progress = progress,
        modifier = modifier.then(semanticsModifier),
        color = color,
    )
}

/**
 * Stable Hylo wrapper around M3 Expressive [ContainedLoadingIndicator] (`D6`).
 */
@Composable
fun HyloContainedLoadingIndicator(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    containerShape: Shape = LoadingIndicatorDefaults.containerShape,
    contentDescription: String? = "Loading",
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    ContainedLoadingIndicator(
        modifier = modifier.then(semanticsModifier),
        containerColor = containerColor,
        indicatorColor = indicatorColor,
        containerShape = containerShape,
    )
}

/**
 * Determinate progress overload of [HyloContainedLoadingIndicator] (`D6`).
 */
@Composable
fun HyloContainedLoadingIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    containerShape: Shape = LoadingIndicatorDefaults.containerShape,
    contentDescription: String? = "Loading",
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    ContainedLoadingIndicator(
        progress = progress,
        modifier = modifier.then(semanticsModifier),
        containerColor = containerColor,
        indicatorColor = indicatorColor,
        containerShape = containerShape,
    )
}

private class MorphPolygonShape(
    private val morph: Morph,
    private val progress: Float,
) : Shape {
    private val workPath = Path()

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        workPath.rewind()
        morph.toPath(progress = progress.coerceIn(0f, 1f), path = workPath)
        val scaleMatrix = Matrix().apply {
            scale(x = size.width, y = size.height)
        }
        workPath.transform(scaleMatrix)
        val boundsCenter = workPath.getBounds().center
        workPath.translate(size.center - boundsCenter)
        return Outline.Generic(workPath)
    }
}
