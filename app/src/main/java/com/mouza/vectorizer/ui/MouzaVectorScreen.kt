package com.mouza.vectorizer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mouza.vectorizer.App
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.ui.theme.CadColors
import com.mouza.vectorizer.ui.theme.RobiCadTheme
import org.opencv.android.OpenCVLoader

@Composable
fun MouzaVectorScreen(
    onBackToHub: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        try {
            OpenCVLoader.initLocal()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    val vm: MainViewModel = viewModel()

    BackHandler {
        onBackToHub()
    }

    RobiCadTheme {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = CadColors.Bg,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(
                    color = CadColors.Surface,
                    shadowElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(onClick = onBackToHub) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "প্রধান মেনুতে ফিরুন",
                                    tint = CadColors.TextPrimary,
                                )
                            }
                            Text(
                                text = "মৌজা ডিজিটাইজড",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = CadColors.TextPrimary,
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    App(vm = vm) { intent ->
                        try {
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
            }
        }
    }
}
