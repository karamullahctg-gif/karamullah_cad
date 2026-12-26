package com.mouza.vectorizer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.ocr.BanglaDigits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * দাগ নম্বর যাচাই/সংশোধনের স্ক্রিন। প্রতিটি সারিতে আসল হাতের লেখার ছবি, পড়া নম্বর (সম্পাদনযোগ্য) ও অবস্থা।
 * ফিল্টার দিয়ে শুধু অনিশ্চিতগুলো দেখে দ্রুত ঠিক করা যায়।
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DagListScreen(vm: MainViewModel) {
    val all by vm.dags.collectAsState()
    var filter by remember { mutableStateOf<DagStatus?>(DagStatus.UNCERTAIN) }
    var issuesOnly by remember { mutableStateOf(false) }
    // সক্রিয় শিক্ষণ (active learning): মডেল যেগুলো নিয়ে সবচেয়ে দ্বিধায় (আত্মবিশ্বাস ০.৫–০.৯), সেগুলো আগে।
    // এগুলো ঠিক করলে প্রতিটি সংশোধন থেকে মডেল সবচেয়ে বেশি শেখে।
    var learnFirst by remember { mutableStateOf(false) }
    val list = remember(all, filter, issuesOnly, learnFirst) {
        val f = all.filter { (filter == null || it.status == filter) && (!issuesOnly || it.issues.isNotEmpty()) }
        if (learnFirst) f.sortedBy { if (it.confidence in 0.5f..0.9f) kotlin.math.abs(it.confidence - 0.7f) else 1f + kotlin.math.abs(it.confidence - 0.7f) }
        else f.sortedBy { it.value.toIntOrNull() ?: Int.MAX_VALUE }
    }
    val counts = remember(all) { all.groupingBy { it.status }.eachCount() }
    val issuesCount = remember(all) { all.count { it.issues.isNotEmpty() } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(filter == null, { filter = null }, label = { Text("সব ${BanglaDigits.toBn(all.size.toString())}") })
            for (s in DagStatus.entries) {
                FilterChip(filter == s, { filter = s }, label = { Text("${s.bn} ${BanglaDigits.toBn((counts[s] ?: 0).toString())}") })
            }
        }
        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(issuesOnly, { issuesOnly = !issuesOnly }, label = { Text("নিয়ম ভঙ্গ ${BanglaDigits.toBn(issuesCount.toString())}") })
            FilterChip(learnFirst, { learnFirst = !learnFirst }, label = { Text("শেখার জন্য গুরুত্বপূর্ণ আগে") })
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp)) {
            items(list, key = { it.id }) { d -> DagRow(vm, d) }
        }
    }
}

@Composable
private fun DagRow(vm: MainViewModel, d: DagNumber) {
    val thumb by produceState<ImageBitmap?>(initialValue = null, d.id) {
        value = withContext(Dispatchers.Default) {
            runCatching { vm.thumbnail(d)?.asImageBitmap() }.getOrNull()
        }
    }
    var text by remember(d.id, d.value) { mutableStateOf(BanglaDigits.toBn(d.value)) }
    val color = when (d.status) {
        DagStatus.CONFIRMED, DagStatus.EDITED -> Color(0xFF2E7D32)
        DagStatus.UNCERTAIN -> Color(0xFFE65100)
        DagStatus.FRAGMENT -> Color(0xFFC62828)
    }
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(120.dp).height(48.dp), contentAlignment = Alignment.Center) {
                thumb?.let { Image(it, contentDescription = "হাতের লেখা", modifier = Modifier.fillMaxSize()) }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    label = { Text(d.status.bn + " · " + BanglaDigits.toBn(String.format(java.util.Locale.US, "%.2f", d.confidence)), color = color) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                if (d.issues.isNotEmpty()) Text(d.issues.joinToString(" · ") { it.bn }, color = Color(0xFFC62828), style = MaterialTheme.typography.labelSmall)
            }
            Column {
                TextButton(onClick = {
                    if (BanglaDigits.toEn(text) != d.value) vm.updateDag(d.id, text) else vm.confirmDag(d.id)
                }) { Text("ঠিক") }
                TextButton(onClick = { vm.deleteDag(d.id) }) { Text("বাদ") }
            }
        }
    }
}
