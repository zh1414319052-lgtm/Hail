package com.aistra.hail.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aistra.hail.R

/**
 * Commercial-safe font family: Noto Sans SC (SIL OFL 1.1) with explicit variable weight axes.
 */
@OptIn(ExperimentalTextApi::class)
val NotoSansScFamily = FontFamily(
    Font(
        resId = R.font.noto_sans_sc_vf,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(450))
    ),
    Font(
        resId = R.font.noto_sans_sc_vf,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(550))
    ),
    Font(
        resId = R.font.noto_sans_sc_vf,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(650))
    ),
    Font(
        resId = R.font.noto_sans_sc_vf,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(740))
    )
)

val AppTypography = Typography(
    titleLarge = TextStyle(fontFamily = NotoSansScFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = NotoSansScFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontFamily = NotoSansScFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = NotoSansScFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontFamily = NotoSansScFamily, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = NotoSansScFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = NotoSansScFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = NotoSansScFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = NotoSansScFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)
