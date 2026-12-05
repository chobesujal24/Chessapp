package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val PlusJakartaSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val MonaSansFontFamily = FontFamily(
    Font(R.font.mona_sans, FontWeight.Normal),
    Font(R.font.mona_sans, FontWeight.Medium),
    Font(R.font.mona_sans, FontWeight.SemiBold),
    Font(R.font.mona_sans, FontWeight.Bold)
)

val IbmPlexSansFontFamily = FontFamily(
    Font(R.font.ibm_plex_sans, FontWeight.Normal),
    Font(R.font.ibm_plex_sans, FontWeight.Medium),
    Font(R.font.ibm_plex_sans, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans, FontWeight.Bold)
)

val RubikFontFamily = FontFamily(
    Font(R.font.rubik, FontWeight.Normal),
    Font(R.font.rubik, FontWeight.Medium),
    Font(R.font.rubik, FontWeight.SemiBold),
    Font(R.font.rubik, FontWeight.Bold)
)

enum class AcasFontChoice(val id: String, val displayName: String) {
    PLUS_JAKARTA_SANS("plus_jakarta_sans", "Plus Jakarta Sans"),
    MONA_SANS("mona_sans", "Mona Sans"),
    IBM_PLEX_SANS("ibm_plex_sans", "IBM Plex Sans"),
    RUBIK("rubik", "Rubik");

    fun displayFamily(): FontFamily = when (this) {
        PLUS_JAKARTA_SANS -> PlusJakartaSansFontFamily
        MONA_SANS -> MonaSansFontFamily
        IBM_PLEX_SANS -> IbmPlexSansFontFamily
        RUBIK -> RubikFontFamily
    }

    fun bodyFamily(): FontFamily = when (this) {
        PLUS_JAKARTA_SANS -> PlusJakartaSansFontFamily
        MONA_SANS -> IbmPlexSansFontFamily
        IBM_PLEX_SANS -> IbmPlexSansFontFamily
        RUBIK -> RubikFontFamily
    }

    companion object {
        fun fromId(id: String): AcasFontChoice =
            entries.firstOrNull { it.id == id } ?: PLUS_JAKARTA_SANS
    }
}

fun buildAcasTypography(choice: AcasFontChoice = AcasFontChoice.PLUS_JAKARTA_SANS): Typography {
    val display = choice.displayFamily()
    val body = choice.bodyFamily()
    return Typography(
        displaySmall = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
        headlineMedium = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.25).sp),
        headlineSmall = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
        titleLarge = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
        titleMedium = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
        titleSmall = TextStyle(fontFamily = display, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
        bodyLarge = TextStyle(fontFamily = body, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
        bodyMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp),
        bodySmall = TextStyle(fontFamily = body, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
        labelLarge = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.2.sp),
        labelMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.4.sp),
        labelSmall = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 0.5.sp)
    )
}
