package com.example.ui.dualpos

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.MmQrImageStorage
import com.example.dualpos.CustomerDisplayLanguage
import com.example.dualpos.CustomerDisplaySettings
import com.example.dualpos.WallpaperThemeStyle
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.GoldBright
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Store-branded digital idle wallpaper shown on the Customer Display tablet whenever the POS is idle.
 * Supports:
 * - Full-bleed owner-uploaded wallpaper image OR curated retail themes with subtle ambient motion
 * - Store logo, business name, branch pill, bilingual Myanmar/English welcome copy, optional promo banner
 * - Live clock & date
 * - Subtle burn-in pixel shift & dimmed Night / Closed-Store mode outside operating hours
 *
 * Also reused directly inside Dual Tablet Settings for the Owner's Idle Display Preview.
 */
@Composable
fun CustomerIdleWallpaper(
    storeName: String,
    branchName: String,
    settings: CustomerDisplaySettings?,
    isNightClosedMode: Boolean = false,
    burnInOffset: DpOffset = DpOffset(0.dp, 0.dp),
    modifier: Modifier = Modifier
) {
    val resolvedName = settings?.storeName?.takeIf { it.isNotBlank() }
        ?: storeName.ifBlank { "My POS Store" }
    val themeStyle = settings?.parsedThemeStyle ?: WallpaperThemeStyle.MIDNIGHT_GOLD
    val displayLang = settings?.parsedDisplayLanguage ?: CustomerDisplayLanguage.BILINGUAL
    val welcomeMy = settings?.welcomeTextMy?.takeIf { it.isNotBlank() } ?: CustomerDisplaySettings.DEFAULT_WELCOME_MY
    val welcomeEn = settings?.welcomeTextEn?.takeIf { it.isNotBlank() } ?: CustomerDisplaySettings.DEFAULT_WELCOME_EN
    val promoText = settings?.promoBannerText.orEmpty().trim()
    val closedMessage = settings?.closedStoreMessage?.takeIf { it.isNotBlank() } ?: CustomerDisplaySettings.DEFAULT_CLOSED_MSG

    val shiftX by animateDpAsState(targetValue = burnInOffset.x, animationSpec = tween(1200), label = "burnInX")
    val shiftY by animateDpAsState(targetValue = burnInOffset.y, animationSpec = tween(1200), label = "burnInY")

    // Live clock ticking every 10 seconds
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(10_000L)
        }
    }
    val timeText = remember(nowMs) { SimpleDateFormat("hh:mm a", Locale.US).format(Date(nowMs)) }
    val dateText = remember(nowMs) { SimpleDateFormat("EEEE, dd MMM yyyy", Locale.US).format(Date(nowMs)) }

    // Gentle ambient shimmer movement for burn-in friendliness and storefront polish
    val infiniteTransition = rememberInfiniteTransition(label = "wallpaperAmbient")
    val ambientProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambientProgress"
    )

    val isLightTheme = !isNightClosedMode && themeStyle == WallpaperThemeStyle.WARM_CREAM
    val primaryTextColor = if (isLightTheme) Color(0xFF0F1B2D) else CrispWhite
    val secondaryTextColor = if (isLightTheme) Color(0xFF334155) else CrispWhite.copy(alpha = 0.82f)
    val accentColor = remember(themeStyle, settings?.accentColorHex, isNightClosedMode) {
        if (isNightClosedMode) {
            Color(0xFF94A3B8)
        } else {
            parseHexColorOrNull(settings?.accentColorHex)
                ?: parseHexColorOrNull(themeStyle.defaultSecondaryHex)
                ?: GoldBright
        }
    }

    val backgroundColors = remember(themeStyle, settings?.primaryColorHex, isNightClosedMode) {
        if (isNightClosedMode) {
            listOf(Color(0xFF04070E), Color(0xFF0A101D), Color(0xFF03050A))
        } else {
            val base = parseHexColorOrNull(settings?.primaryColorHex)
                ?: parseHexColorOrNull(themeStyle.defaultPrimaryHex)
                ?: Color(0xFF0B1528)
            when (themeStyle) {
                WallpaperThemeStyle.MIDNIGHT_GOLD -> listOf(base, Color(0xFF132442), Color(0xFF091120))
                WallpaperThemeStyle.EMERALD_LUXE -> listOf(base, Color(0xFF0E453B), Color(0xFF061E1A))
                WallpaperThemeStyle.ROYAL_NAVY -> listOf(base, Color(0xFF143A6B), Color(0xFF071A34))
                WallpaperThemeStyle.WARM_CREAM -> listOf(base, Color(0xFFF3EBDC), Color(0xFFEAE1CF))
            }
        }
    }

    val wallpaperModel = remember(settings?.wallpaperImageUrl) {
        settings?.wallpaperImageUrl?.takeIf { it.isNotBlank() }?.let { MmQrImageStorage.resolveCoilModel(it) }
    }
    val logoModel = remember(settings?.logoImageUrl) {
        settings?.logoImageUrl?.takeIf { it.isNotBlank() }?.let { MmQrImageStorage.resolveCoilModel(it) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(if (isNightClosedMode) "customer_display_night_mode" else "customer_display_idle_wallpaper")
            .background(
                Brush.linearGradient(
                    colors = backgroundColors,
                    start = Offset(0f, 0f),
                    end = Offset(1200f * (0.6f + 0.4f * ambientProgress), 1400f)
                )
            )
    ) {
        // Optional owner-uploaded custom store wallpaper (hidden/heavily dimmed in Night mode)
        if (wallpaperModel != null && !isNightClosedMode) {
            AsyncImage(
                model = wallpaperModel,
                contentDescription = "Store Wallpaper",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Legibility gradient scrim so store branding & welcome copy always remain crisp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xAA071122),
                                Color(0x77071122),
                                Color(0xCC071122)
                            )
                        )
                    )
            )
        }

        val effectivePrimaryText = if (wallpaperModel != null && !isNightClosedMode) CrispWhite else primaryTextColor
        val effectiveSecondaryText = if (wallpaperModel != null && !isNightClosedMode) CrispWhite.copy(alpha = 0.88f) else secondaryTextColor

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .offset(x = shiftX, y = shiftY)
                .padding(horizontal = 32.dp, vertical = 28.dp)
        ) {
            val isWide = maxWidth >= 680.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1040.dp)
                    .align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Row: Branch chip & Live Date/Time
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = accentColor.copy(alpha = if (isLightTheme && wallpaperModel == null) 0.14f else 0.18f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isNightClosedMode) Icons.Rounded.NightsStay else Icons.Rounded.Storefront,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = branchName.ifBlank { "Main Branch" },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = effectivePrimaryText
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = effectivePrimaryText
                        )
                        Text(
                            text = dateText,
                            style = MaterialTheme.typography.labelMedium,
                            color = effectiveSecondaryText
                        )
                    }
                }

                // Center Store Branding & Welcome Message
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Store Logo
                    Surface(
                        shape = CircleShape,
                        color = if (logoModel != null) CrispWhite else Color(0xFFFFD100),
                        border = BorderStroke(3.dp, accentColor.copy(alpha = 0.7f)),
                        modifier = Modifier.size(if (isWide) 118.dp else 96.dp)
                    ) {
                        if (logoModel != null) {
                            AsyncImage(
                                model = logoModel,
                                contentDescription = "$resolvedName Logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        } else {
                            Image(
                                painter = painterResource(id = R.drawable.img_launcher_pos_clean),
                                contentDescription = resolvedName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        }
                    }

                    Text(
                        text = resolvedName,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = if (isWide) 44.sp else 32.sp,
                            lineHeight = if (isWide) 52.sp else 38.sp
                        ),
                        color = effectivePrimaryText,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("idle_wallpaper_store_name")
                    )

                    if (isNightClosedMode) {
                        Surface(
                            color = Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier.widthIn(max = 680.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 28.dp, vertical = 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "NIGHT MODE • STORE CLOSED",
                                    style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.5.sp),
                                    color = accentColor
                                )
                                Text(
                                    text = closedMessage,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CrispWhite.copy(alpha = 0.85f),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.widthIn(max = 780.dp)
                        ) {
                            if (displayLang == CustomerDisplayLanguage.BILINGUAL || displayLang == CustomerDisplayLanguage.MY) {
                                Text(
                                    text = welcomeMy,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = if (isWide) 26.sp else 20.sp
                                    ),
                                    color = accentColor,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.testTag("idle_wallpaper_welcome_my")
                                )
                            }
                            if (displayLang == CustomerDisplayLanguage.BILINGUAL || displayLang == CustomerDisplayLanguage.EN) {
                                Text(
                                    text = welcomeEn,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontSize = if (isWide) 22.sp else 18.sp
                                    ),
                                    color = effectiveSecondaryText,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.testTag("idle_wallpaper_welcome_en")
                                )
                            }
                        }
                    }
                }

                // Bottom Optional Promo Banner (hidden in Night mode)
                if (!isNightClosedMode && promoText.isNotBlank()) {
                    Surface(
                        color = accentColor.copy(alpha = if (isLightTheme && wallpaperModel == null) 0.15f else 0.2f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .testTag("idle_wallpaper_promo_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Campaign,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = promoText,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = effectivePrimaryText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

private fun parseHexColorOrNull(hex: String?): Color? {
    val clean = hex?.trim()?.removePrefix("#") ?: return null
    if (clean.length != 6 && clean.length != 8) return null
    val parsed = clean.toLongOrNull(16) ?: return null
    return if (clean.length == 6) {
        Color((0xFF000000L or parsed).toInt())
    } else {
        Color(parsed.toInt())
    }
}
