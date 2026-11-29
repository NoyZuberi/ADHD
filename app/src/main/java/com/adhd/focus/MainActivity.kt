package com.adhd.focus

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var hasNotifPermission by mutableStateOf(true)
    private var hasUsagePermission by mutableStateOf(true)

    private val notifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshPermissions() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 && !notificationsAllowed()) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    TaskScreen(
                        hasNotifPermission = hasNotifPermission,
                        hasUsagePermission = hasUsagePermission,
                        onRequestNotif = ::requestNotifications,
                        onRequestUsage = {
                            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
        Notifier.syncTaskNotifications(this)
        MonitorService.start(this)
    }

    private fun notificationsAllowed() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

    private fun refreshPermissions() {
        hasNotifPermission = notificationsAllowed()
        hasUsagePermission = UsageTracker.hasPermission(this)
        if (hasNotifPermission) Notifier.syncTaskNotifications(this)
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS).not() &&
            !notificationsAllowed()
        ) {
            // Already denied permanently: open the app's notification settings.
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    .setData(Uri.parse("package:$packageName"))
            )
        } else if (Build.VERSION.SDK_INT >= 33) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

private val dayFmt = DateTimeFormatter.ofPattern("EEEE, d בMMMM", Locale.forLanguageTag("he"))

private fun dateLabel(date: LocalDate, today: LocalDate): String = when {
    date == today -> "היום"
    date == today.plusDays(1) -> "מחר"
    date.isBefore(today) -> "נדחתה מ-${date.format(DateTimeFormatter.ofPattern("d/M"))}"
    else -> date.format(dayFmt)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskScreen(
    hasNotifPermission: Boolean,
    hasUsagePermission: Boolean,
    onRequestNotif: () -> Unit,
    onRequestUsage: () -> Unit,
) {
    val tasks by TaskRepository.tasks.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    var showAdd by remember { mutableStateOf(false) }
    var showDone by remember { mutableStateOf(false) }

    val todayTasks = tasks.filter { it.isActive(today) }.sortedWith(compareBy({ it.date }, { it.id }))
    val upcoming = tasks.filter { !it.done && it.date.isAfter(today) }.sortedWith(compareBy({ it.date }, { it.id }))
    val done = tasks.filter { it.done }.sortedByDescending { it.doneAt ?: 0 }

    Scaffold(
        topBar = { TopAppBar(title = { Text("המשימות שלי", fontWeight = FontWeight.Bold) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("משימה חדשה") },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!hasNotifPermission) item {
                PermissionCard(
                    "כדי שהמשימות יופיעו במסך הנעילה צריך לאשר התראות.",
                    "אישור התראות", onRequestNotif,
                )
            }
            if (!hasUsagePermission) item {
                PermissionCard(
                    "כדי לזהות רבע שעה ב-Instagram, X או TikTok צריך לתת לאפליקציה \"גישה לנתוני שימוש\". " +
                        "בחר/י את \"פוקוס\" ברשימה והפעל/י.",
                    "פתיחת ההגדרה", onRequestUsage,
                )
            }

            item { SectionHeader("להיום", todayTasks.size) }
            if (todayTasks.isEmpty()) item {
                Text(
                    "אין משימות פתוחות להיום 🎉",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            items(todayTasks, key = { it.id }) { t -> TaskRow(t, today) }

            if (upcoming.isNotEmpty()) {
                item { SectionHeader("בהמשך", upcoming.size) }
                items(upcoming, key = { it.id }) { t -> TaskRow(t, today) }
            }

            if (done.isNotEmpty()) {
                item {
                    TextButton(onClick = { showDone = !showDone }) {
                        Text(if (showDone) "הסתרת משימות שבוצעו" else "הצגת משימות שבוצעו (${done.size})")
                    }
                }
                if (showDone) items(done, key = { it.id }) { t -> TaskRow(t, today) }
            }
        }
    }

    if (showAdd) {
        AddTaskDialog(
            onDismiss = { showAdd = false },
            onSave = { title, date ->
                TaskRepository.add(title, date)
                showAdd = false
            },
        )
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Text(
        "$title · $count",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun PermissionCard(text: String, button: String, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Button(onClick = onClick) { Text(button) }
        }
    }
}

@Composable
private fun TaskRow(task: Task, today: LocalDate) {
    val overdue = task.isOverdue(today)
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            Checkbox(checked = task.done, onCheckedChange = { TaskRepository.setDone(task.id, it) })
            Column(Modifier.weight(1f)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (task.done) TextDecoration.LineThrough else null,
                )
                if (!task.done) Text(
                    dateLabel(task.date, today),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { TaskRepository.delete(task.id) }) {
                Icon(Icons.Filled.Delete, contentDescription = "מחיקה")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddTaskDialog(onDismiss: () -> Unit, onSave: (String, LocalDate) -> Unit) {
    val today = LocalDate.now()
    var title by remember { mutableStateOf("") }
    var forToday by remember { mutableStateOf(true) }
    var date by remember { mutableStateOf(today.plusDays(1)) }
    var showPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("משימה חדשה") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("מה צריך לעשות?") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = forToday, onClick = { forToday = true }, label = { Text("היום") })
                    FilterChip(
                        selected = !forToday,
                        onClick = { forToday = false; showPicker = true },
                        label = { Text(if (forToday) "תאריך אחר" else dateLabel(date, today)) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onSave(title, if (forToday) today else date) },
            ) { Text("שמירה") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } },
    )

    if (showPicker) {
        val todayUtcMs = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtcMs
            },
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false; if (date == today) forToday = true },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        forToday = date == today
                    }
                    showPicker = false
                }) { Text("אישור") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("ביטול") } },
        ) { DatePicker(state = state) }
    }
}
