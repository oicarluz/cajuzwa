package com.wa.beastclient.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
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

/** Inverse success capsule, shown only for explicitly confirmed manual sync. */
@Composable
internal fun CajuzSyncNotice(event:Int,modifier:Modifier=Modifier){
    var visible by remember{mutableStateOf(false)}
    LaunchedEffect(event){if(event>0){visible=true;delay(2600);visible=false}}
    val reduced=HomeAppearanceManager.isReducedMotionEffective(LocalContext.current)
    AnimatedVisibility(visible,modifier=modifier.testTag("cajuz-sync-notice"),
        enter=fadeIn(tween(if(reduced)0 else 220))+slideInVertically(tween(if(reduced)0 else 220)){-it/2},
        exit=fadeOut(tween(if(reduced)0 else 200))+slideOutVertically(tween(if(reduced)0 else 200)){-it/2}){
        val scheme=MaterialTheme.colorScheme
        Row(Modifier.clip(RoundedCornerShape(100.dp)).background(scheme.inverseSurface)
            .heightIn(min=44.dp).padding(horizontal=16.dp,vertical=11.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
            Icon(Icons.Rounded.Check,null,tint=scheme.inverseOnSurface,modifier=Modifier.size(20.dp))
            Text(stringResource(R.string.carluz_sync_confirmed),fontWeight=FontWeight.Medium,
                style=MaterialTheme.typography.bodyMedium,color=scheme.inverseOnSurface)
        }
    }
}
