
package com.nevruz.edelweiss.iap.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nevruz.edelweiss.iap.R
import com.nevruz.edelweiss.iap.core.camera.FrontCameraPreview

@Composable
fun IapPrototypeScreen() {
    val context = LocalContext.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    var faceCount by remember { mutableIntStateOf(0) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            hasCameraPermission = granted
        }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(
                Manifest.permission.CAMERA
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF07110D))
    ) {
        if (hasCameraPermission) {

            FrontCameraPreview(
                modifier = Modifier.fillMaxSize(),

                onFacesDetected = {
                    faceCount = it
                    cameraError = null
                },

                onCameraError = {
                    cameraError = it.localizedMessage
                        ?: context.getString(
                            R.string.camera_start_failed
                        )
                }
            )

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Surface(
                    color = Color(0xCC0B1C13),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.camera_preview_active
                            ),
                            color = Color(0xFF8AF0B5),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(5.dp))

                        Text(
                            text = "IRIS PRIVACY · Prototype 0.3",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Surface(
                    color = Color(0xE6101914),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        val status = when {
                            cameraError != null ->
                                stringResource(
                                    R.string.status_camera_error
                                )

                            faceCount == 0 ->
                                stringResource(
                                    R.string.status_no_face
                                )

                            faceCount == 1 ->
                                stringResource(
                                    R.string.status_one_face
                                )

                            else ->
                                stringResource(
                                    R.string.status_multiple_faces
                                )
                        }

                        Text(
                            text = status,
                            color = if (cameraError == null)
                                Color(0xFF8AF0B5)
                            else
                                Color(0xFFFF7777),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(8.dp))

                        Text(
                            text = stringResource(
                                R.string.faces_detected,
                                faceCount
                            ),
                            color = Color.White,
                            fontSize = 14.sp
                        )

                        if (cameraError != null) {
                            Spacer(Modifier.height(8.dp))

                            Text(
                                text = cameraError!!,
                                color = Color(0xFFFF9999),
                                fontSize = 12.sp
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        Text(
                            text = stringResource(
                                R.string.prototype_notice
                            ),
                            color = Color(0xFFD4E4DA),
                            fontSize = 12.sp
                        )
                    }
                }
            }

        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = stringResource(
                        R.string.camera_permission_title
                    ),
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = stringResource(
                        R.string.camera_permission_message
                    ),
                    color = Color(0xFFB8C9BE)
                )

                Spacer(Modifier.height(18.dp))

                Button(
                    onClick = {
                        permissionLauncher.launch(
                            Manifest.permission.CAMERA
                        )
                    }
                ) {
                    Text(
                        stringResource(
                            R.string.grant_camera_permission
                        )
                    )
                }
            }
        }
    }
}
