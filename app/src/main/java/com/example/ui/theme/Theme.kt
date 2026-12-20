package com.example.ui.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val DriveCineDarkColorScheme = darkColorScheme(
    primary = CinemaAmber,
    onPrimary = CinemaAmberDeep,
    primaryContainer = CinemaAmberContainer,
    onPrimaryContainer = CinemaAmberBright,
    secondary = CloudCyan,
    onSecondary = CloudCyanDeep,
    secondaryContainer = CloudCyanContainer,
    onSecondaryContainer = CloudCyan,
    tertiary = ReelCoral,
    onTertiary = ObsidianBase,
    tertiaryContainer = ReelCoralContainer,
    onTertiaryContainer = ReelCoral,
    background = ObsidianBase,
    onBackground = BoneWhite,
    surface = ObsidianSurface,
    onSurface = BoneWhite,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = MistGray,
    surfaceContainerLowest = ObsidianBase,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = ObsidianSurfaceHighest,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
    error = CrimsonError,
    onError = ObsidianBase,
    errorContainer = CrimsonErrorContainer,
    onErrorContainer = CrimsonError
)

private val DriveCineShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val DriveCinePhoneShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(9.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Immutable
data class DriveCineDimens(
    val isCompactPhone: Boolean,
    val screenHorizontalPadding: Dp,
    val cardPadding: Dp,
    val cardCorner: Dp,
    val itemSpacing: Dp,
    val gridSpacing: Dp,
    val iconBadgeSize: Dp,
    val iconSmall: Dp,
    val iconMedium: Dp,
    val iconLarge: Dp,
    val brandLogoSize: Dp,
    val navIconSize: Dp,
    val storageBarHeight: Dp
)

val TabletDriveCineDimens = DriveCineDimens(
    isCompactPhone = false,
    screenHorizontalPadding = 16.dp,
    cardPadding = 14.dp,
    cardCorner = 16.dp,
    itemSpacing = 12.dp,
    gridSpacing = 10.dp,
    iconBadgeSize = 42.dp,
    iconSmall = 18.dp,
    iconMedium = 22.dp,
    iconLarge = 32.dp,
    brandLogoSize = 32.dp,
    navIconSize = 24.dp,
    storageBarHeight = 6.dp
)

val PhoneDriveCineDimens = DriveCineDimens(
    isCompactPhone = true,
    screenHorizontalPadding = 10.dp,
    cardPadding = 10.dp,
    cardCorner = 12.dp,
    itemSpacing = 7.dp,
    gridSpacing = 6.dp,
    iconBadgeSize = 34.dp,
    iconSmall = 15.dp,
    iconMedium = 18.dp,
    iconLarge = 25.dp,
    brandLogoSize = 25.dp,
    navIconSize = 20.dp,
    storageBarHeight = 5.dp
)

val LocalIsCompactPhone = staticCompositionLocalOf { false }
val LocalDriveCineDimens = staticCompositionLocalOf { TabletDriveCineDimens }

@Composable
fun DriveCineTheme(
    content: @Composable () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isCompactPhone = maxWidth < 600.dp
        val typography = if (isCompactPhone) DriveCinePhoneTypography else DriveCineTypography
        val shapes = if (isCompactPhone) DriveCinePhoneShapes else DriveCineShapes
        val dimens = if (isCompactPhone) PhoneDriveCineDimens else TabletDriveCineDimens

        CompositionLocalProvider(
            LocalIsCompactPhone provides isCompactPhone,
            LocalDriveCineDimens provides dimens
        ) {
            MaterialTheme(
                colorScheme = DriveCineDarkColorScheme,
                typography = typography,
                shapes = shapes,
                content = content
            )
        }
    }
}
