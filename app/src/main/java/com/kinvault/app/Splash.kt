package com.kinvault.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Brief brand reveal; skippable and governed by the system animator duration scale. */
@Composable
fun Splash(onDone: () -> Unit) {
    val reveal = remember { Animatable(0f) }
    val surface = remember { Animatable(1f) }
    val currentOnDone by rememberUpdatedState(onDone)
    var finished by remember { mutableStateOf(false) }
    fun finish() { if (!finished) { finished = true; currentOnDone() } }
    LaunchedEffect(Unit) {
        reveal.animateTo(1f, tween(320, easing = KinMotion.Ease))
        surface.animateTo(0f, tween(KinMotion.Transition, easing = KinMotion.Ease))
        finish()
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = surface.value }
        .background(Ink).clickable(onClickLabel = "Enter Kinvault") { finish() },
        contentAlignment = Alignment.Center) {
        Column(Modifier.graphicsLayer { alpha = reveal.value }, horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.kinvault_launcher), contentDescription = null,
                modifier = Modifier.size(112.dp).clip(RoundedCornerShape(28.dp)))
            Spacer(Modifier.height(20.dp))
            Text("Kinvault", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("Your family's vault, in one place.", color = Color.White.copy(alpha = .6f), fontSize = 13.sp)
        }
    }
}
