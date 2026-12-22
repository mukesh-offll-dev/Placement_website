package com.gces.placement.student.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gces.placement.student.core.Files
import com.gces.placement.student.data.ApiException
import com.gces.placement.student.ui.components.Toasts
import com.gces.placement.student.ui.theme.Brand

private class Developer(val name: String, val initials: String, val handle: String)

/** The same list as the website's frontend/src/data/developers.js. */
private val developers = listOf(
    Developer("Mukesh S", "MS", "mukesh-s-53188a2a4"),
    Developer("Harshavarthini P", "HP", "harshavarthini-palanivel-a729662a5"),
    Developer("Bhavya J", "BJ", "bhavyajayaraman"),
    Developer("Avandika B N", "AB", "avandika-b-n-9b2151299"),
    Developer("Aarthi Babu", "AB", "aarthi-babu"),
    Developer("Rifath Shifa M", "RS", "rifathshifa"),
    Developer("Dhanusha Baskaran", "DB", "dhanusha-baskaran-6bb877297"),
    Developer("Suganya M", "SM", "suganya-m-b76059325"),
    Developer("Lavanya S V", "LS", "lavanya-s-v-30296a2a5"),
    Developer("Sangameshwari K", "SK", "sangameshwari-k-36aa4435a"),
)

/** The team behind the app, opened from the sign-in screen. Each row opens a LinkedIn profile. */
@Composable
fun DevelopersScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    AuthScaffold(
        "Meet the developers",
        "The team that came together to build the placement website and app. Tap a name to connect on LinkedIn.",
        onBack = onBack,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            developers.forEach { dev ->
                val shape = RoundedCornerShape(18.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(Brand.Surface).border(1.dp, Brand.Line, shape)
                        .clickable(role = Role.Button, onClickLabel = "Open LinkedIn profile") {
                            try {
                                Files.openExternal(context, "https://www.linkedin.com/in/${dev.handle}/")
                            } catch (e: ApiException) {
                                Toasts.error(e.message)
                            }
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Brand.Navy),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(dev.initials, color = Brand.Gold, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(dev.name, color = Brand.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("LinkedIn", color = Brand.Primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = Brand.Faint, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
