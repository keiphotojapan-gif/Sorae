package com.music.sorae.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.sorae.ui.player.PlayerSettings
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Filament is the settled static artwork path; keep the existing projected
 * crystal while the card scrolls, opens its lid, plays live artwork or
 * waits for the one native worker. No quality switch or flat placeholder. */
@Composable
internal actual fun CrystalNativeLayer(
    texture: ImageBitmap?, format: SpatialMediaFormat, modifier: Modifier,
    hero: Boolean, content: @Composable (Modifier) -> Unit,
) {
    val context=LocalContext.current.applicationContext
    val selected=LocalRecordSelected.current
    val pose=LocalRecordPose.current
    val isSelected by remember(selected){derivedStateOf {selected()}}
    val currentPose by remember(pose){derivedStateOf {pose()}}
    var visible by remember{mutableStateOf(false)}
    var measured by remember{mutableStateOf(IntSize.Zero)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var foreground by remember(lifecycle){mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))}
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,_ ->
            foreground=lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    val reduceMotion by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val managed=LocalCrystalFocusManaged.current
    val progress=CrystalMotion.target(visible,isSelected,managed,false,hero,reduceMotion)
    val eligible=visible&&foreground&&measured.width>1&&measured.height>1&&texture!=null
    var image by remember(texture,format,measured,currentPose,isSelected,progress,eligible) {
        mutableStateOf<Bitmap?>(null)
    }
    DisposableEffect(texture,format,measured,currentPose,isSelected,progress,eligible) {
        val source=texture
        var mounted=true
        val cancel=if(eligible&&source!=null) CrystalRemoteRenderer.request(context,
            CrystalRemoteRenderer.Request(source,format,measured,currentPose,isSelected,progress,if(hero)2 else if(isSelected)1 else 0) {
                if(mounted)image=it
            }
        ) else ({})
        onDispose {mounted=false;cancel()}
    }
    val frame=image.takeIf{eligible}
    Box(modifier.onSizeChanged{measured=it}.onGloballyPositioned{
        val b=it.boundsInWindow();visible=CrystalOptics.visible(visible,CrystalOptics.fraction(b.width,b.height,it.size.width,it.size.height))
    }) {
        content(Modifier.fillMaxSize().drawWithContent{if(frame==null)drawContent()})
        if(frame!=null) {
            Image(frame.asImageBitmap(),contentDescription=null,contentScale=ContentScale.FillBounds,
                modifier=Modifier.fillMaxSize().drawWithCache {
                    val p=RecordProjection.fit(size.width,size.height,recordYaw(currentPose),RecordSpec.PITCH,0f,format,hinged=true)
                    val paths=crystalShadowLayers(p,format,0f,progress).map { patch ->
                        Path().apply {
                            val first=patch.points.first()
                            moveTo(first.x,first.y)
                            patch.points.drop(1).forEach { lineTo(it.x,it.y) }
                            close()
                        } to patch.alpha
                    }
                    onDrawBehind { paths.forEach { (outline,alpha) -> drawPath(outline,Color.Black.copy(alpha=alpha)) } }
                })
        }
    }
}
