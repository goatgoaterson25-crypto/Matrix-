package com.matrix.launcher
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*
class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { MatrixApp() } }
}
@Composable fun MatrixApp() {
  val ctx = LocalContext.current
  var showDrawer by remember { mutableStateOf(false) }
  var search by remember { mutableStateOf("") }
  var time by remember { mutableStateOf("") }
  var date by remember { mutableStateOf("") }
  val apps = remember { val pm = ctx.packageManager; val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER); pm.queryIntentActivities(i, 0).map { it.loadLabel(pm).toString() to it.activityInfo.packageName }.sortedBy { it.first.lowercase() } }
  val filtered = apps.filter { it.first.contains(search, true) }
  LaunchedEffect(Unit) { while(true){ val n = Date(); time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(n); date = SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(n); delay(1000) } }
  Box(Modifier.fillMaxSize().background(Color.Black)) {
    if (!showDrawer) {
      Column(Modifier.fillMaxSize().padding(20.dp)) {
        Spacer(Modifier.height(28.dp)); Text("MATRIX", color = Color(0xFF00FF41), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(time, color = Color.White, fontSize = 68.sp, fontWeight = FontWeight.Black)
        Text(date, color = Color.White.copy(0.7f), fontSize = 16.sp)
        Spacer(Modifier.height(18.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.White.copy(0.1f)).clickable{ showDrawer = true }.padding(14.dp)) { Text("Search the Matrix...", color = Color.White.copy(0.7f)) }
        Spacer(Modifier.height(22.dp)); Text("PINNED", color = Color.White.copy(0.5f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        LazyVerticalGrid(columns = GridCells.Fixed(4), modifier = Modifier.weight(1f)) { items(apps.take(8)) { app -> Column(Modifier.padding(8.dp).clickable{ ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(app.second)) }, horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(58.dp).clip(CircleShape).background(Color(0xFF111111)), contentAlignment = Alignment.Center) { Text(app.first.take(1).uppercase(), color = Color(0xFF00FF41), fontSize = 24.sp, fontWeight = FontWeight.Bold) }; Spacer(Modifier.height(6.dp)); Text(app.first, color = Color.White, fontSize = 11.sp, maxLines = 1) } } }
        Button(onClick = { showDrawer = true }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00FF41)), modifier = Modifier.fillMaxWidth()) { Text("ALL APPS  ↑", color = Color.Black, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(8.dp)); Text("This IS your home screen now", color = Color.White.copy(0.4f), fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
      }
    } else {
      Column(Modifier.fillMaxSize().background(Color(0xFF050505)).padding(16.dp)) {
        Text("← Back", color = Color.White, modifier = Modifier.clickable{ showDrawer = false; search = "" })
        Spacer(Modifier.height(12.dp))
        TextField(value = search, onValueChange = { search = it }, placeholder = { Text("Search apps...") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(columns = GridCells.Fixed(4), modifier = Modifier.weight(1f)) { items(filtered) { app -> Column(Modifier.padding(8.dp).clickable{ ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(app.second)) }, horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(56.dp).clip(CircleShape).background(Color(0xFF151515)), contentAlignment = Alignment.Center) { Text(app.first.take(1).uppercase(), color = Color(0xFF00FF41), fontSize = 22.sp, fontWeight = FontWeight.Bold) }; Spacer(Modifier.height(6.dp)); Text(app.first, color = Color.White, fontSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center) } } }
      }
    }
  }
}
