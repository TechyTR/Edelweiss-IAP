package com.nevruz.edelweiss.iap.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nevruz.edelweiss.iap.core.camera.FrontCameraPreview
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQualityEvaluator
import com.nevruz.edelweiss.iap.core.vision.IrisFrameResult

private enum class Tab { MENU, TEST }

@Composable
fun IapPrototypeScreen(themeName: String, onThemeChange: (String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("iris_privacy_identity", Context.MODE_PRIVATE) }
    var irisId by remember { mutableStateOf(prefs.getString("iris_id", "").orEmpty()) }
    var input by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(Tab.MENU) }
    var frame by remember { mutableStateOf<IrisFrameResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var permitted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted = it }
    val accent = MaterialTheme.colorScheme.primary
    val muted = Color(0xFF9AA0AA)

    Surface(Modifier.fillMaxSize(), color=MaterialTheme.colorScheme.background) {
        if (irisId.isBlank()) {
            Column(Modifier.fillMaxSize().padding(26.dp).verticalScroll(rememberScrollState()), horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.Center) {
                Box(Modifier.size(78.dp).clip(CircleShape).background(accent.copy(alpha=.14f)), contentAlignment=Alignment.Center) {
                    Text("I", color=accent, fontSize=38.sp, fontWeight=FontWeight.Bold)
                }
                Spacer(Modifier.height(22.dp))
                Text("IRIS PRIVACY", color=MaterialTheme.colorScheme.onBackground, fontSize=25.sp, fontWeight=FontWeight.Bold, letterSpacing=2.sp)
                Text("Önce Iris ID'ni oluştur.", color=accent, fontSize=14.sp)
                Spacer(Modifier.height(24.dp))
                Surface(color=MaterialTheme.colorScheme.surface, shape=RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp)) {
                        Text("Iris ID", fontWeight=FontWeight.SemiBold)
                        Spacer(Modifier.height(10.dp))
                        BasicTextField(input, { input=it.take(24) }, singleLine=true, textStyle=TextStyle(color=MaterialTheme.colorScheme.onSurface, fontSize=17.sp), modifier=Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background, RoundedCornerShape(12.dp)).padding(14.dp), decorationBox={ inner -> if(input.isBlank()) Text("Örn. nevruz_01", color=muted); inner() })
                        Spacer(Modifier.height(12.dp))
                        Text("Bu yalnızca cihazında saklanan profil kimliğidir. Henüz iris biyometrisi kaydedilmez.", color=muted, fontSize=12.sp)
                        Spacer(Modifier.height(18.dp))
                        Button(onClick={ val id=input.trim(); if(id.length>=3){ prefs.edit().putString("iris_id",id).apply(); irisId=id } }, enabled=input.trim().length>=3, modifier=Modifier.fillMaxWidth(), shape=RoundedCornerShape(14.dp)) { Text("Iris ID oluştur") }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Ücretsiz • Yerel işlem • Gizlilik odaklı", color=muted, fontSize=11.sp)
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=18.dp)) {
                    Spacer(Modifier.height(22.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween, verticalAlignment=Alignment.CenterVertically) {
                        Column {
                            Text("IRIS PRIVACY", color=muted, fontSize=11.sp, letterSpacing=2.sp)
                            Text(if(tab==Tab.MENU) "Kontrol merkezi" else "İris testi", fontSize=25.sp, fontWeight=FontWeight.Bold)
                        }
                        Surface(color=accent.copy(alpha=.13f), shape=RoundedCornerShape(50)) {
                            Text("ID  "+irisId, color=accent, modifier=Modifier.padding(horizontal=12.dp, vertical=9.dp), fontSize=12.sp)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    if(tab==Tab.MENU) {
                        Surface(color=MaterialTheme.colorScheme.surface, shape=RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                                Text("Görünüm", fontSize=17.sp, fontWeight=FontWeight.SemiBold)
                                Text("Tema seçimi", color=muted, fontSize=12.sp)
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                    listOf("AMOLED","Material","Emerald").forEach { name ->
                                        FilterChip(selected=themeName==name, onClick={onThemeChange(name)}, label={Text(name, fontSize=11.sp)})
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        MenuCard("Iris ID", "Profil: "+irisId, "Kimlik kaydını sıfırla") {
                            prefs.edit().remove("iris_id").apply()
                            irisId=""
                            input=""
                        }
                        Spacer(Modifier.height(10.dp))
                        MenuCard("Gizlilik", "Veriler cihazında kalır", "Ham kamera kareleri kaydedilmez")
                        Spacer(Modifier.height(10.dp))
                        MenuCard("Analiz motoru", "MediaPipe • Yerel", "Şu an yalnızca iris noktası takibi etkin")
                        Spacer(Modifier.height(10.dp))
                        MenuCard("Hakkında", "Iris Privacy 0.2.0", "Kimlik eşleştirme geliştirme aşamasında")
                    } else {
                        Surface(color=MaterialTheme.colorScheme.surface, shape=RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text("Teşhis", color=muted, fontSize=12.sp)
                                Text("UNKNOWN", color=accent, fontSize=25.sp, fontWeight=FontWeight.Bold)
                                Text("İris eşleştirme motoru henüz etkin değil. USER / STRANGER kararı üretilmez.", color=muted, fontSize=12.sp)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        if(!permitted) {
                            Button(onClick={launcher.launch(Manifest.permission.CAMERA)}, modifier=Modifier.fillMaxWidth()) { Text("Kamera iznini ver") }
                        } else {
                            Box(Modifier.fillMaxWidth().height(390.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black)) {
                                FrontCameraPreview(Modifier.fillMaxSize(), onIrisFrame={frame=it}, onCameraError={error=it.localizedMessage ?: "Kamera hatası"})
                                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0xCC080A0C)).padding(12.dp)) {
                                    Text(error ?: frame?.let { IrisCaptureQualityEvaluator.evaluate(it).messageTr } ?: "Kamera hazırlanıyor…", color=Color.White, fontSize=12.sp)
                                    Text("Algılanan iris: "+(frame?.eyes?.size ?: 0)+"/2", color=accent, fontSize=12.sp, fontWeight=FontWeight.SemiBold)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Bu test görüntü kalitesini ve iris noktalarını izler; biyometrik kimlik doğrulaması yapmaz.", color=muted, fontSize=11.sp)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
                Surface(color=MaterialTheme.colorScheme.surface, shape=RoundedCornerShape(topStart=24.dp, topEnd=24.dp), tonalElevation=3.dp) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=24.dp, vertical=11.dp), horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        listOf(Tab.MENU,Tab.TEST).forEach { item ->
                            val selected=tab==item
                            Surface(onClick={tab=item}, color=if(selected) accent.copy(alpha=.16f) else Color.Transparent, shape=RoundedCornerShape(50), modifier=Modifier.weight(1f)) {
                                Text(if(item==Tab.MENU) "Menu" else "Test", modifier=Modifier.padding(vertical=13.dp), color=if(selected) accent else muted, textAlign=TextAlign.Center, fontWeight=FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuCard(title: String, subtitle: String, detail: String, onClick: (() -> Unit)? = null) {
    Surface(onClick={onClick?.invoke()}, enabled=onClick!=null, color=MaterialTheme.colorScheme.surface, shape=RoundedCornerShape(17.dp), modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(15.dp)) {
            Text(title, fontWeight=FontWeight.SemiBold)
            Text(subtitle, color=MaterialTheme.colorScheme.primary, fontSize=12.sp)
            Text(detail, color=Color(0xFF9AA0AA), fontSize=11.sp)
        }
    }
}