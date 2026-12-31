package knowra

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
internal fun Practice(rows: List<Entry>, arabic: Boolean, host: Platform) {
    fun label(a: String, e: String) = if (arabic) a else e
    var quiz by remember { mutableStateOf(emptyList<Question>()) }
    val available = remember(rows) { practice(rows).isNotEmpty() }
    if (!available) return
    Button(onClick = { quiz = practice(rows) }) {
        Text(label("اختبرني بالبطاقات", "Practice with flashcards"))
    }
    if (quiz.isEmpty()) return
    var index by remember { mutableStateOf(0) }
    var score by remember { mutableStateOf(0) }
    var picked by remember(index) { mutableStateOf("") }
    val title = label("مراجعة البطاقات", "Flashcard review")
    Dialog(onDismissRequest = { quiz = emptyList() }) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                val q = quiz.getOrNull(index)
                if (q == null) {
                    Text("$score / ${quiz.size}", style = MaterialTheme.typography.headlineMedium)
                    Button(onClick = {
                        host.saveScore(title, score, quiz.size)
                        quiz = emptyList()
                    }) { Text(label("حفظ النتيجة", "Save result")) }
                } else {
                    Text("${index + 1} / ${quiz.size}")
                    Text(q.prompt)
                    q.options.forEach { answer ->
                        OutlinedButton(enabled = picked.isEmpty(), onClick = {
                            picked = answer
                            if (answer == q.answer) score++
                        }) { Text(answer) }
                    }
                    if (picked.isNotEmpty()) {
                        Text(if (picked == q.answer) label("صحيح", "Correct")
                            else label("الإجابة الصحيحة هي ", "Correct answer is ") + q.answer)
                        Button(onClick = { index++ }) { Text(label("التالي", "Next")) }
                    }
                }
                TextButton(onClick = { quiz = emptyList() }) { Text(label("إغلاق", "Close")) }
            }
        }
    }
}
