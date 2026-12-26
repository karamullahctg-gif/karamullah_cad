package com.mouza.vectorizer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mouza.vectorizer.App
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.ui.theme.CadColors
import com.mouza.vectorizer.ui.theme.RobiCadTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader

@Composable
fun MouzaVectorScreen(
    onBackToHub: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) {
            try {
                OpenCVLoader.initLocal()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    val vm: MainViewModel = viewModel()

    BackHandler {
        onBackToHub()
    }

    // একটাই একীভূত SurveyNavy হেডার — ডাবল টপ বার সরিয়ে প্যান্টাগ্রাফের মতো পুরো জায়গা দেওয়া হলো
    RobiCadTheme {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = CadColors.Bg,
        ) {
            App(
                vm = vm,
                onBackToHub = onBackToHub,
            ) { intent ->
                try {
                    context.startActivity(intent)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }
}
