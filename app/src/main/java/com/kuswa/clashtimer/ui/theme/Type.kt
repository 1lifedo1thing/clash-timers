package com.kuswa.clashtimer.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.kuswa.clashtimer.R

/** Lilita One (SIL OFL, bundled): headings, names and times, like the widget. Body text uses the system sans. */
val Lilita = FontFamily(Font(R.font.lilita_one))

private val body = TextStyle(fontFamily = FontFamily.Default, color = Wood.Text)

val Typography = Typography(
    headlineSmall = TextStyle(fontFamily = Lilita, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = 0.2.sp),
    titleLarge = TextStyle(fontFamily = Lilita, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Lilita, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.4.sp),
    titleSmall = TextStyle(fontFamily = Lilita, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, lineHeight = 14.sp),
    bodyLarge = body.copy(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = body.copy(fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = body.copy(fontSize = 12.sp, lineHeight = 17.sp, color = Wood.Sub),
)
