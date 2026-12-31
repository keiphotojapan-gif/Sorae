package com.music.sorae.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.music.sorae.ui.player.PlayerSettings
import kotlin.random.Random

/**
 * Artist is not an album: a matte printed card slides out of a grained,
 * stitched leather sleeve. The two objects are independent layers, and
 * follow the same Cover Flow pose and focus lifecycle as other media.
 */
@Composable
fun ArtistBusinessCard(
    model:Any?, title:String, subtitle:String, modifier:Modifier=Modifier,
    onState:((AsyncImagePainter.State)->Unit)?=null,
    frontOverlay:(@Composable BoxScope.()->Unit)?=null,
) {
    val pose=LocalRecordPose.current
    val selected=LocalRecordSelected.current
    val managed=LocalCrystalFocusManaged.current
    val reduced by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    var visible by remember { mutableStateOf(false) }
    val focused by remember(selected){derivedStateOf{selected()}}
    val target=CrystalMotion.target(visible,focused,managed,false,false,reduced)
    val lift=animateFloatAsState(target,spring(dampingRatio=.89f,stiffness=155f),label="artist-paper-reveal")
    val leather=RoundedCornerShape(10.dp)
    BoxWithConstraints(modifier.onGloballyPositioned { c ->
        if(c.isAttached) {
            val b=c.boundsInWindow()
            visible=CrystalOptics.visible(visible,CrystalOptics.fraction(b.width,b.height,c.size.width,c.size.height))
        }
    },contentAlignment=Alignment.Center) {
        val w=minOf(maxWidth*.84f,maxHeight*.90f)
        val h=w*.68f
        // A card-sized scene, not a full-bleed artist picture. The holder has
        // a rear panel, paper layer, then a front pocket that occludes the paper.
        Box(Modifier.width(w).height(h*1.60f).graphicsLayer {
            rotationY=recordYaw(pose());rotationX=RecordSpec.PITCH
            cameraDistance=32f*density
        }) {
            Box(Modifier.align(Alignment.BottomCenter).width(w).height(h*.88f)
                .shadow(9.dp,leather).clip(leather).background(Color(0xFF1D1714)).leatherGrain())
            Box(Modifier.align(Alignment.BottomCenter).width(w*.91f).height(h*.89f)
                .graphicsLayer { translationY=-(h.toPx()*(.16f+.49f*lift.value.coerceIn(0f,1f))) }
                .shadow(3.dp,RoundedCornerShape(3.dp)).clip(RoundedCornerShape(3.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFFFFCF5),Color(0xFFECE4D5))))
                .border(1.dp,Color(0xFFBEB3A2),RoundedCornerShape(3.dp))) {
                Row(Modifier.fillMaxSize().padding(horizontal=8.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.fillMaxHeight(.85f).aspectRatio(.84f).clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFFD2C7B6))) {
                        AsyncImage(model=model,contentDescription=null,contentScale=ContentScale.Crop,
                            modifier=Modifier.fillMaxSize(),onState={onState?.invoke(it)})
                        frontOverlay?.invoke(this)
                    }
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title,color=Color(0xFF24201C),fontSize=13.sp,fontWeight=FontWeight.Bold,
                            maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(subtitle,color=Color(0xFF6B6057),fontSize=10.sp,
                            maxLines=2,overflow=TextOverflow.Ellipsis)
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).width(w).height(h*.48f)
                .clip(leather).background(Color(0xFF2E211B)).leatherGrain())
        }
    }
}

private fun Modifier.leatherGrain()=drawWithCache {
    val random=Random(9187)
    val grains=List(850){Triple(random.nextFloat()*size.width,random.nextFloat()*size.height,random.nextFloat())}
    val edge=CornerRadius(9.dp.toPx())
    val inset=5.dp.toPx()
    val stitch=3.dp.toPx()
    onDrawBehind {
        drawRoundRect(Brush.linearGradient(listOf(Color(0xFF685044),Color(0xFF30221B),Color(0xFF17110E))),
            cornerRadius=edge)
        for((x,y,v) in grains) {
            drawOval(Color.Black.copy(alpha=.12f+.24f*v),topLeft=Offset(x,y),size=Size(1.6f+v*2f,1f+v))
            drawLine(Color.White.copy(alpha=.035f+.08f*v),Offset(x,y+1f),Offset(x+1.7f,y+1.1f),.7f)
        }
        if(size.width>2*inset&&size.height>2*inset) {
            drawRoundRect(Color(0xFF826C5D),topLeft=Offset(inset,inset),
                size=Size(size.width-2*inset,size.height-2*inset),cornerRadius=edge,style=Stroke(.8f))
            var x=inset+stitch
            while(x<size.width-inset-stitch) {
                drawLine(Color(0xFFA99583),Offset(x,size.height-inset),Offset(x+stitch*.48f,size.height-inset),1.1f)
                x+=stitch
            }
        }
    }
}
