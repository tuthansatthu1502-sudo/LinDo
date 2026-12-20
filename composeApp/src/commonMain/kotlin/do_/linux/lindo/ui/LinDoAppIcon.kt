package do_.linux.lindo.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.copy.LinDoCopyEntry
import do_.linux.lindo.core.copy.LinDoMessagesCopy
import lindo.composeapp.generated.resources.Res
import lindo.composeapp.generated.resources.lindo_brand_mark
import lindo.composeapp.generated.resources.lindo_expression_happy
import lindo.composeapp.generated.resources.lindo_expression_sleepy
import lindo.composeapp.generated.resources.lindo_expression_surprised
import lindo.composeapp.generated.resources.lindo_expression_wink
import lindo.composeapp.generated.resources.lindo_icon_bolt
import lindo.composeapp.generated.resources.lindo_icon_chat
import lindo.composeapp.generated.resources.lindo_icon_code
import lindo.composeapp.generated.resources.lindo_icon_feather
import lindo.composeapp.generated.resources.lindo_linuxdo_mark
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

internal enum class LinDoIconBackground(
    val key: String,
    val labelCopy: LinDoMessagesCopy,
    val color: Color
) {
    System("system", LinDoMessagesCopy.ICON_BG_SYSTEM, Color.White),
    White("white", LinDoMessagesCopy.ICON_BG_LIGHT, Color.White),
    Black("black", LinDoMessagesCopy.ICON_BG_DARK, Color(0xFF121212)),
    Amber("amber", LinDoMessagesCopy.ICON_BG_CLASSIC, Color(0xFFF6B73C)),
    Blue("blue", LinDoMessagesCopy.ICON_BG_BLUE, Color(0xFF1677FF)),
    Green("green", LinDoMessagesCopy.ICON_BG_GREEN, Color(0xFF07C160));

    val label: String get() = labelCopy.text
    val appearanceMode: String get() = when (this) {
        System -> "system"
        Black -> "dark"
        White -> "light"
        Amber -> "amber"
        Blue -> "blue"
        Green -> "green"
    }
    val resolvedColor: Color get() = if (this == System && AppAppearance.systemDark) Black.color else color
    companion object {
        fun fromAppearance(mode: String) = when (mode) { "dark" -> Black; "light" -> White; else -> System }
    }
}

internal enum class LinDoIconArtwork(
    val key: String,
    val labelCopy: LinDoCopyEntry,
    val expression: DrawableResource? = null,
    val baseDrawable: DrawableResource? = null,
    val isMascot: Boolean = true,
    val preferredBackground: LinDoIconBackground = LinDoIconBackground.White
) {
    Happy("happy", LinDoMessagesCopy.ICON_ART_HAPPY, Res.drawable.lindo_expression_happy),
    Classic("classic", LinDoMessagesCopy.ICON_ART_CLASSIC),
    Wink("wink", LinDoMessagesCopy.ICON_ART_WINK, Res.drawable.lindo_expression_wink),
    Surprised("surprised", LinDoMessagesCopy.ICON_ART_SURPRISED, Res.drawable.lindo_expression_surprised),
    Sleepy("sleepy", LinDoMessagesCopy.ICON_ART_SLEEPY, Res.drawable.lindo_expression_sleepy),
    Official("official", LinDoCommonCopy.LINUX_DO, baseDrawable = Res.drawable.lindo_linuxdo_mark, isMascot = false),
    Code("code", LinDoMessagesCopy.ICON_ART_CODE, baseDrawable = Res.drawable.lindo_icon_code, isMascot = false),
    Feather("feather", LinDoMessagesCopy.ICON_ART_FEATHER, baseDrawable = Res.drawable.lindo_icon_feather, isMascot = false),
    Bolt("bolt", LinDoMessagesCopy.ICON_ART_BOLT, baseDrawable = Res.drawable.lindo_icon_bolt, isMascot = false, preferredBackground = LinDoIconBackground.Blue),
    Chat("chat", LinDoMessagesCopy.ICON_ART_CHAT, baseDrawable = Res.drawable.lindo_icon_chat, isMascot = false, preferredBackground = LinDoIconBackground.Green);

    val label: String get() = labelCopy.text

    val description: String
        get() = when {
            this == Official -> LinDoMessagesCopy.ICON_DESC_LOGO.text
            isMascot -> LinDoMessagesCopy.ICON_DESC_MASCOT.format(label)
            else -> LinDoMessagesCopy.ICON_DESC_OFFICE.format(label)
        }

    val backgrounds: List<LinDoIconBackground>
        get() = when (this) {
            Classic -> listOf(
                LinDoIconBackground.System,
                LinDoIconBackground.White,
                LinDoIconBackground.Black,
                LinDoIconBackground.Amber
            )
            Bolt -> listOf(
                LinDoIconBackground.Blue,
                LinDoIconBackground.System,
                LinDoIconBackground.White,
                LinDoIconBackground.Black
            )
            Chat -> listOf(
                LinDoIconBackground.Green,
                LinDoIconBackground.System,
                LinDoIconBackground.White,
                LinDoIconBackground.Black
            )
            else -> listOf(LinDoIconBackground.System, LinDoIconBackground.White, LinDoIconBackground.Black)
        }

    fun resolveDisplayedArtwork(hideMascot: Boolean): LinDoIconArtwork =
        if (hideMascot && isMascot) Official else this
}

internal data class LinDoAppIcon(val artwork: LinDoIconArtwork, val background: LinDoIconBackground) {
    init {
        require(background in artwork.backgrounds)
    }

    val key: String get() = "${artwork.key}_${background.key}"

    companion object {
        val Default = LinDoAppIcon(LinDoIconArtwork.Happy, LinDoIconBackground.System)
        val Classic = LinDoAppIcon(LinDoIconArtwork.Classic, LinDoIconBackground.Amber)
        val Choices = LinDoIconArtwork.entries.flatMap { art -> art.backgrounds.map { LinDoAppIcon(art, it) } }
    }
}

internal const val LINDO_ANDROID_MANIFEST_NAMESPACE = "do_.linux.lindo"

internal fun launcherIconComponentClassName(icon: LinDoAppIcon): String =
    "$LINDO_ANDROID_MANIFEST_NAMESPACE.LauncherIcon_${icon.key}"

internal val LocalLinDoAppIcon = staticCompositionLocalOf<LinDoAppIcon?> { null }

@Composable
internal fun LinDoIconArtworkImage(
    artwork: LinDoIconArtwork,
    modifier: Modifier,
    contentDescription: String? = artwork.description,
    respectHideMascot: Boolean = true,
    colorFilter: ColorFilter? = null
) {
    val hideMascot = LocalLinDoHideMascot.current
    val effectiveArtwork = if (respectHideMascot) artwork.resolveDisplayedArtwork(hideMascot) else artwork
    Box(modifier) {
        val base = effectiveArtwork.baseDrawable ?: Res.drawable.lindo_brand_mark
        Image(
            painterResource(base),
            contentDescription,
            Modifier.matchParentSize(),
            contentScale = ContentScale.Fit,
            colorFilter = colorFilter
        )
        effectiveArtwork.expression?.let { overlay ->
            Image(
                painterResource(overlay),
                null,
                Modifier.matchParentSize(),
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter
            )
        }
    }
}

@Composable
internal fun LinDoLauncherIconTile(
    icon: LinDoAppIcon,
    modifier: Modifier,
    respectHideMascot: Boolean = true
) {
    val palette = LocalPalette.current
    val shape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(25)
    LinDoIconArtworkImage(
        artwork = icon.artwork,
        modifier = modifier.clip(shape)
            .background(if (palette.isLightweight) palette.subtleSurface else icon.background.resolvedColor)
            .border(0.5.dp, if (palette.isLightweight) palette.hairline else Color.Black.copy(alpha = 0.12f), shape)
            .padding(4.dp),
        contentDescription = null,
        respectHideMascot = respectHideMascot
    )
}

@Composable
internal fun LinDoAppIconPage(
    current: LinDoAppIcon,
    onDismiss: () -> Unit,
    onApply: (LinDoAppIcon) -> Boolean
) {
    var pending by remember(current) { mutableStateOf(current) }
    var applyFailed by remember { mutableStateOf(false) }
    var applySucceeded by remember { mutableStateOf(false) }
    val palette = LocalPalette.current
    LinDoFullScreenPage(onBack = onDismiss) {
        LinDoPageTopBar(title = LinDoMessagesCopy.ROW_APP_ICON.text, onBack = onDismiss) {
            TextButton(
                enabled = pending != current,
                onClick = {
                    val ok = onApply(pending)
                    applyFailed = !ok
                    applySucceeded = ok
                }
            ) {
                Text(LinDoMessagesCopy.APPLY_ICON_AND_RESTART.text)
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (applySucceeded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.activeChipBg)
                        .border(0.5.dp, palette.brandGold.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "✓ ${LinDoMessagesCopy.SWITCH_ICON_APPLIED.text}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.brandGold
                    )
                }
            }
            Text(LinDoMessagesCopy.ICON_SECTION_ARTWORK.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinDoIconArtwork.entries.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { artwork ->
                            val selected = pending.artwork == artwork
                            val background = when {
                                selected -> pending.background
                                artwork == LinDoIconArtwork.Bolt || artwork == LinDoIconArtwork.Chat -> artwork.preferredBackground
                                else -> pending.background.takeIf { it in artwork.backgrounds } ?: artwork.preferredBackground
                            }
                            val choice = LinDoAppIcon(artwork, background)
                            Column(
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .selectable(selected, role = Role.RadioButton, onClick = {
                                        pending = choice
                                        applyFailed = false
                                        applySucceeded = false
                                    }).padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                val ring = RoundedCornerShape(16.dp)
                                LinDoLauncherIconTile(
                                    choice,
                                    Modifier.size(66.dp)
                                        .border(1.5.dp, if (selected) palette.accent else Color.Transparent, ring)
                                        .padding(4.dp),
                                    respectHideMascot = false
                                )
                                Text(
                                    artwork.label, fontSize = 13.sp, textAlign = TextAlign.Center,
                                    color = if (selected) palette.inkPrimary else palette.inkSecondary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                        repeat(3 - row.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            Text(LinDoMessagesCopy.ICON_SECTION_BACKGROUND.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                pending.artwork.backgrounds.forEach { background ->
                    val selected = pending.background == background
                    Row(
                        modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                            .pointerHoverIcon(PointerIcon.Hand)
                            .selectable(selected, role = Role.RadioButton, onClick = {
                                pending = pending.copy(background = background)
                                applyFailed = false
                                applySucceeded = false
                            }).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            Modifier.size(32.dp)
                                .border(2.dp, if (selected) palette.accent else Color.Transparent, CircleShape)
                                .padding(4.dp)
                                .background(background.resolvedColor, CircleShape)
                                .border(1.dp, palette.inkSecondary.copy(alpha = 0.4f), CircleShape)
                        )
                        Text(
                            background.label,
                            fontSize = 13.sp,
                            color = if (selected) palette.inkPrimary else palette.inkSecondary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
            if (applyFailed) {
                Text(LinDoMessagesCopy.SWITCH_ICON_FAILED.text, fontSize = 12.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
