package com.op.messenger

import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

private data class Slide(val icon: String, val title: String, val text: String, val colors: List<Color>)

private val SLIDES = listOf(
    Slide("OP", "One Peice", "A fresh messenger for you and your friends.\nFree to use.", listOf(Accent, Pink)),
    Slide("⚡", "Fast", "Messages arrive in real time, with sent,\ndelivered and seen ticks.", listOf(Color(0xFFFF8A3D), Color(0xFFFFC53D))),
    Slide("🎁", "Free", "No fees and no ads. Chats, pictures\nand voice messages.", listOf(Color(0xFFFF4D6D), Color(0xFFFF8FA3))),
    Slide("✨", "Magical", "Snowfall, secret snow messages, time capsules\nand a friendship tree.", listOf(Color(0xFF9C4DFF), Color(0xFF2EC5FF))),
    Slide("🔒", "Private", "PIN-locked private chats, blocking\nand 2-step verification.", listOf(Color(0xFF12C2A9), Color(0xFF7BE15A))),
    Slide("🌐", "Translate", "Read messages in many languages\nwith one tap.", listOf(Color(0xFF2E7BFF), Color(0xFF2EC5FF)))
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IntroScreen(start: () -> Unit, legal: (String) -> Unit) {
    val pager = rememberPagerState { SLIDES.size }
    val dark = isDark()
    // Restarts after every page change, including a manual swipe.
    LaunchedEffect(pager.settledPage) {
        delay(3000)
        pager.animateScrollToPage((pager.settledPage + 1) % SLIDES.size, animationSpec = tween(550))
    }
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0.96f, 1.04f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "size"
    )

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (dark) "☀️" else "🌙",
            Modifier.align(Alignment.End).bounce { Ui.saveTheme(if (dark) "light" else "dark") }.padding(14.dp),
            fontSize = 24.sp
        )
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
            val s = SLIDES[i]
            Column(
                Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.size(176.dp).scale(pulse).background(Brush.linearGradient(s.colors), CircleShape)
                        .border(6.dp, Color.White.copy(alpha = .18f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(s.icon, fontSize = 72.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
                Text(s.title, Modifier.padding(top = 34.dp), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    s.text, Modifier.padding(top = 12.dp), textAlign = TextAlign.Center,
                    fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(Modifier.padding(bottom = 26.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(SLIDES.size) {
                Box(
                    Modifier.size(if (pager.currentPage == it) 9.dp else 7.dp).background(
                        if (pager.currentPage == it) Accent else MaterialTheme.colorScheme.onSurface.copy(alpha = .3f),
                        CircleShape
                    )
                )
            }
        }
        Box(
            Modifier.fillMaxWidth().bounce(start)
                .background(Brush.linearGradient(listOf(Accent, AccentLight)), CircleShape).padding(vertical = 17.dp),
            contentAlignment = Alignment.Center
        ) { Text("Get started", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        Row(Modifier.padding(vertical = 8.dp)) {
            TextButton(onClick = { legal("terms") }) { Text("Terms", fontSize = 12.sp) }
            TextButton(onClick = { legal("privacy") }) { Text("Privacy Policy", fontSize = 12.sp) }
        }
    }
}

data class Country(val iso: String, val code: String) {
    val name: String get() = Locale("", iso).getDisplayCountry(Locale.ENGLISH)
    val flag: String
        get() = iso.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}

private val COUNTRIES = ("BD880 IN91 PK92 NP977 LK94 BT975 MV960 MM95 US1 GB44 CA1 AU61 NZ64 SA966 AE971 " +
    "QA974 KW965 OM968 BH973 JO962 LB961 IQ964 IR98 IL972 PS970 SY963 YE967 TR90 EG20 LY218 TN216 DZ213 " +
    "MA212 SD249 ET251 KE254 TZ255 UG256 RW250 NG234 GH233 CI225 SN221 ML223 CM237 AO244 MZ258 ZM260 " +
    "ZW263 BW267 NA264 ZA27 MG261 MU230 SC248 SO252 DJ253 MY60 SG65 ID62 TH66 VN84 KH855 LA856 PH63 " +
    "BN673 TL670 CN86 HK852 MO853 TW886 JP81 KR82 KP850 MN976 AF93 UZ998 KZ7 KG996 TJ992 TM993 AZ994 " +
    "AM374 GE995 RU7 UA380 BY375 PL48 DE49 FR33 IT39 ES34 PT351 NL31 BE32 LU352 CH41 AT43 CZ420 SK421 " +
    "HU36 RO40 BG359 GR30 CY357 MT356 AL355 MK389 RS381 ME382 BA387 HR385 SI386 XK383 MD373 LT370 " +
    "LV371 EE372 FI358 SE46 NO47 DK45 IS354 IE353 AD376 MC377 SM378 LI423 MX52 GT502 BZ501 SV503 " +
    "HN504 NI505 CR506 PA507 CU53 JM1 HT509 DO1 PR1 TT1 BS1 BB1 CO57 VE58 EC593 PE51 BO591 BR55 PY595 " +
    "UY598 AR54 CL56 GY592 SR597 FJ679 PG675 SB677 VU678 WS685 TO676 MR222 NE227 TD235 BF226 BJ229 " +
    "TG228 GN224 GW245 SL232 LR231 GM220 CV238 GA241 CG242 CD243 CF236 GQ240 BI257 MW265 LS266 SZ268 ER291")
    .split(" ").map { Country(it.take(2), it.drop(2)) }

fun countryFor(code: String, current: String): Country? {
    val same = COUNTRIES.filter { it.code == code }
    return same.firstOrNull { it.iso == current } ?: same.firstOrNull()
}

@Composable
fun PhoneScreen(
    iso: String, code: String, number: String, busy: Boolean, error: String,
    onCountry: (String, String) -> Unit, onNumber: (String) -> Unit, next: () -> Unit
) {
    var onCode by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val country = countryFor(code, iso)
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = .28f)

    fun type(key: String) {
        if (onCode) {
            val value = if (key == "⌫") code.dropLast(1) else (code + key).take(4)
            onCountry(countryFor(value, iso)?.iso ?: "", value)
        } else onNumber(if (key == "⌫") number.dropLast(1) else (number + key).take(14))
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Your phone number", Modifier.padding(top = 36.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(
                "Please confirm your country code\nand enter your phone number.",
                Modifier.padding(top = 10.dp, bottom = 26.dp), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                Modifier.fillMaxWidth().border(1.dp, line, RoundedCornerShape(12.dp))
                    .clickable { picking = true }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(country?.let { "${it.flag}   ${it.name}" } ?: "Country", Modifier.weight(1f), fontSize = 17.sp)
                Text("›", fontSize = 24.sp)
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 18.dp).border(2.dp, Accent, RoundedCornerShape(12.dp))
                    .height(56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "+$code" + if (onCode) "▏" else "",
                    Modifier.clickable { onCode = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold
                )
                Box(Modifier.width(1.dp).height(30.dp).background(line))
                val shown = if (number.isEmpty()) "Phone number" else number
                Text(
                    shown + if (!onCode && number.isNotEmpty()) "▏" else "",
                    Modifier.weight(1f).clickable { onCode = false }.padding(16.dp),
                    fontSize = 18.sp,
                    color = if (number.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface
                )
            }
            if (error.isNotEmpty()) Text(
                error, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error
            )
        }
        Box(
            Modifier.align(Alignment.End).padding(20.dp, 8.dp).size(60.dp)
                .bounce { if (!busy && code.isNotEmpty() && number.length >= 6) confirm = true }
                .background(
                    Brush.linearGradient(listOf(Accent, AccentLight)), CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (busy) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(26.dp))
            else Text("→", color = Color.White, fontSize = 28.sp)
        }
        Keypad(::type)
    }

    if (picking) CountryPicker({ picking = false }) {
        onCountry(it.iso, it.code)
        onCode = false
        picking = false
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Is this number correct?") },
        text = { Text("+$code $number", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
        dismissButton = { OutlinedButton(onClick = { confirm = false }) { Text("Edit") } },
        confirmButton = { Button(onClick = { confirm = false; next() }) { Text("Next") } }
    )
}

@Composable
private fun Keypad(type: (String) -> Unit) {
    val rows = listOf(
        listOf("1" to "", "2" to "ABC", "3" to "DEF"),
        listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
        listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
        listOf("" to "", "0" to "", "⌫" to "")
    )
    Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (key, letters) ->
                    if (key.isEmpty()) Spacer(Modifier.weight(1f))
                    else Row(
                        Modifier.weight(1f).height(52.dp).bounce { type(key) }.glass(RoundedCornerShape(14.dp)),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(key, fontSize = 24.sp)
                        if (letters.isNotEmpty()) Text(
                            letters, Modifier.padding(start = 10.dp), fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CountryPicker(close: () -> Unit, pick: (Country) -> Unit) {
    var query by remember { mutableStateOf("") }
    val all = remember { COUNTRIES.sortedBy { it.name } }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("Close") } },
        title = { Text("Country") },
        text = {
            Column {
                Box4(query, { query = it }, "Search")
                LazyColumn(Modifier.height(360.dp)) {
                    items(all.filter { it.name.contains(query, true) || it.code.startsWith(query) }) { c ->
                        Row(Modifier.fillMaxWidth().clickable { pick(c) }.padding(vertical = 11.dp)) {
                            Text("${c.flag}  ${c.name}", Modifier.weight(1f))
                            Text("+${c.code}", color = Accent)
                        }
                    }
                }
            }
        }
    )
}
