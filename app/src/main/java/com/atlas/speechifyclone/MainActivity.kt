package com.atlas.speechifyclone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.BreakIterator
import java.util.Locale
import java.util.UUID

private val Ink = Color(0xFF101A2D)
private val Muted = Color(0xFF8290A8)
private val Accent = Color(0xFF4D8DFF)
private val Canvas = Color(0xFF0A1220)
private val Panel = Color(0xFF121E31)

private data class Reading(
    val id: String,
    val title: String,
    val text: String,
    val lastSentence: Int
)

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var onSentenceStarted: ((Int) -> Unit)? = null
    private var onSpeechFinished: (() -> Unit)? = null
    private var currentSession = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                val result = tts?.setLanguage(Locale("es", "ES"))
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    Toast.makeText(this, "La voz en español no está disponible en este dispositivo.", Toast.LENGTH_LONG).show()
                }
            } else {
                Toast.makeText(this, "No se pudo inicializar el motor de voz.", Toast.LENGTH_LONG).show()
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val index = utteranceId?.substringBefore(':')?.toIntOrNull() ?: return
                runOnUiThread { onSentenceStarted?.invoke(index) }
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId?.endsWith(":last") == true) {
                    runOnUiThread { onSpeechFinished?.invoke() }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                runOnUiThread { onSpeechFinished?.invoke() }
            }
        })
        setContent { LectorApp(this) }
    }

    fun speak(sentences: List<String>, startAt: Int, speed: Float) {
        if (!ttsReady || sentences.isEmpty() || startAt !in sentences.indices) {
            Toast.makeText(this, "El motor de voz aún no está listo.", Toast.LENGTH_SHORT).show()
            return
        }
        currentSession += 1
        tts?.stop()
        tts?.setSpeechRate(speed)
        for (index in startAt until sentences.size) {
            val id = if (index == sentences.lastIndex) "$index:$currentSession:last" else "$index:$currentSession"
            tts?.speak(
                sentences[index],
                if (index == startAt) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                null,
                id
            )
        }
    }

    fun stopSpeech() {
        tts?.stop()
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun LectorApp(activity: MainActivity) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val preferences = remember { getSharedPreferences("lector_ai_library", Context.MODE_PRIVATE) }
        val readings = remember { mutableStateListOf<Reading>().apply { addAll(loadReadings(preferences)) } }
        var documentId by remember { mutableStateOf(UUID.randomUUID().toString()) }
        var title by remember { mutableStateOf("Lectura rápida") }
        var text by remember { mutableStateOf("") }
        var activeSentence by remember { mutableIntStateOf(0) }
        var isSpeaking by remember { mutableStateOf(false) }
        var speed by remember { mutableStateOf(1.0f) }
        var showLibrary by remember { mutableStateOf(false) }
        var showWebDialog by remember { mutableStateOf(false) }
        var webUrl by remember { mutableStateOf("") }
        var notice by remember { mutableStateOf<String?>(null) }
        val sentenceList = remember(text) { splitSentences(text) }
        val listState = rememberLazyListState()

        fun persistReading(newTitle: String = title, newText: String = text, sentence: Int = activeSentence) {
            if (newText.isBlank()) return
            val reading = Reading(documentId, newTitle.ifBlank { "Lectura sin título" }, newText, sentence)
            val existing = readings.indexOfFirst { it.id == documentId }
            if (existing >= 0) readings[existing] = reading else readings.add(0, reading)
            preferences.edit().putString("readings", readingsToJson(readings)).apply()
        }

        fun loadReading(reading: Reading) {
            documentId = reading.id
            title = reading.title
            text = reading.text
            activeSentence = reading.lastSentence.coerceAtLeast(0)
            isSpeaking = false
            showLibrary = false
        }

        val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    try {
                        val imported = withContext(Dispatchers.IO) { readDocument(context, uri) }
                        if (imported.second.isBlank()) {
                            notice = "El archivo no contiene texto legible."
                        } else {
                            documentId = UUID.randomUUID().toString()
                            title = imported.first
                            text = imported.second
                            activeSentence = 0
                            persistReading(imported.first, imported.second, 0)
                        }
                    } catch (error: Exception) {
                        notice = "No se pudo abrir el archivo: ${error.localizedMessage ?: "error desconocido"}"
                    }
                }
            }
        }

        LaunchedEffect(activeSentence, sentenceList.size) {
            if (sentenceList.isNotEmpty() && activeSentence in sentenceList.indices) {
                listState.animateScrollToItem(activeSentence)
            }
        }
        LaunchedEffect(notice) {
            notice?.let {
                Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                notice = null
            }
        }
        activity.onSentenceStarted = { index ->
            activeSentence = index
            persistReading(sentence = index)
        }
        activity.onSpeechFinished = { isSpeaking = false }

        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = Accent,
                onPrimary = Color.White,
                background = Canvas,
                surface = Panel,
                onSurface = Color(0xFFE9EFFA),
                secondary = Color(0xFF8DAFFF)
            )
        ) {
            ModalDrawerHost(
                showLibrary = showLibrary,
                closeLibrary = { showLibrary = false },
                readings = readings,
                onOpen = ::loadReading,
                onDelete = { reading ->
                    readings.remove(reading)
                    preferences.edit().putString("readings", readingsToJson(readings)).apply()
                }
            ) {
                Scaffold(
                    contentWindowInsets = WindowInsets(0),
                    containerColor = Canvas,
                    topBar = {
                        TopAppBar(
                            title = {
                                Column {
                                    Text("Lector AI Pro", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                                    Text("Tu espacio de lectura inteligente", color = Muted, fontSize = 11.sp)
                                }
                            },
                            actions = {
                                IconButton(onClick = {
                                    documentPicker.launch(arrayOf("application/pdf", "text/plain"))
                                }) { Icon(Icons.Default.FolderOpen, "Abrir PDF o TXT", tint = Color.White) }
                                IconButton(onClick = { showWebDialog = true }) {
                                    Icon(Icons.Default.Link, "Importar desde web", tint = Color.White)
                                }
                                IconButton(onClick = { showLibrary = true }) {
                                    Icon(Icons.Default.Bookmarks, "Mis lecturas", tint = Color.White)
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = Canvas)
                        )
                    },
                    bottomBar = {
                        PlaybackPanel(
                            speed = speed,
                            onSpeedChange = { speed = it },
                            speaking = isSpeaking,
                            hasText = sentenceList.isNotEmpty(),
                            onPlayPause = {
                                if (isSpeaking) {
                                    activity.stopSpeech()
                                    isSpeaking = false
                                } else {
                                    if (activeSentence >= sentenceList.size) activeSentence = 0
                                    activity.speak(sentenceList, activeSentence, speed)
                                    isSpeaking = true
                                }
                            },
                            onStop = {
                                activity.stopSpeech()
                                isSpeaking = false
                                activeSentence = 0
                            },
                            currentText = text
                        )
                    }
                ) { padding ->
                    Column(
                        modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("LECTURA ACTUAL", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    text = ""
                                    title = "Lectura rápida"
                                    documentId = UUID.randomUUID().toString()
                                    activeSentence = 0
                                    isSpeaking = false
                                    activity.stopSpeech()
                                }
                            ) {
                                Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Limpiar", fontSize = 12.sp)
                            }
                        }
                        OutlinedTextField(
                            value = text,
                            onValueChange = { updated ->
                                text = updated
                                if (updated.isBlank()) activeSentence = 0
                                persistReading(newText = updated)
                            },
                            modifier = Modifier.fillMaxWidth().height(170.dp),
                            placeholder = { Text("Pega o escribe aquí el texto que quieres escuchar…", color = Muted) },
                            shape = RoundedCornerShape(18.dp),
                            maxLines = 7,
                            supportingText = {
                                Text("${text.trim().split(Regex("\\s+")).count { it.isNotBlank() }} palabras · ${sentenceList.size} oraciones", color = Muted, fontSize = 11.sp)
                            }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.weight(1f))
                            Text("TOCA UNA ORACIÓN PARA ESCUCHAR", color = Muted, fontSize = 9.sp)
                        }
                        if (sentenceList.isEmpty()) {
                            EmptyReader()
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(sentenceList) { index, sentence ->
                                    val selected = index == activeSentence
                                    Card(
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            activeSentence = index
                                            persistReading(sentence = index)
                                            activity.speak(sentenceList, index, speed)
                                            isSpeaking = true
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (selected) Color(0xFF173667) else Panel
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "${index + 1}".padStart(2, '0'),
                                                color = if (selected) Accent else Muted,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Text(sentence, color = if (selected) Color.White else Color(0xFFCAD3E2), fontSize = 14.sp, lineHeight = 21.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showWebDialog) {
                AlertDialog(
                    onDismissRequest = { showWebDialog = false },
                    title = { Text("Importar artículo web") },
                    text = {
                        OutlinedTextField(
                            value = webUrl,
                            onValueChange = { webUrl = it },
                            label = { Text("URL del artículo") },
                            placeholder = { Text("https://ejemplo.com/articulo") },
                            singleLine = true
                        )
                    },
                    confirmButton = {
                        Button(onClick = {
                            val parsed = runCatching { Uri.parse(webUrl.trim()) }.getOrNull()
                            if (parsed == null || parsed.scheme !in listOf("http", "https") || parsed.host.isNullOrBlank()) {
                                notice = "Introduce una URL http o https válida."
                                return@Button
                            }
                            showWebDialog = false
                            scope.launch {
                                try {
                                    val article = withContext(Dispatchers.IO) { downloadArticle(webUrl.trim()) }
                                    if (article.second.isBlank()) {
                                        notice = "No se encontró texto legible en esa página."
                                    } else {
                                        documentId = UUID.randomUUID().toString()
                                        title = article.first
                                        text = article.second
                                        activeSentence = 0
                                        persistReading(article.first, article.second, 0)
                                    }
                                } catch (error: Exception) {
                                    notice = "No se pudo importar la página: ${error.localizedMessage ?: "error de conexión"}"
                                }
                            }
                        }) { Text("Importar") }
                    },
                    dismissButton = { TextButton(onClick = { showWebDialog = false }) { Text("Cancelar") } }
                )
            }
        }
    }
}

@Composable
private fun ModalDrawerHost(
    showLibrary: Boolean,
    closeLibrary: () -> Unit,
    readings: List<Reading>,
    onOpen: (Reading) -> Unit,
    onDelete: (Reading) -> Unit,
    content: @Composable () -> Unit
) {
    if (!showLibrary) {
        content()
        return
    }
    Dialog(onDismissRequest = closeLibrary, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            shape = RoundedCornerShape(24.dp),
            color = Canvas
        ) {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Bookmarks, null, tint = Accent)
                    Spacer(Modifier.width(10.dp))
                    Text("Mis lecturas", fontWeight = FontWeight.Bold, fontSize = 21.sp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = closeLibrary) { Text("Cerrar") }
                }
                Text("Tus documentos guardados y listos para continuar.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))
                if (readings.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Todavía no tienes lecturas guardadas.", color = Muted)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(readings, key = { _, reading -> reading.id }) { _, reading ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Panel),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable { onOpen(reading) }.padding(start = 16.dp, top = 14.dp, bottom = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(reading.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            reading.text.take(120).replace('\n', ' '),
                                            color = Muted,
                                            fontSize = 12.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                        Text("Continuar desde la oración ${reading.lastSentence + 1}", color = Accent, fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp))
                                    }
                                    IconButton(onClick = { onDelete(reading) }) {
                                        Icon(Icons.Default.Delete, "Eliminar lectura", tint = Muted)
                                    }
                                    Icon(Icons.Default.ChevronRight, null, tint = Muted, modifier = Modifier.padding(end = 10.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyReader() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(64.dp).clip(CircleShape).background(Color(0xFF15243B)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.TextFields, null, tint = Accent, modifier = Modifier.size(30.dp))
            }
            Text("Tu próxima lectura empieza aquí", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 15.dp))
            Text("Pega texto, abre un PDF o importa un artículo web.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun PlaybackPanel(
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    speaking: Boolean,
    hasText: Boolean,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    currentText: String
) {
    val context = LocalContext.current
    val speedOptions = listOf(1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f)
    Column(
        modifier = Modifier.fillMaxWidth().background(Color(0xFF0E192A)).padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExternalVoiceButton("Unlimited TTS", Modifier.weight(1f), Color(0xFF253E68)) {
                openVoiceService(context, "Unlimited TTS", "https://unlimitedtts.com/es/", currentText)
            }
            ExternalVoiceButton("Edge TTS", Modifier.weight(1f), Color(0xFF214944)) {
                openVoiceService(context, "Edge TTS", "https://edge-tts.com/", currentText)
            }
            ExternalVoiceButton("NoteGPT", Modifier.weight(1f), Color(0xFF463666)) {
                openVoiceService(context, "NoteGPT", "https://notegpt.io/text-to-speech", currentText)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("VELOCIDAD", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    speedOptions.forEach { option ->
                        val selected = speed == option
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) Accent else Color(0xFF1A2940))
                                .clickable { onSpeedChange(option) }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${option}x", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                FloatingActionButton(
                    onClick = onPlayPause,
                    modifier = Modifier.size(58.dp),
                    shape = CircleShape,
                    containerColor = Accent,
                    contentColor = Color.White
                ) {
                    Icon(if (speaking) Icons.Default.Pause else Icons.Default.PlayArrow, if (speaking) "Pausar" else "Reproducir", modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = onStop, enabled = hasText) {
                    Icon(Icons.Default.Stop, "Detener", tint = if (hasText) Color.White else Muted)
                }
            }
        }
    }
}

@Composable
private fun ExternalVoiceButton(label: String, modifier: Modifier, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = RoundedCornerShape(10.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White)
    ) {
        Text(label, fontSize = 10.sp, maxLines = 1)
    }
}

private fun openVoiceService(context: Context, name: String, url: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Texto para $name", text))
    Toast.makeText(context, "Texto copiado. Pégalo en $name", Toast.LENGTH_LONG).show()
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}

private fun splitSentences(text: String): List<String> {
    if (text.isBlank()) return emptyList()
    val iterator = BreakIterator.getSentenceInstance(Locale("es", "ES"))
    iterator.setText(text)
    val result = mutableListOf<String>()
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        text.substring(start, end).trim().takeIf { it.isNotEmpty() }?.let(result::add)
        start = end
        end = iterator.next()
    }
    return result
}

private fun loadReadings(preferences: android.content.SharedPreferences): List<Reading> {
    val json = preferences.getString("readings", "[]") ?: "[]"
    val array = JSONArray(json)
    return buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            add(
                Reading(
                    id = item.optString("id", UUID.randomUUID().toString()),
                    title = item.optString("title", "Lectura sin título"),
                    text = item.optString("text", ""),
                    lastSentence = item.optInt("lastSentence", 0)
                )
            )
        }
    }
}

private fun readingsToJson(readings: List<Reading>): String {
    val array = JSONArray()
    readings.forEach { reading ->
        array.put(
            JSONObject()
                .put("id", reading.id)
                .put("title", reading.title)
                .put("text", reading.text)
                .put("lastSentence", reading.lastSentence)
        )
    }
    return array.toString()
}

private suspend fun readDocument(context: Context, uri: Uri): Pair<String, String> =
    withContext(Dispatchers.IO) {
        val displayName = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIndex >= 0) cursor.getString(nameIndex) else null
        } ?: "Documento importado"
        val isPdf = displayName.endsWith(".pdf", ignoreCase = true) ||
            context.contentResolver.getType(uri) == "application/pdf"
        val content = context.contentResolver.openInputStream(uri)?.use { input ->
            if (isPdf) {
                PDFBoxResourceLoader.init(context.applicationContext)
                PDDocument.load(input).use { document -> PDFTextStripper().getText(document) }
            } else {
                input.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
        } ?: throw IllegalStateException("No se pudo leer el archivo seleccionado.")
        displayName.substringBeforeLast('.', displayName) to content
    }

private suspend fun downloadArticle(url: String): Pair<String, String> = withContext(Dispatchers.IO) {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 20_000
    connection.instanceFollowRedirects = true
    connection.setRequestProperty("User-Agent", "LectorAIPro/1.0")
    try {
        val status = connection.responseCode
        if (status !in 200..299) throw IllegalStateException("El servidor respondió HTTP $status.")
        val html = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val title = Regex("(?is)<title[^>]*>(.*?)</title>").find(html)?.groupValues?.get(1)
            ?.let(::decodeHtml)?.trim()?.takeIf(String::isNotBlank) ?: URL(url).host
        val cleaned = html
            .replace(Regex("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1\\s*>"), " ")
            .replace(Regex("(?is)<!--.*?-->"), " ")
            .replace(Regex("(?is)<(p|div|br|h[1-6]|li|article|section|tr)[^>]*>"), "\n")
            .replace(Regex("(?is)<[^>]+>"), " ")
            .let(::decodeHtml)
            .replace(Regex("[\\t\\x0B\\f\\r ]+"), " ")
            .replace(Regex(" *\\n *"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        title to cleaned
    } finally {
        connection.disconnect()
    }
}

private fun decodeHtml(value: String): String =
    android.text.Html.fromHtml(value, android.text.Html.FROM_HTML_MODE_COMPACT).toString()
