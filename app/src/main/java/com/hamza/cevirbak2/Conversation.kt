package com.hamza.cevirbak2

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Sesli karşılıklı çeviri: iki kişi, iki dil; konuşulan çevrilip karşı tarafın dilinde seslendirilir. */
class ConversationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        Speak.init(this)
        setContent { CbTheme { ConversationScreen { finish() } } }
    }
    override fun onDestroy() { Speak.stop(); super.onDestroy() }
}

private data class Turn(val side: Int, val said: String, val translated: String, val failed: Boolean = false)

@Composable
fun ConversationScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = Store.s
    // 0 = ben (alt), 1 = karşı taraf (üst)
    val langs = remember { mutableStateListOf(if (s.from == "auto") "tr" else s.from, if (s.to == s.from || s.to == "auto") "en" else s.to) }
    val turns = remember { mutableStateListOf<Turn>() }
    var faceToFace by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(-1) }
    var pick by remember { mutableStateOf(-1) }
    var listening by remember { mutableIntStateOf(0) }
    var err by remember { mutableStateOf<String?>(null) }

    fun handle(side: Int, said: String) {
        val from = langs[side]; val to = langs[1 - side]
        busy = side
        scope.launch {
            val r = runCatching { Translate.run(said, from, to).first }
            busy = -1
            val tr = r.getOrElse { "— ${it.message ?: "çevrilemedi"}" }
            turns.add(Turn(side, said, tr, r.isFailure))
            if (r.isSuccess) {
                Speak.say(ctx, tr, to)
                Store.addHistory(Tr(now(), said, tr, from, to, appLabel = "Konuşma", mode = "konuşma", engine = Store.s.engine.name))
            }
        }
    }

    val rec = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val side = listening
        val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && !text.isNullOrBlank()) handle(side, text)
    }
    fun listen(side: Int) {
        Speak.stop()
        listening = side
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, langs[side])
            .putExtra(RecognizerIntent.EXTRA_PROMPT, if (side == 0) "Konuş (${langName(langs[0])})" else "Speak (${langName(langs[1])})")
        runCatching { rec.launch(i) }.onFailure { err = "Bu telefonda ses tanıma bulunamadı (Google uygulaması gerekli)." }
    }

    @Composable
    fun Half(side: Int, modifier: Modifier) {
        val mine = side == 0
        val accent = if (mine) C.Green else C.Teal
        val ls = rememberLazyListState()
        LaunchedEffect(turns.size) { if (turns.isNotEmpty()) ls.animateScrollToItem(turns.size - 1) }
        Column(modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (mine) "Sen" else "Karşı taraf", color = C.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(langName(langs[side]), color = accent, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { pick = side }.background(C.Surface2).padding(horizontal = 12.dp, vertical = 6.dp))
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), state = ls) {
                items(turns) { t ->
                    // her taraf kendi dilindeki metni büyük görür
                    val big = if (t.side == side) t.said else t.translated
                    val small = if (t.side == side) t.translated else t.said
                    val own = t.side == side
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = if (own) Alignment.End else Alignment.Start) {
                        Column(Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(16.dp)).background(if (own) accent.copy(alpha = 0.18f) else C.Surface2)
                            .clickable { Speak.say(ctx, big, langs[side]) }.padding(12.dp)) {
                            Text(big, fontSize = 18.sp, color = if (t.failed && !own) C.Muted else C.Ink)
                            Text(small, fontSize = 12.sp, color = C.Muted, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(76.dp).clip(CircleShape).background(accent).clickable(enabled = busy < 0) { listen(side) }, contentAlignment = Alignment.Center) {
                    if (busy == side) CircularProgressIndicator(color = C.OnAccent, modifier = Modifier.size(30.dp))
                    else Icon(Icons.Rounded.Mic, "Konuş", tint = C.OnAccent, modifier = Modifier.size(36.dp))
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(C.Bg).systemBarsPadding()) {
        Half(1, Modifier.weight(1f).then(if (faceToFace) Modifier.rotate(180f) else Modifier))
        Row(Modifier.fillMaxWidth().background(C.Surface).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Kapat") }
            Text("Konuşma çevirisi", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { val a = langs[0]; langs[0] = langs[1]; langs[1] = a }) { Icon(Icons.Rounded.SwapVert, "Dilleri değiştir") }
            IconButton(onClick = { faceToFace = !faceToFace }) { Icon(Icons.Rounded.ScreenRotation, if (faceToFace) "Aynı yönde göster" else "Karşılıklı göster", tint = if (faceToFace) C.Green else C.Muted) }
            IconButton(onClick = { turns.clear() }) { Icon(Icons.Rounded.DeleteSweep, "Temizle") }
        }
        Half(0, Modifier.weight(1f))
    }
    err?.let { e -> AlertDialog(onDismissRequest = { err = null }, text = { Text(e) }, confirmButton = { TextButton(onClick = { err = null }) { Text("Tamam") } }) }
    if (pick >= 0) LangDialog(langs[pick], allowAuto = false, { pick = -1 }) { v -> langs[pick] = v }
}
