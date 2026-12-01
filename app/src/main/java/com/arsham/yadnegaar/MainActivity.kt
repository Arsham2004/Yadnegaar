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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

private val Navy = Color(0xFF0B1728)
private val Panel = Color(0xFF14243A)
private val Teal = Color(0xFF16C6B1)
private val Ink = Color(0xFFEAF2F8)
private data class Attachment(val name: String, val path: String)
private data class Note(val id: String, val title: String, val description: String, val attachments: List<Attachment>)

class MainActivity : androidx.fragment.app.FragmentActivity() {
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
    var editNote by remember { mutableStateOf<Note?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var biometricReady by remember { mutableStateOf(false) }
    var biometricsEnabled by remember { mutableStateOf(prefs.getBoolean("biometric", false)) }
    fun save() { prefs.edit().putString("notes", Gson().toJson(notes)).apply() }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && showEditor) {
            try {
                val resolver = context.contentResolver
                val display = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if(c.moveToFirst()) c.getString(0) else null } ?: "file"
                val safeName = display.substringAfterLast('/').replace(Regex("[^\\p{L}\\p{N}._ -]"), "_")
                val destDir = File(context.filesDir, "attachments").apply { mkdirs() }
                val dest = File(destDir, "${UUID.randomUUID()}_$safeName")
                resolver.openInputStream(uri)?.use { input -> dest.outputStream().use(input::copyTo) }
                editNote = (editNote ?: Note(UUID.randomUUID().toString(), "", "", emptyList())).let { it.copy(attachments = it.attachments + Attachment(display, dest.absolutePath)) }
            } catch (_: Exception) { message = "ذخیرهٔ فایل انجام نشد" }
        }
    }
    val checker = remember { BiometricManager.from(context) }
    biometricReady = checker.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
    fun requestBiometric() {
        if (!biometricReady) { message = "اثر انگشت روی این دستگاه در دسترس نیست"; return }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(context), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { authenticated = true; message = "" }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { message = errString.toString() }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("بازکردن یادنگار").setSubtitle("با اثر انگشت وارد شوید").setNegativeButtonText("لغو").build())
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Teal, background = Navy, surface = Panel, onSurface = Ink)) {
        Surface(Modifier.fillMaxSize(), color = Navy, contentColor = Ink) {
            if (!authenticated) {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("یادنگار", style = MaterialTheme.typography.headlineLarge, color = Teal)
                    Spacer(Modifier.height(12.dp)); Text(if(firstSetup) "برای شروع، رمز عبور بسازید" else "رمز عبور را وارد کنید")
                    Spacer(Modifier.height(20.dp))
                    OutlinedTextField(password, { password = it }, label = { Text(if(firstSetup) "رمز عبور (حداقل ۴ نویسه)" else "رمز عبور") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), singleLine = true)
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = {
                        if (firstSetup) {
                            if (password.length < 4) message = "رمز باید حداقل ۴ نویسه باشد"
                            else { val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }; prefs.edit().putString("salt", salt.toHex()).putString("password_hash", hash(salt, password)).apply(); firstSetup = false; authenticated = true; password = ""; message = "" }
                        } else {
                            val salt = prefs.getString("salt", "")?.hexBytes() ?: byteArrayOf()
                            if (hash(salt, password) == prefs.getString("password_hash", "")) { authenticated = true; password = ""; message = "" } else message = "رمز عبور نادرست است"
                        }
                    }, colors = ButtonDefaults.buttonColors(containerColor = Teal)) { Text(if(firstSetup) "ذخیره و ورود" else "ورود", color = Navy) }
                    if (!firstSetup && biometricsEnabled && biometricReady) TextButton(onClick = { requestBiometric() }) { Icon(Icons.Default.Fingerprint, null); Text("  ورود با اثر انگشت") }
                    if (message.isNotEmpty()) Text(message, color = Color(0xFFFF9A8D), modifier = Modifier.padding(top = 12.dp))
                }
            } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column { Text("یادنگار", style = MaterialTheme.typography.headlineMedium, color = Teal); Text("یادداشت‌های شخصی شما") }
                        IconButton(onClick = { authenticated = false; password = "" }) { Icon(Icons.Default.Lock, "قفل") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = biometricsEnabled, onCheckedChange = { on ->
                            if (on && !biometricReady) message = "ابتدا قفل اثر انگشت دستگاه را فعال کنید"
                            else if (on) requestBiometric() else { biometricsEnabled = false; prefs.edit().putBoolean("biometric", false).apply() }
                        })
                        Text("فعال‌سازی ورود با اثر انگشت", modifier = Modifier.padding(start = 8.dp))
                    }
                    if (message.isNotEmpty()) Text(message, color = Color(0xFFFFB4A9), modifier = Modifier.padding(vertical = 4.dp))
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("یادداشت‌ها", style = MaterialTheme.typography.titleLarge)
                        FilledTonalButton(onClick = { editNote = Note(UUID.randomUUID().toString(), "", "", emptyList()); showEditor = true }) { Icon(Icons.Default.Add, null); Text(" یادداشت جدید") }
                    }
                    if (notes.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("هنوز یادداشتی ندارید؛ اولین یادداشت را بسازید", color = Color.LightGray) }
                    else LazyColumn(contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(notes, key = { it.id }) { note ->
                            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                        Text(note.title.ifBlank { "بدون عنوان" }, style = MaterialTheme.typography.titleMedium, color = Teal, modifier = Modifier.weight(1f))
                                        IconButton(onClick = { note.attachments.forEach { File(it.path).delete() }; notes = notes.filterNot { it.id == note.id }; save() }) { Icon(Icons.Default.Delete, "حذف یادداشت", tint = Color(0xFFFF8A80)) }
                                    }
                                    if(note.description.isNotBlank()) Text(note.description, color = Ink)
                                    note.attachments.forEach { attachment ->
                                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.AttachFile, null, tint = Teal); Text(attachment.name, modifier = Modifier.weight(1f), maxLines = 1)
                                            IconButton(onClick = { shareFile(context, attachment) }) { Icon(Icons.Default.Share, "اشتراک‌گذاری", tint = Teal) }
                                        }
                                    }
                                    TextButton(onClick = { editNote = note; showEditor = true }) { Icon(Icons.Default.Edit, null); Text(" ویرایش") }
                                }
                            }
                        }
                    }
                }
                if (showEditor && editNote != null) {
                    var title by remember(editNote?.id) { mutableStateOf(editNote?.title ?: "") }
                    var description by remember(editNote?.id) { mutableStateOf(editNote?.description ?: "") }
                    AlertDialog(onDismissRequest = { showEditor = false }, title = { Text("یادداشت") }, text = {
                        Column {
                            OutlinedTextField(title, { title = it }, label = { Text("عنوان") }, singleLine = true)
                            Spacer(Modifier.height(8.dp)); OutlinedTextField(description, { description = it }, label = { Text("توضیحات") }, minLines = 3)
                            editNote?.attachments?.forEach { Text("📎 ${it.name}", modifier = Modifier.padding(top = 6.dp)) }
                            TextButton(onClick = { filePicker.launch(arrayOf("*/*")) }) { Icon(Icons.Default.AttachFile, null); Text("افزودن فایل") }
                        }
                    }, confirmButton = { TextButton(onClick = { val updated = editNote!!.copy(title = title.trim(), description = description.trim()); notes = listOf(updated) + notes.filterNot { it.id == updated.id }; save(); showEditor = false }) { Text("ذخیره") } }, dismissButton = { TextButton(onClick = { showEditor = false }) { Text("انصراف") } })
                }
            }
        }
    }
}

private fun shareFile(context: android.content.Context, item: Attachment) {
    try {
        val file = File(item.path)
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply { type = context.contentResolver.getType(uri) ?: "application/octet-stream"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فایل"))
    } catch (_: Exception) { android.widget.Toast.makeText(context, "فایل پیدا نشد", android.widget.Toast.LENGTH_SHORT).show() }
}
private fun loadNotes(json: String): List<Note> = try { Gson().fromJson<List<Note>>(json, object : TypeToken<List<Note>>() {}.type) ?: emptyList() } catch (_: Exception) { emptyList() }
private fun hash(salt: ByteArray, password: String): String = MessageDigest.getInstance("SHA-256").digest(salt + password.toByteArray(Charsets.UTF_8)).toHex()
private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
private fun String.hexBytes(): ByteArray = chunked(2).mapNotNull { it.toIntOrNull(16)?.toByte() }.toByteArray()
