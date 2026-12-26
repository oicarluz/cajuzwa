package com.wa.beastclient.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.theme.LocalWaColors
import kotlinx.coroutines.delay

internal enum class CajuzSyncTone(val label:Int){
    WORKING(R.string.carluz_sync_working),
    PENDING(R.string.carluz_sync_pending),
    OFFLINE(R.string.carluz_sync_offline),
    CONFIRMED(R.string.carluz_sync_confirmed)
}

@Composable
internal fun CajuzSyncDot(tone:CajuzSyncTone,modifier:Modifier=Modifier,label:String=stringResource(tone.label)){
    val dark=MaterialTheme.colorScheme.surface.luminance()<.35f
    val color=when(tone){
        CajuzSyncTone.WORKING,CajuzSyncTone.PENDING->if(dark)Color(0xFFFFB96F)else Color(0xFFB45B00)
        CajuzSyncTone.OFFLINE->if(dark)Color(0xFFFF9090)else Color(0xFFBE2C36)
        CajuzSyncTone.CONFIRMED->if(dark)Color(0xFF82D9A2)else Color(0xFF18834B)
    }
    Box(modifier.size(7.dp).background(color,CircleShape).semantics{contentDescription=label})
}

/** Compact status, never a full-width progress stripe. Errors retain their own actionable text. */
@Composable
internal fun CajuzSyncInline(tone:CajuzSyncTone,modifier:Modifier=Modifier){
    Row(modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
        CajuzSyncDot(tone)
        Spacer(Modifier.width(5.dp))
        Text(stringResource(tone.label),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The chat read-receipt pop-up's translucent capsule, shown only for explicitly confirmed manual sync. */
@Composable
internal fun CajuzSyncNotice(event:Int,modifier:Modifier=Modifier){
    var visible by remember{mutableStateOf(false)}
    LaunchedEffect(event){if(event>0){visible=true;delay(2600);visible=false}}
    val colors=LocalWaColors.current
    val reduced=HomeAppearanceManager.isReducedMotionEffective(LocalContext.current)
    AnimatedVisibility(visible,modifier=modifier.testTag("cajuz-sync-notice"),
        enter=fadeIn(tween(if(reduced)0 else 220))+slideInVertically(tween(if(reduced)0 else 220)){-it/2},
        exit=fadeOut(tween(if(reduced)0 else 200))+slideOutVertically(tween(if(reduced)0 else 200)){-it/2}){
        val shape=RoundedCornerShape(28.dp)
        Row(Modifier.clip(shape).background(if(colors.isDark)Color(0xED15181C)else Color(0xF5FFFFFF))
            .border(.65.dp,if(colors.isDark)Color.White.copy(alpha=.11f)else Color.Black.copy(alpha=.08f),shape)
            .padding(start=10.dp,end=16.dp,top=7.dp,bottom=7.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
            Image(painterResource(R.drawable.wupp_logo),null,contentScale=ContentScale.Crop,modifier=Modifier.size(26.dp).clip(CircleShape))
            Column{
                Text(stringResource(R.string.carluz_sync_title),fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.labelLarge,color=colors.textPrimary)
                Text(stringResource(R.string.carluz_sync_confirmed),style=MaterialTheme.typography.labelSmall,color=colors.textSecondary)
            }
        }
    }
}
