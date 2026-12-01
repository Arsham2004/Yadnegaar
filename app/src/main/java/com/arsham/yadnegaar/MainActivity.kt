package com.arsham.yadnegaar

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*

private val LightBg = Color(0xFFF8F9FA)
private val CardBg = Color(0xFFFFFFFF)
private val PrimaryOrange = Color(0xFFF5A623)
private val TextDark = Color(0xFF1A1A1A)
private val TextGray = Color(0xFF757575)

private data class Attachment(val name: String, val path: String)
private data class Note(val id: String, val title: String, val description: String, val dateStr: String, val attachments: List<Attachment>)
private data class TaskItem(val id: String, val text: String, var isDone: Boolean)

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { YadnegaarApp(this) } }
    }
}

@Composable
private fun YadnegaarApp(activity: FragmentActivity) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("yadnegaar", 0) }
    var authenticated by remember { mutableStateOf(prefs.contains("password_hash").not()) }
    var firstSetup by remember { mutableStateOf(!prefs.contains("password_hash")) }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    
    var notes by remember { mutableStateOf(loadNotes(prefs.getString("notes", "[]") ?: "[]")) }
    var tasks by remember { mutableStateOf(listOf(
        TaskItem("1", "بررسی گزارش فیدر و مقادیر j02", false),
        TaskItem("2", "توسعه ربات تریدینگ پایتون v8.0", true)
    )) }
    
    var searchQuery by remember { mutableStateOf("") }
    var currentTab by remember { mutableStateOf(0) } // 0: Notes, 1: Tasks
    var editingNote by remember { mutableStateOf<Note?>(null) } // null = no editor, Note = editing existing or new
    var biometricsEnabled by remember { mutableStateOf(prefs.getBoolean("biometric", false)) }
    
    val checker = remember { BiometricManager.from(context) }
    val biometricReady = checker.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    fun saveNotes() { prefs.edit().putString("notes", Gson().toJson(notes)).apply() }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && editingNote != null) {
            try {
                val resolver = context.contentResolver
                val display = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if(c.moveToFirst()) c.getString(0) else null } ?: "file"
                val destDir = File(context.filesDir, "attachments").apply { mkdirs() }
                val dest = File(destDir, "${UUID.randomUUID()}_$display")
                resolver.openInputStream(uri)?.use { input -> dest.outputStream().use(input::copyTo) }
                editingNote = editingNote!!.copy(attachments = editingNote!!.attachments + Attachment(display, dest.absolutePath))
            } catch (_: Exception) {}
        }
    }

    fun requestBiometric() {
        if (!biometricReady) { message = "اثر انگشت فعال نیست"; return }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(context), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { authenticated = true; message = "" }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { message = errString.toString() }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("یادنگار امن").setSubtitle("تایید اثر انگشت").setNegativeButtonText("لغو").build())
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = PrimaryOrange, background = LightBg, surface = CardBg, onSurface = TextDark)) {
        Surface(Modifier.fillMaxSize(), color = LightBg, contentColor = TextDark) {
            if (!authenticated) {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("یادنگار", style = MaterialTheme.typography.headlineLarge, color = PrimaryOrange, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(16.dp))
                    Text(if(firstSetup) "رمز عبور جدید خود را وارد کنید" else "قفل امنیتی یادنگار", style = MaterialTheme.typography.bodyLarge, color = TextGray)
                    Spacer(Modifier.height(24.dp))
                    OutlinedTextField(password, { password = it }, label = { Text(if(firstSetup) "رمز (حداقل ۴ رقم)" else "رمز عبور") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), singleLine = true, shape = RoundedCornerShape(12.dp))
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = {
                        if (firstSetup) {
                            if (password.length < 4) message = "رمز باید حداقل ۴ رقم باشد"
                            else { val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }; prefs.edit().putString("salt", salt.toHex()).putString("password_hash", hash(salt, password)).apply(); firstSetup = false; authenticated = true; password = "" }
                        } else {
                            val salt = prefs.getString("salt", "")?.hexBytes() ?: byteArrayOf()
                            if (hash(salt, password) == prefs.getString("password_hash", "")) { authenticated = true; password = "" } else message = "رمز عبور اشتباه است"
                        }
                    }, colors = ButtonDefaults.buttonColors(containerColor = PrimaryOrange), modifier = Modifier.height(50.dp).fillMaxWidth(0.7f), shape = RoundedCornerShape(12.dp)) { Text("ورود به برنامه", color = Color.White, fontWeight = FontWeight.Bold) }
                    if (!firstSetup && biometricsEnabled && biometricReady) {
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = { requestBiometric() }) { Icon(Icons.Default.Fingerprint, null, tint = PrimaryOrange); Text(" ورود با اثر انگشت", color = PrimaryOrange) }
                    }
                    if (message.isNotEmpty()) Text(message, color = Color.Red, modifier = Modifier.padding(top = 12.dp))
                }
            } else if (editingNote != null) {
                // Note Editor Screen
                var title by remember { mutableStateOf(editingNote!!.title) }
                var desc by remember { mutableStateOf(editingNote!!.description) }
                val charCount = desc.length + title.length
                val dateFormat = remember { SimpleDateFormat("MMMM d, h:mm a", Locale.ENGLISH) }
                val timeStr = remember { editingNote!!.dateStr.ifBlank { dateFormat.format(Date()) } }

                Column(Modifier.fillMaxSize().background(CardBg).padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        IconButton(onClick = { editingNote = null }) { Icon(Icons.Default.ArrowBack, "بازگشت") }
                        Row {
                            IconButton(onClick = { 
                                val updated = editingNote!!.copy(title = title.trim(), description = desc.trim(), dateStr = timeStr)
                                notes = listOf(updated) + notes.filterNot { it.id == updated.id }
                                save()
                                editingNote = null
                            }) { Icon(Icons.Default.Check, "ذخیره", tint = PrimaryOrange) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextField(
                        value = title,
                        onValueChange = { title = it },
                        placeholder = { Text("Title", fontSize = 24.sp, color = Color.LightGray) },
                        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                        textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text("$timeStr  |  $charCount characters", style = MaterialTheme.typography.bodySmall, color = TextGray, modifier = Modifier.padding(horizontal = 16.dp))
                    Spacer(Modifier.height(12.dp))
                    TextField(
                        value = desc,
                        onValueChange = { desc = it },
                        placeholder = { Text("Note content...", color = Color.LightGray) },
                        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                    editingNote!!.attachments.forEach { att ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AttachFile, null, tint = PrimaryOrange)
                            Text(att.name, modifier = Modifier.weight(1f), maxLines = 1, fontSize = 13.sp)
                            IconButton(onClick = { shareFile(context, att) }) { Icon(Icons.Default.Share, null, tint = PrimaryOrange) }
                        }
                    }
                    Divider(color = Color.LightGray.copy(alpha = 0.3f))
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { filePicker.launch(arrayOf("*/*")) }) { Icon(Icons.Default.AttachFile, "پیوست") }
                        IconButton(onClick = { authenticated = false }) { Icon(Icons.Default.Lock, "قفل سریع") }
                        IconButton(onClick = { 
                            val updated = editingNote!!.copy(title = title.trim(), description = desc.trim())
                            notes = notes.filterNot { it.id == updated.id }; save(); editingNote = null 
                        }) { Icon(Icons.Default.Delete, "حذف", tint = Color.Red) }
                    }
                }
            } else {
                // Main Dashboard Screen (Notes / Tasks)
                Scaffold(
                    topBar = {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Notes", style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold), color = TextDark)
                                Row {
                                    IconButton(onClick = { authenticated = false }) { Icon(Icons.Default.Lock, "قفل", tint = TextDark) }
                                    IconButton(onClick = { 
                                        val newState = !biometricsEnabled
                                        if (newState && !biometricReady) message = "سنسور اثر انگشت یافت نشد"
                                        else { biometricsEnabled = newState; prefs.edit().putBoolean("biometric", newState).apply() }
                                    }) { Icon(Icons.Default.Fingerprint, "تنظیمات اثر انگشت", tint = if(biometricsEnabled) PrimaryOrange else TextGray) }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search notes", color = TextGray) },
                                leadingIcon = { Icon(Icons.Default.Search, null, tint = TextGray) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(28.dp),
                                colors = TextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent)
                            )
                        }
                    },
                    bottomBar = {
                        NavigationBar(containerColor = Color.White) {
                            NavigationBarItem(
                                selected = currentTab == 0,
                                onClick = { currentTab = 0 },
                                icon = { Icon(Icons.Default.Description, null) },
                                label = { Text("Notes") }
                            )
                            NavigationBarItem(
                                selected = currentTab == 1,
                                onClick = { currentTab = 1 },
                                icon = { Icon(Icons.Default.CheckCircle, null) },
                                label = { Text("Tasks") }
                            )
                        }
                    },
                    floatingActionButton = {
                        if (currentTab == 0) {
                            FloatingActionButton(
                                onClick = { 
                                    val df = SimpleDateFormat("MMMM d", Locale.ENGLISH)
                                    editingNote = Note(UUID.randomUUID().toString(), "", "", df.format(Date()), emptyList())
                                },
                                containerColor = PrimaryOrange,
                                shape = CircleShape
                            ) { Icon(Icons.Default.Add, null, tint = Color.White) }
                        }
                    }
                ) { innerPadding ->
                    Box(Modifier.padding(innerPadding).fillMaxSize().padding(horizontal = 16.dp)) {
                        if (currentTab == 0) {
                            val filteredNotes = notes.filter { it.title.contains(searchQuery, true) || it.description.contains(searchQuery, true) }
                            if (filteredNotes.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No notes found", color = TextGray) }
                            } else {
                                LazyVerticalStaggeredGrid(
                                    columns = StaggeredGridCells.Fixed(2),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalItemSpacing = 12.dp,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(filteredNotes, key = { it.id }) { note ->
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = CardBg),
                                            shape = RoundedCornerShape(16.dp),
                                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                                            modifier = Modifier.fillMaxWidth().clickable { editingNote = note }
                                        ) {
                                            Column(Modifier.padding(14.dp)) {
                                                if (note.title.isNotBlank()) {
                                                    Text(note.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = TextDark, maxLines = 2)
                                                    Spacer(Modifier.height(6.dp))
                                                }
                                                if (note.description.isNotBlank()) {
                                                    Text(note.description, style = MaterialTheme.typography.bodyMedium, color = TextDark.copy(alpha = 0.8f), maxLines = 5)
                                                    Spacer(Modifier.height(8.dp))
                                                }
                                                if (note.attachments.isNotEmpty()) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(Icons.Default.AttachFile, null, tint = PrimaryOrange, modifier = Modifier.size(14.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("${note.attachments.size} attachment", fontSize = 11.sp, color = PrimaryOrange)
                                                    }
                                                    Spacer(Modifier.height(6.dp))
                                                }
                                                Text(note.dateStr, style = MaterialTheme.typography.labelSmall, color = TextGray)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            // Tasks View
                            Column(Modifier.fillMaxSize()) {
                                Text("Tasks & To-Do", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(vertical = 8.dp))
                                tasks.forEach { task ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 4.dp).background(CardBg, RoundedCornerShape(12.dp)).padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Checkbox(checked = task.isDone, onCheckedChange = { checked ->
                                                tasks = tasks.map { if (it.id == task.id) it.copy(isDone = checked) else it }
                                            })
                                            Spacer(Modifier.width(8.dp))
                                            Text(task.text, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun shareFile(context: android.content.Context, item: Attachment) {
    try {
        val file = File(item.path)
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply { type = context.contentResolver.getType(uri) ?: "*/*"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری"))
    } catch (_: Exception) {}
}

private fun loadNotes(json: String): List<Note> = try { Gson().fromJson<List<Note>>(json, object : TypeToken<List<Note>>() {}.type) ?: emptyList() } catch (_: Exception) { emptyList() }
private fun hash(salt: ByteArray, password: String): String = MessageDigest.getInstance("SHA-256").digest(salt + password.toByteArray(Charsets.UTF_8)).toHex()
private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
private fun String.hexBytes(): ByteArray = chunked(2).mapNotNull { it.toIntOrNull(16)?.toByte() }.toByteArray()
