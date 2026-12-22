package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.mubilabs.mre.*

private val chatTabs = listOf("Chat","Media","Saved")
private val cobalt = Color(0xFF1466E9)
private val navy = Color(0xFF101C32)
private val night = Color(0xFF0A1323)

@Composable private fun Glyph(name: String, ink: Color, modifier: Modifier = Modifier.size(23.dp)) {
    Canvas(modifier) {
        val line = Stroke(1.9f,cap=StrokeCap.Round,join=StrokeJoin.Round)
        scale(size.minDimension/24f,pivot=Offset.Zero) {
            fun p(x: Int,y: Int) = Offset(x.toFloat(),y.toFloat())
            fun segment(x: Int,y: Int,ex: Int,ey: Int) =
                drawLine(ink,p(x,y),p(ex,ey),1.9f,StrokeCap.Round)
            when (name) {
                "Chat" -> {
                    drawPath(Path().apply {
                        moveTo(8f,19.5f)
                        lineTo(3f,21.5f)
                        lineTo(4.3f,16.4f)
                        cubicTo(-1f,9.3f,4.9f,3f,12f,3f)
                        cubicTo(18f,3f,21.8f,6.9f,21.8f,11.5f)
                        cubicTo(21.8f,17.3f,15.3f,21.6f,8f,19.5f)
                        close()
                    },ink,style=line)
                    for (x in 8..16 step 4) drawCircle(ink,1.15f,p(x,12))
                }
                "Media" -> {
                    drawRoundRect(ink,p(2,3),Size(20f,18f),CornerRadius(4f),style=line)
                    drawCircle(ink,1.8f,p(8,9))
                    drawPath(Path().apply {
                        moveTo(3f,17f); lineTo(8f,13f); lineTo(11f,16f)
                        lineTo(16f,10f); lineTo(21f,15f)
                    },ink,style=line)
                }
                "Saved", "Marked" -> {
                    val path = Path().apply {
                        moveTo(5f,21f); lineTo(5f,5f); quadraticTo(5f,3f,7f,3f)
                        lineTo(17f,3f); quadraticTo(19f,3f,19f,5f)
                        lineTo(19f,21f); lineTo(12f,16.5f); close()
                    }
                    if (name=="Marked") drawPath(path,ink)
                    drawPath(path,ink,style=line)
                }
                "Controls" -> {
                    segment(3,7,6,7); segment(11,7,21,7)
                    drawCircle(ink,2.5f,Offset(8.5f,7f),style=line)
                    segment(3,17,13,17); segment(18,17,21,17)
                    drawCircle(ink,2.5f,Offset(15.5f,17f),style=line)
                }
                "Send" -> {
                    segment(12,5,12,20); segment(5,12,12,5); segment(12,5,19,12)
                }
            }
        }
    }
}

private data class Transcript(val tab: Int, val dark: Boolean, val saved: Int, val sent: List<String>,
                              val keyboard: Boolean)

@Composable
internal fun ChatLab(dark: Boolean, reduced: Boolean, vulkan: Boolean,
                     controls: () -> Unit, theme: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var saved by rememberSaveable { mutableIntStateOf(0) }
    var draft by rememberSaveable { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var meter by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    var header by remember { mutableStateOf(MreRenderer.Starting) }
    var composer by remember { mutableStateOf(MreRenderer.Starting) }
    var navigation by remember { mutableStateOf(MreRenderer.Starting) }
    val focus = LocalFocusManager.current
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val chatScroll = rememberScrollState()
    val mediaScroll = rememberScrollState()
    val savedScroll = rememberScrollState()
    val scrolling = listOf(chatScroll,mediaScroll,savedScroll)[tab]
    val images = remember { Array(3) { panorama(it) } }
    val page = if (dark) night else Color(0xFFEBF2FC)
    val ink = if (dark) Color.White else navy
    val muted = if (dark) Color(0xFFC1D1EB) else Color(0xFF526682)
    val accent = if (dark) Color(0xFF8AC6FF) else cobalt
    val model = Transcript(tab,dark,saved,sent,keyboard)
    fun select(index: Int) {
        focus.clearFocus()
        meter = false
        tab = index
    }
    fun send() {
        val text = draft.trim()
        if (text.isBlank()) return
        sent = ArrayList((sent + text).takeLast(40))
        draft = ""
        pending = true
    }
    LaunchedEffect(pending,chatScroll.maxValue) {
        if (pending && tab == 0) {
            withFrameNanos { }
            if (reduced) chatScroll.scrollTo(chatScroll.maxValue)
            else chatScroll.animateScrollTo(chatScroll.maxValue)
            pending = false
        }
    }
    BackHandler(enabled=meter || tab != 0) { if (meter) meter = false else select(0) }
    Box(Modifier.fillMaxSize().background(page).safeDrawingPadding().imePadding(),
        contentAlignment=Alignment.Center) {
        MreLiveBackdrop(
            revision=model, modifier=Modifier.widthIn(max=580.dp).fillMaxSize().testTag("transcript"),
            scroll=scrolling, background=page, content={
                Spacer(Modifier.height(78.dp))
                TranscriptBody(model,images,{ saved = saved xor (1 shl it) },{ select(1) })
                Spacer(Modifier.height(if (keyboard) 78.dp else if (tab==0) 168.dp else 103.dp))
            }
        ) {
            // Keep outside text readable near hardware cutouts without putting
            // a veil in the captured pixels sampled by the lenses.
            Box(Modifier.fillMaxWidth().height(74.dp)
                .background(Brush.verticalGradient(listOf(page,page.copy(.0f)))))
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(110.dp)
                .background(Brush.verticalGradient(listOf(page.copy(.0f),page))))
            Row(Modifier.padding(horizontal=7.dp,vertical=4.dp).fillMaxWidth(),
                verticalAlignment=Alignment.CenterVertically) {
                MreIconButton("Open controls",controls,dark=dark,reducedMotion=reduced,
                    preferVulkan=vulkan) { Glyph("Controls",it) }
                MreGlassPill(Modifier.weight(1f).testTag("chat-header"),dark,reduced,vulkan,
                    onRenderer={ header=it }) {
                    Row(verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                        Box(Modifier.size(31.dp).background(cobalt,CircleShape),
                            contentAlignment=Alignment.Center) {
                            Image(painterResource(R.drawable.mre_mark),null,Modifier.requiredSize(38.dp))
                        }
                        Column {
                            Label("MubiLabs",ink,16,FontWeight.Bold,spacing=-.3f)
                            Label("MRE  ·  Phase 09",muted,11,FontWeight.Medium)
                        }
                    }
                }
                MreIconButton(if (meter) "Hide performance" else "Show performance",
                    { meter = !meter },dark=dark,reducedMotion=reduced,preferVulkan=vulkan) {
                    Symbol("motion",if (meter) accent else it)
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                horizontalAlignment=Alignment.CenterHorizontally) {
                if (tab == 0) {
                    MreGlassPill(Modifier.fillMaxWidth().padding(horizontal=8.dp).testTag("chat-composer"),
                        dark,reduced,vulkan,onRenderer={ composer=it }) {
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            Box(Modifier.size(39.dp,44.dp).clickable(role=Role.Button,
                                onClickLabel="Browse media") { select(1) }
                                .semantics { contentDescription="Browse media" },
                                contentAlignment=Alignment.Center) { Glyph("Media",accent) }
                            BasicTextField(draft, { if (it.length<=500) draft=it },
                                Modifier.weight(1f).padding(horizontal=6.dp).testTag("message")
                                    .semantics { contentDescription="Message" },
                                textStyle=TextStyle(color=ink,fontSize=16.sp),singleLine=true,
                                keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),
                                keyboardActions=KeyboardActions(onSend={ send() }),
                                cursorBrush=SolidColor(accent),decorationBox={ field ->
                                    Box(Modifier.height(44.dp),contentAlignment=Alignment.CenterStart) {
                                        if (draft.isEmpty()) Label("Message",muted,16)
                                        field()
                                    }
                                })
                            Box(Modifier.size(40.dp,44.dp).clickable(enabled=draft.isNotBlank(),
                                role=Role.Button) { send() }.semantics { contentDescription="Send message" },
                                contentAlignment=Alignment.Center) {
                                Box(Modifier.size(32.dp).background(
                                    if (draft.isNotBlank()) cobalt else muted.copy(.22f),CircleShape),
                                    contentAlignment=Alignment.Center) {
                                    Glyph("Send",if (draft.isNotBlank()) Color.White else muted,Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
                if (!keyboard) MreNavigation(chatTabs,tab,::select,
                    Modifier.padding(horizontal=18.dp).testTag("chat-nav"),dark,reduced,vulkan,
                    onRenderer={ navigation=it }) { i,color -> Glyph(chatTabs[i],color) }
            }
            if (meter) {
                Column(Modifier.align(Alignment.TopCenter).padding(14.dp,68.dp,14.dp,0.dp)
                    .background(if (dark) Color(0xFF172336) else Color.White,RoundedCornerShape(24.dp))
                    .border(1.dp,muted.copy(.16f),RoundedCornerShape(24.dp))) {
                    ChatMeter(dark)
                    Row(Modifier.fillMaxWidth().padding(start=16.dp,end=8.dp,bottom=6.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        fun MreRenderer.nameForDisplay() = when (this) {
                            MreRenderer.Vulkan -> "Vulkan"
                            MreRenderer.Starting -> "Starting"
                            else -> "Canvas"
                        }
                        Column(Modifier.weight(1f)) {
                            Label("Header   "+header.nameForDisplay(),ink,12,FontWeight.Medium)
                            if (tab==0) Label("Input   "+composer.nameForDisplay(),ink,12,FontWeight.Medium)
                            if (!keyboard) Label("Nav   "+navigation.nameForDisplay(),ink,12,FontWeight.Medium)
                        }
                        Box(Modifier.size(48.dp).clickable(role=Role.Button,onClick=theme)
                            .semantics { contentDescription="Change chat theme" },
                            contentAlignment=Alignment.Center) {
                            Symbol(if (dark) "day" else "night",accent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.TranscriptBody(model: Transcript, images: Array<Bitmap>,
                                      mark: (Int) -> Unit, browse: () -> Unit) {
    val dark = model.dark
    val ink = if (dark) Color.White else navy
    val quiet = if (dark) Color(0xFFB8C9DE) else Color(0xFF536984)
    val card = if (dark) Color(0xFF1B2A40) else Color.White
    val title = when (model.tab) { 0 -> "Today"; 1 -> "Shared media"; else -> "Saved scenes" }
    Label(title,quiet,12,FontWeight.SemiBold,Modifier.align(Alignment.CenterHorizontally)
        .padding(bottom=14.dp))
    Column(Modifier.fillMaxWidth().padding(horizontal=17.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        @Composable fun message(text: String, own: Boolean = false) {
            val shape = if (own) RoundedCornerShape(21.dp,21.dp,6.dp,21.dp)
                else RoundedCornerShape(21.dp,21.dp,21.dp,6.dp)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=if (own) Arrangement.End else Arrangement.Start) {
                Box(Modifier.fillMaxWidth(.81f).wrapContentWidth(if (own) Alignment.End else Alignment.Start)
                    .background(if (own) cobalt else card,shape).padding(15.dp,11.dp)) {
                    Label(text,if (own) Color.White else ink,16)
                }
            }
        }
        @Composable fun artwork(i: Int) {
            val saved = model.saved and (1 shl i) != 0
            val label = titles[i]
            val picture = images[i]
            val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
            Column(Modifier.fillMaxWidth(if (model.tab==0) .86f else 1f)
                .background(card,RoundedCornerShape(23.dp)).padding(5.dp,5.dp,5.dp,0.dp)) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1.64f)
                    .semantics { contentDescription="$label landscape" }) {
                    val c = drawContext.canvas.nativeCanvas
                    val dst = RectF(0f,0f,size.width,size.height)
                    val r = 19.dp.toPx()
                    val save = c.save()
                    c.clipPath(android.graphics.Path().apply {
                        addRoundRect(dst,r,r,android.graphics.Path.Direction.CW)
                    })
                    c.drawBitmap(picture,null,dst,paint)
                    c.restoreToCount(save)
                }
                Row(Modifier.fillMaxWidth().height(48.dp).padding(start=10.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Label(label,ink,15,FontWeight.SemiBold,Modifier.weight(1f))
                    val action = (if (saved) "Unsave " else "Save ") + label
                    Box(Modifier.size(48.dp).clickable(interactionSource=remember { MutableInteractionSource() },
                        indication=null,role=Role.Button) { mark(i) }
                        .semantics { contentDescription=action },
                        contentAlignment=Alignment.Center) {
                        Glyph(if (saved) "Marked" else "Saved",if (saved) cobalt else ink,Modifier.size(20.dp))
                    }
                }
            }
        }
        if (model.tab == 0) {
            message("Which wallpaper should we use for the launch?")
            message("Show me the ocean one.",true)
            artwork(0)
            message("Blue hour. I love the fine lines across the water.")
            message("That’s the one. I’ll save it.",true)
            message("I made a warmer version too.")
            artwork(1)
            message("How does it look in dark mode?",true)
            artwork(2)
            message("Try this one at night.")
            model.sent.forEach { message(it,true) }
        } else if (model.tab == 2 && model.saved == 0) {
            Column(Modifier.fillMaxWidth().padding(top=64.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp)) {
                Glyph("Saved",quiet,Modifier.size(32.dp))
                Label("No saved scenes",ink,20,FontWeight.SemiBold)
                Label("Tap a bookmark in Chat or Media.",quiet,14)
                Label("Browse media",Color.White,15,FontWeight.SemiBold,
                    Modifier.background(cobalt,CircleShape).clickable { browse() }.padding(20.dp,14.dp))
            }
        } else {
            for (i in images.indices) if (model.tab==1 || (model.saved and (1 shl i) != 0)) artwork(i)
        }
    }
}
